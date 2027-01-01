package com.local.filemanager.ui.viewer

import android.util.JsonReader
import android.util.JsonToken
import android.util.Xml
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ScopeButton
import java.io.StringReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser

private data class Cell(val key: String, val value: String, val depth: Int, val next: Int)
private class Structure(val nodes: List<Cell>? = null, val rows: List<List<String>>? = null)

private fun tree(text: String): List<Cell> = JsonReader(StringReader(text)).use { input ->
  val nodes = ArrayList<Cell>()
  fun read(key: String, depth: Int) {
    require(depth <= 32 && nodes.size < 5000)
    val index = nodes.size
    val token = input.peek()
    nodes.add(Cell(key, "", depth, index + 1))
    val value = when (token) {
      JsonToken.BEGIN_ARRAY, JsonToken.BEGIN_OBJECT -> {
        val array = token == JsonToken.BEGIN_ARRAY
        if (array) input.beginArray() else input.beginObject()
        var count = 0
        while (input.hasNext()) {
          read(if (array) "[$count]" else JSONObject.quote(input.nextName()), depth + 1)
          count++
        }
        if (array) input.endArray() else input.endObject()
        if (array) "[ $count ]" else "{ $count }"
      }
      JsonToken.STRING -> JSONObject.quote(input.nextString())
      JsonToken.NUMBER -> input.nextString()
      JsonToken.BOOLEAN -> input.nextBoolean().toString()
      JsonToken.NULL -> { input.nextNull(); "null" }
      else -> error("json")
    }
    nodes[index] = Cell(key, value, depth, nodes.size)
  }
  read("", 0)
  require(input.peek() == JsonToken.END_DOCUMENT)
  nodes
}

private fun xml(text: String): List<Cell> {
  require(!text.contains("<!DOCTYPE", ignoreCase = true))
  val input = Xml.newPullParser()
  input.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
  input.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
  input.setInput(StringReader(text))
  val nodes = ArrayList<Cell>()
  val stack = ArrayDeque<Int>()
  fun leaf(name: String, value: String) {
    require(nodes.size < 5000 && stack.size <= 32)
    nodes.add(Cell(name, value, stack.size, nodes.size + 1))
  }
  while (true) {
    when (input.next()) {
      XmlPullParser.START_TAG -> {
        val index = nodes.size
        leaf("<${input.name}>", "")
        stack.addLast(index)
        for (i in 0 until input.attributeCount) leaf("@" + input.getAttributeName(i), input.getAttributeValue(i))
      }
      XmlPullParser.TEXT -> if (!input.isWhitespace && stack.isNotEmpty()) leaf("", input.text)
      XmlPullParser.END_TAG -> {
        val index = stack.removeLast()
        val tag = nodes[index]
        val only = if (nodes.size == index + 2 && nodes.last().key.isEmpty()) nodes.removeAt(index + 1) else null
        nodes[index] = tag.copy(value = only?.value.orEmpty(), next = nodes.size)
      }
      XmlPullParser.END_DOCUMENT -> break
    }
  }
  require(stack.isEmpty() && nodes.isNotEmpty())
  return nodes
}

internal fun table(text: String, separator: Char, partial: Boolean, limit: Int = Int.MAX_VALUE): List<List<String>> {
  val rows = mutableListOf<List<String>>()
  var row = mutableListOf<String>()
  val field = StringBuilder()
  fun add() {
    require(row.size < 64)
    row.add(field.toString())
    field.setLength(0)
  }
  var quoted = false
  var i = 0
  while (i < text.length) {
    val c = text[i++]
    when {
      quoted && c == '"' && text.getOrNull(i) == '"' -> { field.append('"'); i++ }
      quoted && c == '"' -> quoted = false
      quoted -> field.append(c)
      c == '"' && field.isEmpty() -> quoted = true
      c == separator -> add()
      c == '\n' || c == '\r' -> {
        if (c == '\r' && text.getOrNull(i) == '\n') i++
        add()
        require(rows.size < limit)
        rows.add(row)
        row = mutableListOf()
      }
      else -> field.append(c)
    }
  }
  require(!quoted || partial)
  if (!quoted && !partial && (field.isNotEmpty() || row.isNotEmpty() || text.endsWith('"'))) {
    add()
    rows.add(row)
  }
  require(rows.isNotEmpty())
  return rows
}

@Composable
internal fun Structured(name: String, text: String, partial: Boolean, raw: @Composable () -> Unit) {
  val type = name.substringAfterLast('.').lowercase()
  val hierarchical = type in listOf("json", "xml", "svg", "xhtml")
  if (!hierarchical && type !in listOf("csv", "tsv") || hierarchical && partial) {
    raw()
    return
  }
  val parsed by key(text, type, partial) {
    produceState<Result<Structure>?>(null) {
      value = withContext(Dispatchers.Default) {
        runCatching {
          if (hierarchical) Structure(nodes = if (type == "json") tree(text) else xml(text))
          else Structure(rows = table(text, if (type == "csv") ',' else '\t', partial))
        }
      }
    }
  }
  val result = parsed?.getOrNull()
  if (parsed == null) return
  if (result == null) {
    raw()
    return
  }
  var source by rememberSaveable(name) { mutableStateOf(false) }
  Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      ScopeButton(!source, { source = false }, { Text(stringResource(if (hierarchical) R.string.preview_tree else R.string.preview_table)) })
      ScopeButton(source, { source = true }, { Text(stringResource(R.string.preview_raw)) })
    }
    when {
      source -> raw()
      result.rows != null -> Grid(result.rows)
      result.nodes != null -> Branches(result.nodes)
    }
  }
}

@Composable
private fun Grid(rows: List<List<String>>) {
  val colors = MaterialTheme.colorScheme
  val widths = remember(rows) { List(rows.maxOf { it.size }) { col ->
    (rows.maxOf { it.getOrNull(col)?.length ?: 0 }.coerceIn(8, 24) * 9 + 20).dp
  } }
  SelectionContainer {
    Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
      LazyColumn {
        itemsIndexed(rows) { index, cells ->
          val tint = when {
            index == 0 -> colors.primaryContainer
            index % 2 == 0 -> colors.surfaceContainerHigh
            else -> colors.surface
          }
          Row(Modifier.background(tint), verticalAlignment = Alignment.CenterVertically) {
            Text((index + 1).toString(), Modifier.width(44.dp).padding(6.dp), style = MaterialTheme.typography.labelSmall,
              color = if (index == 0) colors.onPrimaryContainer else colors.onSurfaceVariant)
            for ((col, width) in widths.withIndex()) Text(cells.getOrNull(col).orEmpty(), Modifier.width(width).padding(9.dp),
              style = if (index == 0) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
              color = if (index == 0) colors.onPrimaryContainer else colors.onSurface,
              maxLines = 5, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}

@Composable
private fun Branches(nodes: List<Cell>) {
  val open = remember(nodes) { mutableStateMapOf(0 to true) }
  var query by remember(nodes) { mutableStateOf("") }
  val matches = remember(nodes, query) {
    if (query.isBlank()) null else {
      val include = BooleanArray(nodes.size)
      for (i in nodes.indices.reversed()) {
        val node = nodes[i]
        include[i] = node.key.contains(query, true) || node.value.contains(query, true) || (i + 1 until node.next).any { include[it] }
      }
      include
    }
  }
  val visible by remember(nodes, matches) { derivedStateOf {
    buildList {
      var i = 0
      while (i < nodes.size) {
        if (matches == null || matches[i]) add(i)
        i = if (matches != null || open[i] == true) i + 1 else nodes[i].next
      }
    }
  } }
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
      label = { Text(stringResource(R.string.search)) })
    val expanded = open.size > 1
    ScopeButton(expanded, {
      open.clear()
      if (expanded) open[0] = true else for (i in nodes.indices) if (nodes[i].next > i + 1) open[i] = true
    }, { Text(stringResource(if (expanded) R.string.preview_collapse else R.string.editor_unfold)) }, enabled = matches == null)
  }
  if (visible.isEmpty()) Text(stringResource(R.string.search_no_match), Modifier.padding(12.dp))
  LazyColumn(Modifier.fillMaxSize()) {
    itemsIndexed(visible, key = { _, i -> i }) { _, index ->
      val item = nodes[index]
      val expanded = matches != null || open[index] == true
      val parent = item.next > index + 1
      val action = if (parent && matches == null) Modifier.clickable(role = Role.Button) {
        if (expanded) open.remove(index) else open[index] = true
      } else Modifier
      Row(Modifier.fillMaxWidth().then(action).heightIn(min = if (parent) 48.dp else 36.dp)
        .padding(start = (item.depth.coerceAtMost(10) * 12 + 8).dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (parent) Icon(if (expanded) Icons.Rounded.ExpandMore else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
          stringResource(if (expanded) R.string.preview_collapse else R.string.preview_expand), Modifier.size(26.dp))
        else Spacer(Modifier.width(26.dp))
        if (item.key.isNotEmpty()) Text(item.key, Modifier.weight(.42f).padding(end = 8.dp), color = colors.primary,
          maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        Box(Modifier.weight(.58f)) {
          SelectionContainer { Text(item.value, color = colors.onSurface, maxLines = 6, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium) }
        }
      }
    }
  }
}
