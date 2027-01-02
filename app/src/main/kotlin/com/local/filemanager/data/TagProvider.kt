package com.local.filemanager.data

import android.database.MatrixCursor
import android.graphics.Point
import android.os.Build
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract as Documents
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import com.local.filemanager.R
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

internal const val pickerLimit = 200

internal fun <T> pickerMatches(rows: Sequence<T>, query: String, name: (T) -> String): List<T> {
  fun rank(item: T): Int {
    val value = name(item)
    return when {
      value.equals(query, true) -> 0
      value.startsWith(query, true) -> 1
      else -> 2
    }
  }
  val order = compareBy<T> { rank(it) }.thenBy(String.CASE_INSENSITIVE_ORDER, name)
  val best = java.util.PriorityQueue(pickerLimit, order.reversed())
  for (row in rows) {
    if (!name(row).contains(query, true)) continue
    if (best.size == pickerLimit) {
      if (order.compare(row, best.peek()) >= 0) continue
      best.poll()
    }
    best.add(row)
  }
  return best.sortedWith(order)
}

class TagProvider : DocumentsProvider() {
  private val app get() = checkNotNull(context)
  private val authority get() = app.packageName + ".tags"
  private val store get() = Tags.get(app)

  override fun onCreate() = true

  private fun folders(): List<Tag> {
    val access = FileRepository(app).hasStorageAccess()
    val tags = if (access) store.all.value.filter { it.picker != null } else emptyList()
    val snapshots = Picker.folders(app)
    val active by lazy { ConnectedPlaces.all(app).filter { it.pinned }.mapTo(hashSetOf()) { "offline:" + it.snapshot } }
    return tags + snapshots.filter { if (it.id.startsWith("offline:")) it.id in active else access }
  }

  override fun queryRoots(projection: Array<out String>?): MatrixCursor {
    val cursor = MatrixCursor(projection ?: roots)
    cursor.setNotificationUri(app.contentResolver, Documents.buildRootsUri(authority))
    val exposed = folders()
    if (exposed.isNotEmpty()) cursor.addRow(cursor.columnNames.map { column ->
      when (column) {
        Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID -> ROOT
        Root.COLUMN_ICON -> R.mipmap.ic_launcher
        Root.COLUMN_TITLE -> app.getString(R.string.app_name)
        Root.COLUMN_SUMMARY -> exposed.take(3).joinToString(" · ") { it.name }
        Root.COLUMN_MIME_TYPES -> "*/*"
        Root.COLUMN_FLAGS -> Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_SEARCH
        else -> null
      }
    })
    return cursor
  }

  private fun MatrixCursor.document(id: String, name: String, stat: StructStat? = null) {
    val type = if (stat == null) Document.MIME_TYPE_DIR else {
      FileSharing.mimeTypeFor(File(name)).let { if (it == "*/*") "application/octet-stream" else it }
    }
    val flags = when {
      stat == null && Build.VERSION.SDK_INT >= 30 -> Document.FLAG_DIR_BLOCKS_OPEN_DOCUMENT_TREE
      stat != null && previewable(name, stat.st_size) -> Document.FLAG_SUPPORTS_THUMBNAIL
      else -> 0
    }
    addRow(columnNames.map { column ->
      when (column) {
        Document.COLUMN_DOCUMENT_ID -> id
        Document.COLUMN_DISPLAY_NAME -> name
        Document.COLUMN_MIME_TYPE -> type
        Document.COLUMN_FLAGS -> flags
        Document.COLUMN_SIZE -> stat?.st_size
        Document.COLUMN_LAST_MODIFIED -> stat?.st_mtime?.times(1000L)
        else -> null
      }
    })
  }

  private fun resolve(id: String, folders: List<Tag>): Pair<String, StructStat> {
    for (tag in folders) {
      val file = tag.picker?.files?.entries?.find { it.value.id == id } ?: continue
      val stat = Picker.stat(app, tag.id, file.key) ?: break
      if (file.key in tag.paths && stat.stamp() == file.value.stamp) return file.key to stat
      break
    }
    throw FileNotFoundException()
  }

  override fun queryDocument(documentId: String, projection: Array<out String>?): MatrixCursor {
    val tags = folders()
    if (tags.isEmpty()) throw FileNotFoundException()
    val cursor = MatrixCursor(projection ?: columns)
    val tag = tags.find { it.picker?.id == documentId }
    when {
      documentId == ROOT -> cursor.document(ROOT, app.getString(R.string.app_name))
      tag != null -> cursor.document(documentId, tag.name)
      else -> {
        val (path, stat) = resolve(documentId, tags)
        cursor.document(documentId, File(path).name, stat)
      }
    }
    return cursor
  }

  @Synchronized
  override fun queryChildDocuments(
    parentDocumentId: String,
    projection: Array<out String>?,
    sortOrder: String?,
  ): MatrixCursor {
    val tags = folders()
    if (tags.isEmpty()) throw FileNotFoundException()
    val cursor = MatrixCursor(projection ?: columns)
    if (parentDocumentId == ROOT) {
      for (tag in tags) cursor.document(checkNotNull(tag.picker).id, tag.name)
    } else {
      val tag = tags.find { it.picker?.id == parentDocumentId } ?: throw FileNotFoundException()
      cursor.members(tag)
    }
    cursor.setNotificationUri(app.contentResolver, Documents.buildChildDocumentsUri(authority, parentDocumentId))
    return cursor
  }

  private fun MatrixCursor.members(tag: Tag, matches: List<String>? = null) {
    val previous = checkNotNull(tag.picker).files
    val frozen = tag.id.startsWith("offline:") || tag.id.startsWith("shelf:")
    val files = if (matches == null) mutableMapOf() else previous.toMutableMap()
    for (path in matches ?: tag.paths) {
      val name = File(path).name
      val stat = Picker.stat(app, tag.id, path) ?: continue
      val stamp = stat.stamp()
      if (frozen && previous[path]?.stamp != stamp) continue
      val file = previous[path]?.takeIf { it.stamp == stamp } ?: TaggedFile(UUID.randomUUID().toString(), stamp)
      files[path] = file
      document(file.id, name, stat)
    }
    if (!frozen && !store.bind(tag, files)) throw FileNotFoundException()
  }

  @Synchronized
  override fun querySearchDocuments(rootId: String, query: String, projection: Array<out String>?): MatrixCursor {
    if (rootId != ROOT) throw FileNotFoundException()
    val cursor = MatrixCursor(projection ?: columns)
    val roots = folders()
    val candidates = roots.asSequence().flatMap { tag ->
      sequenceOf(tag to "") + tag.paths.asSequence().map { path -> tag to path }
    }
    val best = pickerMatches(candidates, query) { (tag, path) -> if (path.isEmpty()) tag.name else path.substringAfterLast('/') }
    for ((_, results) in best.groupBy { it.first.id }) {
      val tag = results.first().first
      if (results.any { it.second.isEmpty() }) cursor.document(checkNotNull(tag.picker).id, tag.name)
      val paths = results.map { it.second }.filter { it.isNotEmpty() }
      if (paths.isNotEmpty()) cursor.members(tag, paths)
    }
    if (best.size == pickerLimit) cursor.extras = android.os.Bundle().apply {
      putString(Documents.EXTRA_INFO, app.getString(R.string.search_truncated))
    }
    cursor.setNotificationUri(app.contentResolver, Documents.buildRootsUri(authority))
    return cursor
  }

  override fun openDocumentThumbnail(documentId: String, sizeHint: Point, signal: CancellationSignal?) =
    resolve(documentId, folders()).let { (path, expected) ->
      if (!previewable(path, expected.st_size)) throw FileNotFoundException()
      thumbnail(app, sizeHint, signal, expected.st_size, {
        resolve(documentId, folders()).second.stamp() == expected.stamp()
      }) { temp ->
        ParcelFileDescriptor.AutoCloseInputStream(openDocument(documentId, "r", signal)).use { input ->
          temp.outputStream().use { out ->
            val buffer = ByteArray(65536)
            var left = expected.st_size
            while (left > 0) {
              signal?.throwIfCanceled()
              val count = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
              check(count > 0)
              out.write(buffer, 0, count)
              left -= count
            }
          }
        }
      }
    }

  override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
    if (mode != "r") throw FileNotFoundException()
    signal?.throwIfCanceled()
    val (path, expected) = resolve(documentId, folders())
    return runCatching {
      val fd = Os.open(path, OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW or OsConstants.O_NONBLOCK, 0)
      try {
        val stat = Os.fstat(fd)
        check(OsConstants.S_ISREG(stat.st_mode) && stat.st_nlink == 1L && stat.stamp() == expected.stamp())
        check(folders().any { it.picker?.files?.get(path)?.id == documentId })
        ParcelFileDescriptor.dup(fd)
      } finally {
        Os.close(fd)
      }
    }.getOrElse { throw FileNotFoundException() }
  }

  internal companion object {
    const val ROOT = "tags"
    private val roots = arrayOf(
      Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY,
      Root.COLUMN_ICON, Root.COLUMN_FLAGS, Root.COLUMN_MIME_TYPES,
    )
    private val columns = arrayOf(
      Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
      Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
    )
  }
}
