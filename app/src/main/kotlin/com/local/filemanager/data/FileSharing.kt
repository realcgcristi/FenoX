package com.local.filemanager.data

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.local.filemanager.PdfActivity
import com.local.filemanager.PhotoActivity
import com.local.filemanager.R
import com.local.filemanager.SaveActivity
import java.io.File
import java.util.Locale

/**
 * Builds system "Open with" and "Share with" choosers for files in the browser.
 * Files are exposed through the app's non-exported [FileProvider] with temporary
 * read permission, never as raw file:// URIs.
 */
object FileSharing {

  private val fallbackMimeTypes = mapOf(
    "mp3" to "audio/mpeg",
    "m4a" to "audio/mp4",
    "aac" to "audio/aac",
    "wav" to "audio/x-wav",
    "flac" to "audio/flac",
    "ogg" to "audio/ogg",
    "oga" to "audio/ogg",
    "opus" to "audio/opus",
    "amr" to "audio/amr",
    "wma" to "audio/x-ms-wma",
    "mp4" to "video/mp4",
    "m4v" to "video/mp4",
    "mkv" to "video/x-matroska",
    "webm" to "video/webm",
    "avi" to "video/x-msvideo",
    "mov" to "video/quicktime",
    "3gp" to "video/3gpp",
    "jpg" to "image/jpeg",
    "jpeg" to "image/jpeg",
    "png" to "image/png",
    "gif" to "image/gif",
    "webp" to "image/webp",
    "bmp" to "image/bmp",
    "heic" to "image/heic",
    "heif" to "image/heif",
    "avif" to "image/avif",
    "pdf" to "application/pdf",
    "txt" to "text/plain",
    "md" to "text/plain",
    "log" to "text/plain",
    "json" to "application/json",
    "xml" to "text/xml",
    "csv" to "text/csv",
    "zip" to "application/zip",
    "rar" to "application/x-rar-compressed",
    "7z" to "application/x-7z-compressed",
    "apk" to "application/vnd.android.package-archive",
    "epub" to "application/epub+zip",
  )

  fun mimeTypeFor(file: File): String {
    val extension = file.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    if (extension.isNotEmpty()) {
      val fromMap = runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) }.getOrNull()
      if (!fromMap.isNullOrBlank()) return fromMap
      fallbackMimeTypes[extension]?.let { return it }
    }
    return "*/*"
  }

  /** Chooser that lets the user pick an installed app to view [file]. */
  fun buildOpenIntent(context: Context, file: File): Intent? {
    if (!file.exists() || file.isDirectory) return null
    return runCatching {
      val uri = FileProvider.getUriForFile(context, authority(context), file)
      val target = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeTypeFor(file))
        clipData = ClipData.newUri(context.contentResolver, file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      Intent.createChooser(target, context.getString(R.string.open_with_title)).apply {
        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(
          ComponentName(context, PdfActivity::class.java), ComponentName(context, PhotoActivity::class.java),
        ))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    }.getOrNull()
  }

  /**
   * Chooser for sharing [files]: ACTION_SEND for one file and
   * ACTION_SEND_MULTIPLE for several. Non-file entries are ignored.
   */
  fun buildShareIntent(context: Context, files: List<File>): Intent? {
    val shareable = files.filter { it.exists() && it.isFile }
    if (shareable.isEmpty()) return null
    return runCatching {
      val uris = shareable.map { FileProvider.getUriForFile(context, authority(context), it) }
      val mimeTypes = shareable.map { mimeTypeFor(it) }.distinct()
      val families = mimeTypes.map { it.substringBefore('/') }.distinct()
      val mime = when {
        mimeTypes.size == 1 -> mimeTypes.first()
        families.size == 1 -> families.first() + "/*"
        else -> "*/*"
      }
      val clip = ClipData.newUri(context.contentResolver, shareable.first().name, uris.first())
      for (index in 1 until uris.size) {
        clip.addItem(ClipData.Item(uris[index]))
      }
      val target = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
          type = mime
          putExtra(Intent.EXTRA_STREAM, uris.first())
        }
      } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
          type = mime
          putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
      }
      target.clipData = clip
      target.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      Intent.createChooser(target, context.getString(R.string.share_title)).apply {
        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, SaveActivity::class.java)))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    }.getOrNull()
  }

  private fun authority(context: Context): String = "${context.packageName}.fileprovider"
}
