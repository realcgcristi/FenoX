package com.local.filemanager.ui.viewer

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabase.NO_LOCALIZED_COLLATORS
import android.database.sqlite.SQLiteDatabase.OPEN_READONLY
import android.os.CancellationSignal
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ScopeButton
import com.local.filemanager.ui.theme.ToolButton
import java.io.File
import kotlinx.coroutines.*

internal fun database(name: String) = name.substringAfterLast('.', "").lowercase() in
  listOf("sqlite", "db", "sqlite3", "db3", "s3db", "gpkg")

private const val perPage = 60
private const val perGroup = 12
private class Table(val name: String, val schema: String)
private class Catalog(val source: SQLiteDatabase, val tables: List<Table>)
private class Columns(val names: List<String>, val total: Int, val rows: List<List<String>>)
private data class Browse(val page: Int = 0, val group: Int = 0, val query: String = "",
  val order: String? = null, val reverse: Boolean = false)

private fun identifier(name: String) = "\"" + name.replace("\"", "\"\"") + "\""

private suspend fun snapshot(source: File, cache: File, ready: (Result<Catalog>) -> Unit) {
  require(source.canonicalFile == source && source.isFile)
  var copy: File? = null
  try {
    val header = ByteArray(20)
    source.inputStream().use { require(it.read(header) == header.size) }
    val wal = File(source.path + "-wal")
    val file = if (header[18].toInt() != 2 && !wal.exists()) source else {
      // a read-only WAL connection can still need a writable shared memory file
      val temp = File.createTempFile("sqlite-", ".db", cache)
      copy = temp
      val job = currentCoroutineContext()
      for (part in listOf(source, wal)) {
        if (!part.exists()) continue
        val out = if (part == source) temp else File(temp.path + "-wal")
        val modified = part.lastModified()
        val size = part.length()
        require(part.canonicalFile == part && part.isFile && size < cache.usableSpace / 2)
        part.inputStream().use { input ->
          out.outputStream().use { output ->
            val block = ByteArray(128 * 1024)
            var remaining = size
            while (remaining > 0) {
              job.ensureActive()
              val count = input.read(block, 0, minOf(remaining, block.size.toLong()).toInt())
              check(count > 0)
              output.write(block, 0, count)
              remaining -= count
            }
          }
        }
        check(part.length() == size && part.lastModified() == modified)
      }
      temp
    }
    // never run Android's default corruption handler on a user's file
    SQLiteDatabase.openDatabase(file.path, null, OPEN_READONLY or NO_LOCALIZED_COLLATORS, { }).use { db ->
      val tables = mutableListOf<Table>()
      db.rawQuery("SELECT name, sql FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' " +
        "AND sql NOT LIKE 'CREATE VIRTUAL%' ORDER BY name COLLATE NOCASE", null).use {
        while (it.moveToNext()) tables.add(Table(it.getString(0), it.getString(1)))
      }
      ready(Result.success(Catalog(db, tables)))
      awaitCancellation()
    }
  } finally {
    copy?.let { db -> for (suffix in listOf("", "-wal", "-shm", "-journal")) File(db.path + suffix).delete() }
  }
}

private fun read(db: SQLiteDatabase, table: Table, state: Browse, signal: CancellationSignal): Columns {
  val target = identifier(table.name)
  val names = mutableListOf<String>()
  db.rawQuery("PRAGMA table_info($target)", null, signal).use {
    while (it.moveToNext()) names.add(it.getString(1))
  }
  val columns = names.drop(state.group * perGroup).take(perGroup)
  require(columns.isNotEmpty())
  val sql = columns.joinToString { name ->
    val col = identifier(name)
    "CASE typeof($col) WHEN 'blob' THEN 'BLOB (' || length($col) || ' B)' WHEN 'null' THEN 'NULL' " +
      "ELSE substr(CAST($col AS TEXT),1,512) END"
  }
  val filter = if (state.query.isBlank()) "" else columns.joinToString(" OR ", " WHERE ") { name ->
    val col = identifier(name)
    "(typeof($col)!='blob' AND instr(lower(CAST($col AS TEXT)),lower(?))>0)"
  }
  val args = if (filter.isEmpty()) null else Array(columns.size) { state.query }
  val sort = state.order?.takeIf { it in columns }?.let {
    " ORDER BY " + identifier(it) + if (state.reverse) " DESC" else " ASC"
  }.orEmpty()
  val query = "SELECT $sql FROM $target$filter$sort LIMIT ${perPage + 1} OFFSET ${state.page.toLong() * perPage}"
  val rows = mutableListOf<List<String>>()
  db.rawQuery(query, args, signal).use { cursor ->
    while (cursor.moveToNext()) rows.add(List(columns.size) { cursor.getString(it).orEmpty() })
  }
  return Columns(columns, names.size, rows)
}

@Composable
internal fun Database(file: File, close: () -> Unit) {
  val cache = LocalContext.current.cacheDir
  var revision by remember { mutableIntStateOf(0) }
  var selected by rememberSaveable(file.path) { mutableStateOf<String?>(null) }
  val result by key(file, revision) {
    produceState<Result<Catalog>?>(null) {
      withContext(Dispatchers.IO) {
        try {
          snapshot(file, cache) { value = it }
        } catch (e: Exception) {
          ensureActive()
          value = Result.failure(e)
        }
      }
    }
  }
  var sql by remember { mutableStateOf(false) }
  fun back() {
    if (selected == null) close() else selected = null
  }
  Inspect(selected ?: file.name, stringResource(R.string.drive_read_only) + " · " +
    (if (selected == null) stringResource(R.string.sqlite_tables) else file.name), ::back, { revision++ }) {
    Inspection(result) { catalog ->
      val table = catalog.tables.firstOrNull { it.name == selected }
      when {
        table != null -> {
          if (sql) SqlTool(file, table.name, catalog.source) { sql = false }
          com.local.filemanager.ui.theme.PearlButton({ sql = true }) { Text("SQL · CSV") }
          Records(catalog.source, table)
        }
        catalog.tables.isEmpty() -> Text(stringResource(R.string.sqlite_empty), Modifier.padding(14.dp))
        else -> LazyColumn {
          items(catalog.tables, key = { it.name }) { item ->
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { selected = item.name }.padding(14.dp)) {
              Text(item.name, style = MaterialTheme.typography.titleMedium)
              Text(item.schema, style = MaterialTheme.typography.bodySmall, maxLines = 2,
                color = MaterialTheme.colorScheme.onSurfaceVariant, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Records(source: SQLiteDatabase, table: Table) {
  var schema by remember { mutableStateOf(false) }
  var state by remember(table) { mutableStateOf(Browse()) }
  val result by key(source, table, state) {
    produceState<Result<Columns>?>(null) {
      if (state.query.isNotEmpty()) delay(250)
      val current = state
      value = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { continuation ->
          val signal = CancellationSignal()
          continuation.invokeOnCancellation { signal.cancel() }
          continuation.resumeWith(Result.success(runCatching { read(source, table, current, signal) }))
        }
      }
    }
  }
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    OutlinedTextField(state.query, { state = state.copy(query = it, page = 0) }, Modifier.weight(1f),
      singleLine = true, enabled = !schema, label = { Text(stringResource(R.string.search)) })
    ScopeButton(schema, { schema = !schema }, { Text(stringResource(R.string.sqlite_schema)) })
  }
  if (schema) {
    SelectionContainer {
      Text(table.schema, Modifier.verticalScroll(rememberScrollState()).padding(14.dp), fontFamily = FontFamily.Monospace)
    }
    return
  }
  Inspection(result) { data ->
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
      ToolButton({ state = state.copy(page = state.page - 1) }, enabled = state.page > 0) {
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.player_previous))
      }
      val start = state.page * perPage
      Text(if (data.rows.isEmpty()) stringResource(R.string.sqlite_empty) else "${start + 1}…${start + minOf(data.rows.size, perPage)}")
      ToolButton({ state = state.copy(page = state.page + 1) }, enabled = data.rows.size > perPage) {
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.player_next))
      }
      if (data.total > perGroup) for (group in 0..(data.total - 1) / perGroup) {
        ScopeButton(group == state.group, { state = Browse(group = group, query = state.query) },
          { Text("${group * perGroup + 1}…${minOf(data.total, (group + 1) * perGroup)}") })
      }
    }
    val widths = remember(data) { data.names.mapIndexed { i, name ->
      (maxOf(name.length + 2, data.rows.maxOfOrNull { it[i].length } ?: 0).coerceIn(8, 29) * 9 + 22).dp
    } }
    Column(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
      Row(Modifier.background(colors.primaryContainer)) {
        data.names.forEachIndexed { index, name ->
          val arrow = if (name != state.order) "" else if (state.reverse) " ↓" else " ↑"
          Text(name + arrow, Modifier.width(widths[index]).clickable {
            state = state.copy(order = name, reverse = name == state.order && !state.reverse, page = 0)
          }.padding(10.dp), style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
      }
      SelectionContainer {
        LazyColumn {
          itemsIndexed(data.rows.take(perPage)) { index, cells ->
            Row(Modifier.background(if (index % 2 == 0) colors.surface else colors.surfaceContainerHigh)) {
              for ((i, cell) in cells.withIndex()) Text(cell, Modifier.width(widths[i]).padding(10.dp),
                maxLines = 6, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
          }
        }
      }
    }
  }
}
