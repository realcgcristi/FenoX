package com.local.filemanager.data

import android.os.Build
import android.system.Os
import android.util.AtomicFile
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal object RenameLog {
  private val lock = Mutex()

  private fun folder(repo: FileRepository) = File(repo.context.noBackupFilesDir, "rename-pending")

  private fun identity(file: File): String {
    val stat = Os.lstat(file.path)
    val nanos = if (Build.VERSION.SDK_INT >= 27) stat.st_mtim.tv_nsec else 0
    return "${stat.st_dev}:${stat.st_ino}:${stat.st_mode}:${stat.st_size}:${stat.st_mtime}:$nanos"
  }

  private fun start(repo: FileRepository, changes: List<Rename>): AtomicFile {
    val directory = folder(repo)
    check(directory.isDirectory || directory.mkdirs())
    val journal = AtomicFile(File(directory, "${UUID.randomUUID()}.bin"))
    val stream = journal.startWrite()
    try {
      val output = DataOutputStream(stream.buffered())
      output.writeInt(changes.size)
      for (row in changes) {
        check(row.source.canonicalFile == row.source && row.source.startsWith(repo.root))
        output.writeUTF(row.source.path)
        output.writeUTF(row.name)
        output.writeUTF(checkNotNull(stamp(checkNotNull(row.source.parent), true)))
        output.writeUTF(identity(row.source))
      }
      output.flush()
      journal.finishWrite(stream)
      check(journal.baseFile.isFile)
    } catch (e: Exception) {
      journal.failWrite(stream)
      throw e
    }
    return journal
  }

  private suspend fun publish(repo: FileRepository, moved: Map<String, String>) {
    if (moved.isEmpty()) return
    Tags.get(repo.context).moved(moved)
    SettingsStore.get(repo.context).renamed(moved)
    (moved.keys + moved.values).chunked(256).forEach(repo::notifyFilesChanged)
    TransferService.changed()
  }

  suspend fun run(repo: FileRepository, rows: List<Rename>): RenameResultSet = withContext(Dispatchers.IO + NonCancellable) {
    lock.withLock {
      val journal = runCatching { start(repo, rows) }.getOrNull()
        ?: return@withLock RenameResultSet(emptyList(), rows.map { it.copy(problem = NameProblem.Failed) })
      val history = Undo.Recorder(Undo.Kind.Rename)
      val result = Batch.apply(rows, TransferService::inUse, history)
      val action = history.save(repo.context)
      publish(repo, result.undo.associate { it.target.path to it.source.path })
      if (result.undo.size == (action?.changes?.size ?: 0) &&
        result.failed.none { it.source.name.equals(it.name, true) && intermediate(it.source).exists() }) journal.delete()
      result.copy(action = action)
    }
  }

  suspend fun recover(repo: FileRepository) = lock.withLock {
    if (!repo.hasStorageAccess()) return@withLock
    val jobs = folder(repo).listFiles()?.filter { it.extension == "bin" } ?: return@withLock
    for (job in jobs.sortedBy { it.lastModified() }) runCatching {
      val log = AtomicFile(job)
      val moved = linkedMapOf<String, String>()
      DataInputStream(log.openRead().buffered()).use { input ->
        val size = input.readInt()
        require(size in 0..input.available() / 8)
        repeat(size) {
          val original = File(input.readUTF())
          val name = input.readUTF()
          val parent = input.readUTF()
          val key = input.readUTF()
          require(original.startsWith(repo.root) && FileOperations.isValidName(name))
          val target = File(original.parentFile, name)
          if (stamp(checkNotNull(original.parent), true) != parent) return@repeat
          if (original.name.equals(name, true)) {
            val stage = intermediate(original)
            if (stage.exists() && stage.canonicalFile == stage && identity(stage) == key) {
              val destination = FileOperations.uniqueDestination(checkNotNull(original.parentFile), original.name, stage.isDirectory)
              Trash.transfer(stage, destination, stage.isDirectory) {
                identity(stage) == key && stamp(checkNotNull(original.parent), true) == parent
              }
              if (destination != original) repo.notifyFilesChanged(listOf(destination.path))
              return@repeat
            }
          }
          if (!target.exists() || target.canonicalFile != target || identity(target) != key) return@repeat
          if (original.exists() && (!alias(original, target) || target.parentFile?.list()?.contains(name) != true)) return@repeat
          moved[original.path] = target.path
        }
        check(input.read() == -1)
      }
      if (moved.isNotEmpty()) {
        val existing = Undo.list(repo.context).filter { it.kind == Undo.Kind.Rename && it.time >= job.lastModified() }
          .flatMap { it.changes }.associate { it.before to it.after }
        val missing = moved.filter { (source, target) -> existing[source] != target }
        val history = Undo.Recorder(Undo.Kind.Rename)
        for ((source, target) in missing) history.add(File(source), File(target))
        if (missing.isNotEmpty()) check(history.save(repo.context)?.changes?.size == missing.size)
        publish(repo, moved)
      }
      log.delete()
    }
  }
}
