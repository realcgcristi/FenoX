package com.local.filemanager.ui.home

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.icons.AppsIcon
import com.local.filemanager.ui.icons.Thumbnail
import java.text.Collator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class Entry(
  val uri: Uri,
  val name: String,
  val detail: String,
  val mime: String? = null,
  val modified: Long = 0L,
  val bytes: Long = 0L,
)

@Composable
fun Library(apps: Boolean, onBack: () -> Unit) {
  val context = LocalContext.current
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  var refresh by remember { mutableIntStateOf(0) }
  val result by produceState<Result<List<Entry>>?>(null, lifecycle, apps, refresh) {
    value = null
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      value = withContext(Dispatchers.IO) {
        runCatching { if (apps) installed(context) else recent(context) }
      }
    }
  }

  Scaffold(
    modifier = Modifier.nestedScroll(behavior.nestedScrollConnection),
    topBar = {
      MediumFlexibleTopAppBar(
        title = { Text(stringResource(if (apps) R.string.cat_apps else R.string.cat_new_files)) },
        subtitle = { Text(stringResource(if (apps) R.string.installed_apps else R.string.last_week)) },
        navigationIcon = {
          FilledTonalIconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          }
        },
        actions = {
          IconButton(onClick = { refresh++ }, enabled = result != null) {
            Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh))
          }
        },
        scrollBehavior = behavior,
      )
    },
  ) { padding ->
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
      val entries = result?.getOrNull()
      when {
        result == null -> CircularProgressIndicator()
        entries == null -> Text(stringResource(R.string.library_error), Modifier.padding(24.dp))
        entries.isEmpty() -> Text(stringResource(if (apps) R.string.no_apps else R.string.no_recent_files))
        else -> LazyColumn(
          modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
          itemsIndexed(entries, key = { _, entry -> entry.uri.toString() }) { index, entry ->
            SegmentedListItem(
              shapes = ListItemDefaults.segmentedShapes(index, entries.size),
              colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
              leadingContent = {
                if (apps) AppIcon(entry.uri.schemeSpecificPart)
                else Thumbnail(entry.uri, entry.name, entry.mime, entry.modified, entry.bytes)
              },
              supportingContent = { Text(entry.detail, maxLines = 2, overflow = TextOverflow.Ellipsis) },
              onClick = {
                val intent = if (apps) {
                  Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, entry.uri)
                } else {
                  Intent(Intent.ACTION_VIEW).setDataAndType(entry.uri, entry.mime ?: "*/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(intent) }.onFailure {
                  val error = if (apps) R.string.app_details_error else R.string.open_with_failed
                  Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                }
              },
            ) { Text(entry.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) }
          }
        }
      }
    }
  }
}

@Composable
private fun AppIcon(packageName: String) {
  val manager = LocalContext.current.packageManager
  val size = with(LocalDensity.current) { 40.dp.roundToPx() }
  val icon by produceState<ImageBitmap?>(null, packageName, size) {
    value = withContext(Dispatchers.IO) {
      runCatching { manager.getApplicationIcon(packageName).toBitmap(size, size).asImageBitmap() }.getOrNull()
    }
  }
  val image = icon
  if (image == null) AppsIcon(Modifier.size(40.dp)) else Image(image, null, Modifier.size(40.dp))
}

private fun installed(context: Context): List<Entry> {
  val manager = context.packageManager
  return manager.getInstalledApplications(0)
    .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
    .map { Entry(Uri.fromParts("package", it.packageName, null), it.loadLabel(manager).toString(), it.packageName) }
    .sortedWith(compareBy(Collator.getInstance()) { it.name })
}

private fun recent(context: Context): List<Entry> {
  val columns = arrayOf(MediaColumns._ID, MediaColumns.DISPLAY_NAME, MediaColumns.MIME_TYPE,
    MediaColumns.DATE_MODIFIED, MediaColumns.SIZE)
  val since = (System.currentTimeMillis() - 7 * DateUtils.DAY_IN_MILLIS) / 1000
  val cursor = context.contentResolver.query(
    MediaStore.Files.getContentUri("external"), columns,
    "${MediaColumns.DATE_MODIFIED} >= ? AND ${MediaColumns.SIZE} IS NOT NULL",
    arrayOf(since.toString()), "${MediaColumns.DATE_MODIFIED} DESC, ${MediaColumns._ID} DESC",
  ) ?: error("MediaStore")
  return cursor.use {
    val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
    buildList {
      while (it.moveToNext()) {
        val uri = MediaStore.Files.getContentUri("external", it.getLong(0))
        val name = it.getString(1) ?: continue
        val modified = it.getLong(3) * 1000
        val bytes = it.getLong(4)
        val date = DateUtils.formatDateTime(context, modified, flags)
        add(Entry(uri, name, "$date · ${formatSize(bytes)}", it.getString(2), modified, bytes))
      }
    }
  }
}
