package com.local.filemanager.data

import android.content.Context
import com.local.filemanager.transfer.version
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class Delivery(val path: String, val stamp: String, val time: Long, val incoming: Boolean) {
  val key get() = "/$time:$stamp"

  companion object {
    const val limit = 128

    fun capture(context: Context, file: File, id: String, incoming: Boolean): Delivery? {
      val store = SettingsStore.get(context)
      if (!store.recording || store.omitted(file.path) || tagged(file.path) == null) return null
      val revision = version(file)?.takeIf { it.startsWith("$id:") } ?: return null
      return Delivery(file.path, revision, System.currentTimeMillis(), incoming)
    }
  }
}

internal class Deliveries(private val app: Context) {
  private val prefs = app.getSharedPreferences("inbox_deliveries", Context.MODE_PRIVATE)
  private val rows = MutableStateFlow(prefs.all.mapNotNull { (path, value) ->
    val parts = (value as? String)?.split(':', limit = 3) ?: return@mapNotNull null
    if (parts.size != 3 || !path.startsWith('/') || "/." in path) return@mapNotNull null
    val time = parts[0].toLongOrNull() ?: return@mapNotNull null
    val incoming = parts[1].toBooleanStrictOrNull() ?: return@mapNotNull null
    Delivery(path, parts[2], time, incoming)
  }.sortedByDescending { it.time }.take(Delivery.limit))
  val entries = rows.asStateFlow()

  @Synchronized
  fun add(token: Int?, batch: Collection<Delivery>) {
    val store = SettingsStore.get(app)
    if (batch.isEmpty() || token == null || token != store.destinationToken) return
    val next = (batch.reversed() + rows.value).filterNot { store.omitted(it.path) }
      .distinctBy { it.path }.take(Delivery.limit)
    if (token == store.destinationToken) save(next)
  }

  @Synchronized
  fun forget(hidden: (String) -> Boolean) = save(rows.value.filterNot { hidden(it.path) })

  private fun save(next: List<Delivery>) {
    if (next == rows.value) return
    val editor = prefs.edit().clear()
    for (row in next) editor.putString(row.path, row.time.toString() + ":" + row.incoming + ":" + row.stamp)
    editor.apply()
    val expired = rows.value.map { it.key } - next.map { it.key }.toSet()
    rows.value = next
    if (expired.isNotEmpty()) {
      val review = app.getSharedPreferences("download_review", Context.MODE_PRIVATE).edit()
      for (key in expired) review.remove(key)
      review.apply()
    }
  }
}
