package com.local.filemanager.data

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.system.Os
import android.system.OsConstants
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import java.io.File
import java.io.InputStream

internal sealed interface Location {
  data class Local(val directory: File, val cache: File? = null) : Location
  data class Device(val trail: List<Uri>) : Location {
    val folder get() = trail.last()
    val tree get() = DocumentsContract.getTreeDocumentId(folder)
  }
  data class Server(val client: Remote, val path: List<String>, val writable: Boolean) : Location
}

internal data class LinkedItem(
  val name: String, val folder: Boolean, val bytes: Long, val modified: Long = 0,
  val grant: GrantedItem? = null, val remote: RemoteEntry? = null, val signature: String? = null,
) {
  val id get() = grant?.uri?.toString() ?: name
  fun supports(flag: Int) = when {
    grant != null -> grant.flags and flag != 0
    remote != null -> !folder && remote.revision != null &&
      (if (flag == Document.FLAG_SUPPORTS_DELETE) remote.canDelete else remote.canMove)
    else -> true
  }
}

internal data class Listing(val title: String, val items: List<LinkedItem>, val writable: Boolean)

internal fun Location.child(item: LinkedItem): Location {
  require(item.folder)
  return when (this) {
    is Location.Local -> copy(directory = File(directory, item.name))
    is Location.Server -> copy(path = path + item.name)
    is Location.Device -> {
      val next = checkNotNull(item.grant).uri
      check(next !in trail)
      copy(trail = trail + next)
    }
  }
}

internal fun Location.parent(): Location? = when (this) {
  is Location.Local -> if (directory == (cache ?: Environment.getExternalStorageDirectory())) null
    else directory.parentFile?.let { copy(directory = it) }
  is Location.Server -> if (path.isEmpty()) null else copy(path = path.dropLast(1))
  is Location.Device -> if (trail.size <= 1) null else copy(trail = trail.dropLast(1))
}

internal fun Location.local(): File? = (this as? Location.Local)?.takeIf { it.cache == null }?.directory

internal fun Location.same(other: Location) = when {
  this == other -> true
  this is Location.Device && other is Location.Device -> folder.authority == other.folder.authority &&
    DocumentsContract.getDocumentId(folder) == DocumentsContract.getDocumentId(other.folder)
  this is Location.Server && other is Location.Server -> client.account.contentEquals(other.client.account) && path == other.path
  else -> false
}

internal fun Location.moveTo(other: Location) = when {
  this is Location.Device && other is Location.Device -> folder.authority == other.folder.authority && tree == other.tree
  this is Location.Server && other is Location.Server -> client === other.client && writable && other.writable
  else -> local() != null && other.local() != null
}

private fun Location.Local.check(context: Context) {
  val repository = FileRepository(context)
  if (cache == null) {
    check(repository.hasStorageAccess() && directory.startsWith(repository.root))
    check(!Trash.reserved(directory.path) && !FileOperations.staging(directory.path))
  } else {
    check(cache.startsWith(File(context.noBackupFilesDir.canonicalFile, "offline")) && directory.startsWith(cache))
  }
  check(directory.canonicalFile == directory && directory.isDirectory)
}

internal fun Location.listing(context: Context, hidden: Boolean = true): Listing {
  val listing = when (this) {
    is Location.Local -> {
      check(context)
      val entries = checkNotNull(directory.listFiles()).mapNotNull { child ->
        if (!hidden && child.isHidden || Trash.reserved(child.path) || FileOperations.staging(child.path)) return@mapNotNull null
        val stat = runCatching { Os.lstat(child.path) }.getOrNull() ?: return@mapNotNull null
        val folder = OsConstants.S_ISDIR(stat.st_mode)
        if (!folder && !OsConstants.S_ISREG(stat.st_mode)) return@mapNotNull null
        LinkedItem(child.name, folder, if (folder) 0 else stat.st_size, stat.st_mtime * 1000, signature = stamp(child.path))
      }
      Listing(directory.name, entries, cache == null && directory.canWrite())
    }
    is Location.Device -> {
      val deadline = android.os.SystemClock.elapsedRealtime() + 15_000
      var page = context.contentResolver.granted(folder, context.packageManager)
      while (page.loading) {
        check(android.os.SystemClock.elapsedRealtime() < deadline)
        Thread.sleep(350)
        page = context.contentResolver.granted(folder, context.packageManager)
      }
      Listing(page.title.orEmpty(), page.items.distinctBy { it.uri }.map {
        LinkedItem(it.name, it.folder, it.size ?: -1, it.modified, grant = it)
      }, page.writable)
    }
    is Location.Server -> {
      val entries = client.list(path)
      require(entries.distinctBy { it.name }.size == entries.size)
      Listing(path.lastOrNull() ?: client.address, entries.map {
        LinkedItem(it.name, it.directory, it.size, it.modified, remote = it)
      }, writable && client.streams && !client.readonly)
    }
  }
  return listing.copy(items = listing.items.filter { hidden || !it.name.startsWith('.') }
    .sortedWith(compareByDescending<LinkedItem> { it.folder }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }))
}

internal fun Location.current(context: Context, item: LinkedItem) {
  if (this is Location.Local) {
    check(context)
    val file = File(directory, item.name)
    check(file.canonicalFile == file && file.parentFile == directory && !FileOperations.staging(file.path))
    check(item.signature != null && stamp(file.path) == item.signature)
  } else check(item in listing(context).items)
}

internal fun <T> Location.read(context: Context, item: LinkedItem, block: (InputStream) -> T): T {
  check(!item.folder)
  return when (this) {
    is Location.Local -> {
      current(context, item)
      File(directory, item.name).inputStream().use(block)
    }
    is Location.Device -> {
      val entry = checkNotNull(item.grant)
      check(entry.uri.authority == folder.authority && DocumentsContract.getTreeDocumentId(entry.uri) == tree)
      checkNotNull(context.contentResolver.openInputStream(entry.uri)).use(block)
    }
    is Location.Server -> client.stream(path + item.name, 0, item.remote?.revision).use { read ->
      check(read.end < 0 || read.size == read.end)
      check(item.bytes < 0 || read.size < 0 || item.bytes == read.size)
      block(read.input)
    }
  }
}

internal fun Location.create(context: Context, name: String): Location {
  require(FileOperations.isValidName(name))
  val page = listing(context)
  check(page.writable && page.items.none { it.name.equals(name, true) })
  return when (this) {
    is Location.Local -> {
      val directory = File(directory, name)
      check(!Trash.reserved(directory.path) && directory.mkdir())
      copy(directory = directory)
    }
    is Location.Server -> {
      client.mkdir(path + name)
      copy(path = path + name)
    }
    is Location.Device -> {
      val next = checkNotNull(DocumentsContract.createDocument(context.contentResolver, folder, Document.MIME_TYPE_DIR, name))
      check(next !in trail && next.authority == folder.authority && DocumentsContract.getTreeDocumentId(next) == tree)
      check(page.items.none { it.grant?.uri == next })
      copy(trail = trail + next)
    }
  }
}

internal suspend fun Location.change(context: Context, item: LinkedItem, target: Location?, name: String = item.name) {
  val page = listing(context)
  check(page.writable && item in page.items && !item.folder)
  require(FileOperations.isValidName(name))
  val operation = when {
    target == null -> Document.FLAG_SUPPORTS_DELETE
    same(target) -> Document.FLAG_SUPPORTS_RENAME
    else -> Document.FLAG_SUPPORTS_MOVE
  }
  check(item.supports(operation))
  if (target != null) {
    val destination = if (same(target)) page else target.listing(context)
    check(moveTo(target) && destination.writable && destination.items.none { it.name.equals(name, true) })
  }
  when (this) {
    is Location.Server -> client.edit(path, checkNotNull(item.remote), (target as? Location.Server)?.let { it.path + name })
    is Location.Device -> {
      val resolver = context.contentResolver
      val uri = checkNotNull(item.grant).uri
      when {
        target == null -> check(DocumentsContract.deleteDocument(resolver, uri))
        same(target) -> checkNotNull(DocumentsContract.renameDocument(resolver, uri, name))
        else -> checkNotNull(DocumentsContract.moveDocument(resolver, uri, folder, (target as Location.Device).folder))
      }
    }
    is Location.Local -> {
      val source = Trash.original(File(directory, item.name).path)
      check(!TransferService.inUse(source.path))
      if (target == null) {
        check(Trash.move(context, listOf(source.path)) { stamp(source.path) == item.signature }.isNotEmpty())
        FileClipboard.prune(listOf(source.path))
        FileRepository(context).notifyFilesChanged(listOf(source.path))
      } else {
        require(same(target))
        val row = Rename(source, name)
        check(stamp(source.path) == item.signature)
        val recorder = Undo.Recorder(Undo.Kind.Rename)
        check(Batch.apply(listOf(row), TransferService::inUse, recorder).undo.isNotEmpty())
        recorder.save(context)
        val changes = mapOf(source.path to row.target.path)
        Tags.get(context).moved(changes)
        SettingsStore.get(context).renamed(changes)
        FileRepository(context).notifyFilesChanged(listOf(source.path, row.target.path))
      }
    }
  }
  TransferService.changed()
}
