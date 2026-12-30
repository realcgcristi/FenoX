package com.local.filemanager.data

import android.content.Context
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class Tag(val id: String, val name: String, val color: Int, val paths: Set<String>)

internal class Tags private constructor(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences("fm_tags", Context.MODE_PRIVATE)
  private val tags = MutableStateFlow(prefs.all.mapNotNull { (key, name) ->
    if (!key.startsWith("name_") || name !is String) return@mapNotNull null
    val id = key.removePrefix("name_")
    Tag(id, name, prefs.getInt("color_$id", 0), prefs.getStringSet("paths_$id", null).orEmpty())
  }.sortedBy { it.name.lowercase() })
  val all = tags.asStateFlow()

  @Synchronized
  fun save(id: String?, name: String, color: Int, paths: Set<String>) {
    val label = name.trim()
    if (label.isEmpty() || tags.value.any { it.id != id && it.name.equals(label, true) }) return
    val previous = tags.value.find { it.id == id }
    val tag = previous?.copy(name = label, color = color)
      ?: Tag(UUID.randomUUID().toString(), label, color, paths)
    prefs.edit()
      .putString("name_" + tag.id, label)
      .putInt("color_" + tag.id, color)
      .putStringSet("paths_" + tag.id, tag.paths)
      .apply()
    tags.value = (tags.value.filterNot { it.id == id } + tag).sortedBy { it.name.lowercase() }
  }

  @Synchronized
  fun delete(id: String) {
    prefs.edit().remove("name_$id").remove("color_$id").remove("paths_$id").apply()
    tags.value = tags.value.filterNot { it.id == id }
  }

  fun assign(id: String, paths: Set<String>, add: Boolean) = update { tag ->
    when {
      tag.id != id -> tag.paths
      add -> tag.paths + paths
      else -> tag.paths - paths
    }
  }

  fun moved(paths: Map<String, String>) = remap(paths)

  fun removed(paths: Collection<String>) = remap(paths.associateWith { null })

  private fun remap(changes: Map<String, String?>) {
    if (changes.isEmpty()) return
    update { tag ->
      tag.paths.mapNotNullTo(mutableSetOf()) { path ->
        var parent = path
        while (parent.isNotEmpty()) {
          if (parent in changes) return@mapNotNullTo changes[parent]?.plus(path.substring(parent.length))
          parent = parent.substringBeforeLast('/', "")
        }
        path
      }
    }
  }

  @Synchronized
  private fun update(transform: (Tag) -> Set<String>) {
    val edit = prefs.edit()
    val updated = tags.value.map { tag ->
      val paths = transform(tag)
      if (paths == tag.paths) tag else {
        edit.putStringSet("paths_" + tag.id, paths)
        tag.copy(paths = paths)
      }
    }
    if (updated != tags.value) {
      edit.apply()
      tags.value = updated
    }
  }

  companion object {
    @Volatile private var instance: Tags? = null

    fun get(context: Context): Tags = instance ?: synchronized(this) {
      instance ?: Tags(context).also { instance = it }
    }
  }
}
