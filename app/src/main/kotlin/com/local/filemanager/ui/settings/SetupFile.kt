package com.local.filemanager.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.util.JsonReader
import android.util.JsonToken
import androidx.core.content.edit
import com.local.filemanager.R
import com.local.filemanager.data.ConnectedPlace
import com.local.filemanager.data.ConnectedPlaces
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.HomeLayout
import com.local.filemanager.data.Location
import com.local.filemanager.data.Pattern
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.SmartFolder
import com.local.filemanager.data.Style
import com.local.filemanager.data.Tags
import com.local.filemanager.data.ThemeMode
import com.local.filemanager.data.TransitionMode
import com.local.filemanager.data.Trash
import com.local.filemanager.data.ordinary
import com.local.filemanager.data.stamp
import com.local.filemanager.data.tagged
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.analysis.Query
import com.local.filemanager.ui.analysis.filters
import com.local.filemanager.ui.browser.Pick
import com.local.filemanager.ui.browser.SortOption
import com.local.filemanager.ui.browser.Tool
import com.local.filemanager.ui.home.HomeCategory
import com.local.filemanager.ui.theme.accents
import com.local.filemanager.ui.theme.glassColors
import com.local.filemanager.ui.viewer.calculate
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal enum class Section(val title: Int, val note: Int = 0) {
  Appearance(R.string.setup_appearance),
  Toolbar(R.string.setup_tools),
  Options(R.string.setup_options),
  Tags(R.string.setup_tags),
  Assignments(R.string.tag_files, R.string.tag_files_note),
  Folders(R.string.smart_folders, R.string.setup_folders_note),
  Presets(R.string.setup_presets),
  Workspaces(R.string.workspaces),
  Bookmarks(R.string.bookmarks),
  Drives(R.string.setup_drives, R.string.setup_drives_note),
}

private const val limit = 1024 * 1024
private val root get() = Environment.getExternalStorageDirectory()
private val Context.presets get() = getSharedPreferences("rename_presets", Context.MODE_PRIVATE)
private val Context.selection get() = getSharedPreferences("selection_toolbar", Context.MODE_PRIVATE)
private val categories = HomeCategory.entries.mapTo(mutableSetOf()) { it.name }

private fun JSONObject.keys(vararg names: String) {
  require(keys().asSequence().all { it in names })
}

private fun String.label(max: Int = 256): String {
  require(isNotBlank() && length <= max && none(Char::isISOControl))
  return this
}

private fun JSONObject.text(key: String) = get(key) as String
private fun JSONObject.bool(key: String) = get(key) as Boolean
private fun JSONObject.number(key: String, range: IntRange) = (get(key) as Int).also { require(it in range) }

private fun JSONArray.strings(allowed: Set<String>? = null): List<String> {
  require(length() <= (allowed?.size ?: 256))
  val values = List(length()) { (get(it) as String).label() }
  require(values.distinct().size == values.size && (allowed == null || values.all { it in allowed }))
  return values
}

private fun JSONObject.rows(key: Section, max: Int): List<JSONObject> {
  if (!has(key.name)) return emptyList()
  val rows = getJSONArray(key.name)
  require(rows.length() <= max)
  return List(rows.length()) { rows.getJSONObject(it) }
}

private fun relative(path: String): String {
  if (path == root.path) return "."
  require(path.startsWith(root.path + "/"))
  return path.substring(root.path.length + 1)
}

private fun validate(value: String) {
  require(value.length in 1..4096 && value.none(Char::isISOControl) && '\\' !in value)
  val parts = value.split('/')
  require(parts.size <= 128 && parts.all { it != "." && it != ".." && FileOperations.isValidName(it) })
}

private fun local(value: String): File {
  if (value == ".") return root
  validate(value)
  val folder = File(root, value)
  require(folder.startsWith(root) && folder.canonicalFile == folder)
  require(!Trash.reserved(folder.path) && !FileOperations.staging(folder.path))
  return folder
}

private fun Query.convert(path: (String) -> String, tag: (String) -> String): Query {
  require(text.length <= 4096 && active && !invalid && rules.size <= 12)
  return copy(rules = rules.map { rule ->
    require(rule.tags.size <= 256 && rule.outside.size <= 128 && rule.extensions.length <= 1024)
    rule.copy(
      tags = rule.tags.mapTo(linkedSetOf(), tag),
      inside = if (rule.inside.isEmpty()) "" else path(rule.inside),
      outside = rule.outside.mapTo(linkedSetOf(), path),
    )
  })
}

private fun JSONObject.placement(layout: HomeLayout, id: String): JSONObject =
  put("pin", layout.pins.indexOf(id)).put("order", layout.order.indexOf(id)).put("hidden", id in layout.hidden)

private data class Place(val pin: Int, val order: Int, val hidden: Boolean, val group: String = "") {
  constructor(row: JSONObject) : this(row.number("pin", -1..32767), row.number("order", -1..32767), row.bool("hidden"))
}

private data class Saved(val name: String, val query: Query, val place: Place)

private fun JSONObject.workspace(export: Boolean): JSONObject {
  if (!export) keys("tabs", "views", "panes")
  fun path(value: String): String {
    val folder = if (export) File(value) else local(value)
    require("/." !in folder.path && folder.path.length < 4096)
    return if (export) relative(folder.path) else folder.path
  }
  val paths = mutableSetOf<String>()
  val ids = mutableMapOf<Long, Int>()
  val tabs = getJSONArray("tabs")
  val rows = JSONArray()
  val used = mutableSetOf<Int>()
  require(tabs.length() in 1..48)
  for (i in 0 until tabs.length()) {
    val row = tabs.getJSONObject(i)
    if (!export) row.keys("id", "active", "path", "group")
    fun id(key: String): Int {
      val source = if (export) row.getLong(key) else row.number(key, 1..96).toLong()
      require(source > 0)
      return ids.getOrPut(source) { ids.size + 1 }
    }
    val index = id("id")
    require(used.add(index))
    val target = path(row.text("path")).also(paths::add)
    val tab = JSONObject().put("id", index).put("path", target).put("active", row.bool("active"))
    if (row.has("group")) tab.put("group", id("group"))
    rows.put(tab)
  }
  val state = JSONObject().put("tabs", rows)
  if (has("panes")) {
    val panes = getJSONObject("panes")
    panes.keys("source", "first", "second", "primary")
    val output = JSONObject().put("primary", panes.bool("primary"))
    for (key in listOf("source", "first", "second")) output.put(key, path(panes.text(key)).also(paths::add))
    state.put("panes", output)
  }
  val views = getJSONArray("views")
  val options = JSONArray()
  require(views.length() <= 50)
  for (i in 0 until views.length()) {
    val view = views.getJSONObject(i)
    view.keys("path", "grid", "columns", "sort")
    val target = path(view.text("path"))
    require(paths.remove(target))
    val option = JSONObject().put("path", target).put("grid", view.bool("grid"))
      .put("columns", view.number("columns", 0..32))
    if (view.has("sort")) option.put("sort", SortOption.valueOf(view.text("sort")).name)
    options.put(option)
  }
  return state.put("views", options)
}

internal data class Assignment(val path: String, val hash: String, val tags: List<String>)
internal class Relink(val folder: File, val rows: List<Assignment>, val skipped: Int)

private suspend fun File.fingerprint(): String {
  val before = checkNotNull(tagged(path)).stamp()
  check(!TransferService.inUse(path))
  val hash = calculate(this, listOf("SHA-256")) {}.getValue("SHA-256")
  check(tagged(path)?.stamp() == before)
  return hash
}

internal suspend fun Context.preview(folder: File, incoming: SetupFile?): Relink {
  require(FileRepository(this).hasStorageAccess() && folder.ordinary(root) && folder.isDirectory && "/." !in folder.path)
  val tags = Tags.get(this).all.value
  val paths = linkedMapOf<String, MutableList<String>>()
  val current = tags.associateByTo(sortedMapOf(String.CASE_INSENSITIVE_ORDER)) { it.name }
  val rows = incoming?.assignments ?: run {
    for (tag in tags) for (path in tag.paths) {
      val file = File(path)
      if (file != folder && file.startsWith(folder) && tagged(path) != null) {
        paths.getOrPut(file.relativeTo(folder).path) { mutableListOf() }.add(tag.name)
      }
    }
    require(paths.size <= 1024)
    paths.map { (path, names) -> Assignment(path, "", names) }
  }
  var skipped = 0
  val matches = rows.mapNotNull { row ->
    val file = File(folder, row.path)
    val names = if (incoming == null) row.tags else row.tags.filter { name ->
      val existing = current[name]
      existing == null || existing.picker == null && file.path !in existing.paths
    }
    val verified = try {
      if (names.isEmpty() || !file.ordinary(folder)) null else file.fingerprint()
    } catch (cancel: CancellationException) { throw cancel }
    catch (_: Exception) { null }
    if (verified == null || incoming != null && verified != row.hash) {
      skipped += row.tags.size
      null
    } else {
      skipped += row.tags.size - names.size
      Assignment(row.path, verified, names)
    }
  }
  return Relink(folder, matches, skipped)
}

internal fun Context.export(parts: Set<Section>, review: Relink? = null): ByteArray {
  require(parts.isNotEmpty())
  val prefs = SettingsStore.get(this)
  val layout = prefs.home.value
  val out = JSONObject().put("format", "FenoX").put("version", 1)
  if (Section.Appearance in parts) {
    out.put(Section.Appearance.name, JSONObject()
      .put("style", prefs.style.value.name).put("theme", prefs.themeMode.value.name)
      .put("transition", prefs.transitionMode.value.name).put("accent", prefs.accent.value)
      .put("tint", prefs.tint.value).put("wave", prefs.wave.value).put("cover", prefs.cover.value)
      .put("transparency", prefs.transparency.value).put("opaque", prefs.opaque.value)
      .put("compact", prefs.compact.value).put("sounds", prefs.sounds.value).put("music", prefs.music.value))
  }
  if (Section.Options in parts) out.put(Section.Options.name, JSONObject()
    .put("grid", prefs.mediaGridColumns.value).put("syntax", prefs.syntaxColors))
  if (Section.Toolbar in parts) {
    val picked = selection.getString("order", null)?.split(',')?.filter(String::isNotEmpty)
    val tools = JSONObject().put("order", JSONArray(layout.order.filter(categories::contains)))
      .put("pins", JSONArray(layout.pins.filter(categories::contains)))
      .put("hidden", JSONArray(layout.hidden.filter(categories::contains)))
    prefs.toolbar.value?.let { tools.put("browse", JSONArray(it)) }
    picked?.let { tools.put("selection", JSONArray(it)) }
    out.put(Section.Toolbar.name, tools)
  }
  if (Section.Tags in parts || Section.Folders in parts) {
    val tags = Tags.get(this).all.value
    if (Section.Tags in parts) out.put(Section.Tags.name, JSONArray(tags.map {
      JSONObject().put("name", it.name).put("color", it.color)
    }))
    if (Section.Assignments in parts) out.put(Section.Assignments.name, JSONArray(requireNotNull(review).rows.map {
      JSONObject().put("path", it.path).put("hash", it.hash).put("tags", JSONArray(it.tags))
    }))
    if (Section.Folders in parts) {
      val names = tags.associate { it.id to it.name }
      out.put(Section.Folders.name, JSONArray(prefs.folders.value.map { folder ->
        val query = requireNotNull(filters(folder.query)).convert(::relative, names::getValue)
        JSONObject().put("name", folder.title).put("query", query.json()).placement(layout, folder.id)
      }))
    }
  }
  if (Section.Bookmarks in parts) out.put(Section.Bookmarks.name, JSONArray(prefs.bookmarks.value.map { path ->
    JSONObject().put("path", relative(path)).placement(layout, path).put("group", prefs.group(path).ifEmpty { null })
  }))
  if (Section.Presets in parts) out.put(Section.Presets.name, JSONArray(presets.all.map { (name, value) ->
    JSONObject().put("name", name).put("pattern", Pattern.read(JSONObject(value as String)).json())
  }))
  if (Section.Workspaces in parts) {
    val spaces = JSONObject(prefs.workspaces)
    out.put(Section.Workspaces.name, JSONArray(spaces.keys().asSequence().map { key ->
      JSONObject().put("name", key).put("layout", spaces.getJSONObject(key).workspace(true))
    }.toList()))
  }
  if (Section.Drives in parts) out.put(Section.Drives.name,
    JSONArray(ConnectedPlaces.all(this).filterNot { it.server }.map { it.name }))
  return out.toString().encodeToByteArray().also { bytes ->
    require(bytes.size <= limit)
    SetupFile.decode(bytes)
  }
}

private fun JsonReader.value(depth: Int = 0): Any {
  require(depth < 13)
  return when (peek()) {
    JsonToken.BEGIN_OBJECT -> JSONObject().also { row ->
      beginObject()
      while (hasNext()) {
        val key = nextName()
        require(!row.has(key) && row.length() < 32)
        row.put(key, value(depth + 1))
      }
      endObject()
    }
    JsonToken.BEGIN_ARRAY -> JSONArray().also { rows ->
      beginArray()
      while (hasNext()) {
        require(rows.length() < 1024)
        rows.put(value(depth + 1))
      }
      endArray()
    }
    JsonToken.NUMBER -> nextInt()
    JsonToken.BOOLEAN -> nextBoolean()
    JsonToken.STRING -> nextString()
    else -> error("setup")
  }
}

internal data class ImportSummary(val skipped: Int, val drives: List<String>)

internal class SetupFile private constructor(data: JSONObject) {
  private val appearance = data.optJSONObject(Section.Appearance.name)
  private val options = data.optJSONObject(Section.Options.name)
  private val toolbar = data.optJSONObject(Section.Toolbar.name)
  private val layout = toolbar?.let {
    HomeLayout(it.getJSONArray("order").strings(categories), it.getJSONArray("pins").strings(categories),
      it.getJSONArray("hidden").strings(categories).toSet())
  }
  private val browse = toolbar?.optJSONArray("browse")?.strings(Tool.entries.mapTo(mutableSetOf()) { it.name })
  private val selection = toolbar?.optJSONArray("selection")?.strings(Pick.entries.mapTo(mutableSetOf()) { it.name })
  private val tags = data.rows(Section.Tags, 256).map {
    it.keys("name", "color")
    it.text("name").label() to it.number("color", 0..7)
  }
  val assignments = data.rows(Section.Assignments, 1024).map {
    it.keys("path", "hash", "tags")
    val path = it.text("path")
    validate(path)
    require(!path.startsWith('.') && "/." !in path)
    val hash = it.text("hash")
    require(hash.length == 64 && hash.all { c -> c in "0123456789abcdef" })
    val names = it.getJSONArray("tags").strings()
    require(names.isNotEmpty() && names.all { name -> tags.any { tag -> tag.first == name } })
    Assignment(path, hash, names)
  }
  private val bookmarks = data.rows(Section.Bookmarks, 512).map {
    it.keys("path", "pin", "order", "hidden", "group")
    local(it.text("path")) to Place(it).copy(group = if (it.has("group")) it.text("group").label(64) else "")
  }
  private val drives = data.optJSONArray(Section.Drives.name)?.strings().orEmpty().map { it.label(96) }
  private val folders = data.rows(Section.Folders, 128).map {
    it.keys("name", "query", "pin", "order", "hidden")
    val encoded = it.getJSONObject("query")
    val parsed = requireNotNull(filters(encoded.toString()))
    exact(encoded, parsed.json())
    val query = parsed.convert({ path -> local(path).path }, { tag -> tag.label() })
    Saved(it.text("name").label(80), query, Place(it))
  }
  private val spaces = data.rows(Section.Workspaces, 128).map {
    it.keys("name", "layout")
    it.text("name").label(64) to it.getJSONObject("layout").workspace(false)
  }
  private val patterns = data.rows(Section.Presets, 128).map {
    it.keys("name", "pattern")
    val row = it.getJSONObject("pattern")
    val pattern = Pattern.read(row)
    exact(row, pattern.json())
    require('/' !in pattern.base && '/' !in pattern.replacement)
    it.text("name").label() to pattern
  }

  init {
    data.keys("format", "version", *Section.entries.map { it.name }.toTypedArray())
    require(data.length() > 2)
    for (part in Section.entries) {
      if (!data.has(part.name)) continue
      when (part) {
        Section.Appearance, Section.Toolbar, Section.Options -> data.getJSONObject(part.name)
        else -> data.getJSONArray(part.name)
      }
    }
    appearance?.apply {
      keys("style", "theme", "transition", "accent", "tint", "wave", "cover", "transparency", "opaque", "compact", "sounds", "music")
      if (has("music")) bool("music")
      Style.valueOf(text("style"))
      ThemeMode.valueOf(text("theme"))
      TransitionMode.valueOf(text("transition"))
      number("accent", accents.indices)
      number("tint", glassColors.indices)
      number("wave", 0..6)
      number("transparency", 0..25)
      for (key in listOf("cover", "opaque", "compact", "sounds")) bool(key)
    }
    options?.apply {
      keys("grid", "syntax")
      number("grid", SettingsStore.MIN_GRID_COLUMNS..SettingsStore.MAX_GRID_COLUMNS)
      bool("syntax")
    }
    toolbar?.apply {
      keys("browse", "selection", "order", "pins", "hidden")
      if (has("browse")) requireNotNull(browse)
      if (has("selection")) requireNotNull(selection)
    }
    for (names in listOf(tags.map { it.first }, folders.map { it.name }, patterns.map { it.first }, spaces.map { it.first }, drives)) {
      require(names.toSortedSet(String.CASE_INSENSITIVE_ORDER).size == names.size)
    }
    require(bookmarks.distinctBy { it.first }.size == bookmarks.size)
    require(assignments.distinctBy { it.path }.size == assignments.size)
  }

  val parts = Section.entries.filter { data.has(it.name) }
  val actions = browse?.map { Tool.valueOf(it).title }
  val picks = selection?.map { Pick.valueOf(it).title }
  val grid get() = options?.getInt("grid")
  val syntax get() = options?.bool("syntax")
  val style get() = appearance?.let { Style.valueOf(it.text("style")).title }
  val theme get() = appearance?.let { ThemeMode.valueOf(it.text("theme")) }
  val samples = mapOf(
    Section.Tags to tags.map { it.first },
    Section.Assignments to assignments.map { it.path },
    Section.Folders to folders.map { it.name },
    Section.Bookmarks to bookmarks.map { relative(it.first.path) },
    Section.Presets to patterns.map { it.first },
    Section.Drives to drives,
    Section.Workspaces to spaces.map { it.first },
  )

  suspend fun restore(context: Context, selected: Set<Section>, review: Relink? = null): ImportSummary {
    require(selected.isNotEmpty() && parts.containsAll(selected))
    if (Section.Assignments in selected) require(Section.Tags in selected && review != null)
    val settings = SettingsStore.get(context)
    val existing = Tags.get(context)
    val locations = linkedMapOf<String, Place>()
    var skipped = 0
    if (Section.Tags in selected) for ((name, color) in tags) {
      if (existing.all.value.any { it.name.equals(name, true) }) skipped++
      else existing.save(null, name, color, emptySet(), show = false)
    }
    if (Section.Assignments in selected && review != null) {
      val approved = review.rows.associateBy { it.path }
      val additions = mutableMapOf<String, MutableSet<String>>()
      skipped += review.skipped
      for (row in assignments) {
        val match = approved[row.path] ?: continue
        val file = File(review.folder, row.path)
        val valid = try { file.ordinary(review.folder) && file.fingerprint() == row.hash }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { false }
        if (!valid) skipped += match.tags.size
        else for (name in match.tags) additions.getOrPut(name) { mutableSetOf() }.add(file.path)
      }
      for ((name, paths) in additions) skipped += paths.size - existing.attach(name, paths)
    }
    val tagsByName = existing.all.value.associateByTo(sortedMapOf(String.CASE_INSENSITIVE_ORDER)) { it.name }
    val added = mutableListOf<Pair<SmartFolder, Place>>()
    if (Section.Folders in selected) for (folder in folders) {
      if (folder.query.rules.any { rule -> rule.tags.any { it !in tagsByName } ||
          rule.inside.isNotEmpty() && !File(rule.inside).isDirectory || rule.outside.any { !File(it).isDirectory } }) {
        skipped++
        continue
      }
      val converted = folder.query.convert({ it }) { tagsByName.getValue(it).id }
      val item = SmartFolder(UUID.randomUUID().toString(), folder.name, converted.json().toString())
      added.add(item to folder.place)
    }
    val links = if (Section.Bookmarks in selected) bookmarks.filter { (file, _) ->
      val valid = file.isDirectory && file.canRead() && file.canonicalFile == file
      if (!valid) skipped++
      valid
    } else emptyList()
    if (Section.Presets in selected) {
      val saved = context.presets
      val names = saved.all.keys.toSortedSet(String.CASE_INSENSITIVE_ORDER)
      saved.edit {
        for ((key, value) in patterns) {
          if (!names.add(key)) skipped++
          else putString(key, value.json().toString())
        }
      }
    }
    if (Section.Workspaces in selected) {
      val saved = JSONObject(settings.workspaces)
      val names = saved.keys().asSequence().toList().toSortedSet(String.CASE_INSENSITIVE_ORDER)
      for ((key, layout) in spaces) {
        val tabs = layout.getJSONArray("tabs")
        val panes = layout.optJSONObject("panes")
        val folders = (0 until tabs.length()).map { tabs.getJSONObject(it).text("path") } +
          listOfNotNull(panes?.text("source"), panes?.text("first"), panes?.text("second"))
        if (key in names || folders.any { !File(it).isDirectory }) skipped++
        else saved.put(key, layout)
      }
      settings.workspaces = saved.toString()
    }
    val missing = if (Section.Drives in selected) {
      val saved = ConnectedPlaces.all(context)
      drives.filter { name -> saved.none { it.name.equals(name, true) } }.also { skipped += drives.size - it.size }
    } else emptyList()
    withContext(Dispatchers.Main.immediate) {
      val newFolders = added.mapNotNull { (folder, place) ->
        if (settings.folders.value.any { it.title.equals(folder.title, true) }) {
          skipped++
          null
        } else {
          locations[folder.id] = place
          folder
        }
      }
      val newLinks = links.mapNotNull { (file, place) ->
        if (file.path in settings.bookmarks.value) {
          skipped++
          null
        } else {
          locations[file.path] = place
          if (place.group.isNotEmpty()) settings.group(file.path, place.group)
          file.path
        }
      }
      val home = settings.home.value
      val next = if (Section.Toolbar in selected && layout != null) {
        settings.toolbar(browse)
        context.selection.edit { putString("order", selection?.joinToString(",")) }
        HomeLayout(layout.order + home.order.filterNot(categories::contains),
          layout.pins + home.pins.filterNot(categories::contains),
          layout.hidden + home.hidden.filterNot(categories::contains))
      } else home
      fun placed(items: List<String>, index: (Place) -> Int): List<String> {
        val result = items.toMutableList()
        for ((id, item) in locations.entries.sortedBy { index(it.value) }) {
          val at = index(item)
          if (at >= 0) result.add(at.coerceAtMost(result.size), id)
        }
        return result
      }
      if (locations.isNotEmpty() || next != home) settings.restore(newFolders, newLinks, HomeLayout(
        placed(next.order, Place::order), placed(next.pins, Place::pin),
        next.hidden + locations.filterValues { it.hidden }.keys,
      ))
      if (Section.Options in selected && options != null) {
        settings.setMediaGridColumns(options.getInt("grid"))
        settings.syntaxColors = options.bool("syntax")
      }
      if (Section.Appearance in selected && appearance != null) with(appearance) {
        settings.accent(getInt("accent"))
        settings.tint(getInt("tint"))
        settings.wave(getInt("wave"))
        settings.transparency(getInt("transparency"))
        settings.opaque(bool("opaque"))
        settings.compact(bool("compact"))
        settings.cover(bool("cover"))
        settings.sounds(bool("sounds"))
        if (has("music")) settings.music(bool("music"))
        settings.setTransitionMode(TransitionMode.valueOf(text("transition")))
        settings.setThemeMode(ThemeMode.valueOf(text("theme")))
        settings.style(Style.valueOf(text("style")))
      }
    }
    return ImportSummary(skipped, missing)
  }

  companion object {
    private fun exact(raw: Any, parsed: Any) {
      when {
        raw is JSONObject && parsed is JSONObject -> {
          require(raw.length() == parsed.length())
          for (key in raw.keys()) exact(raw.get(key), parsed.get(key))
        }
        raw is JSONArray && parsed is JSONArray -> {
          require(raw.length() == parsed.length())
          for (index in 0 until raw.length()) exact(raw.get(index), parsed.get(index))
        }
        else -> require(raw == parsed)
      }
    }

    fun decode(bytes: ByteArray): SetupFile {
      require(bytes.size in 1..limit)
      JsonReader(StringReader(bytes.decodeToString(throwOnInvalidSequence = true))).use { reader ->
        val data = reader.value() as JSONObject
        require(reader.peek() == JsonToken.END_DOCUMENT && data.get("format") == "FenoX" && data.get("version") == 1)
        return SetupFile(data)
      }
    }

    fun read(context: Context, uri: Uri): SetupFile {
      require(uri.scheme == "content")
      val data = ByteArrayOutputStream()
      requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
        val chunk = ByteArray(8192)
        while (true) {
          val count = input.read(chunk)
          if (count < 0) break
          require(count > 0 && data.size() + count <= limit)
          data.write(chunk, 0, count)
        }
      }
      return decode(data.toByteArray())
    }
  }
}

internal fun Context.reconnect(name: String, uri: Uri) {
  require(uri.scheme == "content" && DocumentsContract.isTreeUri(uri))
  val folder = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
  val location = Location.Device(listOf(folder))
  val entries = ConnectedPlaces.all(this)
  require(entries.none { it.name.equals(name, true) || it.matches(location) })
  val place = ConnectedPlace.from(name, location)
  val flag = Intent.FLAG_GRANT_READ_URI_PERMISSION
  val hadAccess = contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
  if (!hadAccess) contentResolver.takePersistableUriPermission(uri, flag)
  try {
    ConnectedPlaces.save(this, place)
  } catch (error: Exception) {
    if (!hadAccess) runCatching { contentResolver.releasePersistableUriPermission(uri, flag) }
    throw error
  }
}
