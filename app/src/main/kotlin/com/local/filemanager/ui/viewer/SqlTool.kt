package com.local.filemanager.ui.viewer

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*
import com.local.filemanager.ui.browser.*
import com.local.filemanager.transfer.version
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabase.NO_LOCALIZED_COLLATORS
import android.database.sqlite.SQLiteDatabase.OPEN_READWRITE
import com.local.filemanager.transfer.TransferService

private fun Cursor.cell(i: Int) = when (getType(i)) {
  Cursor.FIELD_TYPE_NULL -> "NULL"
  Cursor.FIELD_TYPE_BLOB -> "BLOB"
  else -> getString(i)
}

private suspend fun SQLiteDatabase.queryRows(sql: String, export: File?): List<String> {
  val query = sql.trim().removeSuffix(";")
  require(query.startsWith("SELECT", true) && ';' !in query)
  val result = mutableListOf<String>()
  val writer = export?.bufferedWriter()
  try {
    rawQuery("SELECT * FROM ($query)" + if (export == null) " LIMIT 150" else "", null).use { rows ->
      val names = rows.columnNames.toList()
      result += names.joinToString("  ·  ")
      writer?.appendLine(names.joinToString(",") { csv(it) })
      while (rows.moveToNext()) {
        currentCoroutineContext().ensureActive()
        val values = names.indices.map { rows.cell(it) }
        if (writer != null) writer.appendLine(values.joinToString(",") { csv(it) })
        else result += values.joinToString("  ·  ") { it.take(160) }.take(2048)
      }
    }
  } finally { writer?.close() }
  return result
}

private fun String.quoted() = "\"" + replace("\"", "\"\"") + "\""

internal suspend fun sqliteEdit(repo: FileRepository, file: File, table: String, column: String, key: Long, value: String, id: String): File {
  val parts = listOf("-wal", "-journal").associateWith { version(File(file.path + it)) }
  fun valid() = version(file) == id && file.ordinary(repo.root) && !TransferService.inUse(file.path) &&
    parts.all { (suffix, token) -> version(File(file.path + suffix)) == token }
  return repo.mediaCopy(file.parentFile!!, file.name, ::valid) { stage ->
    val ephemeral = listOf("-wal", "-journal", "-shm").map { File(stage.path + it) }
    check(ephemeral.none { it.exists() })
    try {
      for (suffix in listOf("") + parts.filterValues { it != null }.keys) {
        val src = File(file.path + suffix)
        val dst = File(stage.path + suffix)
        check(src.isFile && src.ordinary(repo.root) && (dst == stage || dst.createNewFile()))
        src.inputStream().use { input -> dst.outputStream().use { input.copyTo(it) } }
      }
      check(valid())
      SQLiteDatabase.openDatabase(stage.path, null, OPEN_READWRITE or NO_LOCALIZED_COLLATORS, {}).use { db ->
        db.disableWriteAheadLogging()
        db.rawQuery("PRAGMA journal_mode=DELETE", null).use { check(it.moveToFirst() && it.getString(0).equals("delete", true)) }
        val fields = mutableSetOf<String>()
        db.rawQuery("PRAGMA table_info(" + table.quoted() + ")", null).use {
          while (it.moveToNext()) fields.add(it.getString(1))
        }
        check(column in fields && fields.none { it.equals("_rowid_", true) })
        val target = table.quoted()
        val statement = "UPDATE $target SET " + column.quoted() + " = ? WHERE _rowid_ = ?"
        db.beginTransaction()
        try {
          db.compileStatement(statement).use {
            it.bindString(1, value)
            it.bindLong(2, key)
            check(it.executeUpdateDelete() == 1)
          }
          db.rawQuery("PRAGMA quick_check(1)", null).use { check(it.moveToFirst() && it.getString(0) == "ok") }
          db.setTransactionSuccessful()
        } finally { db.endTransaction() }
      }
      check(File(stage.path + "-wal").length() == 0L)
    } finally { ephemeral.forEach { it.delete() } }
  }
}

@Composable
internal fun SqlTool(file: File, table: String, source: SQLiteDatabase, close: () -> Unit) {
  val context = LocalContext.current
  val repo = remember { FileRepository(context) }
  var query by remember { mutableStateOf("SELECT _rowid_, * FROM " + table.quoted()) }
  var id by remember { mutableStateOf("") }
  var column by remember { mutableStateOf("") }
  var text by remember { mutableStateOf("") }
  var editing by remember { mutableStateOf(false) }
  var preview by remember { mutableStateOf(emptyList<String>()) }
  var saved by remember { mutableStateOf<File?>(null) }
  val token by produceState<String?>(null, file) { value = withContext(Dispatchers.IO) { version(file) } }
  Workshop(R.string.sqlite_open, close) { work ->
    val output = saved
    if (output != null) {
      Detail(output.path)
      com.local.filemanager.ui.browser.SheetDone(close)
    } else {
      Detail(table)
      if (!editing) {
        EntryField(query, { query = it; preview = emptyList() }, Modifier.fillMaxWidth().heightIn(max = 180.dp), label = { Text("SQL") })
        Run(R.string.save_query, query.isNotBlank()) {
          work.run({ source.queryRows(query, null) }) { preview = it }
        }
        if (preview.isNotEmpty()) {
          ReviewRows(preview)
          BorderButton({
            work.run({
              repo.mediaCopy(file.parentFile!!, file.nameWithoutExtension + ".csv", { version(file) == token }) {
                source.queryRows(query, it)
              }
            }) { saved = it }
          }, Modifier.fillMaxWidth()) { Text("CSV") }
        }
      } else {
        EntryField(id, { id = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("rowid") })
        ShortField(R.string.field, column) { column = it }
        ShortField(R.string.editor_replacement, text) { text = it }
        Run(R.string.editor_copy, id.toLongOrNull() != null && column.isNotBlank() && token != null) {
          work.run({ sqliteEdit(repo, file, table, column, id.toLong(), text, requireNotNull(token)) }) { saved = it }
        }
      }
      Choice(R.string.editor_replace, editing) { editing = it }
    }
  }
}
