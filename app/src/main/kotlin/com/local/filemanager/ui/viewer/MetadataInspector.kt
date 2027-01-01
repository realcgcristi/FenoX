package com.local.filemanager.ui.viewer

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.ParcelFileDescriptor
import android.text.format.DateUtils
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.Tags
import com.local.filemanager.data.formatDate
import com.local.filemanager.data.formatSize
import com.local.filemanager.transfer.stamp
import com.local.filemanager.ui.editor.Document
import com.local.filemanager.ui.editor.bytes
import com.local.filemanager.ui.editor.editable
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.FileRowIcon
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.ToolButton
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.*

private class Attributes {
  val fields = linkedMapOf<String, String>()
  fun add(label: String, raw: String?) {
    val value = raw?.trim()?.takeIf { it.isNotBlank() } ?: return
    fields[label] = value.take(2048)
  }
}

private fun Attributes.media(context: Context, file: File) {
  val metadata = MediaMetadataRetriever()
  try {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
      metadata.setDataSource(descriptor.fileDescriptor)
      val values = listOf(
        R.string.meta_title to MediaMetadataRetriever.METADATA_KEY_TITLE,
        R.string.meta_artist to MediaMetadataRetriever.METADATA_KEY_ARTIST,
        R.string.audio_album to MediaMetadataRetriever.METADATA_KEY_ALBUM,
        R.string.audio_genre to MediaMetadataRetriever.METADATA_KEY_GENRE,
        R.string.audio_year to MediaMetadataRetriever.METADATA_KEY_YEAR,
        R.string.audio_track_number to MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER,
        R.string.video_rate to MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE,
      )
      for ((key, id) in values) add(context.getString(key), metadata.extractMetadata(id))
      add("GPS", metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION))
      val width = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
      val height = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
      val duration = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
      val bits = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
      val rate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toLongOrNull() else null
      val info = listOfNotNull(
        if (width != null && height != null) "$width × $height" else null,
        duration?.let { DateUtils.formatElapsedTime(it / 1000) },
        bits?.let { (it / 1000).toString() + " kb/s" },
        rate?.let { "$it Hz" },
      )
      add(context.getString(R.string.blades_media), info.joinToString(" · "))
    }
  } finally {
    metadata.release()
  }
}

private suspend fun inspect(context: Context, item: FileEntry) = withContext(documentWork) {
  val file = File(item.path)
  val version = checkNotNull(stamp(item.path))
  check(file.isFile && file.canonicalFile == file)
  val values = Attributes()
  fun add(key: Int, value: String?) = values.add(context.getString(key), value)
  add(R.string.properties_type, FileSharing.mimeTypeFor(file).takeUnless { it == "*/*" } ?: file.extension.uppercase())
  val tags = Tags.get(context).all.value.filter { item.path in it.paths }
  add(R.string.tags, tags.joinToString { it.name })
  val kind = fileKindFor(item.name)
  when {
    kind == FileKind.Image -> {
      val photo = Photo(file)
      add(R.string.image_metadata, listOf(photo.dimensions, photo.settings).filter { it.isNotBlank() }.joinToString(" · "))
      add(R.string.meta_taken, photo.date)
      add(R.string.meta_camera, listOfNotNull(photo.camera, photo.lens).filter { it.isNotBlank() }.joinToString(" · "))
      values.add("GPS", photo.gps)
      add(R.string.meta_artist, photo.exif?.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_ARTIST))
      add(R.string.meta_rights, photo.exif?.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_COPYRIGHT))
    }
    kind == FileKind.Audio || kind == FileKind.Video -> values.media(context, file)
    file.extension.equals("pdf", true) -> {
      PDFBoxResourceLoader.init(context.applicationContext)
      val scratch = MemoryUsageSetting.setupMixed(4L * 1024 * 1024, 192L * 1024 * 1024).setTempDir(context.cacheDir)
      PDDocument.load(file, scratch).use { pdf ->
        add(R.string.pdf_pages, pdf.numberOfPages.toString())
        add(R.string.meta_title, pdf.documentInformation.title)
        add(R.string.meta_artist, pdf.documentInformation.author)
        add(R.string.editor_format, "PDF " + pdf.version)
      }
    }
    editable(file.name) && file.length() <= 1024 * 1024 -> {
      val text = Document(file, file.bytes())
      add(R.string.editor_charset, text.format.encoding.label)
      add(R.string.editor_endings, text.lines)
    }
    file.extension.lowercase() in listOf("zip", "jar", "apk", "cbz", "epub", "docx", "pptx", "xlsx", "ods", "odt", "odp") -> {
      ZipFile(file).use { archive ->
        add(R.string.properties_contains, context.resources.getQuantityString(R.plurals.items_count, archive.size(), archive.size()))
      }
    }
  }
  check(stamp(item.path) == version)
  values.fields
}

@Composable
internal fun MetadataInspector(entries: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current
  val files = remember(entries) { entries.filterNot { it.isDirectory }.distinctBy { it.path } }
  val total = remember(files) { files.sumOf { it.sizeBytes.coerceAtLeast(0L) } }
  var query by remember { mutableStateOf("") }
  val matches by produceState(files, files, query) {
    value = if (query.isBlank()) files else withContext(Dispatchers.Default) {
      files.filter { it.name.contains(query.trim(), true) }
    }
  }
  DocumentDialog(close) {
    Column(Modifier.fillMaxSize().imePadding()) {
      DocumentHeader(stringResource(R.string.metadata_inspector), close)
      if (files.size > 5) EntryField(query, { query = it.take(512) }, Modifier.fillMaxWidth().padding(10.dp),
        label = { Text(stringResource(R.string.search)) }, singleLine = true,
        trailingIcon = {
          if (query.isNotBlank()) ToolButton({ query = "" }) {
            Icon(Icons.Rounded.Close, stringResource(R.string.clear_search))
          }
        })
      val count = matches.size
      val size = if (query.isBlank()) total else matches.sumOf { it.sizeBytes.coerceAtLeast(0L) }
      Text(pluralStringResource(R.plurals.items_count, count, count) + " · " + formatSize(size),
        Modifier.padding(horizontal = 16.dp, vertical = 7.dp), style = MaterialTheme.typography.titleSmall)
      if (matches.isEmpty()) Text(stringResource(R.string.search_no_match), Modifier.padding(16.dp))
      LazyColumn(Modifier.fillMaxWidth().weight(1f).navigationBarsPadding()) {
        items(matches, key = { it.path }) { item ->
          var fields by remember(item) { mutableStateOf<Map<String, String>?>(null) }
          var failed by remember(item) { mutableStateOf(false) }
          LaunchedEffect(item) {
            try {
              fields = inspect(context, item)
            } catch (e: Exception) {
              if (e is CancellationException) throw e
              failed = true
            }
          }
          HorizontalDivider()
          Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(11.dp)) {
              FileRowIcon(Modifier.size(38.dp), fileKindFor(item.name))
              Column(Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                val sizeLabel = formatSize(item.sizeBytes)
                Text(if (item.lastModified <= 0L) sizeLabel else sizeLabel + " · " + formatDate(item.lastModified),
                  style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
            val content = fields
            when {
              failed -> Text(stringResource(R.string.editor_read), color = MaterialTheme.colorScheme.error)
              content == null -> LoadingBar(Modifier.fillMaxWidth())
              else -> SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  for ((label, value) in content) Row(Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(label, Modifier.weight(.37f), style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, Modifier.weight(.63f), style = MaterialTheme.typography.bodyMedium)
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
