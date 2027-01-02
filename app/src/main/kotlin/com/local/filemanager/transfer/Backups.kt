package com.local.filemanager.transfer

import android.content.Context
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.core.app.NotificationCompat
import com.local.filemanager.R
import androidx.work.WorkerParameters
import com.local.filemanager.data.*
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal fun independent(context: Context, source: File, target: Location) {
  check(target.archiveDrive())
  if (target is Location.Device) {
    val uuid = target.tree.substringBefore(':')
    check(context.getSystemService(StorageManager::class.java)?.storageVolumes?.any { storage ->
      storage.uuid.equals(uuid, true) && !storage.isPrimary && storage.isRemovable && storage.state == Environment.MEDIA_MOUNTED
    } == true)
  }
  fun overlap(a: String, b: String) = a.equals(b, true) || a.startsWith("$b/", true) || b.startsWith("$a/", true)
  fun endpoint(address: String, path: List<String>): String {
    val url = URI(address.replace(" ", "%20"))
    val port = if (url.port != -1) url.port else if (url.scheme.equals("smb", true)) 445 else 443
    val parts = url.path.orEmpty().split('/').filter { it.isNotEmpty() } + path
    return "${url.scheme}://${url.host}:$port/" + parts.joinToString("/")
  }
  val remote = (target as? Location.Server)?.let { endpoint(it.client.address, it.path + source.name) }
  check(SyncPairs.get(context).list(true).none { overlap(it.first, source.path) || overlap(it.second, source.path) })
  check(Nas.get(context).pairs().none {
    overlap(it.local, source.path) || remote != null && overlap(endpoint(it.address, it.path).trimEnd('/'), remote)
  })
}

internal class BackupExists : IOException()

internal data class Health(
  val time: Long, val damaged: Int, val missing: Int, val unreadable: Int, val paths: List<String>,
) {
  val issues get() = damaged + missing + unreadable
}

private val checking = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

internal suspend fun CopyRecord.verify(context: Context, server: Location.Server? = null, scheduled: Boolean = false,
  progress: (String) -> Unit = {},
): Health {
  val ledger = ServerLedger.get(context)
  check(checking.add(id))
  try {
    val result = try {
      val remote = if (scheduled && place.server) {
        Offline.source(place.copy(login = checkNotNull(ledger.login(id)))) as Location.Server
      } else server
      Backup(context, this, remote).verify(progress)
    } catch (cancel: CancellationException) {
      throw cancel
    } catch (_: Exception) {
      Health(System.currentTimeMillis(), 0, 0, files, emptyList()).also { ledger.checkpoint(id, 0, it) }
    }
    currentCoroutineContext().ensureActive()
    if (result.unreadable == 0 && (!scheduled || ledger.login(id) != null)) ledger.report(id, result)
    return result
  } finally {
    checking.remove(id)
    TransferService.changed()
  }
}

class HealthWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    val id = inputData.getString("id") ?: return@withContext Result.failure()
    val record = ServerLedger.get(applicationContext).records().singleOrNull {
      it.id == id && it.backup && it.verified && it.weekly
    } ?: return@withContext Result.success()
    val channel = "transfers"
    if (Build.VERSION.SDK_INT >= 26) {
      applicationContext.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
        NotificationChannel(channel, applicationContext.getString(R.string.transfers), NotificationManager.IMPORTANCE_LOW))
    }
    val notice = NotificationCompat.Builder(applicationContext, channel).setSmallIcon(android.R.drawable.stat_sys_download)
      .setContentTitle(applicationContext.getString(R.string.health_check)).setOngoing(true).setSilent(true).build()
    val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
    try {
      setForeground(ForegroundInfo(id.hashCode() or 1, notice, type))
    } catch (_: IllegalStateException) {
      currentCoroutineContext().ensureActive()
    }
    if (id in checking) return@withContext Result.success()
    val health = record.verify(applicationContext, scheduled = true)
    if (health.unreadable > 0 && runAttemptCount < 2) Result.retry() else Result.success()
  }
}

internal fun prepareBackup(context: Context, source: File, target: Location): ServerCopy {
  check(source != Environment.getExternalStorageDirectory() && "/." !in source.path)
  check(!TransferService.inUse(source.path) && Trash.original(source.path).isDirectory)
  independent(context, source, target)
  val parent = Location.Local(checkNotNull(source.parentFile))
  val item = parent.listing(context, false).items.single { it.name == source.name && it.folder }
  val page = target.listing(context)
  check(page.writable)
  if (page.items.any { it.name.equals(source.name, true) }) throw BackupExists()
  return ServerCopy(parent, target, listOf(item), page.title, backup = true)
}

internal class CopySet(val files: List<StoredCopy>) {
  val name = files.first().path
  val size = files.sumOf { it.bytes }
  val remaining = files.filterNot { it.trashed }
  val available = remaining.isNotEmpty()
}

internal class Backup private constructor(
  private val context: Context, private val source: CopyRecord?, private val volume: Location,
) {
  constructor(context: Context, record: CopyRecord, server: Location.Server?) : this(context, record, record.volume(server))
  constructor(context: Context, volume: Location) : this(context, null, volume)
  private val record get() = checkNotNull(source)
  private val ledger = ServerLedger.get(context)
  private val buffer by lazy { ByteArray(128 * 1024) }
  private class Missing : IOException()
  private class Damaged : IOException()
  private var tested = false

  init {
    check(volume.archiveDrive() && (source == null || source.backup && source.verified && source.upload))
  }

  fun groups(): List<CopySet> {
    val files = ledger.files(record.id).associateBy { it.path }
    if (source != null) check(files.size == record.files)
    return Companions.groups(files.keys.toList()).map { CopySet(it.map(files::getValue)) }
      .sortedByDescending { it.size }
  }

  private fun file(entry: StoredCopy) = Trash.original(File(record.local, entry.path).path).also {
    check(it.startsWith(record.root) && it != record.root && "/." !in it.path)
  }

  private fun read(input: InputStream, entry: StoredCopy, ready: () -> Unit, output: OutputStream? = null) {
    val hash = MessageDigest.getInstance("SHA-256")
    var remaining = entry.bytes
    while (true) {
      ready()
      val n = input.read(buffer)
      if (n < 0) break
      check(n > 0)
      if (n > remaining) throw Damaged()
      remaining -= n
      hash.update(buffer, 0, n)
      output?.write(buffer, 0, n)
    }
    if (remaining != 0L || hash.digest().serial() != entry.hash) throw Damaged()
  }

  private inner class Proof(private val ready: () -> Unit) {
    private val cache = mutableMapOf<Location, Result<Map<String, LinkedItem>>>()
    private val used = mutableMapOf<Location, MutableSet<LinkedItem>>()

    fun remote(entry: StoredCopy, output: OutputStream? = null, prior: String? = null): String? {
      var parent = volume
      val parts = entry.path.split('/')
      for ((i, part) in parts.withIndex()) {
        ready()
        check(FileOperations.isValidName(part))
        val page = cache.getOrPut(parent) {
          runCatching {
            val items = parent.listing(context).items
            items.associateBy { it.name }.also { check(it.size == items.size) }
          }
        }.getOrThrow()
        val item = page[part] ?: throw Missing()
        if (item.folder != (i < parts.lastIndex)) throw Damaged()
        used.getOrPut(parent) { hashSetOf() }.add(item)
        if (i < parts.lastIndex) parent = parent.child(item)
        else {
          if (item.bytes >= 0 && item.bytes != entry.bytes) throw Damaged()
          val revision = item.remote?.revision?.takeIf {
            volume is Location.Server && volume.client.address.startsWith("https:", true)
          }
          if (prior != null && revision == prior && output == null) return null
          parent.read(context, item) { read(it, entry, ready, output) }
          return revision
        }
      }
      throw Missing()
    }

    fun unchanged() {
      for ((folder, entries) in used) {
        ready()
        check(folder.listing(context).items.toHashSet().containsAll(entries))
      }
    }
  }

  suspend fun verify(progress: (String) -> Unit, manifest: List<StoredCopy>? = null): Health = DeviceUse.use(volume) {
    val job = currentCoroutineContext()
    val proof = Proof { job.ensureActive() }
    val files = manifest ?: ledger.files(record.id)
    val prior = if (manifest == null) ledger.proofs(record.id) else emptyMap()
    val verified = mutableMapOf<String, String>()
    if (manifest == null) check(files.size == record.files)
    var damaged = 0
    var missing = 0
    var unreadable = 0
    val paths = mutableListOf<String>()
    fun health() = Health(System.currentTimeMillis(), damaged, missing, unreadable, paths)
    var next = 0L
    for ((index, entry) in files.withIndex()) {
      job.ensureActive()
      progress(entry.path)
      if (manifest == null && (verified.size >= 64 || android.os.SystemClock.elapsedRealtime() >= next)) {
        ledger.checkpoint(record.id, index - unreadable, health(), verified)
        verified.clear()
        next = android.os.SystemClock.elapsedRealtime() + 1500L
      }
      try {
        val revision = proof.remote(entry, prior = prior[entry.path])
        if (revision != null && manifest == null) verified[entry.path] = revision
        continue
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (_: Missing) {
        missing++
      } catch (_: Damaged) {
        damaged++
      } catch (_: Exception) {
        unreadable++
      }
      if (manifest != null || paths.size < 12) paths.add(entry.path)
    }
    proof.unchanged()
    val result = health()
    if (manifest == null && unreadable > 0) ledger.checkpoint(record.id, files.size - unreadable, result, verified)
    result
  }

  suspend fun restore(group: CopySet, parent: File, progress: (String) -> Unit): File = DeviceUse.use(volume) {
    val job = currentCoroutineContext()
    val ready = { job.ensureActive() }
    check(parent.canonicalFile == parent && parent.isDirectory)
    check(!parent.path.equals(record.root.path, true) && !parent.path.startsWith(record.root.path + "/", true))
    check(!FileOperations.staging(parent.path) && parent.usableSpace > group.size)
    val folder = Trash.original(FileOperations.uniqueDestination(parent, "FenoX", true).path)
    check(folder.mkdir())
    val id = checkNotNull(stamp(folder.path, true))
    val paths = mutableListOf<String>()
    val proof = Proof(ready)
    try {
      for (entry in group.files) {
        progress(entry.path)
        ready()
        val destination = Trash.original(File(folder, File(entry.path).name).path)
        check(stamp(folder.path, true) == id)
        val stage = File.createTempFile(".fenox-", ".part", folder)
        val token = checkNotNull(stamp(stage.path, true))
        try {
          stage.outputStream().use { out ->
            proof.remote(entry, out)
            out.fd.sync()
          }
          val saved = checkNotNull(stamp(stage.path))
          stage.inputStream().use { read(it, entry, ready) }
          Trash.transfer(stage, destination, false) {
            job.ensureActive()
            stamp(folder.path, true) == id && stamp(stage.path) == saved && stamp(stage.path, true) == token
          }
          paths += destination.path
        } finally {
          if (stage.canonicalFile == stage && stamp(stage.path, true) == token) stage.delete()
        }
      }
      proof.unchanged()
      tested = true
      folder
    } finally {
      if (paths.isNotEmpty()) {
        FileRepository(context).notifyFilesChanged(paths)
        TransferService.changed()
      } else if (stamp(folder.path, true) == id && folder.list()?.isEmpty() == true) folder.delete()
    }
  }

  suspend fun restore(manifest: RestoreList, parent: File, progress: (String) -> Unit): File = DeviceUse.use(volume) {
    val task = currentCoroutineContext()
    val proof = Proof { task.ensureActive() }
    manifest.publish(context, parent) { file, entry ->
      progress(entry.path)
      file.outputStream().use { out ->
        proof.remote(entry, out)
        out.fd.sync()
      }
      file.inputStream().use { read(it, entry, { task.ensureActive() }) }
    }
  }

  suspend fun trash(groups: List<CopySet>, progress: (String) -> Unit): Unit = DeviceUse.use(volume) {
    check(tested && groups.isNotEmpty() && groups.all { it.available })
    val job = currentCoroutineContext()
    val ready = { job.ensureActive() }
    fun original(entry: StoredCopy): File {
      val source = file(entry)
      check(source.isFile && !FileOperations.staging(source.path) && !TransferService.inUse(source.path))
      check(stamp(source.path) == entry.signature)
      return source
    }
    val selected = groups.flatMap { it.remaining }
    val signatures = mutableMapOf<String, String>()
    val parents = selected.groupBy { checkNotNull(original(it).parentFile) }
    independent(context, record.root, volume)
    check(stamp(record.local.path, true) == record.identity)
    val proof = Proof(ready)
    fun companions() {
      for ((parent, entries) in parents) {
        ready()
        val included = entries.mapTo(hashSetOf()) { File(it.path).name }
        val sets = Companions.groups(checkNotNull(parent.list()).filterNot { it.startsWith('.') })
        check(sets.none { names -> names.any { it in included } && names.any { it !in included } })
      }
    }
    companions()
    for (entry in selected) {
      ready()
      progress(entry.path)
      proof.remote(entry)
      val source = original(entry)
      signatures[entry.path] = Trash.signature(source)
      source.inputStream().use { read(it, entry, ready) }
    }
    proof.unchanged()
    companions()
    independent(context, record.root, volume)
    val moved = mutableListOf<TrashItem>()
    try {
      synchronized(Trash) {
        ledger.cleanup(record.id, selected)
        try {
          for (entry in selected) {
            ready()
            progress(entry.path)
            val source = original(entry)
            moved += Trash.move(context, listOf(source.path)) {
              job.ensureActive()
              original(entry) == source && Trash.signature(source) == signatures[entry.path]
            }.single()
          }
          ready()
        } catch (failure: Exception) {
          for (item in moved.asReversed()) Trash.restore(context, item)
          ready()
          throw failure
        } finally {
          ledger.reconcile()
        }
      }
    } finally {
      if (moved.isNotEmpty()) {
        val paths = moved.map { it.path }
        FileClipboard.prune(paths.filterNot { File(it).exists() })
        FileRepository(context).notifyFilesChanged(paths)
        TransferService.changed()
      }
    }
  }
}
