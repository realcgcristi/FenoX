package com.local.filemanager

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun shortcutId(path: String) = UUID.nameUUIDFromBytes(path.toByteArray()).toString()

private fun icon(painter: Painter): Icon {
  val bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
  CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap.asImageBitmap()), Size(192f, 192f)) {
    if (Build.VERSION.SDK_INT >= 26) drawRect(Color(0xff171717)) else drawCircle(Color(0xff171717))
    inset(46f) { with(painter) { draw(size, colorFilter = ColorFilter.tint(Color.White)) } }
  }
  return if (Build.VERSION.SDK_INT >= 26) Icon.createWithAdaptiveBitmap(bitmap) else Icon.createWithBitmap(bitmap)
}

@RequiresApi(25)
@Composable
private fun Publish(context: Context, settings: SettingsStore) {
  val bookmarks by settings.bookmarks.collectAsStateWithLifecycle()
  val layout by settings.home.collectAsStateWithLifecycle()
  val vectors = listOf(Icons.Rounded.Download, Icons.Rounded.Search, Icons.Rounded.Folder, Icons.Rounded.Storage)
  val painters = vectors.associateWith { rememberVectorPainter(it) }
  LaunchedEffect(context, bookmarks, layout) {
    val manager = context.getSystemService(ShortcutManager::class.java) ?: return@LaunchedEffect
    val repo = FileRepository(context)
    val favorites = withContext(Dispatchers.IO) {
      val downloads = File(repo.root, Environment.DIRECTORY_DOWNLOADS)
      (layout.pins.filter { it in bookmarks } + bookmarks).distinct().filter {
        it !in layout.hidden && !it.contains("/.") && File(it) != downloads && File(it) != repo.root && File(it).isDirectory
      }
    }
    val icons = mutableMapOf<ImageVector, Icon>()
    fun item(key: String, title: String, image: ImageVector): ShortcutInfo {
      val target = Intent(context, MainActivity::class.java)
        .setAction(context.packageName + ".shortcut")
        .putExtra("shortcut", key)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
      return ShortcutInfo.Builder(context, key)
        .setShortLabel(title)
        .setIntent(target)
        .setIcon(icons.getOrPut(image) { icon(painters.getValue(image)) })
        .build()
    }
    val entries = buildList {
      add(item("downloads", context.getString(R.string.cat_downloads), Icons.Rounded.Download))
      for (path in favorites.take(2)) add(item(shortcutId(path), File(path).name, Icons.Rounded.Folder))
      add(item("search", context.getString(R.string.storage_search), Icons.Rounded.Search))
      add(item("storage", context.getString(R.string.cat_internal_storage), Icons.Rounded.Storage))
    }
    withContext(Dispatchers.IO) {
      runCatching {
        val wanted = entries.take(manager.maxShortcutCountPerActivity)
        fun labels(list: List<ShortcutInfo>) = list.map { it.id to it.shortLabel.toString() }
        if (labels(manager.dynamicShortcuts.sortedBy { it.rank }) != labels(wanted)) manager.setDynamicShortcuts(wanted)
      }
    }
  }
}

@Composable
internal fun Launcher(settings: SettingsStore, browse: (String) -> Unit, action: (String) -> Unit) {
  val activity = LocalActivity.current as? MainActivity ?: return
  if (Build.VERSION.SDK_INT >= 25) Publish(activity, settings)
  val request = activity.shortcut.value ?: return
  if (request.hasExtra("fenoxWidget")) return
  LaunchedEffect(request) {
    val key = request.getStringExtra("shortcut")
    val repo = FileRepository(activity)
    val target = when (key) {
      "downloads" -> File(repo.root, Environment.DIRECTORY_DOWNLOADS).path
      "storage" -> repo.root.path
      else -> settings.bookmarks.value.firstOrNull { shortcutId(it) == key && it !in settings.home.value.hidden }
    }
    when {
      !repo.hasStorageAccess() -> Toast.makeText(activity, R.string.permission_denied, Toast.LENGTH_SHORT).show()
      key == "search" || key == "analysis" || key == "scan" || key == "latest" -> action(key)
      target != null && withContext(Dispatchers.IO) { File(target).isDirectory } -> browse(target)
      else -> Toast.makeText(activity, R.string.paste_error_not_found, Toast.LENGTH_SHORT).show()
    }
    activity.shortcut.value = null
  }
}
