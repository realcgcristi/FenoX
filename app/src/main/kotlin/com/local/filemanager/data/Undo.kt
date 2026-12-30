package com.local.filemanager.data

import android.content.Context
import android.util.AtomicFile
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

internal object Undo {
  enum class Kind { Copy, Move, Rename }
  data class Change(val before: String, val after: String, val parent: String, val signature: String)
  data class Action(val kind: Kind, val time: Long, val changes: List<Change>)

  class Recorder(private val kind: Kind) {
    private val changes = mutableListOf<Change>()

    fun add(source: File, target: File) {
      runCatching {
        val original = Trash.original(source.path)
        val parent = checkNotNull(stamp(checkNotNull(original.parent), true))
        changes += Change(original.path, target.path, parent, Trash.signature(target))
      }
    }

    fun save(context: Context): Action? {
      if (changes.isEmpty()) return null
      val action = Action(kind, System.currentTimeMillis(), changes.toList())
      return runCatching {
        synchronized(Undo) { write(context, listOf(action) + list(context).take(19)) }
        action
      }.getOrNull()
    }
  }

  fun moves(context: Context, paths: List<Pair<String, String>>): Action? {
    val recorder = Recorder(Kind.Move)
    for ((before, after) in paths) recorder.add(File(before), File(after))
    return recorder.save(context)
  }

  private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "undo-v1"))

  @Synchronized
  fun list(context: Context): List<Action> = runCatching {
    DataInputStream(file(context).openRead().buffered()).use { input ->
      List(input.readInt().also { require(it in 0..20) }) {
        val kind = Kind.valueOf(input.readUTF())
        val time = input.readLong()
        val count = input.readInt()
        require(count in 1..input.available() / 8)
        Action(kind, time, List(count) {
          Change(input.readUTF(), input.readUTF(), input.readUTF(), input.readUTF())
        })
      }.also { check(input.read() == -1) }
    }
  }.getOrDefault(emptyList())

  private fun write(context: Context, actions: List<Action>) {
    val file = file(context)
    val stream = file.startWrite()
    try {
      val output = DataOutputStream(stream.buffered())
      output.writeInt(actions.size)
      for (action in actions) {
        output.writeUTF(action.kind.name)
        output.writeLong(action.time)
        output.writeInt(action.changes.size)
        for (change in action.changes) {
          output.writeUTF(change.before)
          output.writeUTF(change.after)
          output.writeUTF(change.parent)
          output.writeUTF(change.signature)
        }
      }
      output.flush()
      file.finishWrite(stream)
    } catch (error: Exception) {
      file.failWrite(stream)
      throw error
    }
  }

  @Synchronized
  fun clear(context: Context) = file(context).delete()

  private fun reverse(context: Context, change: Change, copy: Boolean): Boolean = runCatching {
    val current = Trash.original(change.after)
    check(current.exists() && !TransferService.inUse(current.path))
    fun unchanged() = Trash.signature(current) == change.signature && !TransferService.inUse(current.path)
    if (copy) {
      Trash.move(context, listOf(current.path), ::unchanged).isNotEmpty()
    } else {
      val original = Trash.original(change.before)
      val parent = checkNotNull(original.parent)
      check(!original.exists() && !TransferService.inUse(original.path) && stamp(parent, true) == change.parent)
      Trash.transfer(current, original, current.isDirectory) {
        unchanged() && stamp(parent, true) == change.parent &&
          !TransferService.inUse(original.path) && !FileOperations.staging(original.path)
      }
      true
    }
  }.getOrDefault(false)

  @Synchronized
  private fun revert(context: Context, action: Action): List<Change> {
    val history = list(context).toMutableList()
    val index = history.indexOf(action)
    if (index < 0) return emptyList()
    val (done, pending) = action.changes.partition { reverse(context, it, action.kind == Kind.Copy) }
    if (done.isNotEmpty()) {
      if (pending.isEmpty()) history.removeAt(index) else history[index] = action.copy(changes = pending)
      runCatching { write(context, history) }
    }
    return done
  }

  suspend fun restore(context: Context, action: Action): Int = withContext(Dispatchers.IO + NonCancellable) {
    val repository = FileRepository(context)
    if (!repository.hasStorageAccess()) return@withContext 0
    val done = revert(context, action)
    if (done.isEmpty()) return@withContext 0
    val paths = done.mapTo(ArrayList()) { it.after }
    if (action.kind == Kind.Copy) {
      FileClipboard.prune(paths)
    } else {
      Tags.get(context).moved(done.associate { it.after to it.before })
      val settings = SettingsStore.get(context)
      for (change in done) {
        FileClipboard.renamed(change.after, change.before)
        settings.renamed(change.after, change.before)
        paths += change.before
      }
    }
    paths.chunked(256).forEach(repository::notifyFilesChanged)
    TransferService.changed()
    done.size
  }
}
