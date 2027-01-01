package com.local.filemanager.data

import android.content.Context
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class Tag(
  val id: String,
  val name: String,
  val color: Int,
  val paths: Set<String>,
  val picker: TagFolder? = null,
)

internal class Tags private constructor(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences("fm_tags", Context.MODE_PRIVATE)
  private val index = TagIndex(context.applicationContext)
  private val tags = MutableStateFlow(load())

  private fun load(): List<Tag> {
    val folders = index.load()
    return prefs.all.mapNotNull { (key, name) ->
      if (!key.startsWith("name_") || name !is String) return@mapNotNull null
      val id = key.removePrefix("name_")
      val paths = prefs.getStringSet("paths_$id", null).orEmpty()
      val folder = folders[id]?.let { it.copy(files = it.files.filterKeys(paths::contains)) }
      Tag(id, name, prefs.getInt("color_$id", 0), paths, folder)
    }.sortedBy { it.name.lowercase() }
  }

  val all = tags.asStateFlow()

  @Synchronized
  fun save(id: String?, name: String, color: Int, paths: Set<String>, show: Boolean) {
    val label = name.trim()
    if (label.isEmpty() || tags.value.any { it.id != id && it.name.equals(label, true) }) return
    val previous = tags.value.find { it.id == id }
    if (previous == null && id != null) return
    val folder = if (show) previous?.picker ?: TagFolder() else null
    val tag = Tag(id ?: UUID.randomUUID().toString(), label, color, previous?.paths ?: paths, folder)
    prefs.edit()
      .putString("name_" + tag.id, label)
      .putInt("color_" + tag.id, color)
      .putStringSet("paths_" + tag.id, tag.paths)
      .apply()
    publish((tags.value.filterNot { it.id == id } + tag).sortedBy { it.name.lowercase() })
  }

  @Synchronized
  fun delete(id: String) {
    prefs.edit().remove("name_$id").remove("color_$id").remove("paths_$id").apply()
    publish(tags.value.filterNot { it.id == id })
  }

  fun assign(id: String, paths: Set<String>, add: Boolean) = update { tag ->
    when {
      tag.id != id -> tag.paths
      add -> tag.paths + paths
      else -> tag.paths - paths
    }
  }

  @Synchronized
  fun attach(name: String, paths: Set<String>): Int {
    val tag = tags.value.singleOrNull { it.name.equals(name, true) && it.picker == null } ?: return 0
    val added = paths - tag.paths
    if (added.isNotEmpty()) assign(tag.id, added, true)
    return added.size
  }

  fun moved(paths: Map<String, String>) = remap(paths)

  fun removed(paths: Collection<String>) = remap(paths.associateWith { null })

  private fun remap(changes: Map<String, String?>) {
    if (changes.isEmpty()) return
    update(changes) { tag -> tag.paths.mapNotNullTo(mutableSetOf()) { relocate(it, changes) } }
  }

  @Synchronized
  private fun update(changes: Map<String, String?> = emptyMap(), transform: (Tag) -> Set<String>) {
    val edit = prefs.edit()
    val updated = tags.value.map { tag ->
      val paths = transform(tag)
      if (paths == tag.paths && changes.isEmpty()) return@map tag
      if (paths != tag.paths) edit.putStringSet("paths_" + tag.id, paths)
      tag.copy(paths = paths, picker = tag.picker?.remap(paths, changes))
    }
    if (updated != tags.value) {
      edit.apply()
      publish(updated)
    }
  }

  @Synchronized
  fun bind(tag: Tag, files: Map<String, TaggedFile>): Boolean {
    val folder = tag.picker ?: return false
    if (tag !in tags.value) return false
    if (folder.files == files) return true
    val updated = tag.copy(picker = folder.copy(files = files))
    return publish(tags.value.map { if (it.id == tag.id) updated else it }, notify = false)
  }

  private fun publish(updated: List<Tag>, notify: Boolean = true): Boolean {
    val before = tags.value.filter { it.picker != null }
    val after = updated.filter { it.picker != null }
    val saved = before == after || index.write(after)
    tags.value = if (saved) updated else updated.map { it.copy(picker = null) }
    if (before != after) index.changed(before, if (saved) after else emptyList(), notify || !saved)
    return saved
  }

  companion object {
    @Volatile private var instance: Tags? = null

    fun get(context: Context): Tags = instance ?: synchronized(this) {
      instance ?: Tags(context).also { instance = it }
    }
  }
}
