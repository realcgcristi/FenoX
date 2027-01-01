package com.local.filemanager.transfer

import android.content.Context
import android.os.StatFs
import android.system.Os
import android.system.OsConstants
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.formatSize
import java.io.File
import kotlinx.coroutines.CompletableDeferred

internal data class Budget(
  val device: Long?, val bytes: Long, val needed: Long, val known: Boolean, val problem: Obstacle? = null,
)

internal class Space(val required: Long, val reserved: Long, val free: Long?, val known: Boolean, val problem: Obstacle? = null) {
  val answer = CompletableDeferred<Boolean>()
  val short = free != null && (required > free || reserved > free - required)
  val blocked = short || problem?.blocks == true
  val uncertain = free == null || !known || problem != null
  val title get() = if (short) R.string.transfer_full else problem?.label ?: R.string.transfers

  fun warn(context: Context) {
    ContextCompat.getMainExecutor(context).execute {
      Toast.makeText(context, problem?.message(context) ?: context.getString(R.string.transfer_unknown), Toast.LENGTH_LONG).show()
    }
  }

  fun message(context: Context): String = listOfNotNull(
    if (short) problem?.message(context) else problem?.name,
    if (required > 0) context.getString(R.string.transfer_required, formatSize(required)) else null,
    if (reserved > 0) context.getString(R.string.transfer_reserved, formatSize(reserved)) else null,
    free?.let { context.getString(R.string.analysis_free_space, formatSize(it)) },
    if (free == null || !known) context.getString(R.string.transfer_unknown) else null,
  ).joinToString("\n")
}

private fun Long.plusSize(bytes: Long) = this + bytes.coerceIn(0L, Long.MAX_VALUE - this)

internal class Volume(private val destination: Destination) {
  constructor(folder: File) : this(Destination(folder))
  private val folder = destination.folder
  private val device = folder?.let { runCatching { Os.stat(it.path).st_dev }.getOrNull() }
  private val block = folder?.let { runCatching { StatFs(it.path).blockSizeLong }.getOrNull() }?.takeIf { it > 0 } ?: 1L
  private var bytes = 0L
  private var needed = 0L
  private var known = true

  private fun allocation(size: Long): Long = size.plusSize((block - size % block) % block)

  fun add(length: Long?, directory: Boolean = false, reuse: Long = 0L) {
    if (length == null || length < 0) {
      known = false
      return
    }
    if (!directory) bytes = bytes.plusSize(length)
    val cost = if (directory) block else allocation(length)
    needed = needed.plusSize((cost - reuse).coerceAtLeast(0L))
  }

  fun inspect(name: String, size: Long, siblings: MutableSet<String>? = null) = destination.inspect(name, size, siblings)

  fun budget() = Budget(device, bytes, needed, known, destination.problem)

  fun measure(steps: List<Step>, moving: Boolean, cancelled: () -> Boolean): Budget {
    val pending = ArrayDeque<Pair<File, File?>>()
    for (step in steps) {
      if (cancelled()) return budget()
      inspect(step.target.name, if (step.source.isFile) step.source.length() else 0L)
      // replaced files stay in trash. only the slot and metadata need fresh space.
      if (step.replace != null) {
        needed = needed.plusSize(block).plusSize(allocation(step.target.path.toByteArray().size + 160L))
      }
      if (moving) continue
      val part = step.partial?.takeIf { it.valid(step.target) }?.file
      pending.addLast(step.source to part)
      while (pending.isNotEmpty()) {
        if (cancelled()) return budget()
        val (file, stage) = pending.removeLast()
        try {
          val stat = Os.lstat(file.path)
          val directory = OsConstants.S_ISDIR(stat.st_mode)
          if ((!directory && !OsConstants.S_ISREG(stat.st_mode)) || FileOperations.staging(file.path)) {
            known = false
            continue
          }
          val saved = stage?.let { runCatching { Os.lstat(it.path) }.getOrNull() }
          if (directory) {
            val existing = stage?.takeIf { saved != null && OsConstants.S_ISDIR(saved.st_mode) }
            if (existing == null) add(0L, directory = true)
            val children = file.listFiles()
            if (children == null) known = false
            else {
              val names = HashSet<String>()
              for (child in children) {
                inspect(child.name, 0L, names)
                pending.addLast(child to existing?.resolve(child.name))
              }
            }
          } else {
            if (file != step.source) inspect(file.name, stat.st_size)
            // an existing prefix is checked byte for byte before the copy appends to it.
            val reusable = if (saved != null && OsConstants.S_ISREG(saved.st_mode) &&
              saved.st_nlink == 1L && saved.st_size <= stat.st_size
            ) minOf(allocation(saved.st_size), saved.st_blocks * 512L).coerceAtLeast(0L) else 0L
            add(stat.st_size, reuse = reusable)
          }
        } catch (_: Exception) {
          known = false
        }
      }
    }
    return budget()
  }

  fun check(cost: Budget, queue: List<Transfer> = emptyList()): Space {
    var reserved = 0L
    var exact = cost.known
    for (job in queue) {
      val other = job.reservation() ?: continue
      if (device != null && other.device != null && device != other.device) continue
      reserved = reserved.plusSize(other.needed)
      exact = exact && other.known
    }
    val free = runCatching {
      val fs = StatFs(folder?.path ?: return@runCatching null)
      if (fs.blockCountLong > 0) fs.availableBytes.takeIf { it >= 0L } else null
    }.getOrNull()
    return Space(cost.needed, reserved, free, exact, cost.problem)
  }
}
