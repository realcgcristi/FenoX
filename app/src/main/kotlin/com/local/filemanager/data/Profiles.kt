package com.local.filemanager.data

import android.content.Context
import android.util.AtomicFile
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.serial
import java.io.File
import org.json.JSONArray

internal object Profiles {
  class Busy : IllegalStateException()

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
        List(path.length()) { path.getString(it) }, login = row.getString("login"), owner = row.optString("owner"))
    }
  }

  fun save(context: Context, name: String, server: Remote, path: List<String>) {
    val place = ConnectedPlace.from(name, Location.Server(server, path, false))
    update(context, place.copy(login = server.offline(place)), remove = false)
  }

  @Synchronized
  fun open(context: Context, profile: ConnectedPlace): Location.Server {
    check(profile in list(context))
    return Offline.source(profile) as Location.Server
  }

  private fun owner(place: ConnectedPlace) = place.owner.ifEmpty {
    runCatching { (Offline.source(place) as Location.Server).client.account.serial() }.getOrDefault("")
  }

  private fun disconnect(context: Context, profile: ConnectedPlace) {
    val account = owner(profile)
    val active = TransferService.queue.value.any { task ->
      val copy = task.server ?: return@any false
      listOf(copy.origin, copy.target).any {
        it is Location.Server && it.client.address == profile.address &&
          (account.isEmpty() || it.client.account.serial() == account)
      }
    }
    if (active) throw Busy()
    if (account.isEmpty()) return
    synchronized(ConnectedPlaces) {
      for (place in ConnectedPlaces.all(context)) {
        if (place.address != profile.address || place.login.isEmpty() || owner(place) != account) continue
        ConnectedPlaces.save(context, place.copy(hours = 0, login = ""), expected = place)
      }
    }
  }

  @Synchronized
  fun update(context: Context, value: ConnectedPlace, remove: Boolean) {
    val stored = list(context)
    if (remove) {
      check(value in stored)
      if (value.address.startsWith("cloud:", true)) disconnect(context, value)
      RemoteFolder.current.value?.source?.client?.let { client ->
        if (client.address == value.address && (value.owner.isEmpty() || value.owner == client.account.serial()))
          RemoteFolder.remove(client)
      }
    }
    val entries = stored.filter { it.id != value.id }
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
