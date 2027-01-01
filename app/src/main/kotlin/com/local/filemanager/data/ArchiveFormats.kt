package com.local.filemanager.data

import android.os.ParcelFileDescriptor
import java.io.File
import java.nio.ByteBuffer
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry as Entry

internal object ArchiveFormats {
  val extensions = listOf(".tar.zst", ".tar.lz4", ".tar.lzma", ".tzst", ".zstd", ".zst", ".lz4", ".lzma",
    ".iso", ".cab", ".deb", ".ar", ".rpm", ".cpio", ".xar", ".lha", ".lzh")

  fun read(
    file: File,
    type: String,
    checkpoint: () -> Unit,
    entry: (String, Boolean, Long) -> String?,
    consume: (String, Long, Long, (ByteArray) -> Int) -> Unit,
  ) {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
      val archive = Archive.readNew()
      try {
        Archive.setCharset(archive, "UTF-8".toByteArray())
        val raw = type in listOf(".zst", ".zstd", ".lz4", ".lzma")
        when (type) {
          ".iso" -> Archive.readSupportFormatIso9660(archive)
          ".cab" -> Archive.readSupportFormatCab(archive)
          ".ar", ".deb" -> Archive.readSupportFormatAr(archive)
          ".xar" -> Archive.readSupportFormatXar(archive)
          ".lha", ".lzh" -> Archive.readSupportFormatLha(archive)
          ".rpm", ".cpio" -> {
            Archive.readSupportFormatCpio(archive)
            Archive.readSupportFilterRpm(archive)
            Archive.readSupportFilterGzip(archive)
            Archive.readSupportFilterXz(archive)
            Archive.readSupportFilterBzip2(archive)
            Archive.readSupportFilterZstd(archive)
          }
          else -> {
            when {
              type.endsWith("lz4") -> Archive.readSupportFilterLz4(archive)
              type.endsWith("lzma") -> Archive.readSupportFilterLzma(archive)
              else -> Archive.readSupportFilterZstd(archive)
            }
            if (raw) Archive.readSupportFormatRaw(archive) else Archive.readSupportFormatTar(archive)
          }
        }
        Archive.readOpenFd(archive, fd.fd, 65536)
        while (true) {
          checkpoint()
          val item = Archive.readNextHeader(archive)
          if (item == 0L) break
          if (raw) require(Archive.filterCount(archive) > 1)
          val kind = Entry.filetype(item)
          if (kind != Entry.AE_IFREG && kind != Entry.AE_IFDIR || Entry.hardlink(item) != null ||
            Entry.symlink(item) != null) {
            Archive.readDataSkip(archive)
            continue
          }
          val name = if (raw) file.nameWithoutExtension else Entry.pathnameUtf8(item)
            ?: requireNotNull(Entry.pathname(item)).decodeToString(throwOnInvalidSequence = true)
          if (type in listOf(".ar", ".deb") && name in listOf("/", "//", "/SYM64/")) continue
          val size = if (Entry.sizeIsSet(item)) Entry.size(item) else -1
          val path = entry(name, kind == Entry.AE_IFDIR, size) ?: continue
          consume(path, size, -1) { bytes ->
            val buffer = ByteBuffer.wrap(bytes)
            Archive.readData(archive, buffer)
            if (buffer.position() == 0) -1 else buffer.position()
          }
        }
      } finally {
        Archive.free(archive)
      }
    }
  }

  fun write(file: File, format: String, inputs: List<ArchiveSource>, checkpoint: () -> Unit) {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE).use { fd ->
      val archive = Archive.writeNew()
      try {
        Archive.setCharset(archive, "UTF-8".toByteArray())
        Archive.writeSetFormatPaxRestricted(archive)
        when (format) {
          ".tar.zst" -> Archive.writeAddFilterZstd(archive)
          ".tar.gz" -> Archive.writeAddFilterGzip(archive)
          ".tar.lz4" -> Archive.writeAddFilterLz4(archive)
          else -> require(format == ".tar")
        }
        Archive.writeSetBytesInLastBlock(archive, 1)
        Archive.writeOpenFd(archive, fd.fd)
        val buffer = ByteArray(65536)
        for (input in inputs) {
          val item = Entry.new2(archive)
          require(item != 0L)
          try {
            Entry.setPathname(item, input.name.toByteArray())
            Entry.setFiletype(item, if (input.folder) Entry.AE_IFDIR else Entry.AE_IFREG)
            Entry.setPerm(item, if (input.folder) 493 else 420)
            Entry.setSize(item, input.size)
            Entry.setMtime(item, input.file.lastModified() / 1000, 0)
            Archive.writeHeader(archive, item)
            input.read(buffer, checkpoint) { count ->
              val chunk = ByteBuffer.wrap(buffer, 0, count)
              while (chunk.hasRemaining()) {
                val start = chunk.position()
                Archive.writeData(archive, chunk)
                check(chunk.position() > start)
              }
            }
            Archive.writeFinishEntry(archive)
          } finally {
            Entry.free(item)
          }
        }
        Archive.writeClose(archive)
      } finally {
        Archive.free(archive)
      }
    }
  }
}
