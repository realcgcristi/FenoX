package com.local.filemanager.transfer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Environment
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.widget.Toast
import androidx.core.database.sqlite.transaction
import androidx.core.net.toUri
import com.local.filemanager.R
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.PasteFailure
import com.local.filemanager.data.PasteIssue
import com.local.filemanager.data.PasteResult
import com.local.filemanager.data.Trash
import com.local.filemanager.data.staged
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.conceals
import com.local.filemanager.ui.browser.available
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID

private val root get() = Environment.getExternalStorageDirectory()
private val Uri.local get() = scheme == "file"
private val Uri.file get() = File(checkNotNull(path))

private fun Uri.primary(): File? {
  if (local) return file
  if (authority != "com.android.externalstorage.documents") return null
  val id = DocumentsContract.getDocumentId(this)
  return if (id.startsWith("primary:")) File(root, id.substringAfter(':')).normalize() else null
}

internal data class DeviceCopy(
  val source: Uri, val destination: Uri, val name: String, val label: String,
  val id: String = UUID.randomUUID().toString(), val verified: Int = 0, val remaining: Int = 0,
  val partial: String? = null,
  val reviewed: List<Proposal>? = null,
) {
  val importing get() = destination.local
  val provider get() = if (importing) source else destination
  val localTarget get() = destination.primary() != null
  @Volatile var budget: Budget? = null
  var throttle: ((Int) -> Unit)? = null
  @Volatile var written = 0L
  var shortage: Space? = null
  var fresh = false
    private set
  val signal = CancellationSignal()
  @Volatile var reading: Closeable? = null
  @Volatile var writing: Closeable? = null

  fun record(context: Context) {
    val sql = "INSERT OR IGNORE INTO jobs(id,source,destination,name,label) VALUES(?,?,?,?,?)"
    val db = DeviceCopies.db(context)
    db.transaction(exclusive = false) {
      db.compileStatement(sql).use { insert ->
        listOf(id, source.toString(), destination.toString(), name, label).forEachIndexed { index, value ->
          insert.bindString(index + 1, value)
        }
        fresh = insert.executeInsert() != -1L
      }
      if (fresh && reviewed != null) {
        require(source.local && reviewed.isNotEmpty())
        val base = checkNotNull(source.file.parentFile)
        val parents = hashMapOf("" to 0L)
        db.compileStatement("INSERT INTO entries(job,parent,source,name,dir,size,modified) VALUES(?,?,?,?,?,?,?)").use { row ->
          for (output in reviewed) {
            val item = output.item
            val file = base.resolve(item.path)
            check(file.startsWith(source.file) && file.canonicalFile == file && file.isDirectory == item.folder &&
              file.lastModified() == item.modified && (item.folder || file.isFile && file.length() == item.size))
            val parent = parents.getValue(item.path.substringBeforeLast('/', ""))
            val title = output.path.substringAfterLast('/')
            for (i in 0 until maxOf(1, output.chunks)) {
              val start = i * chunkSize
              val part = output.chunks > 0
              val uri = Uri.fromFile(file)
              row.bindString(1, id)
              row.bindLong(2, parent)
              row.bindString(3, if (part) uri.buildUpon().fragment("$start:${item.size}").build().toString() else uri.toString())
              row.bindString(4, if (part) title + "." + (i + 1).toString().padStart(3, '0') else title)
              row.bindLong(5, if (item.folder) 1L else 0L)
              row.bindLong(6, if (part) minOf(chunkSize, item.size - start) else item.size)
              row.bindLong(7, item.modified)
              val key = row.executeInsert()
              if (item.folder) parents[item.path] = key
            }
          }
        }
      }
    }
  }

  fun cancel() {
    signal.cancel()
    runCatching { reading?.close() }
    runCatching { writing?.close() }
  }

  fun enqueue(context: Context): Boolean {
    val from = source.primary()?.path?.lowercase()
    val to = destination.primary()?.path?.lowercase()
    val error = when {
      source.local && SettingsStore.get(context).conceals(source.file) -> R.string.hidden_copy
      from != null && to != null && (to == from || to.startsWith("$from/")) -> R.string.paste_error_into_itself
      !TransferService.enqueue(context,
        FileClipboardState(ClipboardMode.Copy, listOf(if (source.local) source.file.path else name)),
        if (importing) destination.file else File(label), device = copy(),
      ) -> R.string.clipboard_busy
      else -> return true
    }
    Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
    return false
  }

  fun execute(context: Context, cancelled: () -> Boolean, report: (Progress) -> Unit): PasteResult =
    Session(context, this, cancelled, report).run()
}

internal object DeviceCopies {
  @Volatile private var database: SQLiteDatabase? = null

  fun db(context: Context) = database ?: synchronized(this) {
    database ?: SQLiteDatabase.openOrCreateDatabase(File(context.noBackupFilesDir, "devices.db"), null).apply {
      enableWriteAheadLogging()
      execSQL("CREATE TABLE IF NOT EXISTS jobs(id TEXT PRIMARY KEY, source TEXT, destination TEXT, name TEXT, label TEXT)")
      execSQL("""CREATE TABLE IF NOT EXISTS entries(
        id INTEGER PRIMARY KEY, job TEXT, parent INTEGER, source TEXT, name TEXT, dir INTEGER, size INTEGER,
        modified INTEGER, target TEXT, serial TEXT, stage TEXT, UNIQUE(job,source))""")
      if (version == 0) transaction {
        execSQL("ALTER TABLE entries ADD COLUMN digest BLOB")
        version = 1
      }
      execSQL("CREATE INDEX IF NOT EXISTS byJob ON entries(job,id)")
      database = this
    }
  }

  fun pending(context: Context): List<DeviceCopy> =
    db(context).rawQuery("""SELECT j.source,j.destination,j.name,j.label,j.id,COUNT(e.target),COUNT(e.id)-COUNT(e.target),
      MIN(CASE WHEN e.serial LIKE 'direct:%' THEN substr(e.serial,8) END)
      FROM jobs j LEFT JOIN entries e ON j.id=e.job AND e.dir=0 GROUP BY j.id ORDER BY j.rowid DESC""", null).use { rows ->
      buildList {
        while (rows.moveToNext()) add(DeviceCopy(
          rows.getString(0).toUri(), rows.getString(1).toUri(), rows.getString(2), rows.getString(3),
          rows.getString(4), rows.getInt(5), rows.getInt(6), rows.getString(7),
        ))
      }
    }

  fun forget(context: Context, id: String) {
    val db = db(context)
    db.transaction(exclusive = false) {
      db.delete("entries", "job=?", arrayOf(id))
      db.delete("jobs", "id=?", arrayOf(id))
    }
    com.local.filemanager.TreeGrants.done(context, finished = id)
  }
}

private data class Entry(
  val uri: Uri, val name: String, val directory: Boolean, val size: Long, val modified: Long, val flags: Int = 0,
)

private class Session(
  private val context: Context, private val job: DeviceCopy, private val cancelled: () -> Boolean,
  private val report: (Progress) -> Unit,
) {
  private val resolver = context.contentResolver
  private val db = DeviceCopies.db(context)
  private val buffer = ByteArray(128 * 1024)
  private val columns = arrayOf(
    Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
    Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
  )

  private fun ready() = check(!cancelled())

  private fun documents(uri: Uri, children: Boolean, visit: (Entry) -> Unit) {
    val query = if (children) DocumentsContract.buildChildDocumentsUriUsingTree(uri, DocumentsContract.getDocumentId(uri)) else uri
    val deadline = SystemClock.elapsedRealtime() + 30_000L
    while (true) {
      ready()
      checkNotNull(resolver.query(query, columns, null, null, null, job.signal)).use { rows ->
        check(!rows.extras.containsKey(DocumentsContract.EXTRA_ERROR))
        if (!rows.extras.getBoolean(DocumentsContract.EXTRA_LOADING)) {
          while (rows.moveToNext()) {
            ready()
            val document = DocumentsContract.buildDocumentUriUsingTree(uri, rows.getString(0))
            visit(Entry(document, rows.getString(1), rows.getString(2) == Document.MIME_TYPE_DIR,
              if (rows.isNull(3)) -1 else rows.getLong(3), rows.getLong(4), rows.getInt(5)))
          }
          return
        }
      }
      check(SystemClock.elapsedRealtime() < deadline)
      Thread.sleep(250)
    }
  }

  private fun inspect(uri: Uri): Entry {
    if (uri.local) {
      val file = Trash.original(uri.file.path)
      check(!FileOperations.staging(file.path) && (file.isFile || file.isDirectory))
      return Entry(uri, file.name, file.isDirectory, file.length(), file.lastModified())
    }
    var item: Entry? = null
    documents(uri, false) { item = it }
    return checkNotNull(item)
  }

  // plan on disk before creating anything so a retry has the original list, even after a disconnect
  private fun scan() {
    if (db.rawQuery("SELECT 1 FROM entries WHERE job=? LIMIT 1", arrayOf(job.id)).use { it.moveToFirst() }) return
    db.transaction(exclusive = false) {
      db.compileStatement("INSERT INTO entries(job,parent,source,name,dir,size,modified) VALUES(?,?,?,?,?,?,?)").use { insert ->
        fun add(parent: Long, item: Entry) {
          ready()
          if (!FileOperations.isValidName(item.name)) {
            job.shortage = Space(0L, 0L, null, false, Obstacle(R.string.copy_bad_name, item.name))
            error("name")
          }
          insert.bindString(1, job.id)
          insert.bindLong(2, parent)
          insert.bindString(3, item.uri.toString())
          insert.bindString(4, item.name)
          insert.bindLong(5, if (item.directory) 1L else 0L)
          insert.bindLong(6, if (item.directory) 0L else item.size)
          insert.bindLong(7, item.modified)
          insert.executeInsert()
        }
        val source = inspect(job.source)
        check(source.directory && source.name == job.name)
        add(0, source)
        var last = 0L
        while (true) {
          val next = db.rawQuery("SELECT id,source FROM entries WHERE job=? AND id>? AND dir=1 ORDER BY id LIMIT 1",
            arrayOf(job.id, last.toString())).use { rows ->
            if (!rows.moveToFirst()) null else rows.getLong(0) to rows.getString(1).toUri()
          } ?: break
          ready()
          last = next.first
          val folder = next.second
          fun local(file: File) {
            if (!staged(file.name) && !FileOperations.staging(file.path)) add(last, inspect(Uri.fromFile(file)))
          }
          if (!folder.local) documents(folder, true) { if (!staged(it.name)) add(last, it) }
          else if (Build.VERSION.SDK_INT >= 26) Files.newDirectoryStream(folder.file.toPath()).use { files ->
            for (path in files) local(path.toFile())
          } else for (file in checkNotNull(folder.file.listFiles())) local(file)
        }
      }
    }
  }

  private inner class Folder(val uri: Uri, val serial: String? = null) {
    private val names = HashSet<String>()
    private val ids = HashSet<Uri>()
    val staging: Boolean
    init {
      if (uri.local) {
        checkLocal()
        staging = true
      } else {
        val folder = inspect(uri)
        check(folder.directory && folder.flags and Document.FLAG_DIR_SUPPORTS_CREATE != 0)
        staging = uri.authority == "com.android.externalstorage.documents" ||
          folder.flags and Document.FLAG_SUPPORTS_RENAME != 0
        documents(uri, true) { names.add(it.name.lowercase()); ids.add(it.uri) }
      }
    }

    fun checkLocal() {
      check(uri.file.available(root) && (serial == null || serial == stamp(uri.file.path, true)))
    }

    fun pending(target: Uri, name: String): Boolean {
      if (target in ids && inspect(target).name == name) return true
      check(name.lowercase() !in names)
      return false
    }

    fun verified(target: Uri, item: Entry, identity: String?, expected: ByteArray?, record: (ByteArray) -> Unit = {}): Boolean {
      if (uri.local) {
        checkLocal()
        if (target.file.parentFile != uri.file || !target.file.exists()) return false
        if (item.directory && (identity == null || stamp(target.file.path, true) != identity)) return false
      } else if (target !in ids) return false
      val existing = inspect(target)
      if (existing.directory != item.directory) return false
      if (item.directory) return true
      if (item.size >= 0 && existing.size >= 0 && item.size != existing.size) return false
      publish(true)
      val source = digest(item.uri, item.size)
      if (expected != null && !source.contentEquals(expected)) throw Changed()
      val matches = source.contentEquals(digest(target, existing.size))
      unchanged(item)
      if (matches) record(source)
      return matches
    }

    fun name(item: Entry): String {
      if (uri.local) {
        checkLocal()
        return FileOperations.uniqueDestination(uri.file, item.name, item.directory).name
      }
      var name = item.name
      var index = 1
      while (name.lowercase() in names) name = FileOperations.numberedName(item.name, item.directory, index++)
      return name
    }

    fun clean(partial: Uri, marker: String, identity: String?) {
      if (partial.local) {
        checkLocal()
        if (partial.file.parentFile != uri.file) return
        check(partial.file.name == marker)
        if (partial.file.exists()) {
          check(identity != null && stamp(partial.file.path, true) == identity)
          remove(partial)
        }
      } else if (partial in ids) {
        val existing = inspect(partial)
        check(!existing.directory && existing.name == marker)
        remove(partial)
        ids.remove(partial)
        names.remove(existing.name.lowercase())
      }
    }

    fun renamed(stage: Uri, marker: String, name: String): Uri {
      val target = checkNotNull(DocumentsContract.renameDocument(resolver, stage, name))
      check(target.authority == uri.authority && inspect(target).name == name)
      names.remove(marker.lowercase())
      ids.remove(stage)
      names.add(name.lowercase())
      ids.add(target)
      return target
    }

    fun create(name: String, type: String): Uri {
      ready()
      check(FileOperations.isValidName(name))
      if (uri.local) {
        val file = Trash.original(File(uri.file, name).path)
        check(!FileOperations.staging(file.path))
        check(if (type == Document.MIME_TYPE_DIR) file.mkdir() else file.createNewFile())
        return Uri.fromFile(file)
      }
      check(name.lowercase() !in names)
      val created = checkNotNull(DocumentsContract.createDocument(resolver, uri, type, name))
      check(created.authority == uri.authority && DocumentsContract.getTreeDocumentId(created) ==
        DocumentsContract.getTreeDocumentId(uri) && ids.add(created))
      names.add(name.lowercase())
      return created
    }
  }

  private var progress = Progress(file = job.name)
  private var last = 0L
  private var previous = 0L
  private var started = 0L
  private var copied = 0L

  private fun publish(checking: Boolean, force: Boolean = false) {
    val now = SystemClock.elapsedRealtime()
    if (!force && now - last < 180L) return
    last = now
    var speed = progress.speed
    if (now - started >= 750L) {
      speed = (copied - previous) * 1000L / (now - started)
      previous = copied
      started = now
    }
    progress = progress.copy(copied = copied, checking = checking, speed = speed)
    report(progress)
  }

  private fun digest(uri: Uri, expected: Long, output: OutputStream? = null): ByteArray {
    val digest = MessageDigest.getInstance("SHA-256")
    var size = 0L
    val segment = uri.fragment?.takeIf { uri.local }
    val input = if (uri.local) Trash.original(uri.file.path).inputStream()
      else checkNotNull(resolver.openAssetFileDescriptor(uri, "r", job.signal)).createInputStream()
    input.use {
      if (segment != null) {
        val start = segment.substringBefore(':').toLong()
        require(start >= 0 && expected in 1..chunkSize && start <= segment.substringAfter(':').toLong() - expected)
        (it as java.io.FileInputStream).channel.position(start)
      }
      job.reading = it
      while (true) {
        ready()
        if (segment != null && size == expected) break
        val n = if (segment == null) it.read(buffer) else it.read(buffer, 0, minOf(buffer.size.toLong(), expected - size).toInt())
        if (n < 0) break
        size += n
        check(expected < 0 || size <= expected)
        digest.update(buffer, 0, n)
        if (output != null) {
          output.write(buffer, 0, n)
          job.throttle?.invoke(n)
          copied += n
          job.written += n
        }
        publish(output == null)
      }
    }
    job.reading = null
    check(expected < 0 || size == expected)
    return digest.digest()
  }

  private fun remove(uri: Uri) {
    if (uri.local) check(Trash.original(uri.file.path).isFile && uri.file.delete())
    else check(DocumentsContract.deleteDocument(resolver, uri))
  }

  private class Changed : Exception()

  private fun unchanged(item: Entry) {
    val current = inspect(item.uri)
    val total = item.uri.fragment?.takeIf { item.uri.local }?.substringAfter(':')?.toLong() ?: item.size
    if (current.directory != item.directory || !item.uri.local && current.name != item.name ||
      !item.directory && (current.size != total || current.modified != item.modified)) throw Changed()
  }

  private fun copy(id: Long, item: Entry, folder: Folder, name: String, expected: ByteArray?): Pair<Uri, ByteArray> {
    val stageName = if (folder.staging) ".fenox-${job.id}-$id.part" else name
    val type = if (folder.staging) "application/octet-stream"
      else FileSharing.mimeTypeFor(File(name)).takeUnless { it == "*/*" } ?: "application/octet-stream"
    val stage = folder.create(stageName, type)
    val identity = if (stage.local) checkNotNull(stamp(stage.file.path, true)) else null
    try {
      val serial = if (folder.staging) identity else "direct:$name"
      db.execSQL("UPDATE entries SET stage=?,serial=? WHERE id=?", arrayOf<Any?>(stage.toString(), serial, id))
      if (!folder.staging) {
        val actual = inspect(stage)
        if (actual.name != name) db.execSQL("UPDATE entries SET serial=? WHERE id=?", arrayOf<Any>("direct:${actual.name}", id))
        check(!actual.directory && actual.name == name)
      }
      ready()
      val output = if (stage.local) stage.file.outputStream()
        else checkNotNull(resolver.openAssetFileDescriptor(stage, "w", job.signal)).createOutputStream()
      val before = copied
      val hash = output.use {
        job.writing = it
        val result = digest(item.uri, item.size, it)
        if (stage.local && it is FileOutputStream) it.fd.sync()
        result
      }
      publish(true)
      if (expected != null && !hash.contentEquals(expected)) throw Changed()
      check(hash.contentEquals(digest(stage, copied - before)))
      unchanged(item)
      ready()
      if (!folder.staging) return stage to hash
      if (stage.local) {
        folder.checkLocal()
        val target = Trash.original(File(folder.uri.file, name).path)
        check(!FileOperations.staging(target.path))
        Trash.transfer(stage.file, target, false) { !cancelled() && stamp(stage.file.path, true) == identity }
        return Uri.fromFile(target) to hash
      }
      return folder.renamed(stage, stageName, name) to hash
    } catch (error: Exception) {
      runCatching {
        if (folder.staging && (if (stage.local) stamp(stage.file.path, true) == identity else inspect(stage).name == stageName)) {
          remove(stage)
          db.execSQL("UPDATE entries SET stage=NULL,serial=NULL WHERE id=?", arrayOf(id))
        }
      }
      throw error
    } finally {
      job.writing = null
      job.reading = null
    }
  }

  private fun loadFolder(id: Long): Folder {
    if (id == 0L) return Folder(job.destination)
    return db.rawQuery("SELECT target,serial FROM entries WHERE id=?", arrayOf(id.toString())).use {
      check(it.moveToFirst() && !it.isNull(0))
      Folder(it.getString(0).toUri(), it.getString(1))
    }
  }

  private fun discardStages() {
    val stages = db.rawQuery("SELECT id,parent,stage,serial FROM entries WHERE job=? AND stage IS NOT NULL AND target IS NULL",
      arrayOf(job.id)).use { rows ->
      buildList {
        while (rows.moveToNext()) {
          ready()
          val id = rows.getLong(0)
          if (rows.getString(3)?.startsWith("direct:") == true) continue
          val parent = rows.getLong(1)
          val folder = if (parent == 0L) loadFolder(parent) else runCatching { loadFolder(parent) }.getOrNull() ?: continue
          folder.clean(rows.getString(2).toUri(), ".fenox-${job.id}-$id.part", rows.getString(3))
          add(id)
        }
      }
    }
    for (id in stages) db.execSQL("UPDATE entries SET stage=NULL,serial=NULL WHERE id=?", arrayOf(id))
  }

  private fun space(): Space {
    val volume = Volume(Destination.device(context, job.destination))
    val siblings = HashSet<String>()
    var parent = -1L
    db.rawQuery("SELECT size,dir,name,parent FROM entries WHERE job=? AND target IS NULL ORDER BY parent,id", arrayOf(job.id)).use { rows ->
      while (rows.moveToNext()) {
        ready()
        if (parent != rows.getLong(3)) {
          parent = rows.getLong(3)
          siblings.clear()
        }
        volume.inspect(rows.getString(2), rows.getLong(0), siblings)
        volume.add(rows.getLong(0), rows.getInt(1) != 0)
      }
    }
    val cost = volume.budget()
    job.budget = cost
    return volume.check(cost)
  }

  private fun transfer() {
    db.rawQuery("SELECT COUNT(*),MIN(size),SUM(size) FROM entries WHERE job=? AND dir=0",
      arrayOf(job.id)).use {
      check(it.moveToFirst())
      progress = progress.copy(count = it.getInt(0).coerceAtLeast(1), total = if (it.getLong(1) < 0) 0L else it.getLong(2))
    }
    started = SystemClock.elapsedRealtime()
    publish(false, true)
    var parent = -1L
    var folder: Folder? = null
    var index = 0
    var errors = 0
    // keep the result set stable when the cursor moves to another window
    db.rawQuery("SELECT id,parent,source,name,dir,size,modified,target,stage,serial,digest FROM entries WHERE job=? ORDER BY id",
      arrayOf(job.id)).use { rows ->
      while (rows.moveToNext()) {
        ready()
        val id = rows.getLong(0)
        val item = Entry(rows.getString(2).toUri(), rows.getString(3), rows.getInt(4) == 1, rows.getLong(5), rows.getLong(6))
        val saved = rows.getString(7)?.toUri()
        val expected = if (rows.isNull(10)) null else rows.getBlob(10)
        if (!item.directory) progress = progress.copy(index = index++, file = item.name)
        val before = copied
        try {
          if (parent != rows.getLong(1)) {
            parent = rows.getLong(1)
            folder = null
            folder = loadFolder(parent)
          }
          val dir = folder ?: continue
          unchanged(item)
          if (saved != null) {
            if (dir.verified(saved, item, rows.getString(9), expected)) {
              if (!item.directory) {
                copied += item.size.coerceAtLeast(0)
                previous = copied
                publish(true)
              }
              errors = 0
              continue
            }
            db.execSQL("UPDATE entries SET target=NULL,serial=NULL WHERE id=?", arrayOf(id))
          }
          if (!rows.isNull(8)) {
            val partial = rows.getString(8).toUri()
            val serial = rows.getString(9)
            if (serial?.startsWith("direct:") == true) {
              if (dir.pending(partial, serial.removePrefix("direct:"))) {
                check(dir.verified(partial, item, null, expected) { hash ->
                  db.execSQL("UPDATE entries SET target=stage,stage=NULL,serial=NULL,digest=? WHERE id=?", arrayOf(hash, id))
                })
                copied += item.size.coerceAtLeast(0)
                previous = copied
                publish(true)
                continue
              }
            } else dir.clean(partial, ".fenox-${job.id}-$id.part", serial)
          }
          val name = dir.name(item)
          if (item.uri.local && item.uri.fragment != null && name != item.name) throw Changed()
          val (target, hash) = if (item.directory) dir.create(name, Document.MIME_TYPE_DIR) to null
            else copy(id, item, dir, name, expected)
          val serial = if (target.local && item.directory) checkNotNull(stamp(target.file.path, true)) else null
          db.execSQL("UPDATE entries SET target=?,serial=?,stage=NULL,digest=? WHERE id=?",
            arrayOf<Any?>(target.toString(), serial, hash, id))
          errors = 0
          publish(false)
        } catch (error: Exception) {
          copied = before
          previous = copied
          if (cancelled() || saved != null || error is Changed) throw error
          if (++errors % 3 == 0) inspect(job.provider)
        }
      }
    }
    check(!db.rawQuery("SELECT 1 FROM entries WHERE job=? AND target IS NULL LIMIT 1", arrayOf(job.id)).use { it.moveToFirst() })
  }

  fun run(): PasteResult {
    return try {
      if (job.source.local && SettingsStore.get(context).conceals(job.source.file)) {
        job.shortage = Space(0L, 0L, 0L, true, Obstacle(R.string.hidden_copy, ""))
        return PasteResult(failed = listOf(PasteFailure(job.name, PasteIssue.Failed)))
      }
      scan()
      discardStages()
      val room = space()
      if (room.blocked) {
        job.shortage = room
        return PasteResult(failed = listOf(PasteFailure(job.name, PasteIssue.Failed)))
      }
      if (room.uncertain) room.warn(context)
      transfer()
      report(progress.copy(copied = copied, checking = false, finishing = true))
      val paths = if (job.importing) db.rawQuery("SELECT target FROM entries WHERE job=? AND parent=0", arrayOf(job.id)).use {
        check(it.moveToFirst())
        listOf(it.getString(0).toUri().file.path)
      } else emptyList()
      DeviceCopies.forget(context, job.id)
      PasteResult(completedSources = listOf(job.name), completedDestinations = paths, verified = true)
    } catch (error: Exception) {
      if (cancelled()) PasteResult(stopped = true)
      else if (error is Changed) PasteResult(failed = listOf(PasteFailure(job.name, PasteIssue.Changed)))
      else PasteResult(failed = listOf(PasteFailure(job.name, PasteIssue.Failed)))
    }
  }
}
