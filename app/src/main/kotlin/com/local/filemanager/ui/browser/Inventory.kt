package com.local.filemanager.ui.browser

import android.content.Context
import android.net.Uri
import android.text.TextUtils.htmlEncode
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.viewer.calculate
import java.io.File
import java.time.Instant
import kotlinx.coroutines.*

internal suspend fun inventory(
  app: Context, uri: Uri, entries: List<FileEntry>, nested: Boolean, checksums: Boolean,
) {
  val job = currentCoroutineContext()
  val partial = app.getString(R.string.folder_partial)
  val rows = linkedMapOf<String, FileEntry>()
  var skipped = false
  for (entry in entries) {
    job.ensureActive()
    rows[entry.path] = entry
    if (!entry.isDirectory || !nested) continue
    val root = File(entry.path)
    if (root.canonicalFile != root || !root.isDirectory || FileOperations.staging(root.path) || Trash.reserved(root.path)) {
      skipped = true
      continue
    }
    try {
      val (files, incomplete, reasons) = scan(root, false, { AnalysisCategory.Others }) {}
      if (incomplete || reasons.isNotEmpty()) skipped = true
      for (item in files) rows[item.path] = item.entry()
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { skipped = true }
  }
  val target = app.contentResolver
  val document = runCatching { android.provider.DocumentsContract.getDocumentId(uri) }.getOrNull()
  val local = if (uri.authority == "com.android.externalstorage.documents" && document?.startsWith("primary:") == true)
    File(FileRepository(app).root, document.substringAfter(':')).path else null
  requireNotNull(target.openOutputStream(uri, "wt")).bufferedWriter().use { out ->
    app.resources.openRawResource(R.raw.inventory5).bufferedReader().use { out.appendLine(it.readText()) }
    for (row in rows.values) {
      job.ensureActive()
      if (row.path == local) continue
      val path = htmlEncode(row.path) + if (row.isDirectory) "/" else ""
      val date = Instant.ofEpochMilli(row.lastModified)
      val bytes = if (row.isDirectory) "" else row.sizeBytes.toString()
      val hash = if (row.isDirectory || !checksums) "" else try {
        val file = File(row.path)
        check(file.canonicalFile == file && file.length() == row.sizeBytes && file.lastModified() / 1000 == row.lastModified / 1000)
        calculate(file, listOf("SHA-256")) {}.getValue("SHA-256")
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { skipped = true; htmlEncode(app.getString(R.string.folder_unchecked)) }
      out.appendLine("<tr><td>$path<td>$bytes<td>$date<td>$hash")
    }
    out.appendLine("</tbody></table>")
    if (skipped) out.appendLine("<p>" + htmlEncode(partial) + "</p>")
  }
}
