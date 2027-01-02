package com.local.filemanager.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import com.local.filemanager.R
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class SearchDrive(
  val key: String, val label: String, val root: Location?, val available: Boolean, val indexed: IndexedDrive?,
)
internal data class DriveHit(
  val drive: String, val path: String, val location: Location?, val focus: String, val folder: Boolean,
  val bytes: Long, val cached: Long = 0L, val excerpt: String? = null, val cue: Cue? = null, val modified: Long = 0L,
  val reason: Int = R.string.batch_name, val line: Int = 0, val page: Int = -1, val pages: Int = 0,
  val version: String? = null, val linked: LinkedItem? = null, val driveKey: String = "", val member: String? = null,
)
internal data class DriveMatches(
  val checked: Int = 0, val found: List<DriveHit> = emptyList(), val skipped: Map<String, Int> = emptyMap(),
  val offline: Set<String> = emptySet(), val count: Int = found.size, val pages: HitPages? = null,
)

private class Catalog(context: Context) : java.io.Closeable {
  private val store = File.createTempFile("catalog", null, context.cacheDir).let { file ->
    val handle = try { java.io.RandomAccessFile(file, "rw") } catch (error: java.io.IOException) {
      file.delete()
      throw error
    }
    if (!file.delete()) {
      handle.close()
      throw java.io.IOException()
    }
    handle
  }
  private val output = java.io.DataOutputStream(java.nio.channels.Channels.newOutputStream(store.channel).buffered(65536))
  private var size = 0

  fun append(file: StorageItem) {
    output.writeUTF(file.path)
    output.writeLong(if (file.folder) -1 else file.bytes)
    output.writeLong(file.modified)
    output.writeUTF(file.identity.orEmpty())
    size++
  }

  fun rows(): Sequence<IndexRow> = sequence {
    output.flush()
    store.seek(0)
    val input = java.io.DataInputStream(java.nio.channels.Channels.newInputStream(store.channel).buffered(65536))
    repeat(size) {
      val path = input.readUTF()
      val bytes = input.readLong()
      yield(IndexRow(path, bytes.coerceAtLeast(0), input.readLong(), bytes < 0, input.readUTF().ifEmpty { null }))
    }
  }

  override fun close() = store.close()
}

internal object DriveScanner {
  private const val storage = "com.android.externalstorage.documents"

  private fun connected(context: Context, tree: Uri): Boolean {
    if (tree.authority != storage) return true
    val id = DocumentsContract.getTreeDocumentId(tree).substringBefore(':')
    if (id.equals("primary", true) || id.equals("home", true)) return true
    return runCatching {
      val manager = context.getSystemService(StorageManager::class.java) ?: return false
      manager.storageVolumes.any {
        (it.uuid.equals(id, true) || Build.VERSION.SDK_INT >= 30 && it.directory?.name.equals(id, true)) &&
          (it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY)
      }
    }.getOrDefault(false)
  }

  fun locations(context: Context, active: List<Location> = emptyList(), hidden: Boolean = false): List<SearchDrive> {
    val index = FindIndex.drives(context).associateBy { it.key }
    val places = ConnectedPlaces.all(context)
    val root = Environment.getExternalStorageDirectory()
    val result = mutableListOf(SearchDrive(
      FindIndex.local, context.getString(R.string.internal_storage), Location.Local(root),
      FileRepository(context).hasStorageAccess(), index[FindIndex.local],
    ))
    val grants = runCatching { context.contentResolver.persistedUriPermissions }.getOrDefault(emptyList())
      .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
    for (permission in grants) {
      val tree = permission.uri
      val id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: continue
      if (!hidden && id.substringAfter(':').split('/').any { it.startsWith('.') }) continue
      val doc = DocumentsContract.buildDocumentUriUsingTree(tree, id)
      val source = Location.Device(listOf(doc))
      val key = tree.toString()
      val indexed = index[key]
      val label = places.firstOrNull { it.matches(source) }?.name
        ?: tree.lastPathSegment?.takeIf { it.isNotBlank() } ?: tree.authority.orEmpty()
      result += SearchDrive(key, label, source, connected(context, tree), indexed)
    }
    if (active.isEmpty()) for (place in places) {
      if (!place.pinned) continue
      val saved = runCatching { ConnectedPlaces.local(context, place) }.getOrNull() ?: continue
      result += SearchDrive("offline/" + place.id, place.name, saved, saved.directory.isDirectory, null)
    }
    for ((i, location) in active.distinct().withIndex()) {
      if (location is Location.Server) result += SearchDrive("server/$i",
        location.client.address.trimEnd('/') + "/" + location.path.joinToString("/"), location, true, null)
      else if (location is Location.Local && location.cache != null)
        result += SearchDrive("offline/$i", context.getString(R.string.connected_saved), location, true, null)
    }
    return result
  }

  suspend fun scan(
    context: Context, drives: List<SearchDrive>, query: String, hidden: Boolean,
    deep: Universal? = null, filters: Natural? = null, catalog: Boolean = false, pages: HitPages? = null, update: (DriveMatches) -> Unit,
  ): DriveMatches {
    if (pages == null) return HitPages(context).use { store ->
      scan(context, drives, query, hidden, deep, filters, catalog, store, update).copy(pages = null)
    }
    val job = currentCoroutineContext()
    val ticket = FindIndex.token(context)
    val plan = IndexPlan.read(context)
    val result = pages
    val named = hashMapOf<Pair<Location?, String>, Int>()
    val order = filters?.order
    fun add(hit: DriveHit) {
      val index = result.size
      result.append(hit, order)
      if (deep != null && result.size > index && named.size < 30000) named[hit.location to hit.focus] = index
    }
    val names = deep?.names != false && (query.isNotBlank() || filters != null)
    val skipped = linkedMapOf<String, Int>()
    val offline = linkedSetOf<String>()
    var checked = 0
    var next = 0L
    fun skip(label: String, reason: Int) {
      if (skipped.size < 100) skipped[label] = reason
    }
    fun report() {
      job.ensureActive()
      val now = SystemClock.elapsedRealtime()
      if (now >= next) {
        update(DriveMatches(checked, result.preview(order), skipped.toMap(), offline.toSet(), result.size))
        next = now + 250
      }
    }
    for (drive in drives) {
      job.ensureActive()
      val source = drive.root
      if (source == null) {
        skip(drive.label, R.string.find_access)
        continue
      }
      if (drive.key == FindIndex.local) {
        if (!drive.available) {
          skip(drive.label, R.string.permission_denied)
          continue
        }
        try {
          val repository = FileRepository(context)
          val config = SettingsStore.get(context)
          if (names && drive.indexed != null) {
            val early = FindIndex.early(context, repository.root, query, filters).map { file ->
              DriveHit(drive.label, file.path, Location.Local(File(file.path.substringBeforeLast('/'))),
                file.name, file.isDirectory, file.sizeBytes, modified = file.lastModified)
            }
            if (early.isNotEmpty()) update(DriveMatches(found = early))
          }
          val indexing = ticket != null && plan.local && (catalog || drive.indexed == null)
          val stream = if (indexing) runCatching { Catalog(context) }.getOrNull() else null
          if (indexing && stream == null && catalog) skip(drive.label, R.string.growth_incomplete)
          stream.use { spool ->
            var ready = spool != null
            val (_, partial, missing) = com.local.filemanager.data.scan(repository.root, hidden,
              StorageAnalyzer(context)::categoryFor, { report() }, { file ->
              checked++
              if (ready && spool != null) try { spool.append(file) } catch (_: java.io.IOException) { ready = false }
              if (!config.omitted(file.path) && filters?.accepts(file.path, file.folder, file.bytes, file.modified) != false) {
                if (names && file.name.contains(query, true)) add(DriveHit(drive.label, file.path,
                  Location.Local(File(file.parent)), file.name, file.folder, file.bytes, modified = file.modified))
                deep?.collect(drive.label, file)
              }
              if (checked % 128 == 0) report()
            }, config.omissions.value)
            for ((path, reason) in missing) skip(path, reason)
            report()
            if (spool != null && !partial && ready) runCatching {
              FindIndex.save(context, ticket, FindIndex.local, "", spool.rows())
            }.onFailure { if (catalog) skip(drive.label, R.string.growth_incomplete) }
            else if (indexing && catalog) skip(drive.label, R.string.growth_incomplete)
          }
          job.ensureActive()
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: Exception) {
          skip(drive.label, R.string.skip_unreadable)
        }
        continue
      }

      val record = source is Location.Device && source.tree.substringAfter(':').split('/').none { it.startsWith('.') } ||
        catalog && source is Location.Server && source.path.none { it.startsWith('.') }
      val snapshot = if (record && ticket != null && plan.allows(drive.key)) mutableListOf<IndexRow>() else null
      val seen = hashSetOf<Uri>()
      val start = result.size
      val pending = ArrayDeque<Pair<Location, String>>()
      var complete = true
      var unreadable = if (source is Location.Device) !connected(context, source.folder) else !drive.available
      if (!unreadable) pending.addLast(source to "")
      while (pending.isNotEmpty()) {
        job.ensureActive()
        val (folder, prefix) = pending.removeFirst()
        val page = try {
          folder.browser(context, hidden)
        } catch (error: Exception) {
          job.ensureActive()
          complete = false
          if (folder == source) unreadable = true
          skip(drive.label + prefix, R.string.skip_unreadable)
          continue
        }
        for (item in page.items) {
          job.ensureActive()
          checked++
          val path = "$prefix/${item.name}"
          val uri = item.grant?.uri
          if (uri != null && !seen.add(uri)) continue
          if (path.length > 4096 || '/' in item.name || item.name == ".." || item.name == ".") {
            skip(drive.label + path, R.string.skip_unreadable)
            complete = false
            continue
          }
          if (filters?.accepts(path, item.folder, item.bytes, item.modified, local = false) != false) {
            if (names && item.name.contains(query, true))
              add(DriveHit(drive.label, path, folder, item.id, item.folder, item.bytes, modified = item.modified))
            if (query.isNotBlank()) deep?.collect(drive.label, path, folder, item)
          }
          snapshot?.add(IndexRow(path, item.bytes, item.modified, item.folder))
          if (item.folder) {
            val child = runCatching { folder.child(item) }.getOrNull()
            if (child != null) pending.addLast(child to path)
            else {
              skip(drive.label + path, R.string.skip_unreadable)
              complete = false
            }
          }
          if (checked % 128 == 0) report()
        }
        report()
      }
      if (source is Location.Device && !connected(context, source.folder)) unreadable = true
      if (unreadable) {
        result.rollback(start)
        named.entries.removeAll { it.value >= start }
        offline += drive.label
        if (names && drive.indexed != null && source is Location.Device && FindIndex.token(context) == ticket &&
          context.contentResolver.persistedUriPermissions.any { it.isReadPermission && it.uri.toString() == drive.key }) {
          val saved = FindIndex.find(context, drive.key, query, filters = filters, limit = 8193)
          if (saved.size > 8192) skip(drive.label, R.string.search_truncated)
          for (row in saved.take(8192)) add(DriveHit(drive.label, row.path, null, row.path.substringAfterLast('/'),
            row.folder, row.size, drive.indexed.scanned, modified = row.modified, driveKey = drive.key))
        }
      } else if (snapshot != null && complete) {
        runCatching {
          FindIndex.save(context, ticket, drive.key, drive.label, snapshot.asSequence())
        }.onFailure { skip(drive.label, R.string.growth_incomplete) }
        job.ensureActive()
      }
      report()
    }
    if (deep != null) {
      deep.search({ hit ->
        val index = named.remove(hit.location to hit.focus)
        result.append(hit, order, index ?: result.size)
        report()
      }, ::skip, ::report)
    }
    if (result.partial) skip(context.getString(R.string.search), R.string.search_truncated)
    result.finish(order)
    return DriveMatches(checked, result.page(), skipped, offline, result.size, pages)
  }

  suspend fun resolve(context: Context, drive: SearchDrive, path: String): Pair<Location, String> {
    val job = currentCoroutineContext()
    check(drive.available)
    var location = checkNotNull(drive.root)
    val relative = if (drive.key == FindIndex.local) {
      val root = checkNotNull(location.local()).path + "/"
      check(path.startsWith(root))
      path.removePrefix(root)
    } else path.trimStart('/')
    val pieces = relative.split('/')
    require(pieces.none { it.isBlank() || it.startsWith('.') })
    for (name in pieces.dropLast(1)) {
      job.ensureActive()
      val folder = location.browser(context, false).items.single { it.name == name && it.folder }
      location = location.child(folder)
    }
    val item = location.browser(context, false).items.single { it.name == pieces.last() }
    return location to item.id
  }
}
