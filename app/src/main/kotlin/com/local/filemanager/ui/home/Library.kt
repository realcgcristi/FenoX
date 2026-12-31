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
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Refresh
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.LocalContentColor
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.local.filemanager.R
import com.local.filemanager.ui.theme.AquaBar
import com.local.filemanager.ui.theme.AquaHeader
import com.local.filemanager.ui.theme.AquaTitle
import com.local.filemanager.ui.theme.AquaTool
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.AppOptions
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Detail
import com.local.filemanager.ui.browser.External
import com.local.filemanager.ui.icons.AppsIcon
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.AeroAddress
import com.local.filemanager.ui.theme.AeroFrame
import com.local.filemanager.ui.theme.AeroHeading
import com.local.filemanager.ui.theme.AeroStrip
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.LocalDots
import com.local.filemanager.ui.theme.DotTitle
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.glass
import com.local.filemanager.ui.theme.ground
import com.local.filemanager.ui.theme.rememberGlass
import com.local.filemanager.ui.theme.source
import java.text.Collator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun CompactBar(
  title: @Composable () -> Unit,
  navigationIcon: @Composable () -> Unit,
  actions: @Composable RowScope.() -> Unit,
  colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
  backdrop: LayerBackdrop? = null,
) {
  if (LocalAqua.current) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)
      .windowInsetsPadding(TopAppBarDefaults.windowInsets)) {
      AquaTitle(content = title)
      AquaBar {
        navigationIcon()
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
          Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
      }
    }
  } else if (LocalAero.current) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      val stack = maxWidth.value < 368f * LocalDensity.current.fontScale
      val available = (maxWidth - 180.dp).coerceAtLeast(96.dp)
      Column {
        AeroFrame {
          navigationIcon()
          AeroAddress(Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 5.dp)) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
              ProvideTextStyle(MaterialTheme.typography.bodyLarge, title)
            }
          }
          if (!stack) Row(Modifier.widthIn(max = available).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically, content = actions)
        }
        if (stack) AeroStrip(min = 0.dp) {
          Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = actions)
        }
      }
    }
  } else if (LocalGlass.current) {
    TopAppBar(
      title = title,
      navigationIcon = { Box(Modifier.glass(backdrop)) { navigationIcon() } },
      actions = { Row(Modifier.glass(backdrop), content = actions) },
      colors = colors.copy(
        containerColor = if (backdrop == null) Color.Transparent else MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
      ),
      contentPadding = PaddingValues(horizontal = 12.dp),
    )
  } else {
    TopAppBar(title = title, navigationIcon = navigationIcon, actions = actions, colors = colors)
  }
}

@Composable
internal fun stripe(index: Int): Color {
  val colors = MaterialTheme.colorScheme
  return if (index % 2 == 0) colors.surface else colors.surfaceContainerLow
}

@Composable
internal fun CatalogRow(
  index: Int,
  count: Int,
  color: Color,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  onLongClickLabel: String? = null,
  leadingContent: @Composable () -> Unit,
  supportingContent: (@Composable () -> Unit)? = null,
  trailingContent: (@Composable () -> Unit)? = null,
  content: @Composable () -> Unit,
) {
  if (!LocalAqua.current) {
    val shapes = ListItemDefaults.segmentedShapes(index, count)
    val colors = ListItemDefaults.segmentedColors(containerColor = color)
    val panel = Modifier.crystal(shapes.shape).then(modifier)
    if (onClick == null) SegmentedListItem(
      modifier = panel, shapes = shapes, colors = colors, leadingContent = leadingContent,
      supportingContent = supportingContent, trailingContent = trailingContent,
    ) { content() }
    else SegmentedListItem(
      onClick = onClick, enabled = enabled, onLongClick = onLongClick, onLongClickLabel = onLongClickLabel,
      modifier = panel, shapes = shapes, colors = colors, leadingContent = leadingContent,
      supportingContent = supportingContent, trailingContent = trailingContent,
    ) { content() }
    return
  }
  val hit = if (onClick == null) Modifier else Modifier.combinedClickable(
    enabled = enabled, onClick = onClick, onLongClick = onLongClick, onLongClickLabel = onLongClickLabel,
  )
  Row(modifier.fillMaxWidth().background(stripe(index)).then(hit).heightIn(min = 48.dp)
    .padding(start = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    leadingContent()
    Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 7.dp)) {
      ProvideTextStyle(MaterialTheme.typography.labelLarge, content)
      if (supportingContent != null) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
          ProvideTextStyle(MaterialTheme.typography.bodySmall, supportingContent)
        }
      }
    }
    trailingContent?.invoke()
  }
}

private val shadow = Shadow(Color.Black.copy(.77f), Offset(1f, 2f), 5f)

@Composable
internal fun itemStyle(default: TextStyle = LocalTextStyle.current) =
  if (LocalXmb.current) MaterialTheme.typography.titleMedium.copy(color = Color.White, shadow = shadow) else default

@Composable
internal fun XmbBar(
  title: String, icon: Int, onBack: () -> Unit, detail: String? = null,
  actions: @Composable RowScope.() -> Unit,
) {
  Row(
    Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)
      .padding(horizontal = 4.dp, vertical = 6.dp).semantics { isTraversalGroup = true },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(onClick = onBack, modifier = Modifier.label(R.string.navigate_up)) {
      Symbol(R.drawable.xmb_glyph_circle, Modifier.size(24.dp))
    }
    Symbol(icon, Modifier.size(64.dp), glow = true)
    Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
      Text(title, Modifier.semantics { heading() }, color = Color.White, maxLines = 2,
        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge.copy(shadow = shadow))
      if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(.85f),
        maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    actions()
  }
}

@Composable
internal fun XmbReload(refresh: () -> Unit, enabled: Boolean = true, label: Int = R.string.refresh) {
  IconButton(onClick = refresh, enabled = enabled, modifier = Modifier.label(label)) {
    Symbol(R.drawable.xmb_update, Modifier.size(38.dp).alpha(if (enabled) 1f else .38f))
  }
}

@Composable
internal fun GlassBar(
  backdrop: LayerBackdrop?,
  title: String,
  onBack: () -> Unit,
  subtitle: String? = null,
  enabled: Boolean = true,
  refreshLabel: String = stringResource(R.string.refresh),
  onRefresh: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val surface = colors.surface
  val fade = if (backdrop == null) Modifier else Modifier.background(
    Brush.verticalGradient(0f to surface, 0.75f to surface.copy(alpha = 0.94f), 1f to surface.copy(alpha = 0f)),
  )
  Row(
    Modifier.fillMaxWidth().then(fade).semantics { isTraversalGroup = true }.pointerInput(Unit) {}
      .windowInsetsPadding(TopAppBarDefaults.windowInsets).padding(horizontal = 16.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(onClick = onBack, modifier = Modifier.glass(backdrop)) {
      Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.navigate_up))
    }
    Column(Modifier.weight(1f).padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(
        title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
        maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
      )
      if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    IconButton(onClick = onRefresh, enabled = enabled, modifier = Modifier.glass(backdrop)) {
      Icon(Icons.Rounded.Refresh, refreshLabel)
    }
  }
}

@Composable
internal fun Modifier.underlay(insets: PaddingValues, backdrop: LayerBackdrop?): Modifier {
  if (backdrop == null) return ground().padding(insets)
  val direction = LocalLayoutDirection.current
  return padding(
    start = insets.calculateStartPadding(direction),
    end = insets.calculateEndPadding(direction),
    bottom = insets.calculateBottomPadding(),
  ).source(backdrop).ground()
}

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

  var options by remember(apps) { mutableStateOf<Entry?>(null) }
  options?.let { entry ->
    if (apps) AppOptions(entry.name, entry.uri.schemeSpecificPart) { options = null }
    else BrowserSheet(entry.name, { options = null }) {
      Detail(entry.detail)
      External(entry.name, entry.uri, entry.mime ?: "*/*") { options = null }
    }
  }
  val backdrop = rememberGlass().takeIf { !result?.getOrNull().isNullOrEmpty() }
  val xmb = LocalXmb.current
  val aqua = LocalAqua.current
  Scaffold(
    containerColor = if (xmb) Color.Transparent else MaterialTheme.colorScheme.background,
    modifier = if (xmb || aqua || LocalGlass.current || LocalAero.current) Modifier else Modifier.nestedScroll(behavior.nestedScrollConnection),
    topBar = {
      if (xmb) {
        val label = stringResource(if (apps) R.string.installed_apps else R.string.last_week)
        val count = result?.getOrNull()?.size
        XmbBar(stringResource(if (apps) R.string.cat_apps else R.string.cat_new_files),
          if (apps) R.drawable.xmb_game else R.drawable.xmb_whatsnew, onBack,
          if (count == null) label else stringResource(R.string.size_with_count, label, count),
        ) { XmbReload({ refresh++ }, result != null) }
      } else if (aqua) {
        AquaHeader(stringResource(if (apps) R.string.cat_apps else R.string.cat_new_files), onBack) {
          val label = stringResource(if (apps) R.string.installed_apps else R.string.last_week)
          val count = result?.getOrNull()?.size
          Text(if (count == null) label else stringResource(R.string.size_with_count, label, count),
            Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.labelMedium)
          AquaTool(R.string.refresh, { refresh++ }, result != null) { Icon(Icons.Rounded.Refresh, null) }
        }
      } else if (LocalAero.current) {
        Column {
          val title = stringResource(if (apps) R.string.cat_apps else R.string.cat_new_files)
          AeroHeading(title, onBack, if (apps) "Apps" else "NewReleases") { Reload({ refresh++ }, result != null) }
          AeroStrip {
            val label = stringResource(if (apps) R.string.installed_apps else R.string.last_week)
            val count = result?.getOrNull()?.size
            Text(if (count == null) label else stringResource(R.string.size_with_count, label, count),
              Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
          }
        }
      } else if (LocalGlass.current) {
        GlassBar(
          backdrop, stringResource(if (apps) R.string.cat_apps else R.string.cat_new_files), onBack,
          subtitle = stringResource(if (apps) R.string.installed_apps else R.string.last_week),
          enabled = result != null,
        ) { refresh++ }
      } else MediumFlexibleTopAppBar(
        title = {
          val title = stringResource(if (apps) R.string.cat_apps else R.string.cat_new_files)
          if (LocalDots.current) DotTitle(title) else Text(title)
        },
        subtitle = { Text(stringResource(if (apps) R.string.installed_apps else R.string.last_week)) },
        navigationIcon = {
          if (LocalDots.current) IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.navigate_up))
          } else FilledTonalIconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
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
    val overlap = if (backdrop == null) 0.dp else padding.calculateTopPadding()
    Box(Modifier.fillMaxSize().underlay(padding, backdrop), contentAlignment = Alignment.Center) {
      val entries = result?.getOrNull()
      val flat = LocalAero.current || apps && LocalDots.current
      when {
        result == null -> CircularProgressIndicator()
        entries == null -> Text(stringResource(R.string.library_error), Modifier.padding(24.dp))
        entries.isEmpty() -> Text(stringResource(if (apps) R.string.no_apps else R.string.no_recent_files))
        else -> LazyColumn(
          modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
          contentPadding = if (aqua) PaddingValues(0.dp) else PaddingValues(start = if (flat) 8.dp else 16.dp, top = overlap + 16.dp, end = if (flat) 8.dp else 16.dp, bottom = 16.dp),
          verticalArrangement = Arrangement.spacedBy(if (aqua) 0.dp else ListItemDefaults.SegmentedGap),
        ) {
          itemsIndexed(entries, key = { _, entry -> entry.uri.toString() }) { index, entry ->
            CatalogRow(index, entries.size,
              color = if (xmb) Color.Transparent
                else if (flat) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer.panel(),
              leadingContent = {
                if (apps) AppIcon(entry.uri.schemeSpecificPart)
                else Thumbnail(entry.uri, entry.name, entry.mime, entry.modified, entry.bytes)
              },
              supportingContent = { Text(entry.detail, maxLines = 2, overflow = TextOverflow.Ellipsis) },
              onLongClick = { options = entry },
              onLongClickLabel = stringResource(R.string.more_options),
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
            ) { Text(entry.name, style = itemStyle(), maxLines = 1, overflow = TextOverflow.MiddleEllipsis) }
          }
        }
      }
    }
  }
}

@Composable
internal fun AppIcon(packageName: String) {
  val manager = LocalContext.current.packageManager
  val dimension = if (LocalXmb.current) 48.dp else if (LocalDots.current || LocalAqua.current) 32.dp else 40.dp
  val size = with(LocalDensity.current) { dimension.roundToPx() }
  val icon by produceState<ImageBitmap?>(null, packageName, size) {
    value = withContext(Dispatchers.IO) {
      runCatching { manager.getApplicationIcon(packageName).toBitmap(size, size).asImageBitmap() }.getOrNull()
    }
  }
  val image = icon
  if (image == null) AppsIcon(Modifier.size(dimension)) else Image(image, null, Modifier.size(dimension))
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
