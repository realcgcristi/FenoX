package com.local.filemanager.data

import android.content.ContentResolver
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

internal data class GrantedItem(
  val uri: Uri,
  val name: String,
  val type: String,
  val size: Long? = null,
  val grant: Uri? = null,
  val provider: String? = null,
  val modified: Long = 0L,
  val thumbnail: Boolean = false,
  val flags: Int = 0,
) {
  val folder get() = type == Document.MIME_TYPE_DIR
}

internal data class GrantedPage(val title: String?, val items: List<GrantedItem>, val writable: Boolean, val loading: Boolean = false)

internal fun ContentResolver.granted(folder: Uri?, packages: PackageManager): GrantedPage {
  val grants = persistedUriPermissions.filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
  val columns = arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_FLAGS)
  if (folder == null) {
    val roots = grants.map { grant ->
      val tree = grant.uri
      val uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
      val name = runCatching {
        query(uri, columns, null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
      }.getOrNull()
      val provider = tree.authority?.let { packages.resolveContentProvider(it, 0)?.loadLabel(packages)?.toString() }
      GrantedItem(uri, name ?: tree.lastPathSegment.orEmpty(), Document.MIME_TYPE_DIR, grant = tree, provider = provider)
    }
    return GrantedPage(null, roots.sortedBy { it.name.lowercase() }, false)
  }
  val grant = grants.firstOrNull {
    it.uri.authority == folder.authority && DocumentsContract.getTreeDocumentId(it.uri) == DocumentsContract.getTreeDocumentId(folder)
  } ?: throw SecurityException()
  val (title, flags) = checkNotNull(query(folder, columns, null, null, null)).use {
    check(it.moveToFirst())
    it.getString(0) to it.getInt(1)
  }
  val writable = flags and Document.FLAG_DIR_SUPPORTS_CREATE != 0 && grant.isWritePermission
  val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getDocumentId(folder))
  val projection = arrayOf(
    Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
    Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
  )
  return checkNotNull(query(children, projection, null, null, null)).use { cursor ->
    check(!cursor.extras.containsKey(DocumentsContract.EXTRA_ERROR))
    val items = buildList {
      while (cursor.moveToNext()) {
        val uri = DocumentsContract.buildDocumentUriUsingTree(folder, cursor.getString(0))
        add(GrantedItem(
          uri, cursor.getString(1), cursor.getString(2),
          size = if (cursor.isNull(3)) null else cursor.getLong(3),
          modified = cursor.getLong(4),
          flags = if (grant.isWritePermission) cursor.getInt(5) else 0,
          thumbnail = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            cursor.getInt(5) and Document.FLAG_SUPPORTS_THUMBNAIL != 0,
        ))
      }
    }
    val sorted = items.sortedWith(compareByDescending<GrantedItem> { it.folder }.thenBy { it.name.lowercase() })
    GrantedPage(title, sorted, writable, cursor.extras.getBoolean(DocumentsContract.EXTRA_LOADING))
  }
}
