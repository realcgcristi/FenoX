package com.local.filemanager.data

import android.content.Context
import java.io.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class HitPages(private val context: Context) : Closeable {
  private class Entry(val offset: Long, val rank: Long, val direct: DriveHit?, val length: Int = 0) {
    var position = 0
  }

  private class Records(private val disk: RandomAccessFile) :
    BufferedInputStream(java.nio.channels.Channels.newInputStream(disk.channel), 8192) {
    val input = DataInputStream(this)
    private var next = -1L
    fun seek(row: Entry) {
      if (row.offset != next) {
        disk.seek(row.offset)
        pos = 0
        count = 0
      }
      next = row.offset + row.length
    }
  }

  private var records: Records? = null
  private var original: List<Entry>? = null
  private var ready = false
  private val rows = ArrayList<Entry>()
  private val first = ArrayList<DriveHit>()
  private var linked = 0
  @Volatile private var closed = false
  private var file: RandomAccessFile? = null
  private var bytes = 0L
  private var written = 0L
  private var out: DataOutputStream? = null
  val size get() = rows.size
  var partial = false
    private set

  @Synchronized
  private fun open(): DataOutputStream {
    check(!closed)
    val temporary = File.createTempFile("matches", null, context.cacheDir)
    val disk = try { RandomAccessFile(temporary, "rw") } catch (error: IOException) {
      temporary.delete()
      throw error
    }
    if (!temporary.delete()) {
      disk.close()
      throw IOException()
    }
    file = disk
    return DataOutputStream(java.nio.channels.Channels.newOutputStream(disk.channel).buffered(65536)).also { out = it }
  }

  fun append(hit: DriveHit, order: QueryOrder?, index: Int = size) {
    val rank = when (order) {
      QueryOrder.Newest -> -hit.modified
      QueryOrder.Oldest -> hit.modified
      QueryOrder.Largest -> -hit.bytes
      QueryOrder.Smallest -> hit.bytes
      null -> 0L
    }
    val replacing = index < size
    val previous = index >= 2048 && replacing && rows[index].direct != null
    val row = when {
      index < 2048 -> Entry(-1, rank, hit)
      !replacing && size >= 500_000 || bytes > 128L * 1024 * 1024 -> { partial = true; return }
      hit.linked != null || hit.location !is Location.Local || hit.location.cache != null -> {
        if (!previous && linked >= 8192) { partial = true; return }
        Entry(-1, rank, hit)
      }
      else -> {
        val stream = out ?: open()
        val at = bytes
        val cue = hit.cue
        with(stream) {
          writeUTF(hit.drive)
          writeUTF(hit.path)
          writeBoolean(hit.folder)
          writeLong(hit.bytes)
          writeLong(hit.modified)
          writeUTF(hit.version.orEmpty())
          writeUTF(hit.member.orEmpty())
          writeInt(hit.reason)
          writeInt(hit.line)
          writeInt(hit.page)
          writeInt(hit.pages)
          writeUTF(hit.excerpt.orEmpty().take(16384))
          writeBoolean(cue != null)
          if (cue != null) {
            writeLong(cue.start)
            writeLong(cue.end)
            writeUTF(cue.text.take(16384))
            val track = cue.track
            writeInt(track?.number ?: -1)
            if (track != null) {
              writeUTF(track.language.orEmpty().take(16384))
              writeUTF(track.id.orEmpty().take(16384))
            }
            writeUTF(cue.sidecar.orEmpty())
          }
          bytes = size().toLong()
        }
        Entry(at, rank, null, (bytes - at).toInt())
      }
    }
    if (previous) linked--
    if (index >= 2048 && row.direct != null) linked++
    if (replacing) rows[index] = row else rows.add(row)
    if (index < first.size) first[index] = hit else if (index < 2048) first.add(hit)
  }

  fun rollback(index: Int) {
    for (i in maxOf(index, 2048) until size) if (rows[i].direct != null) linked--
    rows.subList(index, size).clear()
    if (index < first.size) first.subList(index, first.size).clear()
  }

  fun preview(order: QueryOrder?) = if (order == null) first.toList()
    else first.indices.sortedBy { rows[it].rank }.map { first[it] }

  fun finish(order: QueryOrder?) {
    if (ready) return
    out?.flush()
    written = bytes
    if (order != null) {
      original = rows.toList()
      rows.sortBy { it.rank }
      rows.forEachIndexed { index, row -> row.position = index }
    }
    ready = true
  }

  private fun read(row: Entry): DriveHit {
    row.direct?.let { return it }
    check(row.offset < written)
    return synchronized(this) {
      if (closed) throw kotlinx.coroutines.CancellationException()
      val source = records ?: Records(checkNotNull(file)).also { records = it }
      source.seek(row)
      with(source.input) {
        val drive = readUTF()
        val path = readUTF()
        val folder = readBoolean()
        val size = readLong()
        val modified = readLong()
        val version = readUTF().ifEmpty { null }
        val member = readUTF().ifEmpty { null }
        val reason = readInt()
        val line = readInt()
        val page = readInt()
        val pages = readInt()
        val excerpt = readUTF().ifEmpty { null }
        val cue = if (readBoolean()) {
          val start = readLong()
          val end = readLong()
          val text = readUTF()
          val number = readInt()
          val track = if (number < 0) null else SoundTrack(number, readUTF().ifEmpty { null }, readUTF().ifEmpty { null })
          Cue(start, end, text, track, readUTF().ifEmpty { null })
        } else null
        DriveHit(drive, path, Location.Local(checkNotNull(File(path).parentFile)), File(path).name, folder, size,
          excerpt = excerpt, cue = cue, modified = modified, reason = reason, line = line, page = page, pages = pages,
          version = version, member = member)
      }
    }
  }

  suspend fun matches(text: String): IntArray? {
    val words = text.split(' ').filter(String::isNotBlank)
    if (words.isEmpty()) return null
    val job = currentCoroutineContext()
    val result = IntArray(size)
    var count = 0
    val ordered = original
    for ((index, row) in (ordered ?: rows).withIndex()) {
      job.ensureActive()
      val hit = read(row)
      if (words.all { hit.path.contains(it, true) || hit.drive.contains(it, true) || hit.excerpt?.contains(it, true) == true })
        result[count++] = if (ordered != null) row.position else index
    }
    if (ordered != null) result.sort(0, count)
    return result.copyOf(count)
  }

  suspend fun page(start: Int = 0, filter: IntArray? = null): List<DriveHit> {
    val job = currentCoroutineContext()
    val limit = minOf(start + 256, filter?.size ?: size)
    return buildList {
      for (i in start until limit) {
        job.ensureActive()
        add(read(rows[filter?.get(i) ?: i]))
      }
    }
  }

  @Synchronized
  override fun close() {
    closed = true
    file?.close()
    file = null
    records = null
  }
}
