package com.local.filemanager.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.AtomicFile
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.local.filemanager.R
import com.local.filemanager.transfer.stamp
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.CheckedOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private val writes = Any()
private const val readGrant = Intent.FLAG_GRANT_READ_URI_PERMISSION
private const val channel = "scan_batches"

internal data class ScanDraft(
  val pages: List<ScanPage> = emptyList(),
  val index: Int = 0,
  val languages: List<String> = emptyList(),
  val pending: List<String> = emptyList(),
  val owned: List<String> = emptyList(),
  val name: String = "",
  val worker: String = "",
  val revision: String = "",
  val volume: String = "",
  val output: String = "",
  val stage: String = "",
  val identity: String = "",
) {
  val total get() = if (name.isEmpty()) pending.size else pages.size
}

internal class ScanBatch(private val context: Context, val folder: File) {
  val manager = WorkManager.getInstance(context)
  private val key = UUID.nameUUIDFromBytes(folder.absolutePath.encodeToByteArray())
  val workspace = File(context.noBackupFilesDir, "scans/$key")
  val camera = File(context.filesDir, "scan-captures/$key.jpg")
  private val legacy = File(context.cacheDir, "scans/$key/camera.jpg")
  private val capture = File(workspace, "capture.jpg")
  private val record = AtomicFile(File(workspace, "batch"))
  private val resolver = context.contentResolver

  fun read(): ScanDraft = synchronized(writes) {
    if (!record.baseFile.exists() && !File(workspace, "batch.bak").exists()) return ScanDraft()
    val crc = CRC32()
    DataInputStream(CheckedInputStream(record.openRead().buffered(), crc)).use { data ->
      val format = data.readInt()
      check(format in 1..2 && data.readUTF() == folder.absolutePath)
      fun strings() = List(data.readInt().also { require(it in 0..10000) }) { data.readUTF() }
      val revision = data.readUTF()
      val worker = data.readUTF()
      val volume = data.readUTF()
      val name = data.readUTF()
      val output = data.readUTF()
      val stage = data.readUTF()
      val identity = data.readUTF()
      val index = data.readInt()
      val languages = strings()
      val pending = strings()
      val owned = strings()
      val pages = List(data.readInt().also { require(it in 0..10000) }) {
        val file = data.readUTF()
        require(file.startsWith("page") && file.endsWith(".jpg") && '/' !in file)
        val turns = data.readInt().also { require(it in 0..3) }
        val points = FloatArray(8) { data.readFloat().also { require(it in 0f..1f) } }
        val angle = data.readFloat().also { require(it in -8f..8f) }
        val tone = if (format >= 2) ScanTone.valueOf(data.readUTF()) else ScanTone.Original
        ScanPage(File(workspace, file), turns, points, angle, tone)
      }
      check(crc.value == data.readLong() && data.read() == -1)
      require(index in 0..pages.lastIndex.coerceAtLeast(0))
      require(stage.isEmpty() || (stage.startsWith(".fenox-") && stage.endsWith(".part") && '/' !in stage))
      require(output.isEmpty() || (output.endsWith(".pdf", true) && FileOperations.isValidName(output)))
      ScanDraft(pages, index, languages, pending, owned, name, worker, revision, volume, output, stage, identity)
    }
  }

  fun save(draft: ScanDraft): ScanDraft = synchronized(writes) {
    check(read().revision == draft.revision)
    check(workspace.isDirectory || workspace.mkdirs())
    val volume = draft.volume.ifBlank { checkNotNull(stamp(folder.path, true)) }
    val next = draft.copy(revision = UUID.randomUUID().toString(), volume = volume)
    require(next.pages.size + next.pending.size <= 10000)
    val raw = record.startWrite()
    try {
      val crc = CRC32()
      val data = DataOutputStream(CheckedOutputStream(raw.buffered(), crc))
      fun strings(values: List<String>) {
        data.writeInt(values.size)
        values.forEach(data::writeUTF)
      }
      data.writeInt(2)
      data.writeUTF(folder.absolutePath)
      data.writeUTF(next.revision)
      data.writeUTF(next.worker)
      data.writeUTF(next.volume)
      data.writeUTF(next.name)
      data.writeUTF(next.output)
      data.writeUTF(next.stage)
      data.writeUTF(next.identity)
      data.writeInt(next.index)
      strings(next.languages)
      strings(next.pending)
      strings(next.owned)
      data.writeInt(next.pages.size)
      next.pages.forEach { page ->
        data.writeUTF(page.file.name)
        data.writeInt(page.turns)
        page.crop.forEach(data::writeFloat)
        data.writeFloat(page.angle)
        data.writeUTF(page.tone.name)
      }
      data.writeLong(crc.value)
      data.flush()
      record.finishWrite(raw)
      next
    } catch (error: Throwable) {
      record.failWrite(raw)
      throw error
    }
  }

  private fun release(uris: List<String>) {
    uris.forEach { runCatching { resolver.releasePersistableUriPermission(Uri.parse(it), readGrant) } }
  }

  fun published(draft: ScanDraft): File? {
    if (draft.output.isEmpty() || draft.identity.isEmpty() || draft.volume != stamp(folder.path, true)) return null
    val target = File(folder, draft.output)
    return target.takeIf { it.isFile && !File(folder, draft.stage).exists() && stamp(it.path, true) == draft.identity }
  }

  fun discard(draft: ScanDraft) = synchronized(writes) {
    check(read().revision == draft.revision)
    check(photo() == null || draft.pending.any(String::isEmpty))
    clearStage(draft)
    release(draft.owned)
    camera.delete()
    legacy.delete()
    workspace.deleteRecursively()
    Unit
  }

  private fun clearStage(draft: ScanDraft) {
    if (draft.stage.isEmpty() || draft.volume != stamp(folder.path, true)) return
    val file = File(folder, draft.stage)
    if (stamp(file.path, true) == draft.identity) file.delete()
  }

  fun stopped(draft: ScanDraft): ScanDraft {
    clearStage(draft)
    return save(draft.copy(worker = "", output = "", stage = "", identity = ""))
  }

  private fun photo() = listOf(capture, camera, legacy).firstOrNull { it.isFile && it.length() > 0L }

  fun prepare(draft: ScanDraft): ScanDraft = synchronized(writes) {
    check(draft.worker.isEmpty() && draft.pending.isEmpty() && read().revision == draft.revision)
    check(photo() == null && (draft.volume.isEmpty() || stamp(folder.path, true) == draft.volume))
    val path = checkNotNull(camera.parentFile)
    check(path.isDirectory || path.mkdirs())
    check(camera.createNewFile() || camera.isFile && camera.length() == 0L)
    save(draft.copy(name = "", pending = listOf(""))).also { check(read().revision == it.revision) }
  }

  fun recover(): ScanDraft = synchronized(writes) {
    val draft = read()
    if (draft.worker.isNotEmpty()) return@synchronized draft
    val pending = draft.pending.any(String::isEmpty)
    val available = photo() != null
    when {
      !pending && available -> draft.copy(name = "", pending = draft.pending + "")
      pending && !available -> draft.copy(pending = draft.pending.filter(String::isNotEmpty))
      else -> draft
    }
  }

  fun launch(draft: ScanDraft, images: List<Uri?> = emptyList()): ScanDraft {
    check(draft.worker.isEmpty() && (draft.volume.isEmpty() || stamp(folder.path, true) == draft.volume))
    val reserved = draft.pending.any(String::isEmpty)
    val received = images.any { it == null }
    if (reserved || received) synchronized(writes) {
      check(read().revision == draft.revision && photo() != null)
    }
    val request = OneTimeWorkRequestBuilder<ScanWorker>()
      .setInputData(workDataOf("folder" to folder.absolutePath)).build()
    val held = resolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri }.toSet()
    val grants = images.filterNotNull().distinct().filter {
      it !in held && runCatching { resolver.takePersistableUriPermission(it, readGrant) }.isSuccess
    }.map(Uri::toString)
    val next = try {
      save(draft.copy(
        worker = request.id.toString(),
        pending = draft.pending + images.filterNotNull().map(Uri::toString) +
          if (received && !reserved) listOf("") else emptyList(),
        owned = draft.owned + grants,
      ))
    } catch (error: Throwable) {
      release(grants)
      throw error
    }
    manager.enqueue(request).result.get()
    return next
  }

  fun abandon(draft: ScanDraft): ScanDraft {
    check(draft.pending.none(String::isEmpty))
    val result = save(draft.copy(pending = emptyList(), owned = emptyList(), worker = ""))
    release(draft.owned)
    return result
  }

  suspend fun append(input: ScanDraft, progress: suspend (Int, Int) -> Unit): Boolean {
    var draft = input
    var failure = false
    val total = draft.pending.size
    while (draft.pending.isNotEmpty()) {
      currentCoroutineContext().ensureActive()
      progress(total - draft.pending.size, total)
      val item = draft.pending.first()
      val source = if (item.isEmpty()) checkNotNull(photo()) else camera
      val page = try {
        importPage(context, workspace, item.takeIf(String::isNotEmpty)?.let(Uri::parse), source)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        if (item.isEmpty()) throw error
        failure = true
        null
      }
      currentCoroutineContext().ensureActive()
      draft = save(draft.copy(
        pages = if (page == null) draft.pages else draft.pages + page,
        index = if (page != null && draft.pages.size == input.pages.size) input.pages.size else draft.index,
        pending = draft.pending.drop(1),
      ))
      if (item.isEmpty()) synchronized(writes) {
        check(read().revision == draft.revision)
        source.delete()
      }
    }
    abandon(draft)
    return !failure
  }

  suspend fun export(input: ScanDraft, progress: suspend (Int, Int) -> Unit): File {
    require(input.pages.isNotEmpty() && input.pending.isEmpty())
    require(input.name.endsWith(".pdf", true) && FileOperations.isValidName(input.name))
    check(folder.isDirectory && stamp(folder.path, true) == input.volume)
    published(input)?.let {
      discard(input)
      return it
    }
    clearStage(input)
    val catalog = OcrPacks.get(context).catalog.first { it.packs.isNotEmpty() }
    require(input.languages.size in 1..3 && catalog.installed.containsAll(input.languages))
    val language = input.languages.joinToString("+")
    val parts = Recognition(context, language).scan {
      input.pages.mapIndexed { i, page ->
        currentCoroutineContext().ensureActive()
        progress(i, input.pages.size)
        segment(page, language)
      }
    }
    currentCoroutineContext().ensureActive()
    val target = FileOperations.uniqueDestination(folder, input.name, false)
    val stage = File.createTempFile(".fenox-", ".part", folder)
    val id = checkNotNull(stamp(stage.path, true))
    try {
      val publishing = save(input.copy(output = target.name, stage = stage.name, identity = id))
      joinScan(context, stage, parts)
      val scope = currentCoroutineContext()
      Trash.transfer(stage, target, false) {
        scope.ensureActive()
        stamp(stage.path, true) == id && stamp(folder.path, true) == input.volume
      }
      discard(publishing)
      FileRepository(context).notifyFilesChanged(listOf(target.path))
      return target
    } finally {
      if (stamp(stage.path, true) == id) stage.delete()
    }
  }
}

class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  private val app = applicationContext
  private val notification = NotificationCompat.Builder(app, channel)
    .setSmallIcon(android.R.drawable.stat_sys_upload)
    .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
    .setContentTitle(app.getString(R.string.scan_document))
    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
  private var last = 0L

  private suspend fun progress(index: Int, total: Int) {
    setProgress(workDataOf("done" to index, "total" to total))
    val now = SystemClock.elapsedRealtime()
    if (index != 0 && now - last < 650) return
    last = now
    val message = notification.setContentText(app.getString(R.string.viewer_page, index + 1, total))
      .setProgress(total, index, false).build()
    val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
    try {
      setForeground(ForegroundInfo(id.hashCode() or 1, message, type))
    } catch (_: IllegalStateException) {
      currentCoroutineContext().ensureActive()
    }
  }

  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    try {
      if (Build.VERSION.SDK_INT >= 26) {
        app.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
          NotificationChannel(channel, app.getString(R.string.scan_document), NotificationManager.IMPORTANCE_LOW))
      }
      val folder = File(checkNotNull(inputData.getString("folder")))
      val batch = ScanBatch(app, folder)
      val draft = batch.read()
      check(draft.worker == id.toString())
      if (draft.name.isEmpty()) {
        if (batch.append(draft, ::progress)) Result.success() else Result.failure(workDataOf("read" to true))
      } else {
        val file = batch.export(draft, ::progress)
        Result.success(workDataOf("result" to file.absolutePath))
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      Result.failure()
    }
  }
}
