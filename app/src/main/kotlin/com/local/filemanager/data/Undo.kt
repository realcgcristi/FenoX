package com.local.filemanager.data

import android.content.Context
import android.os.SystemClock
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
  private const val format = -3
  enum class Kind { Copy, Move, Rename }
  enum class Eligibility { Ready, Busy, Changed, Occupied, MissingBackup }
  data class Change(
    val before: String, val after: String, val parent: String, val signature: String, val backup: Trash.Backup?,
    val links: Set<String> = emptySet(),
  )
  data class Action(val kind: Kind, val time: Long, val changes: List<Change>)

  class Recorder(private val kind: Kind) {
    private val changes = mutableListOf<Change>()
    private var previous: Action? = null
    private var saved = 0L

    fun add(source: File, target: File, backup: Trash.Backup? = null) {
      runCatching {
        val original = Trash.original(source.path)
        val parent = checkNotNull(stamp(checkNotNull(original.parent), true))
        changes += Change(original.path, target.path, parent, Trash.signature(target), backup)
      }
    }

    fun checkpoint(context: Context, replaced: Boolean) {
      val now = SystemClock.elapsedRealtime()
      if (previous != null && now - saved < (if (replaced) 350L else 1_000L)) return
      save(context)
      saved = now
    }

    fun save(context: Context): Action? {
      if (changes.isEmpty()) return null
      if (previous?.changes?.size == changes.size) return previous
      return runCatching {
        val action = Action(kind, previous?.time ?: System.currentTimeMillis(), changes.mapIndexed { i, change ->
          previous?.changes?.getOrNull(i) ?: if (kind == Kind.Move && change.backup != null && File(change.after).isDirectory) {
            change.copy(links = SettingsStore.get(context).links(change.before, change.after))
          } else change
        })
        synchronized(Undo) {
          val older = list(context).filterNot { it == previous }.take(19)
          write(context, listOf(action) + older)
        }
        previous = action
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
      val header = input.readInt()
      val size = if (header == format || header == -2) input.readInt() else header
      require(size in 0..20)
      List(size) {
        val kind = Kind.valueOf(input.readUTF())
        val time = input.readLong()
        val count = input.readInt()
        require(count in 1..input.available() / 8)
        Action(kind, time, List(count) {
          val change = Change(input.readUTF(), input.readUTF(), input.readUTF(), input.readUTF(),
            if (header < 0 && input.readBoolean()) Trash.Backup(input.readUTF(), input.readUTF()) else null)
          if (header == format && change.backup != null) {
            val total = input.readInt()
            require(total in 0..input.available() / 2)
            change.copy(links = buildSet { repeat(total) { add(input.readUTF()) } })
          } else change
        })
      }.also { check(input.read() == -1) }
    }
  }.getOrDefault(emptyList())

  private fun write(context: Context, actions: List<Action>) {
    val file = file(context)
    val stream = file.startWrite()
    try {
      val output = DataOutputStream(stream.buffered())
      output.writeInt(format)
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
          output.writeBoolean(change.backup != null)
          change.backup?.let {
            output.writeUTF(it.id)
            output.writeUTF(it.signature)
            output.writeInt(change.links.size)
            for (link in change.links) output.writeUTF(link)
          }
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

  fun review(action: Action): Map<Change, Eligibility> {
    val backups by lazy { Trash.list().associateBy { it.id } }
    return action.changes.associateWith { change ->
      runCatching {
        val file = Trash.original(change.after)
        val origin = if (action.kind == Kind.Copy) null else Trash.original(change.before)
        val saved = change.backup
        when {
          TransferService.inUse(file.path) || (origin != null && TransferService.inUse(origin.path)) -> Eligibility.Busy
          origin != null && origin.exists() && (action.kind != Kind.Rename || !alias(file, origin)) -> Eligibility.Occupied
          origin != null && stamp(checkNotNull(origin.parent), true) != change.parent -> Eligibility.Changed
          !file.exists() || Trash.signature(file) != change.signature -> Eligibility.Changed
          saved != null && runCatching {
            val item = backups.getValue(saved.id)
            item.path == file.path && Trash.backup(item) == saved
          }.getOrDefault(false).not() -> Eligibility.MissingBackup
          else -> Eligibility.Ready
        }
      }.getOrDefault(Eligibility.Changed)
    }
  }

  private fun reverse(context: Context, change: Change, kind: Kind): Boolean = runCatching {
    val current = Trash.original(change.after)
    check(current.exists() && !TransferService.inUse(current.path))
    val origin = if (kind == Kind.Copy) null else Trash.original(change.before)
    if (origin != null) check((!origin.exists() || kind == Kind.Rename && alias(current, origin)) && !TransferService.inUse(origin.path) &&
      stamp(checkNotNull(origin.parent), true) == change.parent)
    fun unchanged() = Trash.signature(current) == change.signature && !TransferService.inUse(current.path) &&
      (origin == null || stamp(checkNotNull(origin.parent), true) == change.parent &&
        !TransferService.inUse(origin.path) && !FileOperations.staging(origin.path))
    when {
      change.backup != null -> Trash.exchange(context, change.backup, current, origin, ::unchanged)
      origin != null && kind == Kind.Rename -> rename(current, origin, current.isDirectory, ::unchanged)
      origin != null -> Trash.transfer(current, origin, current.isDirectory, ::unchanged)
      else -> check(Trash.move(context, listOf(current.path), ::unchanged).isNotEmpty())
    }
    true
  }.getOrDefault(false)

  @Synchronized
  private fun revert(context: Context, action: Action, eligible: Set<Change>?): List<Change> {
    val history = list(context).toMutableList()
    val index = history.indexOf(action)
    if (index < 0) return emptyList()
    val (done, pending) = action.changes.partition {
      (eligible == null || it in eligible) && reverse(context, it, action.kind)
    }
    if (done.isNotEmpty()) {
      if (pending.isEmpty()) history.removeAt(index) else history[index] = action.copy(changes = pending)
      runCatching { write(context, history) }
    }
    return done
  }

  suspend fun restore(context: Context, action: Action, eligible: Set<Change>? = null): Int = withContext(Dispatchers.IO + NonCancellable) {
    val repository = FileRepository(context)
    if (!repository.hasStorageAccess()) return@withContext 0
    val done = revert(context, action, eligible)
    if (done.isEmpty()) return@withContext 0
    val paths = done.mapTo(ArrayList()) { it.after }
    if (action.kind == Kind.Copy) {
      FileClipboard.prune(paths)
    } else {
      Tags.get(context).moved(done.filter { it.backup == null }.associate { it.after to it.before })
      SettingsStore.get(context).renamed(done.associate { it.after to it.before }, done)
      for (change in done) {
        FileClipboard.renamed(change.after, change.before)
        paths += change.before
      }
    }
    paths.chunked(256).forEach(repository::notifyFilesChanged)
    TransferService.changed()
    done.size
  }
}
