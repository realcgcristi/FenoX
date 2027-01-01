package com.local.filemanager

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation3.runtime.NavKey
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Tags
import com.local.filemanager.data.Trash
import com.local.filemanager.ui.analysis.StoragePage
import com.local.filemanager.ui.browser.Collections
import com.local.filemanager.ui.browser.LocalPanel
import java.io.File
import java.io.Serializable
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal val widgetActions = linkedMapOf(
  "downloads" to R.string.cat_downloads,
  "latest" to R.string.just_added,
  "scan" to R.string.scan_document,
  "search" to R.string.search,
  "storage" to R.string.cat_internal_storage,
  "analysis" to R.string.cat_storage_analysis,
)

internal data class WidgetItem(val kind: String, val key: String = "") : Serializable

internal data class WidgetForm(
  val slots: List<WidgetItem>,
  val volume: String = "primary",
  val launcher: Boolean = false,
  val token: String = "",
  val names: Boolean = false,
) : Serializable {
  fun choose(index: Int, item: WidgetItem) = if (index < 0) copy(volume = item.key)
    else copy(slots = slots.toMutableList().apply { set(index, item) })

  fun save(context: Context, id: Int): Boolean {
    val record = JSONObject().put("token", UUID.randomUUID().toString()).put("volume", volume)
      .put("launcher", launcher).put("names", names).put("slots", JSONArray().apply {
        slots.forEach { put(JSONObject().put("type", it.kind).put("key", it.key)) }
      })
    return records(context).edit().putString(id.toString(), record.toString()).commit()
  }

  companion object {
    fun defaults(storage: Boolean) = WidgetForm(
      if (storage) listOf(WidgetItem("default"))
      else listOf("downloads", "latest", "scan").map { WidgetItem("action", it) } + WidgetItem("default")
    )

    fun records(context: Context) = context.getSharedPreferences("widget_targets", Context.MODE_PRIVATE)

    fun read(context: Context, id: Int): WidgetForm? {
      val value = records(context).getString(id.toString(), null) ?: return null
      return runCatching {
        val record = JSONObject(value)
        val items = record.getJSONArray("slots")
        require(items.length() == 1 || items.length() == 4)
        WidgetForm(List(items.length()) {
          val item = items.getJSONObject(it)
          WidgetItem(item.getString("type"), item.getString("key"))
        }, record.getString("volume"), record.getBoolean("launcher"), record.getString("token"), record.optBoolean("names"))
      }.getOrNull()
    }

    fun collection(context: Context, id: Int) = AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.provider ==
      ComponentName(context, CollectionWidget::class.java)

    fun provider(context: Context, id: Int): Boolean? {
      val provider = AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.provider ?: return null
      return when (provider) {
        ComponentName(context, StorageWidget::class.java) -> true
        ComponentName(context, ActionsWidget::class.java) -> false
        else -> null
      }
    }
  }
}

internal fun Uri.matchesVolume(key: String) = authority == "com.android.externalstorage.documents" &&
  DocumentsContract.isTreeUri(this) && DocumentsContract.getTreeDocumentId(this).substringBefore(':').equals(key, true)

internal class WidgetVolume(
  val id: String, val name: String, val total: Long, val free: Long,
  val device: StorageVolume? = null, val tree: Uri? = null,
)

internal class WidgetCatalog(private val context: Context) {
  private val settings = SettingsStore.get(context)
  private val root = Environment.getExternalStorageDirectory()
  val volumes by lazy {
    val storage = context.getSystemService(StorageManager::class.java)
    val internal = FileRepository(context).storageInfo()
    val primary = WidgetVolume("primary", context.getString(R.string.cat_internal_storage), internal.totalBytes, internal.freeBytes)
    val permissions = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.sortedByDescending { it.persistedTime }
    val others = storage?.storageVolumes.orEmpty().mapNotNull { volume ->
      val id = volume.uuid?.lowercase() ?: return@mapNotNull null
      if (volume.isPrimary || !volume.isRemovable ||
        volume.state !in setOf(Environment.MEDIA_MOUNTED, Environment.MEDIA_MOUNTED_READ_ONLY)) return@mapNotNull null
      val directory = if (Build.VERSION.SDK_INT >= 30) volume.directory
      else context.getExternalFilesDirs(null).firstOrNull { it != null && storage?.getStorageVolume(it)?.uuid.equals(id, true) }
      val tree = permissions.firstOrNull { it.uri.matchesVolume(id) }?.uri
      WidgetVolume(id, volume.getDescription(context), directory?.totalSpace ?: 0L, directory?.usableSpace ?: 0L, volume, tree)
    }
    listOf(primary) + others
  }
  val searches get() = settings.folders.value
  val tags get() = Tags.get(context).all.value
  val bookmarks get() = settings.bookmarks.value.filter { !settings.omitted(it) && it !in settings.home.value.hidden && folder(it) != null }

  fun folder(path: String): File? = runCatching {
    File(path).takeIf { it.startsWith(root) && it.isDirectory && it.canRead() && it.canonicalFile == it &&
      !Trash.reserved(path) && !FileOperations.staging(path) && !path.contains("/.") }
  }.getOrNull()

  fun resolved(item: WidgetItem, volume: String? = null): WidgetItem {
    if (item.kind != "default") return item
    if (volume != null) return if (volume == "primary") WidgetItem("action", "analysis") else WidgetItem("volume", volume)
    val pinned = settings.home.value.pins.firstOrNull { it in bookmarks }
    return if (pinned != null) WidgetItem("folder", pinned) else WidgetItem("action", "search")
  }

  fun label(item: WidgetItem): String {
    val title = when (item.kind) {
      "folder" -> folder(item.key)?.let { if (it == root) context.getString(R.string.cat_internal_storage) else it.name }
      "volume" -> volumes.find { it.id == item.key }?.name
      "tag" -> tags.find { it.id == item.key }?.name
      "search" -> searches.find { it.id == item.key }?.title
      "action" -> widgetActions[item.key]?.let { context.getString(it) }
      else -> null
    }
    return title ?: context.getString(R.string.widget_unavailable)
  }
}

@Composable
internal fun WidgetLaunch(
  settings: SettingsStore, browse: (String) -> Unit, open: (FileEntry, List<FileEntry>) -> Unit, route: (NavKey) -> Unit,
) {
  val activity = LocalActivity.current as? MainActivity ?: return
  val request = activity.shortcut.value?.takeIf { it.hasExtra("fenoxWidget") } ?: return
  val panel = LocalPanel.current
  LaunchedEffect(request) {
    val id = request.getIntExtra("fenoxWidget", -1)
    val slot = request.getIntExtra("slot", -1)
    val catalog = WidgetCatalog(activity)
    val member = request.getStringExtra("member")
    var file: FileEntry? = null
    val item = withContext(Dispatchers.IO) {
      val form = WidgetForm.read(activity, id) ?: return@withContext null
      val collection = WidgetForm.collection(activity, id)
      val storage = if (collection) false else WidgetForm.provider(activity, id) ?: return@withContext null
      if (form.token != request.getStringExtra("token")) return@withContext null
      val target = form.slots.getOrNull(slot) ?: return@withContext null
      if (member != null) {
        if (!collection) return@withContext null
        file = members(activity, form).files.find { it.member(form) == member } ?: return@withContext null
      }
      catalog.resolved(target, form.volume.takeIf { storage })
    }
    fun unavailable() {
      Toast.makeText(activity, R.string.widget_unavailable, Toast.LENGTH_SHORT).show()
    }
    if (item == null) unavailable()
    else if (item.kind == "volume" && item.key != "primary") {
      val volume = withContext(Dispatchers.IO) { catalog.volumes.find { it.id == item.key } }
      if (volume?.tree == null) unavailable() else route(Connections(volume.tree.toString()))
    } else if (!FileRepository(activity).hasStorageAccess()) {
      Toast.makeText(activity, R.string.permission_denied, Toast.LENGTH_SHORT).show()
    } else if (file != null) {
      file?.let { open(it, listOf(it)) }
    } else when (item.kind) {
      "folder" -> {
        val folder = withContext(Dispatchers.IO) { catalog.folder(item.key) }
        if (folder == null) unavailable() else browse(folder.path)
      }
      "volume" -> browse(Environment.getExternalStorageDirectory().path)
      "search" -> if (catalog.searches.any { it.id == item.key }) route(Analysis(StoragePage.Search.name, item.key))
        else unavailable()
      "tag" -> if (catalog.tags.any { it.id == item.key }) {
        panel { close -> Collections(settings, browse, open, close, item.key) }
      } else unavailable()
      else -> unavailable()
    }
    if (activity.shortcut.value === request) activity.shortcut.value = null
  }
}
