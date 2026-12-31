package com.local.filemanager.ui.analysis

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Storage
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import androidx.compose.material3.FilterChipDefaults
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.re2j.Pattern
import com.local.filemanager.R
import com.local.filemanager.data.StorageItem
import com.local.filemanager.ui.browser.Filters
import com.local.filemanager.ui.browser.Modified
import com.local.filemanager.ui.browser.SearchChoice
import com.local.filemanager.ui.browser.SearchType
import com.local.filemanager.ui.editor.editable
import com.local.filemanager.ui.editor.sourceText
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import com.local.filemanager.ui.viewer.viewable
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal enum class Size(val label: Int, val minimum: Long) {
  Any(R.string.properties_size, 0),
  Small(R.string.storage_small, 0),
  Medium(R.string.storage_medium, 1_048_576),
  Large(R.string.storage_large, 10_485_760),
  Huge(R.string.storage_huge, 104_857_600),
  Gigabyte(R.string.storage_gigabyte, 1_073_741_824),
}

internal class Hit(val line: Int, val excerpt: String, val start: Int, val end: Int)

internal data class Query(
  val text: String,
  val type: SearchType,
  val modified: Modified,
  val size: Size,
  val contents: Boolean,
  val pattern: Boolean,
  val ocr: Boolean = false,
  val rules: List<Condition> = emptyList(),
) {
  private val filters = Filters(type, modified)
  private val regex by lazy {
    if (!pattern || text.length > 512) null else runCatching {
      Pattern.compile(text, Pattern.CASE_INSENSITIVE or Pattern.MULTILINE)
    }.getOrNull()
  }
  val invalid get() = pattern && regex == null
  val scanning get() = (contents || ocr) && text.isNotEmpty()
  val active get() = text.isNotEmpty() || filters.active || size != Size.Any || contents || ocr || rules.isNotEmpty()

  fun accepts(file: StorageItem, now: Long): Boolean {
    if (size == Size.Small && file.bytes >= Size.Medium.minimum) return false
    if (file.bytes < size.minimum || filters.active && !filters.matches(file.entry(), now)) return false
    if (ocr) return !file.folder && viewable(file.name)
    if (contents) return !file.folder && editable(file.name)
    return if (pattern) regex?.matcher(file.name)?.find() == true else file.name.contains(text, ignoreCase = true)
  }

  private fun String.folded() = buildString(length) {
    for (letter in this@folded) append(when (letter.lowercaseChar()) {
      'ă', 'â' -> 'a'
      'î' -> 'i'
      'ș', 'ş' -> 's'
      'ț', 'ţ' -> 't'
      else -> letter
    })
  }

  fun hit(source: String, page: Int = 0): Hit? {
    val matcher = regex?.matcher(source)
    val at = if (matcher != null) {
      if (!matcher.find()) return null
      matcher.start()
    } else if (ocr) source.folded().indexOf(text.folded(), ignoreCase = true)
    else source.indexOf(text, ignoreCase = true)
    if (at < 0) return null
    var line = 1
    var from = 0
    for (i in 0 until at) {
      if (source[i] == '\n') {
        line++
        from = i + 1
      }
    }
    from = maxOf(from, at - 24)
    val end = source.indexOf('\n', at).let { if (it < 0) source.length else it }
    val to = minOf(end, at + 96)
    val excerpt = source.substring(from, to).replace('\t', ' ')
    return Hit(if (ocr) page + 1 else line, excerpt, at - from, minOf(to, matcher?.end() ?: at + text.length) - from)
  }

  fun hit(file: StorageItem) = hit(sourceText(File(file.path)))

  fun json() = JSONObject().put("text", text).put("type", type.name).put("date", modified.name)
    .put("size", size.name).put("contents", contents).put("pattern", pattern).put("ocr", ocr)
    .put("rules", JSONArray(rules.map { it.json() }))
}

internal fun filters(json: String): Query? = runCatching {
  val row = JSONObject(json)
  Query(
    row.getString("text"), SearchType.valueOf(row.getString("type")), Modified.valueOf(row.getString("date")),
    Size.valueOf(row.getString("size")), row.getBoolean("contents"), row.getBoolean("pattern"), row.optBoolean("ocr"),
    conditions(row.optJSONArray("rules")).onEach { require(it.valid && it.active) },
  )
}.getOrNull()

internal val LocalSearch = staticCompositionLocalOf<((String) -> Unit)?> { null }

@Composable
internal fun SearchAll(text: String, filters: Filters) {
  val open = LocalSearch.current ?: return
  TextButton(modifier = Modifier.crystal(), onClick = {
    val query = Query(text, filters.type, filters.modified, Size.Any, contents = false, pattern = false)
    open(query.json().toString())
  }) { Text(stringResource(R.string.search_everywhere)) }
}

@Composable
internal fun SearchField(value: String, autofocus: Boolean, submit: (() -> Unit)? = null, update: (String) -> Unit) {
  val focus = remember { FocusRequester() }
  val manager = LocalFocusManager.current
  val title = stringResource(R.string.storage_search)
  val colors = MaterialTheme.colorScheme
  val shape = RoundedCornerShape(24.dp)
  val field = if (LocalAqua.current) Modifier.padding(vertical = 4.dp).border(1.dp, colors.outline, shape)
    .background(colors.surface, shape) else Modifier.crystal(shape)
  Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).then(field),
    verticalAlignment = Alignment.CenterVertically) {
    BasicTextField(
      value = value, onValueChange = update,
      modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = title },
      textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
      cursorBrush = SolidColor(colors.primary),
      singleLine = true,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions = KeyboardActions(onSearch = { manager.clearFocus(); submit?.invoke() }),
      decorationBox = { input ->
        Box(Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
          if (value.isEmpty()) Text(title, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
          input()
        }
      },
    )
    if (value.isNotEmpty()) IconButton(onClick = { update("") }) {
      Icon(Icons.Rounded.Close, stringResource(R.string.clear_search))
    }
  }
  if (autofocus) LaunchedEffect(focus) { focus.requestFocus() }
}

@Composable
internal fun Choices(
  query: Query,
  valid: Boolean,
  skips: Map<String, Int>,
  folder: @Composable () -> Unit,
  change: (Query) -> Unit,
) {
  var saved by remember { mutableStateOf(false) }
  var editing by remember { mutableStateOf(false) }
  var across by remember { mutableStateOf(false) }
  var universal by remember { mutableStateOf(false) }
  val scheme = MaterialTheme.colorScheme
  val colors = FilterChipDefaults.filterChipColors(
    selectedContainerColor = scheme.primary.panel(),
    selectedLabelColor = scheme.onPrimary,
  )
  Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    IconButton(modifier = Modifier.crystal(), onClick = { saved = true }) {
      Icon(Icons.Rounded.Bookmarks, stringResource(R.string.search_saved))
    }
    folder()
    IconButton(modifier = Modifier.crystal(), onClick = { across = true }) {
      Icon(Icons.Rounded.Storage, stringResource(R.string.find_drives))
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilterChip(
        selected = false, modifier = Modifier.crystal(RoundedCornerShape(12.dp)),
        onClick = { universal = true }, colors = colors, label = { Text(stringResource(R.string.universal)) },
      )
      FilterChip(
        selected = query.rules.isNotEmpty(), modifier = Modifier.crystal(RoundedCornerShape(12.dp), selected = query.rules.isNotEmpty()),
        onClick = { editing = true }, colors = colors,
        label = { Text(stringResource(R.string.query_rules) + if (query.rules.isEmpty()) "" else " (${query.rules.size})") },
      )
      FilterChip(
        selected = query.contents, modifier = Modifier.crystal(RoundedCornerShape(12.dp), selected = query.contents),
        onClick = { change(query.copy(contents = !query.contents, ocr = false)) },
        colors = colors,
        label = { Text(stringResource(R.string.search_contents)) },
      )
      FilterChip(
        selected = query.ocr, modifier = Modifier.crystal(RoundedCornerShape(12.dp), selected = query.ocr),
        onClick = { change(query.copy(ocr = !query.ocr, contents = false)) },
        colors = colors,
        label = { Text(stringResource(R.string.ocr_search)) },
      )
      FilterChip(
        selected = query.pattern, modifier = Modifier.crystal(RoundedCornerShape(12.dp), selected = query.pattern),
        onClick = { change(query.copy(pattern = !query.pattern)) },
        colors = colors,
        label = { Text(stringResource(R.string.search_pattern)) },
      )
    }
  }
  Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    SearchChoice(SearchType.entries, query.type, { it.label }, R.string.search_all_types) { change(query.copy(type = it)) }
    SearchChoice(Modified.entries, query.modified, { it.label }, R.string.search_any_time) { change(query.copy(modified = it)) }
    SearchChoice(Size.entries, query.size, { it.label }, R.string.storage_any_size) { change(query.copy(size = it)) }
  }
  if (across || universal) Find(query.text, { across = false; universal = false }, universal = universal)
  if (editing) Conditions(query.rules, skips, { editing = false }) {
    change(query.copy(rules = it))
    editing = false
  }
  if (saved) Saved(query, valid, { saved = false }) {
    change(it)
    saved = false
  }
}

@Composable
internal fun summary(query: Query): String {
  val labels = listOfNotNull(
    query.text.takeIf { it.isNotEmpty() },
    if (query.ocr) stringResource(R.string.ocr_search) else null,
    if (query.contents) stringResource(R.string.search_contents) else null,
    if (query.pattern) stringResource(R.string.search_pattern) else null,
    if (query.type != SearchType.Any) stringResource(query.type.label) else null,
    if (query.modified != Modified.Anytime) stringResource(query.modified.label) else null,
    if (query.size != Size.Any) stringResource(query.size.label) else null,
    if (query.rules.isNotEmpty()) labels(query.rules) else null,
  )
  return labels.joinToString(" · ").ifEmpty { stringResource(R.string.search_all_types) }
}

@Composable
private fun Saved(query: Query, valid: Boolean, dismiss: () -> Unit, choose: (Query) -> Unit) {
  val context = LocalContext.current
  val prefs = remember(context) { context.getSharedPreferences("searches", Context.MODE_PRIVATE) }
  var entries by remember(prefs) {
    val json = runCatching { JSONArray(prefs.getString("saved", null) ?: "[]") }.getOrDefault(JSONArray())
    mutableStateOf((0 until json.length()).mapNotNull { i ->
      filters(json.optString(i))
    })
  }
  fun update(values: List<Query>) {
    entries = values
    prefs.edit().putString("saved", JSONArray(values.map { it.json() }).toString()).apply()
  }
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = dismiss,
    title = { Text(stringResource(R.string.search_saved)) },
    text = {
      Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
        if (query !in entries) Text(
          summary(query), modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        for (entry in entries) {
          val label = summary(entry)
          Row(Modifier.fillMaxWidth().clickable { choose(entry) }, verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f).padding(vertical = 12.dp), maxLines = 3, overflow = TextOverflow.Ellipsis)
            IconButton(modifier = Modifier.crystal(), onClick = { update(entries - entry) }) {
              Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.action_delete) + " · " + label)
            }
          }
        }
      }
    },
    confirmButton = {
      ActionButton(
        enabled = query.active && valid && query !in entries && query.text.length <= 4096,
        onClick = { update(listOf(query) + entries); dismiss() },
      ) { Text(stringResource(R.string.editor_save)) }
    },
    dismissButton = {
      TextButton(modifier = Modifier.crystal(), onClick = dismiss) { Text(stringResource(R.string.rename_cancel)) }
    },
  )
}
