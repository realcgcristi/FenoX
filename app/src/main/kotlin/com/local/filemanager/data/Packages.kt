package com.local.filemanager.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import androidx.core.content.IntentCompat
import com.local.filemanager.R
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun FileRepository.exportPackage(id: String, parent: File): File {
  require(hasStorageAccess() && parent.startsWith(root) && parent.canonicalFile == parent &&
    !Trash.reserved(parent.path) && !FileOperations.staging(parent.path))
  val manager = context.packageManager
  val app = manager.getApplicationInfo(id, 0)
  val files = listOf(app.publicSourceDir) + app.splitPublicSourceDirs.orEmpty()
  val entries = files.mapIndexed { index, path ->
    val file = File(path)
    ArchiveSource(file, if (index == 0) "base.apk" else file.name)
  }
  val task = currentCoroutineContext()
  val buffer = ByteArray(65536)
  val name = if (entries.size == 1) "$id.apk" else "$id.apks"
  val result = Archives.save(parent, name) { temp ->
    temp.outputStream().use { out ->
      if (entries.size == 1) {
        entries.first().read(buffer, { task.ensureActive() }) { out.write(buffer, 0, it) }
        out.fd.sync()
      } else {
        ZipOutputStream(out.buffered()).use { zip ->
          zip.setLevel(0)
          for (entry in entries) {
            require(FileOperations.isValidName(entry.name) && entry.name.endsWith(".apk", true))
            zip.putNextEntry(ZipEntry(entry.name))
            entry.read(buffer, { task.ensureActive() }) { zip.write(buffer, 0, it) }
            zip.closeEntry()
          }
        }
      }
    }
    val current = manager.getApplicationInfo(id, 0)
    check(listOf(current.publicSourceDir) + current.splitPublicSourceDirs.orEmpty() == files)
    entries.forEach { it.unchanged() }
    task.ensureActive()
  }
  notifyFilesChanged(listOf(result.path))
  return result
}

internal class PackagePart(val source: ArchiveSource, val entry: String?, val bytes: Long) {
  val name = entry ?: source.name
}

internal fun FileRepository.packages(files: List<File>): List<PackagePart> {
  require(hasStorageAccess() && files.size in 1..256)
  val entries = files.map {
    require(it.startsWith(root) && it.isFile)
    ArchiveSource(it, it.name)
  }
  if (entries.all { it.name.endsWith(".apk", true) }) return entries.map { PackagePart(it, null, it.size) }
  val archive = entries.single()
  return ZipFile(archive.file).use { zip ->
    require(zip.size() <= 50000)
    val result = mutableListOf<PackagePart>()
    val names = mutableSetOf<String>()
    for (entry in zip.entries()) {
      if (entry.isDirectory || !entry.name.endsWith(".apk", true)) continue
      require(entry.size > 0 && result.size < 256 && names.add(entry.name) && entry.name.length <= 1024)
      result += PackagePart(archive, entry.name, entry.size)
    }
    require(result.isNotEmpty())
    result
  }
}

internal suspend fun Context.install(parts: List<PackagePart>, status: (String) -> Unit) {
  val task = currentCoroutineContext()
  val manager = packageManager.packageInstaller
  val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
  val size = parts.fold(0L) { total, part -> Math.addExact(total, part.bytes) }
  require(parts.size in 1..256 && size in 1..filesDir.usableSpace)
  params.setSize(size)
  if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
  val id = manager.createSession(params)
  val buffer = ByteArray(65536)
  try {
    manager.openSession(id).use { session ->
      for ((index, part) in parts.withIndex()) {
        task.ensureActive()
        status(part.name)
        part.source.unchanged()
        session.openWrite("part$index.apk", 0, part.bytes).use { out ->
          val member = part.entry
          if (member == null) part.source.read(buffer, { task.ensureActive() }) { out.write(buffer, 0, it) }
          else ZipFile(part.source.file).use { zip ->
            val entry = requireNotNull(zip.getEntry(member))
            check(entry.size == part.bytes)
            zip.getInputStream(entry).use { source ->
              val crc = CRC32()
              var copied = 0L
              while (true) {
                task.ensureActive()
                val count = source.read(buffer)
                if (count < 0) break
                copied += count
                check(copied <= part.bytes)
                crc.update(buffer, 0, count)
                out.write(buffer, 0, count)
              }
              check(copied == part.bytes && entry.crc == crc.value)
            }
          }
          session.fsync(out)
        }
        part.source.unchanged()
      }
      task.ensureActive()
      val callback = Intent(this, PackageResult::class.java).setAction("$packageName.install.$id")
      val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
      session.commit(PendingIntent.getBroadcast(this, id, callback, PendingIntent.FLAG_UPDATE_CURRENT or mutable).intentSender)
    }
  } catch (problem: Exception) {
    runCatching { manager.abandonSession(id) }
    throw problem
  }
}

class PackageResult : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
    if (session < 0 || intent.action != "${context.packageName}.install.$session") return
    when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
      PackageInstaller.STATUS_PENDING_USER_ACTION -> {
        val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
        val handler = context.packageManager.resolveActivity(confirm, 0)?.activityInfo ?: return
        if (handler.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM == 0) return
        runCatching {
          confirm.setClassName(handler.packageName, handler.name)
          context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { Toast.makeText(context, R.string.open_with_failed, Toast.LENGTH_LONG).show() }
      }
      PackageInstaller.STATUS_SUCCESS -> Toast.makeText(context, R.string.review_done, Toast.LENGTH_SHORT).show()
      else -> Toast.makeText(context, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        ?: context.getString(R.string.action_problem), Toast.LENGTH_LONG).show()
    }
  }
}
