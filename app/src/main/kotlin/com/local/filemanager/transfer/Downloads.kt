package com.local.filemanager.transfer

import android.content.Context
import com.local.filemanager.data.*
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal class Download(
  val key: String, val place: ConnectedPlace, val name: String, val size: Long, val destination: String, val bytes: Long,
)

internal object Downloads {
  private const val week = 7L * 24 * 3600 * 1000
  private val key = Regex("[0-9a-f]{64}")
  private fun notes(context: Context) = context.getSharedPreferences("download_notes", Context.MODE_PRIVATE)

  fun clear(context: Context) = notes(context).edit().clear().apply()
  fun done(context: Context, file: File) = notes(context).edit().remove(file.name).apply()

  fun destination(uri: android.net.Uri, label: String): String {
    if (uri.authority == "com.android.externalstorage.documents") {
      val id = runCatching { android.provider.DocumentsContract.getDocumentId(uri) }.getOrNull()
      if (id?.startsWith("primary:") == true) {
        val root = android.os.Environment.getExternalStorageDirectory()
        val path = File(root, id.substringAfter(':')).normalize()
        if (path.startsWith(root)) return path.path
      }
      if (id != null) return id
    }
    return label
  }

  fun note(context: Context, source: Location.Server, file: File, item: RemoteEntry, destination: String?) {
    if (destination == null) return
    val settings = SettingsStore.get(context)
    if (!settings.recording || settings.omitted(destination)) {
      done(context, file)
      return
    }
    val place = ConnectedPlace.from("FenoX", source)
    val record = JSONObject().put("id", place.id).put("address", place.address).put("owner", place.owner)
      .put("path", JSONArray(place.path)).put("name", item.name).put("size", item.size)
      .put("to", destination.take(4096)).put("at", System.currentTimeMillis())
    notes(context).edit().putString(file.name, record.toString()).apply()
  }

  fun forget(context: Context, id: String) {
    require(key.matches(id))
    val file = File(context.cacheDir, "receiving/$id")
    check(RemoteCopies.active.add(file))
    try {
      check(!file.exists() || file.delete())
      File(file.path + ".sha").delete()
      done(context, file)
    } finally { RemoteCopies.active.remove(file) }
  }

  fun saved(context: Context, hidden: Boolean): List<Download> {
    val prefs = notes(context)
    val settings = SettingsStore.get(context)
    val now = System.currentTimeMillis()
    if (!settings.recording) return emptyList()
    return prefs.all.mapNotNull { (id, value) ->
      if (!key.matches(id)) return@mapNotNull null
      val file = File(context.cacheDir, "receiving/$id")
      if (file in RemoteCopies.active) return@mapNotNull null
      runCatching {
        val record = JSONObject(value as String)
        val size = record.getLong("size")
        val name = record.getString("name")
        val destination = record.getString("to")
        val parts = record.getJSONArray("path")
        val place = ConnectedPlace(record.getString("id"), name.take(96), record.getString("address"),
          List(parts.length()) { parts.getString(it) }, owner = record.getString("owner"))
        if (record.getLong("at") < now - 2 * week) {
          prefs.edit().remove(id).apply()
          return@mapNotNull null
        }
        if (settings.omitted(destination) || !hidden && (name.startsWith('.') || place.path.any { it.startsWith('.') }
          || "/." in place.address || "/." in destination || destination.startsWith('.'))) return@mapNotNull null
        val hashes = File(file.path + ".sha")
        val expired = minOf(file.lastModified(), hashes.lastModified()) < now - week
        val saved = minOf(size, hashes.length() / 32 * RemoteCopies.block)
        Download(id, place, name, size, destination, if (expired || saved > file.length()) 0 else saved)
      }.getOrNull()
    }
  }
}
