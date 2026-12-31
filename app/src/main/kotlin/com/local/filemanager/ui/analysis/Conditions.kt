package com.local.filemanager.ui.analysis

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.StorageItem
import com.local.filemanager.data.Tag
import com.local.filemanager.data.Tags
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.browser.folderLabel
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.PearlButton
import com.local.filemanager.ui.theme.ScopeButton
import com.local.filemanager.ui.theme.ToolButton
import com.local.filemanager.ui.theme.WindowPrompt
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class Condition(
  val tags: Set<String> = emptySet(),
  val extensions: String = "",
  val inside: String = "",
  val outside: Set<String> = emptySet(),
  val added: Boolean = false,
  val month: Boolean = false,
  val start: String = "",
  val end: String = "",
) {
  val types = extensions.split(',').mapNotNullTo(mutableSetOf()) {
    it.trim().removePrefix(".").lowercase().takeIf(String::isNotEmpty)
  }
  val dated = month || start.isNotBlank() || end.isNotBlank()
  val active = dated || tags.isNotEmpty() || types.isNotEmpty() || inside.isNotEmpty() || outside.isNotEmpty()
  val valid = (extensions.isBlank() || types.isNotEmpty() && types.none { it.any { c -> c == '/' || c == '.' } }) &&
    runCatching { range() }.isSuccess

  fun range(): LongRange {
    val zone = ZoneId.systemDefault()
    val first = if (month) LocalDate.now(zone).withDayOfMonth(1) else date(start)
    val next = if (month) first?.plusMonths(1) else date(end)?.plusDays(1)
    val min = first?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: Long.MIN_VALUE
    val max = next?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()?.minus(1) ?: Long.MAX_VALUE
    require(min <= max)
    return min..max
  }

  private fun date(value: String): LocalDate? {
    if (value.isBlank()) return null
    require(value.length == 10)
    return LocalDate.parse(value)
  }

  fun json() = JSONObject().put("tags", JSONArray(tags)).put("extensions", extensions)
    .put("inside", inside).put("outside", JSONArray(outside)).put("added", added).put("month", month)
    .put("start", start).put("end", end)
}

internal fun List<Condition>.encoded(): String = JSONArray(map { it.json() }).toString()

internal fun conditions(rows: JSONArray?): List<Condition> {
  if (rows == null) return emptyList()
  fun JSONArray.strings() = (0 until length()).mapTo(linkedSetOf()) { getString(it) }
  require(rows.length() <= 12)
  return List(rows.length()) {
    val row = rows.getJSONObject(it)
    Condition(row.getJSONArray("tags").strings(), row.getString("extensions"), row.getString("inside"),
      row.getJSONArray("outside").strings(), row.getBoolean("added"), row.getBoolean("month"),
      row.getString("start"), row.getString("end"))
  }
}

internal class Constraints(groups: List<Condition>, tags: List<Tag>) {
  private val ranges = groups.map { it.range() }
  private val clauses = groups.mapIndexed { index, rule ->
    val required = rule.tags.map { id -> tags.find { it.id == id }?.paths.orEmpty() }
    val inside = if (rule.inside.isEmpty()) "" else rule.inside + "/"
    val excludes = rule.outside.map { it + "/" }
    val dates = ranges[index]
    val test: (StorageItem) -> Boolean = test@{ file ->
      if (rule.types.isNotEmpty() && (file.folder || file.name.substringAfterLast('.', "").lowercase() !in rule.types))
        return@test false
      val path = file.path
      if (inside.isNotEmpty() && !path.startsWith(inside)) return@test false
      if (path in rule.outside || excludes.any { path.startsWith(it) }) return@test false
      if (required.any { path !in it }) return@test false
      if (!rule.dated) return@test true
      val time = if (rule.added) additions?.get(path) ?: return@test false else file.modified
      time in dates
    }
    test
  }
  private val windows = ranges.filterIndexed { index, _ -> groups[index].added && groups[index].dated }
  private var additions: Map<String, Long>? = null
  var unavailable = false
    private set

  suspend fun prepare(context: Context) {
    if (windows.isEmpty() || additions != null) return
    additions = withContext(Dispatchers.IO) {
      val dates = hashMapOf<String, Long>()
      val from = windows.minOf { it.first }.coerceAtLeast(1000L) / 1000
      val to = windows.maxOf { it.last } / 1000
      try {
        context.contentResolver.query(
          MediaStore.Files.getContentUri("external"), arrayOf(FileColumns.DATA, FileColumns.DATE_ADDED),
          "${FileColumns.DATE_ADDED} BETWEEN ? AND ?", arrayOf(from.toString(), to.toString()), null,
        )?.use { cursor ->
          while (cursor.moveToNext()) {
            ensureActive()
            val path = cursor.getString(0) ?: continue
            val time = cursor.getLong(1) * 1000L
            if (windows.any { time in it }) dates[path] = time
          }
        } ?: run { unavailable = true }
      } catch (_: RuntimeException) {
        ensureActive()
        unavailable = true
      }
      dates
    }
  }

  fun accepts(file: StorageItem) = clauses.isEmpty() || clauses.any { it(file) }
}

@Composable
internal fun labels(groups: List<Condition>): String {
  val tags by Tags.get(LocalContext.current).all.collectAsStateWithLifecycle()
  val results = ArrayList<String>()
  for (group in groups) {
    val names = ArrayList<String>()
    if (group.types.isNotEmpty()) names += group.types.joinToString(", ") { "*.$it" }
    for (id in group.tags) names += tags.find { it.id == id }?.name ?: stringResource(R.string.query_missing)
    if (group.inside.isNotEmpty()) names += stringResource(R.string.query_inside) + " " + File(group.inside).name
    for (path in group.outside) names += stringResource(R.string.query_outside) + " " + File(path).name
    if (group.dated) {
      val dates = if (group.month) stringResource(R.string.query_month)
      else listOfNotNull(
        group.start.takeIf { it.isNotBlank() }?.let { stringResource(R.string.query_start) + " " + it },
        group.end.takeIf { it.isNotBlank() }?.let { stringResource(R.string.query_end) + " " + it },
      ).joinToString(" ")
      names += stringResource(if (group.added) R.string.query_added else R.string.properties_modified) + " · " + dates
    }
    val label = names.joinToString(" · ")
    results += if (groups.size > 1) "($label)" else label
  }
  return results.joinToString(" " + stringResource(R.string.query_or) + " ")
}

@Composable
internal fun Conditions(
  current: List<Condition>,
  skips: Map<String, Int>,
  close: () -> Unit,
  save: (List<Condition>) -> Unit,
) {
  val tags by Tags.get(LocalContext.current).all.collectAsStateWithLifecycle()
  var encoded by rememberSaveable { mutableStateOf(current.ifEmpty { listOf(Condition()) }.encoded()) }
  val groups = remember(encoded) { conditions(JSONArray(encoded)) }
  var index by rememberSaveable { mutableIntStateOf(0) }
  val group = groups[index]
  var picker by rememberSaveable { mutableStateOf<Boolean?>(null) }
  var details by rememberSaveable { mutableStateOf(false) }
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  fun update(rule: Condition) {
    encoded = groups.toMutableList().apply { set(index, rule) }.encoded()
  }
  WindowPrompt(
    onDismissRequest = close,
    modifier = Modifier.popup(AlertDialogDefaults.shape), containerColor = AlertDialogDefaults.containerColor.panel(),
    title = { Text(stringResource(R.string.query_rules)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in groups.indices) {
              ScopeButton(i == index, { index = i }, label = { Text((i + 1).toString()) })
            }
            if (groups.size < 12) PearlButton({
              encoded = (groups + Condition()).encoded()
              index = groups.size
            }, Modifier.crystal(), enabled = groups.all { it.active && it.valid }) { Text(stringResource(R.string.query_any)) }
          }
          ToolButton({
            val other = groups.filterIndexed { i, _ -> i != index }.ifEmpty { listOf(Condition()) }
            encoded = other.encoded()
            index = index.coerceAtMost(other.lastIndex)
          }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.archive_clear)) }
        }
        Text(stringResource(R.string.query_all), style = type.titleSmall)
        EntryField(group.extensions, { if (it.length <= 255) update(group.copy(extensions = it)) },
          Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.rule_extension)) },
          supportingText = { Text(stringResource(R.string.query_types)) },
          isError = group.extensions.isNotBlank() && (group.types.isEmpty() || group.types.any { '/' in it || '.' in it }))
        Text(stringResource(R.string.tags), style = type.labelLarge)
        if (tags.isEmpty()) Text(stringResource(R.string.tag_hint), style = type.bodySmall)
        if (tags.isNotEmpty() || group.tags.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          for (id in group.tags + tags.map { it.id }) {
            val label = tags.find { it.id == id }?.name ?: stringResource(R.string.query_missing)
            val chosen = id in group.tags
            ScopeButton(chosen, { update(group.copy(tags = if (chosen) group.tags - id else group.tags + id)) },
              label = { Text(label) })
          }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ScopeButton(!group.added, { update(group.copy(added = false)) },
            label = { Text(stringResource(R.string.properties_modified)) })
          ScopeButton(group.added, { update(group.copy(added = true)) },
            label = { Text(stringResource(R.string.query_added)) })
        }
        if (group.added) Text(stringResource(R.string.query_added_hint), style = type.bodySmall)
        ScopeButton(group.month, { update(group.copy(month = !group.month)) },
          label = { Text(stringResource(R.string.query_month)) })
        if (!group.month) {
          val valid = runCatching { group.range() }.isSuccess
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EntryField(group.start, { if (it.length <= 10) update(group.copy(start = it)) }, Modifier.weight(1f),
              label = { Text(stringResource(R.string.query_start)) }, singleLine = true, isError = !valid,
              textStyle = type.bodySmall)
            EntryField(group.end, { if (it.length <= 10) update(group.copy(end = it)) }, Modifier.weight(1f),
              label = { Text(stringResource(R.string.query_end)) }, singleLine = true, isError = !valid,
              textStyle = type.bodySmall)
          }
          Text(stringResource(R.string.query_dates), style = type.bodySmall,
            color = if (valid) colors.onSurfaceVariant else colors.error)
        }
        for (exclude in listOf(false, true)) {
          PearlButton({ picker = exclude }, Modifier.fillMaxWidth().crystal()) {
            Icon(Icons.Rounded.FolderOpen, null)
            Text(stringResource(if (exclude) R.string.query_outside else R.string.query_inside), Modifier.padding(start = 8.dp))
          }
          val paths = if (exclude) group.outside else setOf(group.inside).filter { it.isNotBlank() }
          for (path in paths) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(folderLabel(File(path)), Modifier.weight(1f), style = type.bodySmall, maxLines = 2,
              overflow = TextOverflow.MiddleEllipsis)
            ToolButton({ update(if (exclude) group.copy(outside = group.outside - path) else group.copy(inside = "")) }) {
              Icon(Icons.Rounded.Close, stringResource(R.string.archive_clear) + " · " + path)
            }
          }
        }
        if (skips.isNotEmpty()) {
          HorizontalDivider()
          PearlButton({ details = !details }) { Text(stringResource(R.string.query_skipped) + " (${skips.size})") }
          if (details) for ((path, reason) in skips) {
            Text(path, style = type.bodySmall)
            Text(stringResource(reason), style = type.labelSmall, color = colors.onSurfaceVariant)
          }
        }
      }
    },
    dismissButton = { PearlButton(close) { Text(stringResource(R.string.rename_cancel)) } },
    confirmButton = {
      ActionButton({ save(groups.filter { it.active }) }, enabled = groups.all { it.valid }) {
        Text(stringResource(R.string.review_done))
      }
    },
  )
  picker?.let { exclude ->
    Destination(group.inside.ifEmpty { Environment.getExternalStorageDirectory().path }, { picker = null }, source = true) {
      update(if (exclude) group.copy(outside = group.outside + it) else group.copy(inside = it))
      picker = null
    }
  }
}
