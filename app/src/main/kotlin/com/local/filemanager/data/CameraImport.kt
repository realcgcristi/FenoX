package com.local.filemanager.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.util.AtomicFile
import androidx.core.app.NotificationCompat
import androidx.exifinterface.media.ExifInterface
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.local.filemanager.R
import com.local.filemanager.transfer.serial
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.browser.available
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.CheckedOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val external = "com.android.externalstorage.documents"
private val images = setOf("jpg", "jpeg", "heic", "heif", "avif", "png", "tif", "tiff", "dng", "cr2", "cr3",
  "arw", "nef", "nrw", "rw2", "raf", "orf", "pef", "srw", "raw", "rwl", "3fr", "iiq", "mrw", "x3f")
private val films = setOf("mov", "mp4", "m4v", "avi", "mts", "m2ts", "mxf", "3gp")
private val companions = setOf("xmp", "aae", "thm", "lrv", "dop", "pp3", "srt", "wav", "xml", "json", "cos")
private val roots = setOf("dcim", "pictures", "movies", "private", "camera", "avchd", "mp_root")
private val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
  Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)

internal class CameraCard(val title: String, val volume: String, val eject: Uri?) {
  val work = "card:$volume"

  fun receipt(context: Context): Pair<Long, Int>? {
    if (!SettingsStore.get(context).recording) return null
    val history = context.getSharedPreferences("card-verification", Context.MODE_PRIVATE)
    val time = history.getLong(volume, 0)
    return if (time == 0L) null else time to history.getInt("$volume-count", 0)
  }

  fun clear(context: Context) {
    context.getSharedPreferences("card-verification", Context.MODE_PRIVATE).edit()
      .remove(volume).remove("$volume-count").apply()
  }

  companion object {
    fun find(context: Context, uri: Uri): CameraCard? {
      if (uri.authority != external || !DocumentsContract.isTreeUri(uri)) return null
      val uuid = DocumentsContract.getDocumentId(uri).substringBefore(':')
      if (!DocumentsContract.getTreeDocumentId(uri).substringBefore(':').equals(uuid, true)) return null
      val storage = context.getSystemService(StorageManager::class.java) ?: return null
      val volume = storage.storageVolumes.firstOrNull {
        !it.isPrimary && it.isRemovable && it.uuid.equals(uuid, true) &&
          it.state in setOf(Environment.MEDIA_MOUNTED, Environment.MEDIA_MOUNTED_READ_ONLY)
      } ?: return null
      val eject = if (Build.VERSION.SDK_INT < 26) null else runCatching {
        val root = DocumentsContract.buildRootUri(external, uuid)
        context.contentResolver.query(root, arrayOf(Root.COLUMN_DOCUMENT_ID, Root.COLUMN_FLAGS), null, null, null)?.use {
          if (it.moveToFirst() && it.getString(0).substringBefore(':').equals(uuid, true) &&
            it.getInt(1) and Root.FLAG_SUPPORTS_EJECT != 0) root else null
        }
      }.getOrNull()
      return CameraCard(volume.getDescription(context), uuid.lowercase(), eject)
    }
  }
}

internal data class CameraOriginal(val uri: Uri, val name: String, val size: Long, val modified: Long) {
  val extension get() = name.substringAfterLast('.', "").lowercase()
  val primary get() = extension in images || extension in films
  val stem: String get() {
    val first = name.substringBeforeLast('.')
    val suffix = first.substringAfterLast('.', "").lowercase()
    return if (!primary && (suffix in images || suffix in films)) first.substringBeforeLast('.') else first
  }
}

internal data class CardMatch(val file: File, val token: String, val digest: String)

private fun File.group() = File(parentFile, CameraOriginal(Uri.EMPTY, name, 0, 0).stem.lowercase())

private val plans = Any()

internal class CardPlan(
  val folder: File, val parent: String, val targets: List<Pair<CameraOriginal, File>>, val skipped: Int,
  val conflicts: Int = 0, val groups: List<String> = emptyList(), val matches: List<CardMatch> = emptyList(),
) {
  val bytes = targets.sumOf { it.first.size }
  val free = folder.usableSpace

  fun enqueue(context: Context, card: CameraCard): UUID = synchronized(plans) {
    val token = SettingsStore.get(context).destinationToken ?: -1
    val request = OneTimeWorkRequestBuilder<CardWorker>().setInputData(workDataOf("record" to token)).build()
    val record = planFile(context, request.id)
    val raw = record.startWrite()
    try {
      val crc = CRC32()
      val data = DataOutputStream(CheckedOutputStream(raw.buffered(), crc))
      data.writeUTF("")
      data.writeUTF(folder.path)
      data.writeUTF(parent)
      data.writeInt(skipped)
      data.writeInt(targets.size)
      for ((source, target) in targets) {
        data.writeUTF(source.uri.toString())
        data.writeUTF(source.name)
        data.writeLong(source.size)
        data.writeLong(source.modified)
        data.writeUTF(target.path)
      }
      data.writeInt(matches.size)
      for (match in matches) {
        data.writeUTF(match.file.path)
        data.writeUTF(match.token)
        data.writeUTF(match.digest)
      }
      data.writeLong(crc.value)
      data.flush()
      record.finishWrite(raw)
    } catch (error: Throwable) {
      record.failWrite(raw)
      throw error
    }
    try {
      val manager = WorkManager.getInstance(context)
      manager.enqueueUniqueWork(card.work, ExistingWorkPolicy.KEEP, request).result.get()
      check(manager.getWorkInfoById(request.id).get() != null)
      request.id
    } catch (error: Exception) {
      record.delete()
      throw error
    }
  }
}

private fun planFile(context: Context, id: UUID) = AtomicFile(File(context.noBackupFilesDir, "camera-$id"))

internal fun pruneCardPlans(context: Context) = synchronized(plans) {
  val manager = WorkManager.getInstance(context)
  for (file in context.noBackupFilesDir.listFiles().orEmpty()) {
    if (!file.name.startsWith("camera-")) continue
    val id = runCatching { UUID.fromString(file.name.removePrefix("camera-").removeSuffix(".new")) }.getOrNull() ?: continue
    if (file != planFile(context, id).baseFile && file.name != "camera-$id.new") continue
    if (manager.getWorkInfoById(id).get()?.state?.isFinished != false) planFile(context, id).delete()
  }
}

private fun AtomicFile.plan(): CardPlan {
  val crc = CRC32()
  DataInputStream(CheckedInputStream(openRead().buffered(), crc)).use { data ->
    val header = data.readUTF()
    val folder = File(header.ifEmpty { data.readUTF() })
    val parent = data.readUTF()
    val skipped = data.readInt()
    val targets = List(data.readInt().also { require(it in 1..100000) }) {
      CameraOriginal(Uri.parse(data.readUTF()), data.readUTF(), data.readLong(), data.readLong()) to File(data.readUTF())
    }
    check(header.isEmpty() || skipped == 0)
    val matches = if (header.isNotEmpty()) emptyList() else List(data.readInt().also { require(it in 0..100000 && it <= skipped) }) {
      CardMatch(File(data.readUTF()), data.readUTF(), data.readUTF())
    }
    check(crc.value == data.readLong() && data.read() == -1)
    return CardPlan(folder, parent, targets, skipped, matches = matches)
  }
}

internal class CameraImport(private val context: Context) {
  private val resolver = context.contentResolver
  private val root = Environment.getExternalStorageDirectory()
  private val buffer = ByteArray(128 * 1024)

  private suspend fun documents(folder: Uri, listing: Boolean, visit: (CameraOriginal, Boolean) -> Unit) {
    val parent = DocumentsContract.getDocumentId(folder)
    val query = if (listing) DocumentsContract.buildChildDocumentsUriUsingTree(folder, parent) else folder
    checkNotNull(resolver.query(query, columns, null, null, null)).use { rows ->
      check(!rows.extras.containsKey(DocumentsContract.EXTRA_ERROR) &&
        !rows.extras.getBoolean(DocumentsContract.EXTRA_LOADING))
      while (rows.moveToNext()) {
        currentCoroutineContext().ensureActive()
        val id = rows.getString(0)
        val name = rows.getString(1)
        if (name.startsWith('.') || !FileOperations.isValidName(name)) continue
        val directory = rows.getString(2) == Document.MIME_TYPE_DIR
        require(id.substringBefore(':').equals(parent.substringBefore(':'), true))
        val uri = DocumentsContract.buildDocumentUriUsingTree(folder, id)
        visit(CameraOriginal(uri, name, if (rows.isNull(3)) -1 else rows.getLong(3), rows.getLong(4)), directory)
      }
    }
  }

  private suspend fun unchanged(item: CameraOriginal) {
    var checked = false
    documents(item.uri, false) { actual, directory -> checked = !directory && item == actual }
    check(checked)
  }

  private suspend fun digest(source: InputStream, expected: Long, output: OutputStream? = null): ByteArray {
    val hash = MessageDigest.getInstance("SHA-256")
    var total = 0L
    while (true) {
      currentCoroutineContext().ensureActive()
      val count = source.read(buffer)
      if (count < 0) break
      total += count
      check(total <= expected)
      hash.update(buffer, 0, count)
      output?.write(buffer, 0, count)
    }
    check(total == expected)
    return hash.digest()
  }

  private suspend fun same(source: CameraOriginal, file: File, matches: MutableList<CardMatch>? = null): Boolean {
    if (!file.isFile || file.length() != source.size || file.canonicalFile != file) return false
    val token = checkNotNull(stamp(file.path))
    val original = checkNotNull(resolver.openInputStream(source.uri)).use { digest(it, source.size) }
    val local = file.inputStream().use { digest(it, source.size) }
    unchanged(source)
    if (!original.contentEquals(local) || token != stamp(file.path)) return false
    matches?.add(CardMatch(file, token, local.serial()))
    return true
  }

  private fun date(group: List<CameraOriginal>): String {
    val original = group.first { it.primary }
    for (item in group.filter { it.primary }.sortedBy { it.extension in films }) {
      val captured = runCatching {
        if (item.extension in images) {
          resolver.openInputStream(item.uri)?.use {
            ExifInterface(it).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.take(10)
              ?.replace(':', '-')?.let { date -> LocalDate.parse(date) }
          }
        } else {
          val reader = MediaMetadataRetriever()
          try {
            reader.setDataSource(context, item.uri)
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)?.take(8)
              ?.let { LocalDate.parse(it, DateTimeFormatter.BASIC_ISO_DATE) }
          } finally {
            reader.release()
          }
        }
      }.getOrNull()
      if (captured != null) return captured.toString()
    }
    return if (original.modified > 0) Instant.ofEpochMilli(original.modified).atZone(ZoneId.systemDefault())
      .toLocalDate().toString() else LocalDate.now().toString()
  }

  suspend fun plan(uri: Uri, folder: File, dated: Boolean, fresh: Boolean): CardPlan {
    require(CameraCard.find(context, uri) != null && folder.available(root))
    val original = checkNotNull(stamp(folder.path, true))
    val targets = ArrayList<Pair<CameraOriginal, File>>()
    val reserved = HashSet<String>()
    val matches = mutableListOf<CardMatch>()
    val pending = ArrayDeque<Uri>()
    val scanned = HashSet<Uri>()
    pending.addLast(uri)
    var skipped = 0
    var conflicts = 0
    val preview = mutableListOf<String>()
    while (pending.isNotEmpty()) {
      val source = pending.removeFirst()
      if (!scanned.add(source)) continue
      val top = DocumentsContract.getDocumentId(source).substringAfter(':').isEmpty()
      val groups = linkedMapOf<String, MutableList<CameraOriginal>>()
      documents(source, true) { item, directory ->
        if (directory) {
          if (!top || item.name.lowercase() in roots) pending.addLast(item.uri)
        } else if (item.primary || item.extension in companions) {
          require(item.size >= 0)
          groups.getOrPut(item.stem.lowercase()) { ArrayList() }.add(item)
        }
      }
      for (group in groups.values) {
        currentCoroutineContext().ensureActive()
        val key = group.firstOrNull { it.primary }?.stem ?: continue
        val directory = if (dated) File(folder, date(group)) else folder
        check(!directory.exists() || directory.available(root))
        val endings = group.map { it.name.drop(it.stem.length) }
        check(endings.distinctBy { it.lowercase() }.size == group.size)
        var attempt = 0
        while (true) {
          currentCoroutineContext().ensureActive()
          check(attempt < 10000)
          val base = if (attempt == 0) key else "$key ($attempt)"
          attempt++
          val names = endings.map { File(directory, base + it) }
          require(names.all { FileOperations.isValidName(it.name) })
          if (names.any { it.path.lowercase() in reserved }) continue
          val existing = names.indices.filter { names[it].exists() }
          val matched = mutableListOf<CardMatch>()
          if (existing.isNotEmpty() && (!fresh || existing.any { !same(group[it], names[it], matched) })) continue
          skipped += existing.size
          if (attempt > 1) conflicts += names.size - existing.size
          if (existing.size < names.size) {
            matches.addAll(matched)
            val label = if (attempt > 1) "$key → $base" else base
            preview.add((if (dated) directory.name + "/" else "") + label + " · " +
              endings.indices.joinToString(" + ") { endings[it] + if (it in existing) " ✓" else "" })
          }
          for (i in names.indices) {
            reserved.add(names[i].path.lowercase())
            if (i !in existing) targets.add(group[i] to names[i])
          }
          break
        }
        check(targets.size + skipped <= 100000)
      }
    }
    check(original == stamp(folder.path, true))
    return CardPlan(folder, original, targets, skipped, conflicts, preview, matches)
  }

  private suspend fun copy(source: CameraOriginal, target: File, marker: AtomicFile, matches: List<CardMatch>) {
    val directory = checkNotNull(target.parentFile)
    if (!directory.exists()) check(directory.mkdir())
    check(directory.available(root) && target.canonicalFile == target)
    val parent = checkNotNull(stamp(directory.path, true))
    unchanged(source)
    if (target.exists()) {
      check(same(source, target))
      return
    }
    check(directory.usableSpace >= source.size)
    val stage = File(directory, ".fenox-" + UUID.randomUUID() + ".part")
    check(stage.createNewFile())
    val id = checkNotNull(stamp(stage.path, true))
    try {
      val stream = marker.startWrite()
      try {
        DataOutputStream(stream).apply {
          writeUTF(stage.path)
          writeUTF(id)
          flush()
        }
        marker.finishWrite(stream)
      } catch (error: Throwable) {
        marker.failWrite(stream)
        throw error
      }
      val expected = stage.outputStream().use { out ->
        checkNotNull(resolver.openInputStream(source.uri)).use { digest(it, source.size, out) }
          .also { out.fd.sync() }
      }
      val verified = stage.inputStream().use { digest(it, source.size) }
      check(expected.contentEquals(verified))
      unchanged(source)
      if (source.modified > 0) stage.setLastModified(source.modified)
      for (match in matches) {
        val file = match.file
        check(file.parentFile == directory && file.canonicalFile == file && stamp(file.path) == match.token)
        check(file.inputStream().use { digest(it, file.length()).serial() } == match.digest)
      }
      val current = currentCoroutineContext()
      Trash.transfer(stage, target, false) {
        current.ensureActive()
        directory.available(root) && parent == stamp(directory.path, true) && stamp(stage.path, true) == id &&
          matches.all { stamp(it.file.path) == it.token }
      }
    } finally {
      if (stamp(stage.path, true) == id) stage.delete()
      marker.delete()
    }
  }

  suspend fun run(id: UUID, plan: CardPlan, progress: suspend (Int, Int) -> Unit) {
    val marker = AtomicFile(File(context.noBackupFilesDir, "camera-$id.part"))
    if (marker.baseFile.isFile) {
      DataInputStream(marker.openRead()).use {
        val stage = File(it.readUTF())
        val key = it.readUTF()
        if (stage.name.startsWith(".fenox-") && stage.name.endsWith(".part") && stage.startsWith(plan.folder) &&
          stage.canonicalFile == stage && stamp(stage.path, true) == key) stage.delete()
      }
      marker.delete()
    }
    val matches = plan.matches.groupBy { it.file.group() }
    val changed = ArrayList<String>()
    val repo = FileRepository(context)
    try {
      for ((i, pair) in plan.targets.withIndex()) {
        currentCoroutineContext().ensureActive()
        val (item, target) = pair
        check(item.uri.authority == external && DocumentsContract.isTreeUri(item.uri))
        check(plan.folder.available(root) && plan.parent == stamp(plan.folder.path, true))
        val directory = checkNotNull(target.parentFile)
        check(directory == plan.folder || directory.parentFile == plan.folder && LocalDate.parse(directory.name).toString() == directory.name)
        progress(i, plan.targets.size)
        copy(item, target, marker, matches[target.group()].orEmpty())
        changed.add(target.path)
        if (changed.size == 100) {
          repo.notifyFilesChanged(changed.toList())
          changed.clear()
        }
      }
    } finally {
      if (changed.isNotEmpty()) repo.notifyFilesChanged(changed)
    }
  }
}

class CardWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    val app = applicationContext
    val record = planFile(app, id)
    try {
      val plan = record.plan()
      val channel = "camera_imports"
      if (Build.VERSION.SDK_INT >= 26) {
        app.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
          NotificationChannel(channel, app.getString(R.string.card_import), NotificationManager.IMPORTANCE_LOW))
      }
      val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
      val notice = NotificationCompat.Builder(app, channel).setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(app.getString(R.string.card_import)).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
      var last = 0L
      CameraImport(app).run(id, plan) { done, total ->
        val now = android.os.SystemClock.elapsedRealtime()
        if (done == 0 || done + 1 == total || now - last >= 500) {
          last = now
          setProgress(workDataOf("done" to done, "total" to total))
          val message = notice.setProgress(total, done, false).setContentText("$done / $total").build()
          try {
            setForeground(ForegroundInfo(id.hashCode() or 1, message, type))
          } catch (_: IllegalStateException) {
            currentCoroutineContext().ensureActive()
          }
        }
      }
      currentCoroutineContext().ensureActive()
      if (inputData.getInt("record", -1) == SettingsStore.get(app).destinationToken) {
        val volume = DocumentsContract.getDocumentId(plan.targets.first().first.uri).substringBefore(':').lowercase()
        app.getSharedPreferences("card-verification", Context.MODE_PRIVATE).edit()
          .putLong(volume, System.currentTimeMillis()).putInt("$volume-count", plan.targets.size).apply()
      }
      record.delete()
      Result.success(workDataOf("count" to plan.targets.size, "skipped" to plan.skipped))
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      record.delete()
      Result.failure()
    }
  }
}
