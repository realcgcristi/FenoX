package com.local.filemanager.ui.browser

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.ui.icons.FileKind
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.icons.fileKindFor
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.viewer.PdfRanges
import com.local.filemanager.ui.viewer.ScanNames
import com.local.filemanager.ui.viewer.ScanGrid
import com.local.filemanager.ui.viewer.ReviewCopies
import com.local.filemanager.ui.viewer.ContactSheet
import com.local.filemanager.ui.viewer.Bursts
import com.local.filemanager.ui.viewer.StitchShots
import java.io.File

@Composable
internal fun Scan31(entries: List<FileEntry>, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  val repo = remember { FileRepository(context) }
  val folder = entries.singleOrNull()?.takeIf { it.isDirectory }?.let { File(it.path) } ?: repo.root
  val selected = remember(entries) { entries.filterNot { it.isDirectory }.distinctBy { it.path } }
  val photos = remember(selected) { selected.filter { fileKindFor(it.name) == FileKind.Image } }
  val documents = remember(selected) { selected.filter { it.name.endsWith(".pdf", true) } }
  val library = selected.isEmpty()
  var mode by remember { mutableIntStateOf(0) }
  var picked by remember { mutableStateOf(emptyList<FileEntry>()) }
  fun back() {
    mode = 0
    picked = emptyList()
  }
  when (mode) {
    R.string.burst_title -> Bursts(folder, photos, ::back)
    R.string.review_outputs -> {
      val sources = picked.ifEmpty { photos + documents }
      if (sources.isNotEmpty()) ReviewCopies(sources, close = ::back)
      else MediaPicker(folder, mode, null, ::back, add = { picked = it }, documents = true) { picked = listOf(it) }
    }
    R.string.contact_title -> {
      val sources = picked.ifEmpty { photos }
      if (sources.isNotEmpty()) ContactSheet(sources, false, ::back)
      else MediaPicker(folder, mode, FileKind.Image, ::back, add = { picked = it }, documents = true,
        minimum = 2) { picked = listOf(it) }
    }
    R.string.table_read, R.string.contact_lookup -> {
      val sources = photos + documents
      val image = picked.singleOrNull() ?: sources.singleOrNull()
      if (image != null && mode == R.string.contact_lookup) ContactSheet(listOf(image), true, ::back)
      else if (image != null) ScanGrid(image, ::back)
      else if (library) MediaPicker(folder, mode, null, ::back, documents = true) { picked = listOf(it) }
      else BrowserSheet(stringResource(mode), ::back) {
        LazyColumn(Modifier.heightIn(max = 440.dp)) {
          items(sources) { item ->
            SheetAction({ Text(item.name) }, { Thumbnail(item, Modifier.size(43.dp)) }) { picked = listOf(item) }
          }
        }
      }
    }
    R.string.scan_stitch -> {
      val images = picked.ifEmpty { photos }
      if (images.size >= 2) StitchShots(images, ::back)
      else MediaPicker(folder, mode, FileKind.Image, ::back, add = { picked = it }, documents = true,
        minimum = 2) { picked = listOf(it) }
    }
    R.string.scan_rename -> {
      val files = picked.ifEmpty { photos + documents }
      if (files.isEmpty()) MediaPicker(folder, mode, null, ::back, add = { picked = it }, documents = true) {
        picked = listOf(it)
      }
      else ScanNames(files, ::back)
    }
    R.string.pdf_split -> {
      val pdf = picked.singleOrNull() ?: documents.singleOrNull()
      if (pdf != null) PdfRanges(pdf, ::back)
      else if (library) MediaPicker(folder, mode, FileKind.Document, ::back, documents = true) { picked = listOf(it) }
      else BrowserSheet(stringResource(mode), ::back) {
        LazyColumn(Modifier.heightIn(max = 440.dp)) {
          items(documents) { item ->
            SheetAction({ Text(item.name) }, { Thumbnail(item, Modifier.size(43.dp)) }) { picked = listOf(item) }
          }
        }
      }
    }
    else -> BrowserSheet(stringResource(R.string.scan_tools), close) {
      if (library) Detail(folder.path) else Detail(stringResource(R.string.selected_count, selected.size))
      if (library || photos.size >= 2) Option(R.string.scan_stitch, Icons.Rounded.PhotoLibrary) { mode = R.string.scan_stitch }
      if (library || photos.size >= 2) Option(R.string.contact_title, Icons.Rounded.GridView) { mode = R.string.contact_title }
      if (library || photos.size >= 2) Option(R.string.burst_title, Icons.Rounded.BurstMode) { mode = R.string.burst_title }
      if (library || selected.size == 1 && (photos.isNotEmpty() || documents.isNotEmpty())) {
        Option(R.string.contact_lookup, Icons.Rounded.Collections) { mode = R.string.contact_lookup }
      }
      if (library || photos.isNotEmpty() || documents.isNotEmpty()) Option(R.string.scan_rename, Icons.Rounded.DocumentScanner) {
        mode = R.string.scan_rename
      }
      if (library || documents.isNotEmpty()) Option(R.string.pdf_split, Icons.Rounded.PictureAsPdf) { mode = R.string.pdf_split }
      if (library || photos.isNotEmpty() || documents.isNotEmpty()) {
        Option(R.string.table_read, Icons.Rounded.TableChart) { mode = R.string.table_read }
        Option(R.string.review_outputs, Icons.Rounded.PrivacyTip) { mode = R.string.review_outputs }
      }
      SheetDone(close)
    }
  }
}
