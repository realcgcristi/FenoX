package com.local.filemanager

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Environment
import android.os.PersistableBundle
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal fun shortcutId(path: String) = UUID.nameUUIDFromBytes(path.toByteArray()).toString()

private const val prefix = "com.local.filemanager.launcher."
private val changes = Mutex()

internal fun Style?.alias(context: Context) = ComponentName(context, prefix + (this?.name ?: "Original"))

private fun activate(context: Context, style: Style?): ComponentName {
  val manager = context.packageManager
  val target = style.alias(context)
  val request = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
  val active = manager.queryIntentActivities(request, 0).mapNotNull { result ->
    result.activityInfo.name.takeIf { it.startsWith(prefix) }?.let { ComponentName(context, it) }
  }.toSet()
  if (active.size == 1 && target in active) return target
  val updates = buildList {
    if (target !in active) add(target to PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
    for (other in active) if (other != target) add(other to PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
  }
  if (Build.VERSION.SDK_INT >= 33) {
    manager.setComponentEnabledSettings(updates.map { (name, state) ->
      PackageManager.ComponentEnabledSetting(name, state, PackageManager.DONT_KILL_APP)
    })
  } else {
    for ((name, state) in updates) manager.setComponentEnabledSetting(name, state, PackageManager.DONT_KILL_APP)
  }
  return target
}

private data class Shortcut(val id: String, val label: String, val symbol: String = id)

@RequiresApi(25)
private fun publish(context: Context, settings: SettingsStore, alias: ComponentName, upgrade: Boolean) {
  val manager = context.getSystemService(ShortcutManager::class.java) ?: return
  val current = manager.dynamicShortcuts.sortedBy { it.rank }
  val previous = if (upgrade) current.map { it.id }.toSet() else null
  val layout = settings.home.value
  val bookmarks = settings.bookmarks.value
  val root = Environment.getExternalStorageDirectory()
  val downloads = File(root, Environment.DIRECTORY_DOWNLOADS)
  val favorites = (layout.pins.filter { it in bookmarks } + bookmarks).asSequence().distinct().filter { path ->
    val file = File(path)
    path !in layout.hidden && !path.contains("/.") && file != downloads && file != root &&
      (if (previous != null) shortcutId(path) in previous else file.isDirectory)
  }.take(2)
  val wanted = buildList {
    add(Shortcut("downloads", context.getString(R.string.cat_downloads)))
    for (path in favorites) add(Shortcut(shortcutId(path), File(path).name, "folder"))
    add(Shortcut("search", context.getString(R.string.storage_search)))
    add(Shortcut("storage", context.getString(R.string.cat_internal_storage)))
  }.take(manager.maxShortcutCountPerActivity)
  val theme = WidgetStyle.read(context, WidgetForm.defaults(false))
  if (current.size == wanted.size && current.indices.all { i ->
      val item = current[i]
      item.activity == alias && item.id == wanted[i].id && item.shortLabel.toString() == wanted[i].label &&
        item.extras?.getInt("palette") == theme.palette && item.isEnabled
    }) return
  val icons = mutableMapOf<String, Icon>()
  val entries = wanted.mapIndexed { index, item ->
    val icon = icons.getOrPut(item.symbol) {
      val image = theme.shortcut(context, WidgetItem(item.symbol))
      if (Build.VERSION.SDK_INT >= 26) Icon.createWithAdaptiveBitmap(image) else Icon.createWithBitmap(image)
    }
    val target = Intent(context, MainActivity::class.java)
      .setAction(context.packageName + ".shortcut")
      .putExtra("shortcut", item.id)
      .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    ShortcutInfo.Builder(context, item.id)
      .setActivity(alias)
      .setShortLabel(item.label)
      .setIntent(target)
      .setRank(index)
      .setIcon(icon)
      .setExtras(PersistableBundle().apply { putInt("palette", theme.palette) })
      .build()
  }
  manager.setDynamicShortcuts(entries)
}

internal suspend fun launcher(context: Context, upgrade: Boolean = false): ComponentName = withContext(Dispatchers.IO) {
  changes.withLock {
    val app = context.applicationContext
    val settings = SettingsStore.get(app)
    val alias = activate(app, if (settings.original.value) null else settings.icon.value ?: settings.style.value)
    if (Build.VERSION.SDK_INT >= 25) publish(settings.appLanguage.value.localizedContext(app), settings, alias, upgrade)
    alias
  }
}

private suspend fun refresh(context: Context, upgrade: Boolean = false) {
  try { launcher(context, upgrade) }
  catch (e: CancellationException) { throw e }
  catch (e: RuntimeException) { Log.w("Launcher", "Could not update launcher", e) }
}

class LauncherUpgrade : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try { refresh(context.applicationContext, upgrade = true) }
      finally { pending.finish() }
    }
  }
}

@Composable
internal fun Launcher(settings: SettingsStore, browse: (String) -> Unit, action: (String) -> Unit) {
  val activity = LocalActivity.current as? MainActivity ?: return
  val style by settings.style.collectAsStateWithLifecycle()
  val icon by settings.icon.collectAsStateWithLifecycle()
  val original by settings.original.collectAsStateWithLifecycle()
  val mode by settings.themeMode.collectAsStateWithLifecycle()
  val accent by settings.accent.collectAsStateWithLifecycle()
  val wave by settings.wave.collectAsStateWithLifecycle()
  val bookmarks by settings.bookmarks.collectAsStateWithLifecycle()
  val layout by settings.home.collectAsStateWithLifecycle()
  val config = LocalConfiguration.current
  LaunchedEffect(activity, style, icon, original, mode, accent, wave, bookmarks, layout, config.locales, config.uiMode) {
    refresh(activity)
  }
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
