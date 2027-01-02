package com.local.filemanager.data

import android.content.Context
import android.database.MatrixCursor
import android.graphics.Point
import android.os.CancellationSignal
import android.os.SystemClock
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract as Documents
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.util.Base64
import com.local.filemanager.R
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import org.json.JSONObject

internal data class Mount(val id: String, val path: String, val stamp: String)

internal class Mounts(private val context: Context) {
  private val prefs = context.getSharedPreferences("mounts", Context.MODE_PRIVATE)
  private val roots = Documents.buildRootsUri(context.packageName + ".archives")
  fun list() = prefs.all.mapNotNull { (id, value) ->
    runCatching { JSONObject(value as String).let { Mount(id, it.getString("path"), it.getString("stamp")) } }.getOrNull()
  }

  fun allowed(mount: Mount) = FileRepository(context).hasStorageAccess() &&
    prefs.contains(mount.id) && tagged(mount.path)?.stamp() == mount.stamp

  fun mount(file: File, checkpoint: () -> Unit) {
    val stamp = checkNotNull(tagged(file.path)).stamp()
    val book = Archives.read(file, null, checkpoint)
    require(book.volumes.parts.size == 1 && book.leaves.all { it.size >= 0 })
    require(tagged(file.path)?.stamp() == stamp)
    val record = JSONObject().put("path", file.path).put("stamp", stamp)
    val edit = prefs.edit()
    for (old in list()) if (old.path == file.path) edit.remove(old.id)
    check(edit.putString(UUID.randomUUID().toString(), record.toString()).commit())
    context.contentResolver.notifyChange(roots, null)
  }

  fun remove(item: Mount) {
    check(prefs.edit().remove(item.id).commit())
    context.contentResolver.notifyChange(roots, null)
    context.contentResolver.notifyChange(Documents.buildChildDocumentsUri(roots.authority!!, item.id), null)
  }
}

class ArchiveProvider : DocumentsProvider() {
  private val app get() = checkNotNull(context)
  private val store by lazy { Mounts(app) }
  private val authority get() = app.packageName + ".archives"
  private val roots = arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_ICON, Root.COLUMN_TITLE,
    Root.COLUMN_SUMMARY, Root.COLUMN_MIME_TYPES, Root.COLUMN_FLAGS)
  private val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
    Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
  private var last: Pair<Mount, ArchiveIndex>? = null
  override fun onCreate() = true

  override fun queryRoots(projection: Array<out String>?): MatrixCursor {
    val cursor = MatrixCursor(projection ?: roots)
    cursor.setNotificationUri(app.contentResolver, Documents.buildRootsUri(authority))
    for (mount in store.list().filter(store::allowed)) cursor.addRow(cursor.columnNames.map { column ->
      when (column) {
        Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID -> mount.id
        Root.COLUMN_ICON -> R.mipmap.ic_launcher
        Root.COLUMN_TITLE -> File(mount.path).name
        Root.COLUMN_SUMMARY -> app.getString(R.string.app_name)
        Root.COLUMN_MIME_TYPES -> "*/*"
        Root.COLUMN_FLAGS -> Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_SEARCH
        else -> null
      }
    })
    return cursor
  }

  private fun id(mount: Mount, path: String) = if (path.isEmpty()) mount.id else
    mount.id + ":" + Base64.encodeToString(path.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

  @Synchronized
  private fun resolve(document: String): Triple<Mount, ArchiveIndex, ArchiveItem> {
    try {
      val mount = store.list().first { it.id == document.substringBefore(':') }
      require(store.allowed(mount))
      val book = last?.takeIf { it.first == mount }?.second ?: Archives.read(File(mount.path)) {}.also {
        require(it.volumes.parts.size == 1 && store.allowed(mount))
        last = mount to it
      }
      book.unchanged()
      val path = Base64.decode(document.substringAfter(':', ""), Base64.URL_SAFE).decodeToString()
      require(id(mount, path) == document)
      return Triple(mount, book, book.items.getValue(path))
    } catch (_: Exception) { throw FileNotFoundException() }
  }

  private fun ArchiveIndex.preview(item: ArchiveItem) = !item.folder && previewable(item.name, item.size) &&
    size <= 134_217_728L && items.getValue("").size in 1..67_108_864L

  private fun MatrixCursor.row(mount: Mount, entry: ArchiveItem, book: ArchiveIndex) {
    val mime = if (entry.folder) Document.MIME_TYPE_DIR
      else FileSharing.mimeTypeFor(File(entry.name)).let { if (it == "*/*") "application/octet-stream" else it }
    addRow(columnNames.map { column ->
      when (column) {
        Document.COLUMN_DOCUMENT_ID -> id(mount, entry.path)
        Document.COLUMN_FLAGS -> if (book.preview(entry)) Document.FLAG_SUPPORTS_THUMBNAIL else 0
        Document.COLUMN_DISPLAY_NAME -> entry.name.ifEmpty { File(mount.path).name }
        Document.COLUMN_MIME_TYPE -> mime
        Document.COLUMN_SIZE -> if (entry.folder) null else entry.size
        Document.COLUMN_LAST_MODIFIED -> book.modified.takeIf { entry.path.isEmpty() }
        else -> null
      }
    })
  }

  override fun queryDocument(documentId: String, projection: Array<out String>?): MatrixCursor {
    val (mount, book, entry) = resolve(documentId)
    return MatrixCursor(projection ?: columns).apply { row(mount, entry, book) }
  }

  override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): MatrixCursor {
    val (mount, book, entry) = resolve(parentDocumentId)
    return MatrixCursor(projection ?: columns).apply {
      for (child in entry.children) row(mount, child, book)
      setNotificationUri(app.contentResolver, Documents.buildChildDocumentsUri(authority, mount.id))
    }
  }

  override fun querySearchDocuments(rootId: String, query: String, projection: Array<out String>?): MatrixCursor {
    val (mount, book, root) = resolve(rootId)
    if (root.path.isNotEmpty()) throw FileNotFoundException()
    return MatrixCursor(projection ?: columns).apply {
      val hits = pickerMatches(book.items.values.asSequence().filter { it.path.isNotEmpty() }, query) { it.name }
      for (entry in hits) row(mount, entry, book)
      if (hits.size == pickerLimit) extras = android.os.Bundle().apply {
        putString(Documents.EXTRA_INFO, app.getString(R.string.search_truncated))
      }
      if (!store.allowed(mount)) throw FileNotFoundException()
      setNotificationUri(app.contentResolver, Documents.buildChildDocumentsUri(authority, mount.id))
    }
  }

  override fun openDocumentThumbnail(documentId: String, sizeHint: Point, signal: CancellationSignal?) =
    resolve(documentId).let { (mount, book, item) ->
      if (!book.preview(item)) throw FileNotFoundException()
      thumbnail(app, sizeHint, signal, item.size, { store.allowed(mount) }) { temp ->
        val deadline = SystemClock.elapsedRealtime() + 3000L
        Archives.preview(book, item.path, temp, null) {
          signal?.throwIfCanceled()
          check(SystemClock.elapsedRealtime() < deadline)
        }
      }
    }

  override fun isChildDocument(parentDocumentId: String, documentId: String) = try {
    val (a, _, parent) = resolve(parentDocumentId)
    val (b, _, child) = resolve(documentId)
    a == b && parent.folder && child.path != parent.path && (parent.path.isEmpty() || child.path.startsWith(parent.path + "/"))
  } catch (_: FileNotFoundException) { false }

  override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
    if (mode != "r") throw FileNotFoundException()
    signal?.throwIfCanceled()
    val (mount, book, item) = resolve(documentId)
    if (item.folder) throw FileNotFoundException()
    val temp = File.createTempFile("member-", ".part", app.cacheDir)
    try {
      Archives.member(book, item.path, temp, null) { signal?.throwIfCanceled() }
      if (!store.allowed(mount)) throw FileNotFoundException()
      return ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
    } catch (e: android.os.OperationCanceledException) { throw e }
    catch (_: Exception) { throw FileNotFoundException() }
    finally { temp.delete() }
  }
}
