package com.local.filemanager.ui.viewer

import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Xml
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.exifinterface.media.ExifInterface
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.theme.PearlButton
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.*
import org.xmlpull.v1.XmlPullParser

private fun ExifInterface.videoLength(): Long? {
  val data = getAttributeBytes(ExifInterface.TAG_XMP) ?: return null
  require(data.size in 1..1048576)
  val xml = Xml.newPullParser()
  xml.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
  xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
  xml.setInput(data.inputStream(), null)
  var offset: Long? = null
  var length: Long? = null
  while (true) {
    when (xml.nextToken()) {
      XmlPullParser.END_DOCUMENT -> break
      XmlPullParser.DOCDECL -> return null
      XmlPullParser.START_TAG -> {
        require(xml.depth < 64 && xml.attributeCount < 512)
        if (xml.name == "MicroVideoOffset") offset = xml.nextText().trim().toLongOrNull()
        else {
          val marker = xml.attribute("MotionPhoto")
          if (marker == "0") return null
          xml.attribute("MicroVideoOffset")?.toLongOrNull()?.let { offset = it }
          if (xml.attribute("Semantic") == "MotionPhoto" && xml.attribute("Mime") == "video/mp4") {
            require(length == null)
            length = xml.attribute("Length")?.toLongOrNull()
          }
        }
      }
    }
  }
  return length ?: offset
}

private fun RandomAccessFile.boxLength(): Long? {
  seek(0)
  repeat(4096) {
    val start = filePointer
    if (length() - start < 8) return null
    val size = readInt().toLong() and 0xffffffffL
    val kind = readInt()
    val bytes = if (size == 1L) readLong() else size
    if (bytes < filePointer - start || bytes > length() - start) return null
    if (kind == 0x6d707664 && start + bytes == length()) return length() - filePointer
    seek(start + bytes)
  }
  return null
}

private fun RandomAccessFile.validClip(size: Long): Boolean {
  if (size !in 16..length() - 8) return false
  val start = length() - size
  seek(start + 4)
  if (readInt() != 0x66747970) return false
  val extractor = MediaExtractor()
  return try {
    extractor.setDataSource(fd, start, size)
    (0 until extractor.trackCount).any {
      extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
    }
  } finally { extractor.release() }
}

internal class MotionClip(val source: StorageItem, val length: Long) {
  suspend fun extract(repo: FileRepository, video: Boolean): File {
    val file = File(source.path)
    val folder = checkNotNull(file.parentFile)
    fun valid() = source.matches() && !TransferService.inUse(file.path) && file.canonicalFile == file
    check(valid())
    if (!video) {
      val photo = Photo(file)
      check(valid())
      return photo.save().let { repo.notifyFilesChanged(listOf(it.path)); File(it.path) }
    }
    return repo.mediaCopy(folder, file.nameWithoutExtension + ".mp4", ::valid) { output ->
      RandomAccessFile(file, "r").use { input ->
        require(input.validClip(length))
        input.seek(input.length() - length)
        output.outputStream().use { out ->
          var left = length
          val buffer = ByteArray(65536)
          while (left > 0) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            check(n > 0)
            out.write(buffer, 0, n)
            left -= n
          }
          out.fd.sync()
        }
      }
      check(output.length() == length)
    }
  }
}

private fun File.motion(exif: ExifInterface?, source: StorageItem): MotionClip? {
  val length = exif?.videoLength()
  if (length == null && extension.lowercase() !in setOf("heic", "heif", "avif")) return null
  return RandomAccessFile(this, "r").use { input ->
    val size = length ?: input.boxLength() ?: return null
    if (input.validClip(size) && source.matches()) MotionClip(source, size) else null
  }
}

internal fun Photo.motion() = runCatching { File(original.path).motion(exif, original) }.getOrNull()

@Composable
internal fun hasMotion(entries: List<FileEntry>): Boolean {
  val found by produceState(false, entries) {
    value = withContext(Dispatchers.IO) {
      entries.any { item ->
        ensureActive()
        val file = File(item.path)
        file.extension.lowercase() in setOf("jpeg", "jpg", "heic", "heif", "avif") && runCatching {
          val original = file.snapshot()
          file.motion(ExifInterface(file), original) != null
        }.getOrDefault(false)
      }
    }
  }
  return found
}

@Composable
internal fun MotionPhoto(clip: MotionClip, edit: (() -> Unit)?, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember(context) { FileRepository(context) }
  val saved = remember(clip) { mutableStateListOf<File>() }
  Workshop(R.string.media_motion, close) { work ->
    Detail(clip.source.name)
    Detail(stringResource(R.string.media_motion_hint))
    Detail(stringResource(R.string.pdf_original))
    for (output in saved) Detail(stringResource(R.string.editor_saved, output.name))
    Run(R.string.video_frame) { work.run({ clip.extract(repo, false) }) { saved.add(it) } }
    PearlButton({ work.run({ clip.extract(repo, true) }) { saved.add(it) } }, Modifier.fillMaxWidth()) {
      Text(stringResource(R.string.editor_copy) + " · MP4 · " + formatSize(clip.length))
    }
    if (edit != null) PearlButton(edit, Modifier.fillMaxWidth()) { Text(stringResource(R.string.luna_edit)) }
    PearlButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
}
