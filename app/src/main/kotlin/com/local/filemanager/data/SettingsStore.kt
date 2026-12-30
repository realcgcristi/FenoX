package com.local.filemanager.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

enum class ThemeMode { System, Light, Dark }

/** Screen transition style. [Instant] skips animations to save CPU on slower devices. */
enum class TransitionMode { Fade, Instant }

/**
 * App display language chosen in Settings. [System] follows the device language;
 * the others override it with their BCP 47 tag.
 */
enum class AppLanguage(val languageTag: String?) {
  System(null),
  English("en"),
  SimplifiedChinese("zh-CN"),
  Romanian("ro"),
  Russian("ru"),
}

class SettingsStore private constructor(context: Context) {

  private val prefs = context.applicationContext
    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val _glass = MutableStateFlow(prefs.getBoolean("liquid_glass", false))
  val glass = _glass.asStateFlow()
  private val _opaque = MutableStateFlow(prefs.getBoolean("reduce_transparency", false))
  val opaque = _opaque.asStateFlow()

  fun glass(enabled: Boolean) {
    prefs.edit().putBoolean("liquid_glass", enabled).apply()
    _glass.value = enabled
  }

  fun opaque(enabled: Boolean) {
    prefs.edit().putBoolean("reduce_transparency", enabled).apply()
    _opaque.value = enabled
  }

  var syntaxColors: Boolean
    get() = prefs.getBoolean("syntax_colors", true)
    set(value) { prefs.edit().putBoolean("syntax_colors", value).apply() }

  val defaultGrid get() = prefs.getBoolean("browser_grid", false)

  fun grid(path: String) = prefs.getBoolean("grid:$path", defaultGrid)

  fun columns(path: String) = prefs.getInt("columns:$path", 0)

  fun columns(path: String, count: Int) {
    val editor = prefs.edit()
    if (count == 0) editor.remove("columns:$path") else editor.putInt("columns:$path", count)
    editor.apply()
  }

  fun order(path: String) = prefs.getString("order:$path", null)

  fun layout(path: String, grid: Boolean, order: String?) {
    val editor = prefs.edit()
    if (grid == defaultGrid) editor.remove("grid:$path")
    else editor.putBoolean("grid:$path", grid)
    editor.putString("order:$path", order).apply()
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

  private val _appLanguage = MutableStateFlow(readAppLanguage())
  /** Language override picked in Settings; System follows the device language. */
  val appLanguage: StateFlow<AppLanguage> = _appLanguage.asStateFlow()

  private val _mediaGridColumns = MutableStateFlow(readGridColumns())
  /** Number of columns used by the Videos and Audio category grids (2–4). */
  val mediaGridColumns: StateFlow<Int> = _mediaGridColumns.asStateFlow()

  private val _bookmarks = MutableStateFlow(readBookmarks())
  /** Folder paths bookmarked by the user, newest first. */
  val bookmarks: StateFlow<List<String>> = _bookmarks.asStateFlow()

  fun setThemeMode(mode: ThemeMode) {
    if (_themeMode.value == mode) return
    prefs.edit().putString(KEY_THEME, mode.name).apply()
    _themeMode.value = mode
  }

  fun setTransitionMode(mode: TransitionMode) {
    if (_transitionMode.value == mode) return
    prefs.edit().putString(KEY_TRANSITION, mode.name).apply()
    _transitionMode.value = mode
  }

  fun setAppLanguage(language: AppLanguage) {
    if (_appLanguage.value == language) return
    prefs.edit().putString(KEY_LANGUAGE, language.name).apply()
    _appLanguage.value = language
  }

  fun setMediaGridColumns(columns: Int) {
    val clamped = columns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
    if (_mediaGridColumns.value == clamped) return
    prefs.edit().putInt(KEY_GRID_COLUMNS, clamped).apply()
    _mediaGridColumns.value = clamped
  }

  /** Adds [path] to the bookmarks; returns false when it was already bookmarked. */
  fun addBookmark(path: String): Boolean {
    val current = _bookmarks.value
    if (path in current) return false
    val updated = listOf(path) + current
    prefs.edit().putString(KEY_BOOKMARKS, encodeBookmarks(updated)).apply()
    _bookmarks.value = updated
    return true
  }

  fun removeBookmark(path: String) {
    val current = _bookmarks.value
    if (path !in current) return
    val updated = current - path
    prefs.edit().putString(KEY_BOOKMARKS, encodeBookmarks(updated)).apply()
    _bookmarks.value = updated
  }

  private fun readThemeMode(): ThemeMode {
    val stored = prefs.getString(KEY_THEME, null)
    return ThemeMode.entries.firstOrNull { it.name == stored } ?: ThemeMode.System
  }

  private fun readTransitionMode(): TransitionMode {
    val stored = prefs.getString(KEY_TRANSITION, null)
    return TransitionMode.entries.firstOrNull { it.name == stored } ?: TransitionMode.Fade
  }

  private fun readAppLanguage(): AppLanguage {
    val stored = prefs.getString(KEY_LANGUAGE, null)
    return AppLanguage.entries.firstOrNull { it.name == stored } ?: AppLanguage.System
  }

  private fun readGridColumns(): Int =
    prefs.getInt(KEY_GRID_COLUMNS, DEFAULT_GRID_COLUMNS).coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)

  private fun readBookmarks(): List<String> {
    val raw = prefs.getString(KEY_BOOKMARKS, null) ?: return emptyList()
    return runCatching {
      val array = JSONArray(raw)
      buildList {
        for (index in 0 until array.length()) {
          val path = array.optString(index)
          if (path.isNotEmpty() && path !in this) add(path)
        }
      }
    }.getOrDefault(emptyList())
  }

  private fun encodeBookmarks(paths: List<String>): String {
    val array = JSONArray()
    paths.forEach { array.put(it) }
    return array.toString()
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

    /**
     * Reads the saved language directly from preferences, without creating the singleton.
     * Used by the activity before it is attached so resources already use the chosen language.
     */
    fun readAppLanguage(context: Context): AppLanguage {
      val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_LANGUAGE, null)
      return AppLanguage.entries.firstOrNull { it.name == stored } ?: AppLanguage.System
    }
  }
}
