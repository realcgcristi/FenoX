package com.local.filemanager.data

import android.content.Context
import android.database.MatrixCursor
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.DocumentsContract as Documents
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.RequiresApi
import com.local.filemanager.R
import java.io.DataInputStream
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class RemoteFolder private constructor(val source: Location.Server, private val app: Context) {
  class Node(val path: List<String>, val item: RemoteEntry, val id: String = UUID.randomUUID().toString())
  val root = Node(source.path, RemoteEntry(source.path.lastOrNull() ?: android.net.Uri.parse(source.client.address)
    .host.orEmpty(), true, 0))
  private val nodes = ConcurrentHashMap<String, Node>().also { it[root.id] = root }
  private val paths = ConcurrentHashMap<List<String>, Node>()

  fun available() = shared.value === this && SettingsStore.get(app).recording &&
    !(Offline.denied(app) && Offline.local(source.client.address))

  fun checkOpen() {
    if (!available()) throw FileNotFoundException()
  }

  fun resolve(id: String): Node {
    checkOpen()
    return nodes[id] ?: throw FileNotFoundException()
  }

  fun children(parent: Node): List<Node> {
    checkOpen()
    if (!parent.item.directory || parent.path.size - root.path.size >= 96) throw FileNotFoundException()
    val seen = hashSetOf<String>()
    val entries = source.client.list(parent.path)
    checkOpen()
    return entries.mapNotNull { item ->
      if (item.name.startsWith('.') || reserved(item.name) || item.ambiguous || !seen.add(item.name)) return@mapNotNull null
      val path = parent.path + item.name
      paths.compute(path) { _, prior ->
        if (prior?.item == item) prior else {
          check(nodes.size < 100_000)
          prior?.let { nodes.remove(it.id) }
          Node(path, item).also { nodes[it.id] = it }
        }
      }
    }
  }

  fun open(node: Node, offset: Long): RemoteRead {
    checkOpen()
    val client = source.client
    check(resolve(node.id) === node && node.item == client.list(node.path.dropLast(1)).single { it.name == node.item.name })
    checkOpen()
    val read = client.stream(node.path, offset, node.item.revision)
    if (read.size >= 0 && node.item.size >= 0 && read.size != node.item.size) {
      read.close()
      throw FileNotFoundException()
    }
    return read
  }

  private fun notifyPicker() {
    app.getSharedPreferences("remote_picker", Context.MODE_PRIVATE).edit()
      .putBoolean("active", current.value != null).apply()
    val authority = app.packageName + ".remote"
    app.contentResolver.notifyChange(Documents.buildRootsUri(authority), null)
    app.contentResolver.notifyChange(Documents.buildChildDocumentsUri(authority, root.id), null)
  }

  companion object {
    private val shared = MutableStateFlow<RemoteFolder?>(null)
    val current = shared.asStateFlow()
    @Synchronized fun publish(app: Context, source: Location.Server) {
      require(SettingsStore.get(app).recording && source.client.shareable && source.path.none { it.startsWith('.') || reserved(it) })
      val prior = shared.value
      val folder = RemoteFolder(source.copy(writable = false), app.applicationContext)
      shared.value = folder
      prior?.notifyPicker()
      folder.notifyPicker()
    }

    @Synchronized fun remove(client: Remote) {
      val old = shared.value ?: return
      if (old.source.client !== client) return
      shared.value = null
      old.notifyPicker()
    }
  }
}

class RemoteProvider : DocumentsProvider() {
  private val app get() = checkNotNull(context)
  private val authority get() = app.packageName + ".remote"
  private val rootColumns = arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_ICON, Root.COLUMN_TITLE,
    Root.COLUMN_SUMMARY, Root.COLUMN_MIME_TYPES, Root.COLUMN_FLAGS)
  private val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
    Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
  private val permits = Semaphore(8)
  override fun onCreate(): Boolean {
    android.os.Handler(android.os.Looper.getMainLooper()).post {
      val prefs = app.getSharedPreferences("remote_picker", Context.MODE_PRIVATE)
      if (RemoteFolder.current.value == null && prefs.getBoolean("active", false)) {
        prefs.edit().remove("active").apply()
        app.contentResolver.notifyChange(Documents.buildRootsUri(authority), null)
      }
    }
    return true
  }

  private fun active() = RemoteFolder.current.value ?: throw FileNotFoundException()

  override fun queryRoots(projection: Array<out String>?) = MatrixCursor(projection ?: rootColumns).apply {
    setNotificationUri(app.contentResolver, Documents.buildRootsUri(authority))
    val folder = RemoteFolder.current.value ?: return@apply
    if (!folder.available()) return@apply
    addRow(columnNames.map { column ->
      when (column) {
        Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID -> folder.root.id
        Root.COLUMN_ICON -> R.mipmap.ic_launcher
        Root.COLUMN_TITLE -> folder.root.item.name
        Root.COLUMN_SUMMARY -> app.getString(R.string.app_name)
        Root.COLUMN_MIME_TYPES -> "*/*"
        Root.COLUMN_FLAGS -> Root.FLAG_SUPPORTS_IS_CHILD
        else -> null
      }
    })
  }

  private fun MatrixCursor.row(node: RemoteFolder.Node) {
    val entry = node.item
    val mime = if (entry.directory) Document.MIME_TYPE_DIR
      else FileSharing.mimeTypeFor(File(entry.name)).let { if (it == "*/*") "application/octet-stream" else it }
    addRow(columnNames.map { column ->
      when (column) {
        Document.COLUMN_DOCUMENT_ID -> node.id
        Document.COLUMN_FLAGS -> 0
        Document.COLUMN_DISPLAY_NAME -> entry.name
        Document.COLUMN_MIME_TYPE -> mime
        Document.COLUMN_SIZE -> entry.size.takeIf { !entry.directory && it >= 0 }
        Document.COLUMN_LAST_MODIFIED -> entry.modified.takeIf { it > 0 }
        else -> null
      }
    })
  }

  override fun queryDocument(documentId: String, projection: Array<out String>?) =
    MatrixCursor(projection ?: columns).apply { row(active().resolve(documentId)) }

  override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?) =
    MatrixCursor(projection ?: columns).apply {
      val folder = active()
      try {
        for (node in folder.children(folder.resolve(parentDocumentId))) row(node)
        folder.checkOpen()
        setNotificationUri(app.contentResolver, Documents.buildChildDocumentsUri(authority, folder.root.id))
      } catch (_: Exception) { throw FileNotFoundException() }
    }

  override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean = try {
    val folder = active()
    val parent = folder.resolve(parentDocumentId)
    val child = folder.resolve(documentId)
    parent.item.directory && child.path.size > parent.path.size && child.path.take(parent.path.size) == parent.path
  } catch (_: FileNotFoundException) { false }

  override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
    if (mode != "r") throw FileNotFoundException()
    signal?.throwIfCanceled()
    val folder = active()
    val node = folder.resolve(documentId)
    if (node.item.directory || !permits.tryAcquire()) throw FileNotFoundException()
    try {
      if (Build.VERSION.SDK_INT >= 26 && node.item.size >= 0) return seekable(folder, node, signal)
      val pipe = ParcelFileDescriptor.createReliablePipe()
      kotlin.concurrent.thread(name = "FenoX network file") {
        try {
          folder.open(node, 0).use { read ->
            val output = ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
            val buffer = ByteArray(64 * 1024)
            while (true) {
              val count = read.input.read(buffer)
              if (count < 0) break
              signal?.throwIfCanceled()
              folder.checkOpen()
              output.write(buffer, 0, count)
            }
            output.close()
          }
        } catch (_: Exception) { runCatching { pipe[1].closeWithError("I/O") } }
        finally { permits.release() }
      }
      return pipe[0]
    } catch (_: Exception) {
      permits.release()
      throw FileNotFoundException()
    }
  }

  @RequiresApi(26)
  private fun seekable(folder: RemoteFolder, node: RemoteFolder.Node, signal: CancellationSignal?): ParcelFileDescriptor {
    val storage = checkNotNull(app.getSystemService(StorageManager::class.java))
    val thread = HandlerThread("FenoX network file").apply { start() }
    val callback = object : ProxyFileDescriptorCallback() {
      private var reader: RemoteRead? = null
      private var position = -1L
      override fun onGetSize() = node.item.size
      override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
        try {
          folder.checkOpen()
          signal?.throwIfCanceled()
          if (offset >= node.item.size) return 0
          if (position != offset) {
            reader?.close()
            position = -1L
            reader = folder.open(node, offset)
          }
          val count = minOf(node.item.size - offset, size.toLong()).toInt()
          DataInputStream(checkNotNull(reader).input).readFully(data, 0, count)
          folder.checkOpen()
          position = offset + count
          return count
        } catch (_: Exception) {
          reader?.close()
          position = -1L
          throw ErrnoException("read", OsConstants.EIO)
        }
      }
      override fun onRelease() {
        reader?.close()
        permits.release()
        thread.quitSafely()
      }
    }
    try {
      return storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, Handler(thread.looper))
    } catch (e: Exception) { thread.quitSafely(); throw e }
  }
}
