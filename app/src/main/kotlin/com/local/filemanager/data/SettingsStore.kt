package com.local.filemanager.data

import android.app.LocaleManager
import android.content.Context
import androidx.core.content.edit
import android.os.Build
import android.os.LocaleList
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class Style(val title: String, val console: Boolean = false) {
  Material("Material 3"), Glass("Liquid Glass"), Dots("Nothing OS"), Metro("Metro"), Aero("Aero"), Xmb("XMB"), Aqua("Aqua"),
  Vita("LiveArea", true), ThreeDS("3DS HOME", true), Wii("Wii Menu", true),
  Blades("Xbox 360 Blades", true), Palm("Palm webOS", true),
  Luna("Windows XP Luna", true), Ios6("iOS 6", true), Walkman("Walkman", true), Ps2("PlayStation 2", true), Sense("HTC Sense", true),
  TouchWiz("TouchWiz S3", true),
  Winamp("Winamp Classic", true),
  Xbox("Original Xbox", true),
  Holo("Android 4.4 Holo", true),
  Win11("Windows 11", true),
  Platinum("Mac OS 9 Platinum", true),
  Win98("Windows 98 SE", true),
  Switch("Nintendo Switch", true),
  Ps4("PlayStation 4", true),
  Ipod("iPod classic", true),
  Unity("Ubuntu Unity", true),
  Next("NeXTSTEP", true),
  Newton("Apple Newton", true),
  Beos("BeOS Tracker", true),
  S60("Nokia N95", true),
  Mobile65("Windows Mobile 6.5", true),
  Silica("Sailfish OS Silica", true),
  Inbox("Inbox by Gmail", true),
  Tape("OP-1 Tape", true),
  Garmin("Garmin DriveSmart", true),
  Gear("Samsung Gear S2", true),
  Vim("LazyVim", true),
  Kin("Microsoft KIN", true),
  Fsn("SGI File System Navigator", true),
  Timescape("Xperia Timescape", true),
  Arena("LG Arena S-Class", true),
  Pebble("Pebble Time", true),
  Risc("RISC OS Filer", true),
  Courier("Microsoft Courier", true);

  val collection get() = this == Kin || this == Fsn || this == Timescape || this == Arena ||
    this == Pebble || this == Risc || this == Courier

  val custom get() = collection || this == Silica || this == Inbox || this == Tape || this == Garmin || this == Gear || this == Vim

  val aliases get() = when (this) {
    Kin -> "Kin One Two Loop Spot"
    Fsn -> "IRIX fsn Fusion Silicon Graphics"
    Timescape -> "Sony Ericsson Xperia X10 Infinity"
    Arena -> "KM900 cube reel"
    Pebble -> "Rebble timeline"
    Risc -> "Acorn Archimedes RISC OS 3"
    Courier -> "Journal dual screen booklet"
    Silica -> "Jolla pulley"
    Inbox -> "Google mail bundles"
    Tape -> "Teenage Engineering OP1 recorder"
    Garmin -> "GPS navigation route Drive Smart"
    Gear -> "Tizen Galaxy watch bezel"
    Vim -> "terminal TUI neovim nvim Tokyo Night"
    S60 -> "Symbian Series 60 Nokia"
    Mobile65 -> "Titanium Start Windows Phone"
    Metro -> "Windows Phone Lumia"
    Xmb -> "PlayStation Portable PSP PS3 Cross Media Bar"
    Vita -> "PlayStation Vita"
    Aqua -> "Mac OS X Finder Snow Leopard"
    Aero -> "Windows 7 Vista"
    Dots -> "NothingOS dot matrix"
    Material -> "M3E Material You Expressive"
    Glass -> "iOS Liquid Glass"
    else -> ""
  }

  val classic get() = custom || this == Luna || this == Ios6 || this == Walkman || this == Ps2 || this == Sense ||
    this == TouchWiz || this == Winamp || this == Xbox || this == Holo || this == Win11 || this == Platinum ||
    this == Win98 || this == Switch || this == Ps4 || this == Ipod || this == Unity || this == Next || this == Newton ||
    this == Beos || this == S60 || this == Mobile65
}

enum class ThemeMode { System, Light, Dark, Amoled }

/** Screen transition style. [Instant] skips animations to save CPU on slower devices. */
enum class TransitionMode { Fade, Instant }

/**
 * App display language chosen in Settings. [System] follows the device language;
 * the others override it with their BCP 47 tag.
 */
data class AppLanguage(val locale: Locale?) {
  companion object {
    val System = AppLanguage(null)

    internal fun saved(value: String?): AppLanguage {
      val tag = when (value) {
        null, "System" -> return System
        "English" -> "en-US"
        "SimplifiedChinese" -> "zh-Hans-CN"
        "Romanian" -> "ro-RO"
        "Russian" -> "ru-RU"
        else -> value
      }
      return AppLanguage(Locale.forLanguageTag(tag).takeIf { it.language.isNotEmpty() })
    }
  }
}

data class HomeLayout(
  val order: List<String> = emptyList(),
  val pins: List<String> = emptyList(),
  val hidden: Set<String> = emptySet(),
)

internal data class SmartFolder(val id: String, val title: String, val query: String)

class SettingsStore private constructor(context: Context) {

  private val app = context.applicationContext
  private val prefs = context.applicationContext
    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val _style = MutableStateFlow(
    Style.entries.find { it.name == prefs.getString("style", null) }
      ?: if (prefs.getBoolean("liquid_glass", false)) Style.Glass else Style.Material,
  )
  val style = _style.asStateFlow()
  private val _icon = MutableStateFlow(Style.entries.find { it.name == prefs.getString("pinned_icon", null) })
  val icon = _icon.asStateFlow()
  private val _original = MutableStateFlow(prefs.getBoolean("original_icon", false))
  val original = _original.asStateFlow()
  private val _stars = MutableStateFlow(prefs.getStringSet("style_stars", null).orEmpty().toSet())
  val stars = _stars.asStateFlow()

  fun icon(style: Style?) {
    prefs.edit { putString("pinned_icon", style?.name) }
    _icon.value = style
  }

  fun original(enabled: Boolean) {
    prefs.edit { putBoolean("original_icon", enabled) }
    _original.value = enabled
  }

  fun star(style: Style) {
    val items = _stars.value
    val updated = if (style.name in items) items - style.name else items + style.name
    prefs.edit { putStringSet("style_stars", updated) }
    _stars.value = updated
  }

  private val _accent = MutableStateFlow(prefs.getInt("metro_accent", 0))
  val accent = _accent.asStateFlow()
  private val _tint = MutableStateFlow(prefs.getInt("aero_tint", 0))
  val tint = _tint.asStateFlow()
  private val _wave = MutableStateFlow(prefs.getInt("xmb_wave", 0).coerceIn(0, 6))
  val wave = _wave.asStateFlow()

  fun wave(index: Int) {
    prefs.edit { putInt("xmb_wave", index) }
    _wave.value = index
  }
  private val _transparency = MutableStateFlow(prefs.getInt("aero_transparency", 0).coerceIn(0, 25))
  val transparency = _transparency.asStateFlow()
  private val _cover = MutableStateFlow(prefs.getBoolean("metro_cover", false))
  val cover = _cover.asStateFlow()

  fun accent(index: Int) {
    prefs.edit { putInt("metro_accent", index) }
    _accent.value = index
  }

  fun tint(index: Int) {
    prefs.edit { putInt("aero_tint", index) }
    _tint.value = index
  }

  fun transparency(percent: Int) {
    val value = percent.coerceIn(0, 25)
    if (value == _transparency.value) return
    prefs.edit { putInt("aero_transparency", value) }
    _transparency.value = value
  }

  fun cover(show: Boolean) {
    prefs.edit { putBoolean("metro_cover", show) }
    _cover.value = show
  }

  private val _opaque = MutableStateFlow(prefs.getBoolean("reduce_transparency", false))
  val opaque = _opaque.asStateFlow()

  fun style(value: Style) {
    prefs.edit().putString("style", value.name).apply()
    _style.value = value
    _sounds.value = prefs.getBoolean(profile("interface_sounds"), defaultSounds)
    _music.value = prefs.getBoolean(profile("menu_music"), prefs.getBoolean("menu_music", _sounds.value))
    _transitionMode.value = readTransitionMode()
    _typeScale.value = prefs.getInt(profile("type_scale"), 100).coerceIn(85, 130)
  }

  private val _typeScale = MutableStateFlow(prefs.getInt(profile("type_scale"), 100).coerceIn(85, 130))
  internal val typeScale = _typeScale.asStateFlow()

  internal fun typeScale(scale: Int) {
    _typeScale.value = scale.coerceIn(85, 130)
    prefs.edit { putInt(profile("type_scale"), _typeScale.value) }
  }

  internal fun trial(style: Style) = com.local.filemanager.ui.settings.Trial(style, themeMode.value,
    prefs.getBoolean("theme.${style.name}.interface_sounds", defaultSounds),
    prefs.getString("theme.${style.name}.$KEY_TRANSITION", prefs.getString(KEY_TRANSITION, null)) != TransitionMode.Instant.name,
    prefs.getInt("theme.${style.name}.type_scale", 100).coerceIn(85, 130))

  fun opaque(enabled: Boolean) {
    prefs.edit().putBoolean("reduce_transparency", enabled).apply()
    _opaque.value = enabled
  }

  var syntaxColors: Boolean
    get() = prefs.getBoolean("syntax_colors", true)
    set(value) { prefs.edit().putBoolean("syntax_colors", value).apply() }

  var onlineLyrics: Boolean
    get() = prefs.getBoolean("online_lyrics", false)
    set(value) { prefs.edit().putBoolean("online_lyrics", value).apply() }

  private fun profile(key: String) = "theme.${_style.value.name}.$key"

  private val defaultSounds = prefs.getBoolean("interface_sounds",
    android.provider.Settings.System.getInt(app.contentResolver, android.provider.Settings.System.SOUND_EFFECTS_ENABLED, 1) != 0)
  private val _sounds = MutableStateFlow(prefs.getBoolean(profile("interface_sounds"), defaultSounds))
  val sounds = _sounds.asStateFlow()

  private val _music = MutableStateFlow(prefs.getBoolean(profile("menu_music"), prefs.getBoolean("menu_music", _sounds.value)))
  val music = _music.asStateFlow()

  fun music(enabled: Boolean) {
    prefs.edit { putBoolean(profile("menu_music"), enabled) }
    _music.value = enabled
  }

  fun sounds(enabled: Boolean) {
    prefs.edit {
      putBoolean(profile("interface_sounds"), enabled)
      putBoolean(profile("menu_music"), _music.value)
    }
    _sounds.value = enabled
  }

  var wiiCompact: Boolean
    get() = prefs.getBoolean("wii_compact", false)
    set(value) { prefs.edit { putBoolean("wii_compact", value) } }

  private val _channels = MutableStateFlow(readList("wii_channels"))
  internal val channels = _channels.asStateFlow()

  internal fun channels(slots: List<String>) {
    val next = slots.dropLastWhile { it.isEmpty() }
    if (next == _channels.value) return
    prefs.edit {
      if (next.isEmpty()) remove("wii_channels") else putString("wii_channels", JSONArray(next).toString())
    }
    _channels.value = next
  }

  private fun unplace(key: String) {
    if (key in _channels.value) channels(_channels.value.map { if (it == key) "" else it })
  }

  var wiiPreview: Boolean
    get() = prefs.getBoolean("wii_preview", true)
    set(value) { prefs.edit { putBoolean("wii_preview", value) } }

  private val _compact = MutableStateFlow(prefs.getBoolean("compact_mode", false))
  val compact = _compact.asStateFlow()

  fun compact(enabled: Boolean) {
    prefs.edit().putBoolean("compact_mode", enabled).apply()
    _compact.value = enabled
  }

  val defaultGrid get() = prefs.getBoolean("browser_grid", false)

  private val _height = MutableStateFlow(prefs.getInt("row_height", 0))
  val height = _height.asStateFlow()
  fun height(value: Int) {
    prefs.edit { putInt("row_height", value) }
    _height.value = value
  }

  private val _omissions = MutableStateFlow(prefs.getStringSet("omitted", null).orEmpty().toSet())
  val omissions = _omissions.asStateFlow()
  internal val deliveries by lazy { Deliveries(app) }

  fun omitted(path: String): Boolean = omissions.value.any { path == it || path.startsWith("$it/") }

  private fun omissions(paths: Set<String>) {
    prefs.edit { putStringSet("omitted", paths) }
    _omissions.value = paths
    if (paths.isNotEmpty()) deliveries.forget(::omitted)
    com.local.filemanager.refreshCollections(app)
    visible.value = _bookmarks.value.filterNot(::omitted)
  }

  fun omit(path: String, enabled: Boolean) {
    if (!path.startsWith(android.os.Environment.getExternalStorageDirectory().path + "/")) return
    omissions(if (enabled) omissions.value + path else omissions.value - path)
    com.local.filemanager.ui.browser.watch(app)
    if (enabled) {
      opened = opened.filterNot(::omitted)
      count()
    }
  }

  fun cascade(path: String) = prefs.getBoolean("tree:$path", false)

  fun cascade(path: String, enabled: Boolean) {
    if (!recording) return
    prefs.edit { if (enabled) putBoolean("tree:$path", true) else remove("tree:$path") }
  }

  fun inherited(path: String): String? {
    if (!path.startsWith('/')) return null
    var folder = java.io.File(path).parentFile
    while (folder != null) {
      if (cascade(folder.path)) return folder.path
      folder = folder.parentFile
    }
    return null
  }

  private fun source(path: String, key: String) =
    if (prefs.contains("$key:$path")) path else inherited(path) ?: path

  fun grid(path: String) = prefs.getBoolean("grid:" + source(path, "grid"), defaultGrid)

  fun columns(path: String) = prefs.getInt("columns:" + source(path, "columns"), 0)

  fun columns(path: String, count: Int) {
    if (!recording && path.startsWith("/")) return
    val editor = prefs.edit()
    if (count == 0) editor.remove("columns:$path") else editor.putInt("columns:$path", count)
    editor.apply()
  }

  private val groups = androidx.compose.runtime.mutableStateMapOf<String, String>().apply {
    prefs.all.forEach { (key, value) ->
      if (key.startsWith("group:") && value is String) put(key.removePrefix("group:"), value)
    }
  }

  internal fun group(path: String) = groups[path].orEmpty()

  internal fun group(path: String, name: String) {
    val value = name.trim().filterNot(Char::isISOControl).take(64)
    if (value.isEmpty()) groups.remove(path) else groups[path] = value
    prefs.edit().putString("group:$path", value.ifEmpty { null }).apply()
  }

  private val styles = androidx.compose.runtime.mutableStateMapOf<String, Int>().apply {
    prefs.all.forEach { (key, value) ->
      if (key.startsWith("style:") && value is Int) put(key.removePrefix("style:"), value)
    }
  }

  private val _previewRules = MutableStateFlow(prefs.all.mapNotNull { (key, value) ->
    if (key.startsWith("previews:") && value is Int) key.drop(9) to value else null
  }.toMap())
  internal val previewRules = _previewRules.asStateFlow()

  internal fun previews(path: String, mask: Int) {
    val before = _previewRules.value
    if (mask == 0) prefs.edit { remove("previews:$path") } else prefs.edit { putInt("previews:$path", mask) }
    _previewRules.value = if (mask == 0) before - path else before + (path to mask)
    ThumbnailLoader.clear()
  }

  internal fun mask(path: String) = previewRules.value.entries.fold(0) { bits, (root, value) ->
    if (path == root || path.startsWith("$root/")) bits or value else bits
  }

  fun style(path: String) = styles[path]

  fun style(path: String, style: Int?) {
    if (style == null) {
      styles.remove(path)
      prefs.edit().remove("style:$path").apply()
    } else {
      styles[path] = style
      prefs.edit().putInt("style:$path", style).apply()
    }
  }

  internal class Relocation(
    private val changes: Map<String, String>, private val fixed: Map<Long, String>,
  ) : (String) -> String {
    override fun invoke(path: String) = relocate(path, changes) ?: path
    operator fun invoke(path: String, tab: Long): String {
      val root = fixed[tab]
      return if (root != null && (path == root || path.startsWith("$root/"))) path else invoke(path)
    }
  }

  private fun workspacePaths(editor: android.content.SharedPreferences.Editor? = null, map: (String, String) -> String) {
    fun visit(key: String, item: JSONObject) {
      for (field in listOf("source", "first", "second", "path", "anchor")) {
        val path = item.optString(field)
        if (path.startsWith('/')) item.put(field, map("$key/$field", path))
      }
      item.optJSONArray("history")?.let { rows ->
        for (i in 0 until rows.length()) rows.put(i, map("$key/history/$i", rows.getString(i)))
      }
      for (field in listOf("tabs", "views", "left", "right")) {
        val rows = item.optJSONArray(field) ?: continue
        for (i in 0 until rows.length()) rows.optJSONObject(i)?.let { visit("$key/$field/$i", it) }
      }
      item.optJSONObject("panes")?.let { visit("$key/panes", it) }
    }
    runCatching {
      val saved = JSONObject(workspaces)
      for (name in saved.keys()) saved.optJSONObject(name)?.let { visit("space/${name.length}/$name", it) }
      val next = saved.toString()
      if (next != workspaces) editor?.putString("named_workspaces", next)
    }
    if (panes.isNotBlank()) runCatching {
      val saved = JSONObject(panes)
      visit("dual", saved)
      if (saved.toString() != panes) editor?.putString("workspace_panes", saved.toString())
    }
  }

  // a replacement can temporarily collapse two bookmarks into one
  internal fun links(source: String, target: String): Set<String> = buildSet {
    fun under(path: String, root: String) = path == root || path.startsWith("$root/")
    fun keep(kind: String, items: Iterable<String>) {
      for (path in items) if (under(path, source) || under(path, target)) add("$kind:$path")
    }
    workspacePaths { key, path ->
      if (under(path, target)) add("$key:$path")
      path
    }
    keep(KEY_BOOKMARKS, _bookmarks.value)
    keep("recent_destinations", _destinations.value)
    keep("home_order", _home.value.order)
    keep("home_pins", _home.value.pins)
    keep("home_hidden", _home.value.hidden)
    keep("wii_channels", _channels.value)
    runCatching {
      val saved = JSONArray(tabs)
      for (i in 0 until saved.length()) {
        val row = saved.getJSONObject(i)
        if (under(row.getString("path"), target)) add("tab:" + row.getLong("id"))
      }
    }
  }

  private val moves = MutableSharedFlow<Relocation>()
  internal val moved = moves.asSharedFlow()

  internal suspend fun renamed(changes: Map<String, String>, restored: List<Undo.Change> = emptyList()) {
    if (changes.isEmpty()) return
    withContext(Dispatchers.Main.immediate + NonCancellable) {
      val fixed = mutableMapOf<Long, String>()
      val savedLinks = mutableSetOf<String>()
      for (change in restored) for (link in change.links) {
        if (link.startsWith("tab:")) link.drop(4).toLongOrNull()?.let { fixed[it] = change.after }
        else savedLinks.add(link)
      }
      val move = Relocation(changes, fixed)
      fun paths(items: Iterable<String>, kind: String = "") = buildSet<String> {
        for (path in items) {
          val next = move(path)
          if ("$kind:$path" in savedLinks) {
            add(path)
            if ("$kind:$next" !in savedLinks) continue
          }
          add(next)
        }
      }.toList()
      val editor = prefs.edit()
      omissions(omissions.value.map { move(it) }.toSet())
      val previousMasks = previewRules.value
      if (previousMasks.isNotEmpty()) {
        val mapped = previousMasks.entries.groupBy { move(it.key) }.mapValues { (_, rows) -> rows.fold(0) { n, row -> n or row.value } }
        if (mapped != previousMasks) {
          previousMasks.keys.forEach { editor.remove("previews:$it") }
          mapped.forEach { (key, value) -> editor.putInt("previews:$key", value) }
          _previewRules.value = mapped
          ThumbnailLoader.clear()
        }
      }
      val keys = setOf("style", "grid", "columns", "order", "group", "tree")
      for ((key, value) in prefs.all) {
        val kind = key.substringBefore(':')
        if (kind !in keys) continue
        val path = key.substringAfter(':')
        val next = move(path)
        if (next == path) continue
        val target = "$kind:$next"
        editor.remove(key)
        when (value) {
          is Int -> editor.putInt(target, value)
          is Boolean -> editor.putBoolean(target, value)
          is String -> editor.putString(target, value)
        }
        if (kind == "group" && value is String) {
          groups.remove(path)
          groups[next] = value
        }
        if (kind == "style" && value is Int) {
          styles.remove(path)
          styles[next] = value
        }
      }

      val channels = _channels.value.map { path ->
        if (path.startsWith('/') && "wii_channels:$path" !in savedLinks) move(path) else path
      }
      if (channels != _channels.value) editor.putString("wii_channels", JSONArray(channels).toString())
      val bookmarks = paths(_bookmarks.value, KEY_BOOKMARKS)
      val destinations = _destinations.value.flatMap { paths(listOf(it), "recent_destinations") }
        .filterNot { "/." in it }.take(40)
      if (bookmarks != _bookmarks.value) editor.putString(KEY_BOOKMARKS, JSONArray(bookmarks).toString())
      if (destinations != _destinations.value) editor.putString("recent_destinations", JSONArray(destinations).toString())
      val layout = _home.value
      val updated = HomeLayout(paths(layout.order, "home_order"), paths(layout.pins, "home_pins"),
        paths(layout.hidden, "home_hidden").toSet())
      if (updated != layout) {
        editor.putString("home_order", JSONArray(updated.order).toString())
        editor.putString("home_pins", JSONArray(updated.pins).toString())
        editor.putStringSet("home_hidden", updated.hidden)
      }
      workspacePaths(editor) { key, path ->
        if ("$key:$path" in savedLinks) path else move(path)
      }
      // a background move may finish with no browser attached
      runCatching {
        val saved = JSONArray(tabs)
        for (i in saved.length() - 1 downTo 0) {
          val row = saved.getJSONObject(i)
          val next = move(row.getString("path"), row.getLong("id"))
          if ("/." in next) saved.remove(i) else {
            row.put("path", next)
            row.optJSONArray("history")?.let { history ->
              for (j in history.length() - 1 downTo 0) {
                val path = move(history.getString(j), row.getLong("id"))
                if ("/." in path) history.remove(j) else history.put(j, path)
              }
            }
            if (row.has("anchor")) {
              val anchor = move(row.getString("anchor"), row.getLong("id"))
              if ("/." in anchor) row.remove("anchor") else row.put("anchor", anchor)
            }
          }
        }
        if (saved.toString() != tabs) editor.putString("tabs", saved.toString())
      }
      runCatching {
        val saved = JSONArray(rules)
        for (i in 0 until saved.length()) {
          val row = saved.getJSONArray(i)
          row.put(4, move(row.getString(4)))
        }
        if (saved.toString() != rules) editor.putString("download_rules", saved.toString())
      }
      editor.apply()
      _channels.value = channels
      publishBookmarks(bookmarks)
      _destinations.value = destinations
      _home.value = updated
      val recent = paths(opened).filterNot { omitted(it) || "/." in it }
      if (opened != recent) opened = recent
      if (positions.isNotEmpty()) {
        val saved = positions.toMap()
        positions.clear()
        for ((path, place) in saved) {
          val folder = move(path)
          val file = place.file?.let { move(it) }
          if ("/." !in folder && (file == null || "/." !in file && java.io.File(file).parent == folder)) {
            positions[folder] = place.copy(file = file)
          }
        }
        if (positions != saved) persist()
      }
      moves.emit(move)
    }
  }

  fun order(path: String) = prefs.getString("order:" + source(path, "order"), null)?.takeIf { it.isNotBlank() }

  fun defaults(path: String) {
    if (!recording) return
    prefs.edit { for (key in listOf("grid", "columns", "order", "tree")) remove("$key:$path") }
  }

  fun layout(path: String, grid: Boolean, order: String?) {
    if (!recording) return
    val editor = prefs.edit()
    val shared = inherited(path) != null || cascade(path)
    if (!shared && grid == defaultGrid) editor.remove("grid:$path")
    else editor.putBoolean("grid:$path", grid)
    editor.putString("order:$path", if (shared) order.orEmpty() else order).apply()
  }

  private val _hidden = MutableStateFlow(prefs.getBoolean("show_hidden", false))
  val hidden = _hidden.asStateFlow()

  fun toggleHidden() {
    val show = !_hidden.value
    prefs.edit().putBoolean("show_hidden", show).apply()
    _hidden.value = show
  }

  private val _themeMode = MutableStateFlow(readThemeMode())
  val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

  private val _transitionMode = MutableStateFlow(readTransitionMode())
  val transitionMode: StateFlow<TransitionMode> = _transitionMode.asStateFlow()

  private val _appLanguage = MutableStateFlow(readAppLanguage(app))
  /** Language override picked in Settings; System follows the device language. */
  val appLanguage: StateFlow<AppLanguage> = _appLanguage.asStateFlow()

  private val _mediaGridColumns = MutableStateFlow(readGridColumns())
  /** Number of columns used by the Videos and Audio category grids (2–4). */
  val mediaGridColumns: StateFlow<Int> = _mediaGridColumns.asStateFlow()

  private val _home = MutableStateFlow(HomeLayout(
    order = readList("home_order"),
    pins = readList("home_pins"),
    hidden = prefs.getStringSet("home_hidden", null).orEmpty(),
  ))
  val home = _home.asStateFlow()

  fun home(layout: HomeLayout) {
    val old = _home.value
    if (_channels.value.isNotEmpty()) {
      val slots = _channels.value.toMutableList()
      fun order(keys: List<String>) {
        val members = keys.toSet()
        val indices = slots.indices.filter { slots[it] in members }
        val present = indices.map { slots[it] }.toSet()
        val sorted = keys.filter { it in present }
        indices.zip(sorted) { index, key -> slots[index] = key }
      }
      if (layout.order != old.order) order(layout.order)
      if (layout.pins != old.pins) {
        for (key in (layout.pins - old.pins.toSet()).asReversed()) {
          val index = slots.indexOf(key)
          if (index >= 0) slots[index] = ""
          if (slots.size < 2) slots.add("")
          val other = slots[1]
          slots[1] = key
          if (other.isNotEmpty()) {
            val free = slots.indexOf("")
            if (free >= 0) slots[free] = other else slots.add(other)
          }
        }
        order(layout.pins)
      }
      channels(slots)
    }
    prefs.edit()
      .putString("home_order", JSONArray(layout.order).toString())
      .putString("home_pins", JSONArray(layout.pins).toString())
      .putStringSet("home_hidden", layout.hidden)
      .apply()
    _home.value = layout
    if (old.hidden != layout.hidden) com.local.filemanager.refreshCollections(app)
  }

  private val _folders = MutableStateFlow(readList("smart_folders").mapNotNull { json ->
    runCatching {
      val row = JSONObject(json)
      SmartFolder(row.getString("id"), row.getString("title"), row.getString("query"))
    }.getOrNull()
  })
  internal val folders = _folders.asStateFlow()

  internal fun folder(folder: SmartFolder, remove: Boolean = false) {
    val current = _folders.value
    val existing = current.indexOfFirst { it.id == folder.id }
    val next = current.toMutableList()
    if (remove || existing >= 0 && current[existing].query != folder.query)
      app.getSharedPreferences("seen_folders", Context.MODE_PRIVATE).edit().remove(folder.id).apply()
    if (remove) {
      next.removeAll { it.id == folder.id }
      unplace(folder.id)
      val layout = home.value
      home(layout.copy(order = layout.order - folder.id, pins = layout.pins - folder.id, hidden = layout.hidden - folder.id))
    } else if (existing < 0) {
      next.add(0, folder)
      home(home.value.copy(pins = home.value.pins + folder.id))
    } else next[existing] = folder
    val rows = next.map { JSONObject().put("id", it.id).put("title", it.title).put("query", it.query).toString() }
    prefs.edit().putString("smart_folders", JSONArray(rows).toString()).apply()
    _folders.value = next
  }

  private val _toolbar = MutableStateFlow(if (prefs.contains("toolbar")) readList("toolbar") else null)
  val toolbar = _toolbar.asStateFlow()

  fun toolbar(tools: List<String>?) {
    prefs.edit().putString("toolbar", tools?.let { JSONArray(it).toString() }).apply()
    _toolbar.value = tools
  }

  internal var rules: String
    get() = prefs.getString("download_rules", null) ?: "[]"
    set(value) { prefs.edit().putString("download_rules", value).apply() }

  private val _paused = MutableStateFlow(prefs.getBoolean("history_paused", false))
  val paused = _paused.asStateFlow()
  private val privateWindows = mutableSetOf<Any>()
  @Volatile private var privateTab = false
  internal fun privacy(window: Any, secret: Boolean): Boolean {
    val changed = if (secret) privateWindows.add(window) else privateWindows.remove(window)
    val before = privateTab
    privateTab = privateWindows.isNotEmpty()
    if (before != privateTab) {
      if (privateTab) RemoteFolder.current.value?.source?.client?.let(RemoteFolder::remove)
      com.local.filemanager.refreshCollections(app)
    }
    return changed
  }
  internal val recording get() = !privateTab && !_paused.value
  internal fun pause(enabled: Boolean) {
    prefs.edit { putBoolean("history_paused", enabled) }
    _paused.value = enabled
    if (enabled) RemoteFolder.current.value?.source?.client?.let(RemoteFolder::remove)
    com.local.filemanager.refreshCollections(app)
    if (enabled) ThumbnailLoader.clear()
  }

  internal var restoreTabs: Boolean
    get() = prefs.getBoolean("restore_tabs", false)
    set(value) { prefs.edit { putBoolean("restore_tabs", value) } }
  internal var workspaceOpen: Boolean
    get() = prefs.getBoolean("workspace_open", false)
    set(value) { if (workspaceOpen != value) prefs.edit { putBoolean("workspace_open", value) } }
  internal var panesOpen: Boolean
    get() = prefs.getBoolean("panes_open", false)
    set(value) { if (panesOpen != value) prefs.edit { putBoolean("panes_open", value) } }
  internal var panes: String
    get() = prefs.getString("workspace_panes", null) ?: ""
    set(value) { if (recording && "/." !in value && panes != value) prefs.edit { putString("workspace_panes", value) } }

  internal var workspaces: String
    get() = prefs.getString("named_workspaces", null) ?: "{}"
    set(value) { prefs.edit { putString("named_workspaces", value) } }

  var tabs: String
    get() = prefs.getString("tabs", null) ?: "[]"
    set(value) { prefs.edit().putString("tabs", value).apply() }

  internal data class Place(val index: Int, val offset: Int, val file: String?)
  @Volatile internal var cleared = 0
    private set
  private val positions = linkedMapOf<String, Place>().apply {
    runCatching {
      val rows = JSONArray(prefs.getString("positions", null) ?: "[]")
      for (i in 0 until minOf(rows.length(), 24)) {
        val row = rows.getJSONArray(i)
        val path = row.getString(0)
        val name = row.optString(3).takeIf { it.isNotEmpty() && !it.startsWith('.') && '/' !in it }
        put(path, Place(row.getInt(1).coerceIn(0, 10000000), row.getInt(2).coerceIn(0, 10000), name?.let { "$path/$it" }))
      }
    }
  }
  internal val hasPositions get() = positions.isNotEmpty()
  internal fun position(path: String) = positions[path]?.takeIf { recording }

  internal fun position(path: String, place: Place) {
    if (!recording || "/." in path || place.file?.contains("/.") == true) return
    if (positions.keys.lastOrNull() == path && positions[path] == place) return
    val old = positions.remove(path)
    if (place.index != 0 || place.offset != 0) positions[path] = place else if (old == null) return
    if (positions.size > 24) positions.remove(positions.keys.first())
    persist()
  }

  private fun persist() {
    val rows = JSONArray()
    for ((path, place) in positions) {
      rows.put(JSONArray().put(path).put(place.index).put(place.offset).put(place.file?.substringAfterLast('/').orEmpty()))
    }
    prefs.edit { putString("positions", rows.toString().takeIf { positions.isNotEmpty() }) }
  }

  var opened = readList("recent_opened")
    private set(value) {
      field = value
      prefs.edit { putString("recent_opened", if (value.isEmpty()) null else JSONArray(value).toString()) }
    }

  private val visits = runCatching { JSONObject(prefs.getString("recent_counts", "{}")!!) }.getOrElse { JSONObject() }

  internal fun frequency(path: String) = synchronized(visits) { visits.optInt(path) }

  private fun count(path: String? = null) = synchronized(visits) {
    visits.keys().asSequence().filterNot { it in opened }.toList().forEach { visits.remove(it) }
    if (path != null) visits.put(path, minOf(20, visits.optInt(path) + 1))
    prefs.edit { putString("recent_counts", visits.toString().takeIf { visits.length() > 0 }) }
  }

  fun visit(path: String) {
    if (!recording) return
    if (!omitted(path) && path.startsWith('/') && !path.contains("/.") && path != opened.firstOrNull()) {
      opened = (listOf(path) + (opened - path)).take(40)
      count(path)
    }
  }

  internal fun forget(path: String): () -> Unit {
    val index = opened.indexOf(path)
    if (index < 0) return {}
    val before = cleared
    opened = opened - path
    count()
    return {
      if (recording && before == cleared && !omitted(path) && path !in opened) {
        opened = opened.toMutableList().apply { add(index.coerceAtMost(size), path) }.take(40)
      }
    }
  }

  fun clearOpened() {
    com.local.filemanager.transfer.Downloads.clear(app)
    app.getSharedPreferences("cloud_sessions", Context.MODE_PRIVATE).edit().clear().apply()
    app.getSharedPreferences("seen_folders", Context.MODE_PRIVATE).edit().clear().apply()
    opened = emptyList()
    count()
    prefs.edit { remove("recent_destinations") }
    _destinations.value = emptyList()
    positions.clear()
    cleared++
    deliveries.forget { true }
    persist()
    runCatching {
      val rows = JSONArray(tabs)
      for (i in 0 until rows.length()) {
        val row = rows.getJSONObject(i)
        for (key in listOf("index", "offset", "anchor")) row.remove(key)
      }
      tabs = rows.toString()
    }
  }

  private val _destinations = MutableStateFlow(readList("recent_destinations"))
  internal val destinations = _destinations.asStateFlow()
  internal val destinationToken get() = cleared.takeIf { recording }

  internal fun destination(path: String, token: Int?) {
    if (token == null || token != destinationToken) return
    val current = _destinations.value
    if (!path.startsWith('/') || path.contains("/.")) return
    val next = (listOf(path) + current).take(40)
    prefs.edit { putString("recent_destinations", JSONArray(next).toString()) }
    _destinations.value = next
  }

  private val _bookmarks = MutableStateFlow(readList(KEY_BOOKMARKS))
  private val visible = MutableStateFlow(_bookmarks.value.filterNot(::omitted))
  val bookmarks: StateFlow<List<String>> = visible.asStateFlow()

  private fun publishBookmarks(paths: List<String>) {
    _bookmarks.value = paths
    visible.value = paths.filterNot(::omitted)
  }

  fun setThemeMode(mode: ThemeMode) {
    if (_themeMode.value == mode) return
    prefs.edit().putString(KEY_THEME, mode.name).apply()
    _themeMode.value = mode
  }

  fun setTransitionMode(mode: TransitionMode) {
    if (_transitionMode.value == mode) return
    prefs.edit().putString(profile(KEY_TRANSITION), mode.name).apply()
    _transitionMode.value = mode
  }

  fun setAppLanguage(language: AppLanguage) {
    if (_appLanguage.value == language) return
    if (Build.VERSION.SDK_INT >= 33) {
      val manager = requireNotNull(app.getSystemService(LocaleManager::class.java))
      manager.applicationLocales = language.locale?.let { LocaleList(it) } ?: LocaleList.getEmptyLocaleList()
    } else {
      prefs.edit().putString(KEY_LANGUAGE, language.locale?.toLanguageTag()).apply()
    }
    _appLanguage.value = language
  }

  fun syncLanguage() {
    if (Build.VERSION.SDK_INT >= 33) _appLanguage.value = readAppLanguage(app)
  }

  fun setMediaGridColumns(columns: Int) {
    val clamped = columns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
    if (_mediaGridColumns.value == clamped) return
    prefs.edit().putInt(KEY_GRID_COLUMNS, clamped).apply()
    _mediaGridColumns.value = clamped
  }

  internal fun restore(folders: List<SmartFolder>, links: List<String>, layout: HomeLayout) {
    val updated = _folders.value + folders
    val saved = _bookmarks.value + links
    prefs.edit {
      if (folders.isNotEmpty()) putString("smart_folders", JSONArray(updated.map {
        JSONObject().put("id", it.id).put("title", it.title).put("query", it.query).toString()
      }).toString())
      if (links.isNotEmpty()) putString(KEY_BOOKMARKS, JSONArray(saved).toString())
      if (_home.value != layout) {
        putString("home_order", JSONArray(layout.order).toString())
        putString("home_pins", JSONArray(layout.pins).toString())
        putStringSet("home_hidden", layout.hidden)
      }
    }
    _folders.value = updated
    publishBookmarks(saved)
    _home.value = layout
  }

  /** Adds [path] to the bookmarks; returns false when it was already bookmarked. */
  fun addBookmark(path: String): Boolean {
    val current = _bookmarks.value
    if (path in current) return false
    val updated = listOf(path) + current
    prefs.edit().putString(KEY_BOOKMARKS, JSONArray(updated).toString()).apply()
    publishBookmarks(updated)
    return true
  }

  fun removeBookmark(path: String) {
    val current = _bookmarks.value
    if (path !in current) return
    val updated = current - path
    group(path, "")
    unplace(path)
    val layout = _home.value
    if (path in layout.order || path in layout.pins || path in layout.hidden) {
      home(layout.copy(order = layout.order - path, pins = layout.pins - path, hidden = layout.hidden - path))
    }
    prefs.edit().putString(KEY_BOOKMARKS, JSONArray(updated).toString()).apply()
    publishBookmarks(updated)
  }

  private fun readThemeMode(): ThemeMode {
    val stored = prefs.getString(KEY_THEME, null)
    return ThemeMode.entries.firstOrNull { it.name == stored } ?: ThemeMode.System
  }

  private fun readTransitionMode(): TransitionMode {
    val stored = prefs.getString(profile(KEY_TRANSITION), prefs.getString(KEY_TRANSITION, null))
    return TransitionMode.entries.firstOrNull { it.name == stored } ?: TransitionMode.Fade
  }

  private fun readGridColumns(): Int =
    prefs.getInt(KEY_GRID_COLUMNS, DEFAULT_GRID_COLUMNS).coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)

  private fun readList(key: String): List<String> {
    val raw = prefs.getString(key, null) ?: return emptyList()
    return runCatching {
      val array = JSONArray(raw)
      buildList {
        for (index in 0 until array.length()) {
          val path = array.optString(index)
          if (key == "wii_channels" || (path.isNotEmpty() && (key == "recent_destinations" || path !in this))) add(path)
        }
      }
    }.getOrDefault(emptyList())
  }

  companion object {
    private const val PREFS_NAME = "fm_settings"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_TRANSITION = "transition_mode"
    private const val KEY_LANGUAGE = "app_language"
    private const val KEY_GRID_COLUMNS = "media_grid_columns"
    private const val KEY_BOOKMARKS = "bookmarks"

    const val MIN_GRID_COLUMNS = 2
    const val MAX_GRID_COLUMNS = 4
    const val DEFAULT_GRID_COLUMNS = 3

    @Volatile private var instance: SettingsStore? = null

    fun get(context: Context): SettingsStore =
      instance ?: synchronized(this) {
        instance ?: SettingsStore(context).also { instance = it }
      }

    fun readAppLanguage(context: Context): AppLanguage {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val stored = prefs.getString(KEY_LANGUAGE, null)
      if (Build.VERSION.SDK_INT < 33) return AppLanguage.saved(stored)
      val manager = requireNotNull(context.getSystemService(LocaleManager::class.java))
      val current = manager.applicationLocales
      if (stored != null) {
        // migrate the old override once so a later system reset stays reset
        val legacy = AppLanguage.saved(stored).locale
        if (current.isEmpty && legacy != null) manager.applicationLocales = LocaleList(legacy)
        prefs.edit().remove(KEY_LANGUAGE).apply()
        if (current.isEmpty) return AppLanguage(legacy)
      }
      return if (current.isEmpty) AppLanguage.System else AppLanguage(current[0])
    }
  }
}
