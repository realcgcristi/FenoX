package com.local.filemanager.data

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal object Profiles {
  private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "profiles.json"))

  @Synchronized
  fun list(context: Context): List<ConnectedPlace> {
    val source = file(context)
    if (!source.baseFile.exists()) return emptyList()
    val data = JSONArray(source.readFully().toString(Charsets.UTF_8))
    return List(data.length()) { index ->
      val row = data.getJSONObject(index)
      val path = row.getJSONArray("path")
      ConnectedPlace(row.getString("id"), row.getString("name"), row.getString("address"),
        List(path.length()) { path.getString(it) }, login = row.getString("login"))
    }
  }

  fun save(context: Context, name: String, server: Remote, path: List<String>) {
    val place = ConnectedPlace(UUID.randomUUID().toString(), name, server.address, path)
    update(context, place.copy(login = server.offline(place)), remove = false)
  }

  @Synchronized
  fun update(context: Context, value: ConnectedPlace, remove: Boolean) {
    val entries = list(context).filter { it.id != value.id }
    val data = JSONArray()
    for (place in entries) data.put(place.json())
    if (!remove) {
      require(entries.none { it.name.equals(value.name, ignoreCase = true) })
      data.put(value.json())
    }
    val sink = file(context)
    val out = sink.startWrite()
    try {
      out.write(data.toString().toByteArray())
      sink.finishWrite(out)
    } catch (failure: Exception) {
      sink.failWrite(out)
      throw failure
    }
  }
}
