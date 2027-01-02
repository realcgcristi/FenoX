package com.local.filemanager.transfer

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.widget.Toast
import com.local.filemanager.R
import com.local.filemanager.data.*
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private fun Location.Device.backupUri(path: String): Uri {
  val root = DocumentsContract.getDocumentId(folder)
  return DocumentsContract.buildDocumentUriUsingTree(folder, root + (if (root.endsWith(':')) "" else "/") + path)
}

internal fun Location.Device.missingBackup(
  paths: Sequence<Pair<String, Boolean>>, list: (Location.Device) -> Listing,
): Set<String> {
  check(archiveDrive())
  val missing = hashSetOf<String>()
  val folders = hashMapOf("" to this)
  for ((parent, entries) in paths.groupBy { it.first.substringBeforeLast('/', "") }) {
    if (parent in missing) {
      entries.mapTo(missing) { it.first }
      continue
    }
    val directory = folders.getValue(parent)
    val children = list(directory).items.groupBy { it.name.lowercase() }
    for ((path, folder) in entries) {
      val name = path.substringAfterLast('/')
      val item = children[name.lowercase()]?.single()
      if (item == null) {
        missing += path
      } else {
        check(item.name == name && item.folder == folder && item.grant?.uri == backupUri(path))
        if (folder) folders[path] = directory.child(item) as Location.Device
      }
    }
  }
  return missing
}

// only the live queue holds the server sessions
internal class ServerCopy(
  val origin: Location,
  val target: Location,
  val items: List<LinkedItem>,
  val label: String,
  val backup: Boolean = false,
  restored: String? = null,
  val conflicts: List<LinkedItem> = emptyList(),
  val request: String? = null, private val verified: (() -> Unit)? = null,
) {
  @Volatile var ticket: String? = restored
    private set
  @Volatile var interrupted = false
  val retry = restored != null
  val localTarget = target.local()
  val cloudUpload = !backup && origin.local() != null && target is Location.Server && target.client.cloud && target.writable
  private var skip = false
  private var preserved = 0
  private var reassigned = 0
  @Volatile var budget: Budget? = null
  var throttle: ((Int) -> Unit)? = null
  @Volatile var shortage: Space? = null
  var failure: Exception? = null
    private set
  @Volatile private var reading: Closeable? = null
  @Volatile private var writing: Closeable? = null

  companion object {
    private val temporary = ConcurrentHashMap.newKeySet<String>()
    fun staging(path: String) = path in temporary
  }

  fun enqueue(context: Context, skipConflicts: Boolean? = null): Boolean {
    if (items.isEmpty() || origin.same(target) || target is Location.Server && items.any { reserved(it.name) }) return false
    if (conflicts.isNotEmpty() && skipConflicts == null) return false
    skip = skipConflicts == true
    val volume = if (origin.local() != null) target else if (localTarget != null) origin else null
    if (ticket == null && (cloudUpload || volume?.archiveDrive() == true && (backup || volume is Location.Server))) {
      ticket = UUID.randomUUID().toString()
    }
    val paths = items.map { item -> origin.local()?.let { File(it, item.name).path } ?: item.name }
    return TransferService.enqueue(context, FileClipboardState(ClipboardMode.Copy, paths),
      localTarget ?: File(label), server = this)
  }

  internal class HiddenSelection : IllegalStateException()

  private fun visible(context: Context) {
    val source = origin.onPhone() ?: return
    if (localTarget != null) return
    val settings = SettingsStore.get(context)
    if (items.any { settings.conceals(File(source, it.name)) }) {
      val error = HiddenSelection()
      failure = error
      throw error
    }
  }

  fun hold(context: Context, cancelled: () -> Boolean) {
    check(cloudUpload && ticket == null && items.isNotEmpty())
    ticket = UUID.randomUUID().toString()
    record(context, cancelled)
    TransferService.changed()
  }

  fun record(context: Context, cancelled: () -> Boolean = { false }) {
    visible(context)
    if (backup) checkNotNull(ticket)
    if (!retry) ticket?.let {
      val files = mutableMapOf<String, Pair<String, String>>()
      val manifest = if (cloudUpload) Session(context, cancelled) {}.capture(files) else null
      ServerLedger.get(context).register(it, this, manifest, files)
    }
  }

  fun finish(context: Context, result: PasteResult) {
    ticket?.let { ServerLedger.get(context).finish(it, result, backup, interrupted) }
    if (result.verified && !result.stopped && !interrupted) verified?.invoke()
  }

  fun cancel() {
    runCatching { reading?.close() }
    runCatching { writing?.close() }
  }

  fun notice(context: Context, result: PasteResult) {
    val label = when {
      result.stopped -> context.getString(R.string.transfer_cancelled)
      failure is UnsafeRename -> context.getString(R.string.remote_exclusive)
      failure is HiddenSelection -> context.getString(R.string.hidden_copy)
      cloudUpload && result.failed.isNotEmpty() -> context.getString(R.string.transfer_interrupted)
      else -> context.getString(R.string.connected_finished, result.pastedCount, result.skipped.size, result.failed.size)
    }
    val conflict = if (cloudUpload && !result.stopped && SettingsStore.get(context).recording)
      result.failed.firstOrNull { it.issue == PasteIssue.Changed && !it.path.startsWith('.') && "/." !in it.path } else null
    val summary = buildString {
      append(label)
      if (conflict != null) append("\n").append(conflict.path)
      if (preserved > 0) append("\n").append(context.getString(R.string.remote_date_kept)).append(" · ").append(preserved)
      if (reassigned > 0) append("\n").append(context.getString(R.string.remote_date_assigned)).append(" · ").append(reassigned)
    }
    Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
  }

  private class Conflict : Exception()
  private data class Step(val location: Location, val item: LinkedItem, val path: String)

  fun execute(context: Context, cancelled: () -> Boolean, report: (Progress) -> Unit): PasteResult {
    visible(context)
    val session = Session(context, cancelled, report)
    return session.run()
  }

  private inner class Session(
    val context: Context, val cancelled: () -> Boolean, val report: (Progress) -> Unit,
  ) {
    private val queuedCloud = cloudUpload && ticket != null
    private val ledger by lazy { ServerLedger.get(context) }
    private var prior = emptyMap<String, String?>()
    private var missing = emptySet<String>()
    private var queued = emptyMap<String, Pair<String, String>>()
    private var done = 0L
    private var cached = false
    private var total = 0L
    private var index = -1
    private var last = 0L
    private val volume = Volume(when (target) {
      is Location.Device -> Destination.device(context, target.folder)
      is Location.Local -> Destination(target.local())
      is Location.Server -> Destination(null, windows = target.client.address.startsWith("smb:", true))
    })
    private val completed = mutableListOf<String>()
    private val destinations = mutableListOf<String>()
    private val skipped = mutableListOf<String>()
    private val failed = mutableListOf<PasteFailure>()
    private val plan = linkedMapOf<LinkedItem, List<Step>>()
    private val chunk by lazy { ByteArray(1024 * 1024) }

    private fun ready() = check(!cancelled())

    fun capture(files: MutableMap<String, Pair<String, String>>): Sequence<Pair<String, LinkedItem>> {
      val current = page(origin).items.toHashSet()
      val names = hashSetOf<String>()
      val steps = mutableListOf<Step>()
      for (item in items) {
        check(item in current && names.add(item.name.lowercase()))
        scan(origin, item, steps)
      }
      for (step in steps) if (!step.item.folder) {
        ready()
        val file = File(checkNotNull(step.location.local()), step.item.name)
        val before = checkNotNull(version(file))
        val hash = step.location.read(context, step.item) { digest(it, step.item).serial() }
        check(version(file) == before)
        files[step.path] = before to hash
      }
      return steps.asSequence().map { ready(); it.path to it.item }
    }

    private fun clean(target: Location.Device, id: String) {
      val steps = plan.values.asSequence().flatten()
      missing = target.missingBackup(steps.filter { it.item.folder || prior[it.path] != null }
        .map { it.path to it.item.folder }, ::page)
      val (parent, uri, marker) = ledger.partial(id) ?: return
      val path = steps.single { it.item.folder && target.backupUri(it.path) == parent }.path
      check(marker.startsWith(".fenox-$id-") && staged(marker) && target.backupUri("$path/$marker") == uri)
      if (path in missing) return
      val matches = page(Location.Device(listOf(parent))).items.filter { it.grant?.uri == uri || it.name.equals(marker, true) }
      if (matches.isEmpty()) return
      val entry = matches.single()
      check(entry.grant?.uri == uri && entry.name == marker)
      check(!entry.folder && entry.supports(Document.FLAG_SUPPORTS_DELETE))
      ready()
      check(DocumentsContract.deleteDocument(context.contentResolver, uri))
    }

    private fun scan(location: Location, item: LinkedItem, steps: MutableList<Step>, path: String = item.name, depth: Int = 0) {
      ready()
      volume.inspect(item.name, item.bytes)
      require(FileOperations.isValidName(item.name) && depth < 96)
      steps += Step(location, item, path)
      if (!item.folder) {
        total = if (item.bytes < 0 || total < 0) -1 else Math.addExact(total, item.bytes)
        return
      }
      val child = location.child(item)
      check(!child.same(target))
      val children = page(child).items.filterNot { child.excluded(it.name) }
      if (child is Location.Local) {
        val listed = checkNotNull(child.directory.listFiles()).filterNot {
          backup && it.isHidden || child.excluded(it.name) || Trash.reserved(it.path) || FileOperations.staging(it.path)
        }.map { it.name }
        check(listed.toSet() == children.mapTo(hashSetOf()) { it.name })
      }
      val siblings = HashSet<String>()
      for (entry in children) volume.inspect(entry.name, entry.bytes, siblings)
      check(volume.budget().problem?.blocks != true)
      for (entry in children) scan(child, entry, steps, "$path/${entry.name}", depth + 1)
    }

    private fun publish(item: LinkedItem, checking: Boolean = false, force: Boolean = false) {
      val now = SystemClock.elapsedRealtime()
      if (force || now - last >= 120) {
        report(Progress(index, item.name, done, total.coerceAtLeast(0L), checking = checking, count = items.size))
        last = now
      }
    }

    private fun digest(source: InputStream, item: LinkedItem, write: ((InputStream) -> Unit)? = null): ByteArray {
      val hash = MessageDigest.getInstance("SHA-256")
      var size = 0L
      val stream = object : FilterInputStream(source) {
        override fun read(): Int {
          val one = ByteArray(1)
          return if (read(one, 0, 1) == -1) -1 else one[0].toInt() and 255
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
          ready()
          val n = super.read(b, off, len)
          if (n > 0) {
            hash.update(b, off, n)
            size = Math.addExact(size, n.toLong())
            check(item.bytes < 0 || size <= item.bytes)
            if (write != null && !cached) {
              throttle?.invoke(n)
              done += n
            }
            publish(item, write == null || cached)
          }
          return n
        }
      }
      reading = source
      try {
        if (write == null) {
          val buffer = ByteArray(128 * 1024)
          while (stream.read(buffer) != -1) ready()
        } else write(stream)
        check(item.bytes < 0 || size == item.bytes)
        return hash.digest()
      } finally {
        reading = null
      }
    }

    private fun local(input: InputStream, item: LinkedItem, folder: Location.Local): ByteArray {
      val parent = checkNotNull(folder.local())
      val before = checkNotNull(stamp(parent.path, true))
      val output = Trash.original(File(parent, item.name).path)
      check(!output.exists() && parent.canonicalFile == parent)
      val stage = File.createTempFile(".fenox-", ".part", parent)
      temporary.add(stage.path)
      val id = checkNotNull(stamp(stage.path, true))
      try {
        val expected = digest(input, item) { stream ->
          stage.outputStream().use { out ->
            writing = out
            stream.copyTo(out, 128 * 1024)
            out.fd.sync()
          }
        }
        val saved = checkNotNull(stamp(stage.path))
        publish(item, true, true)
        val actual = stage.inputStream().use { digest(it, item) }
        check(actual.contentEquals(expected))
        ready()
        Trash.transfer(stage, output, false) {
          before == stamp(parent.path, true) && stage.canonicalFile == stage && stamp(stage.path) == saved &&
            stamp(stage.path, true) == id
        }
        return actual
      } finally {
        if (stage.canonicalFile == stage && stamp(stage.path, true) == id) stage.delete()
        temporary.remove(stage.path)
      }
    }

    private fun <T> read(step: Step, block: (InputStream) -> T): T {
      val (source, item) = step
      return source.read(context, item) stream@{ input ->
        if (queued.isEmpty()) return@stream block(input)
        val file = File(checkNotNull(source.local()), item.name)
        val (captured, hash) = queued.getValue(step.path)
        check(input is FileInputStream && version(file) == captured)
        val proof = MessageDigest.getInstance("SHA-256")
        val part = MessageDigest.getInstance("SHA-256")
        val chunks = ArrayDeque<ByteArray>()
        val data = java.io.DataInputStream(input)
        var remaining = item.bytes
        fun next(): Int {
          ready()
          val size = minOf(remaining, chunk.size.toLong()).toInt()
          data.readFully(chunk, 0, size)
          part.update(chunk, 0, size)
          remaining -= size
          return size
        }
        while (remaining > 0) {
          val size = next()
          proof.update(chunk, 0, size)
          chunks.addLast(part.digest())
          publish(item, true)
        }
        check(input.read() < 0 && proof.digest().serial() == hash && version(file) == captured)
        input.channel.position(0)
        remaining = item.bytes
        // check every block again before it can leave the phone
        block(object : InputStream() {
          var offset = 0
          var end = 0

          override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
          }

          override fun read(bytes: ByteArray, start: Int, length: Int): Int {
            if (length == 0) return 0
            if (offset == end) {
              if (remaining == 0L) return -1
              end = next()
              check(part.digest().contentEquals(chunks.removeFirst()))
              offset = 0
            }
            val count = minOf(length, end - offset)
            chunk.copyInto(bytes, start, offset, offset + count)
            offset += count
            return count
          }

          override fun close() = input.close()
        })
      }
    }

    private fun copy(step: Step, folder: Location) {
      val start = done
      var retries = 0
      while (true) {
        try {
          write(step, folder)
          return
        } catch (failure: Exception) {
          // only replay a write when the destination rejects replacement
          if (folder !is Location.Server || !folder.client.createOnly || step.location !is Location.Local) throw failure
          RemoteCopies.retry(failure, retries++, ::ready)
          done = start
        }
      }
    }

    private fun write(step: Step, folder: Location) {
      val (source, item) = step
      ready()
      publish(item, force = true)
      val listing = page(folder)
      check(listing.writable)
      source.current(context, item)
      val collisions = listing.items.filter { it.name.equals(item.name, true) }
      if (collisions.isNotEmpty()) {
        val existing = collisions.singleOrNull() ?: throw Conflict()
        check(step.path in prior)
        if (existing.name != item.name || existing.folder || existing.remote?.ambiguous == true) throw Conflict()
        publish(item, true, true)
        val saved = prior[step.path]
        val guaranteed = source is Location.Server && source.client.address.startsWith("https:", true) &&
          item.remote?.revision != null
        val expected = if (guaranteed && saved != null) saved else read(step) { digest(it, item).serial() }
        check(saved == null || saved == expected)
        if (item.bytes >= 0 && existing.bytes >= 0 && item.bytes != existing.bytes ||
          folder.read(context, existing) { digest(it, existing).serial() } != expected) throw Conflict()
        source.current(context, item)
        folder.current(context, existing)
        ledger.verified(checkNotNull(ticket), step.path, expected)
        done += existing.bytes.coerceAtLeast(0)
        publish(item, true, true)
        return
      }
      var document: Uri? = null
      val staging = backup && folder is Location.Device
      val saved = prior[step.path]
      if (saved != null) {
        check(staging && step.path in missing)
        check(read(step) { digest(it, item).serial() } == saved)
      }
      val name = if (staging) ".fenox-${checkNotNull(ticket)}-${UUID.randomUUID()}.part" else item.name
      try {
        fun write(input: InputStream) = when (folder) {
          is Location.Local -> local(input, item, folder)
          is Location.Server -> digest(input, item) {
            val proof = if (queuedCloud) UploadProof(queued.getValue(step.path).second, ready = ::ready) else null
            folder.client.upload(folder.path + item.name, it, item.bytes, item.modified, context, proof)
          }
          is Location.Device -> digest(input, item) { stream ->
            val resolver = context.contentResolver
            val mime = if (staging) "application/octet-stream" else item.grant?.type ?: FileSharing.mimeTypeFor(File(item.name))
            if (staging) check(listing.items.none { it.name.equals(name, true) })
            val uri = checkNotNull(DocumentsContract.createDocument(resolver, folder.folder, mime, name))
            check(uri.authority == folder.folder.authority && DocumentsContract.getTreeDocumentId(uri) == folder.tree)
            check(uri !in folder.trail && listing.items.none { it.grant?.uri == uri })
            document = uri
            if (staging) ledger.stage(checkNotNull(ticket), folder.folder, uri, name)
            checkNotNull(resolver.openOutputStream(uri, "w")).use { out ->
              writing = out
              stream.copyTo(out, 128 * 1024)
            }
          }
        }
        val server = source as? Location.Server
        val incoming = server?.let { RemoteCopies(context, it) }
        val remote = item.remote
        val expected = if (incoming != null && remote != null && incoming.possible(remote)) {
          val start = done
          cached = true
          try {
            incoming.receive(remote, ::ready, { bytes ->
              val added = start + bytes - done
              if (added in 1..131072L) throttle?.invoke(added.toInt())
              done = start + bytes
              publish(item)
            }, when (folder) {
              is Location.Local -> File(folder.directory, item.name).path
              is Location.Device -> folder.onPhone()?.let { File(it, item.name).path } ?: folder.folder.lastPathSegment?.plus("/" + item.name)
              else -> null
            }, publish = ::write)
          } catch (failure: Exception) {
            if (cancelled() && !interrupted) runCatching { incoming.discard(remote) }
            throw failure
          } finally {
            cached = false
          }
        } else read(step, ::write)
        if (saved != null) check(expected.serial() == saved)
        if (queued.isNotEmpty()) check(expected.serial() == queued.getValue(step.path).second)
        if (folder !is Location.Local) {
          publish(item, true, true)
          val entry = folder.listing(context).items.single {
            if (document != null) it.grant?.uri == document else it.name == item.name
          }
          if (backup) check(entry.name == name)
          val actual = folder.read(context, entry) { digest(it, entry) }
          check(expected.contentEquals(actual))
          if (folder is Location.Server) {
            val remote = checkNotNull(entry.remote)
            when (folder.client.date(folder.path, remote, item.modified)) {
              R.string.remote_date_kept -> preserved++
              R.string.remote_date_assigned -> reassigned++
            }
          }
          if (staging) {
            source.current(context, item)
            val current = page(folder)
            check(entry in current.items && current.items.none { it.name.equals(item.name, true) })
            ready()
            val uri = checkNotNull(DocumentsContract.renameDocument(context.contentResolver, checkNotNull(document), item.name))
            document = null
            check(page(folder).items.single { it.grant?.uri == uri }.name == item.name)
          }
          document = null
        }
        source.current(context, item)
        ticket?.let { ledger.verified(it, step.path, expected.serial()) }
      } finally {
        writing = null
        document?.let { uri ->
          runCatching {
            val partial = folder.listing(context).items.single { it.grant?.uri == uri }
            if (partial.name == name && !partial.folder && partial.supports(Document.FLAG_SUPPORTS_DELETE))
              DocumentsContract.deleteDocument(context.contentResolver, uri)
          }
        }
      }
    }

    private fun page(location: Location): Listing {
      var retries = 0
      while (true) try {
        ready()
        return location.listing(context, hidden = !backup || location !is Location.Local)
      } catch (failure: Exception) {
        if (location !is Location.Server) throw failure
        RemoteCopies.retry(failure, retries++, ::ready)
      }
    }

    fun run(): PasteResult {
      if (queuedCloud && target is Location.Server) target.client.confirm(target.path)
      val destination = page(target)
      check(destination.writable && !origin.same(target))
      val names = destination.items.associateTo(hashMapOf()) { it.name.lowercase() to it.name }
      val reviewed = conflicts.mapTo(hashSetOf()) { it.name.lowercase() }
      if (queuedCloud) {
        val roots = items.mapTo(hashSetOf()) { it.name.lowercase() }
        check(destination.items.filter { it.name.lowercase() in roots } == conflicts)
      }
      val current = page(origin).items.toHashSet()
      val resuming = retry && ledger.scanned(checkNotNull(ticket))
      for (item in items) {
        if (cancelled()) break
        val existing = names.put(item.name.lowercase(), item.name)
        if (existing != null) {
          if (!queuedCloud && existing != item.name && !skip) {
            shortage = Space(0L, 0L, null, false, Obstacle(R.string.copy_case, item.name))
            return PasteResult(failed = items.map { PasteFailure(it.name, PasteIssue.Failed) })
          }
          if (!resuming) {
            skipped += item.name
            continue
          }
        }
        try {
          check(item in current)
          val steps = mutableListOf<Step>()
          scan(origin, item, steps)
          plan[item] = steps
        } catch (error: Exception) {
          failure = error
          failed += PasteFailure(item.name, PasteIssue.Changed)
        }
      }
      ticket?.let { id ->
        if (failed.isNotEmpty() || cancelled() || plan.isEmpty()) {
          return PasteResult(failed = failed, skipped = skipped, stopped = cancelled())
        }
        prior = ledger.manifest(id, checkNotNull(origin.local() ?: localTarget),
          plan.values.asSequence().flatten().map { it.path to it.item })
        if (queuedCloud || backup && retry) queued = ledger.queued(id)
        if (queuedCloud || queued.isNotEmpty()) {
          for (steps in plan.values) for (step in steps) if (!step.item.folder) {
            val file = File(checkNotNull(step.location.local()), step.item.name)
            check(version(file) == queued.getValue(step.path).first)
          }
        }
        if (resuming && backup && target is Location.Device) clean(target, id)
      }
      for (steps in plan.values) for (step in steps) {
        if (prior[step.path] == null || step.path in missing) volume.add(step.item.bytes, step.item.folder)
      }
      if (target !is Location.Server || volume.budget().problem != null) {
        val cost = volume.budget()
        budget = cost
        val room = volume.check(cost)
        if (room.blocked) {
          shortage = room
          return PasteResult(failed = items.map { PasteFailure(it.name, PasteIssue.Failed) })
        }
        if (target is Location.Device && room.uncertain) room.warn(context)
      }
      val before = localTarget?.let { checkNotNull(stamp(it.path, true)) }
      for ((root, steps) in plan) {
        if (cancelled()) break
        index++
        try {
          val directories = hashMapOf(origin to target)
          var unresolved = false
          fun conflict(path: String) {
            if (prior[path] != null) ledger.unverified(checkNotNull(ticket), path)
            unresolved = true
            if (skip) skipped += path else failed += PasteFailure(path, PasteIssue.Changed)
          }
          for (step in steps) {
            ready()
            if (localTarget != null) check(stamp(localTarget.path, true) == before)
            val directory = directories[step.location]
            if (directory == null) {
              check(queuedCloud && unresolved)
              continue
            }
            if (step.item.folder) {
              step.location.current(context, step.item)
              val matches = if (step.path in prior && (!queuedCloud || root.name.lowercase() in reviewed))
                page(directory).items.filter { it.name.equals(step.item.name, true) } else emptyList()
              if (step.path in missing) check(matches.isEmpty())
              val existing = matches.singleOrNull()
              if (matches.size > 1 || existing != null && (!existing.folder || existing.name != step.item.name ||
                  existing.remote?.ambiguous == true) ||
                queuedCloud && existing == null && ledger.bound(checkNotNull(ticket), step.path)) {
                if (!queuedCloud) throw Conflict()
                conflict(step.path)
                continue
              }
              val next = if (existing == null) directory.create(context, step.item.name) else directory.child(existing)
              if (queuedCloud && next is Location.Server) {
                if (existing == null) check(page(directory).items.any {
                  it.folder && it.name == step.item.name && it.remote?.ambiguous != true
                })
                ledger.bind(checkNotNull(ticket), step.path, next, true)
              }
              if (backup && next is Location.Device) {
                check(page(directory).items.single { it.grant?.uri == next.folder }.name == step.item.name)
              }
              directories[step.location.child(step.item)] = next
            } else try {
              copy(step, directory)
            } catch (different: Conflict) {
              if (!queuedCloud) throw different
              conflict(step.path)
            }
          }
          if (unresolved) continue
          if (backup) {
            val checked = mutableListOf<Step>()
            origin.current(context, root)
            Session(context, cancelled, report).scan(origin, root, checked)
            check(steps == checked)
          }
          completed += root.name
          if (localTarget != null) destinations += File(localTarget, root.name).path
        } catch (error: Exception) {
          failure = error
          if (!cancelled()) failed += PasteFailure(root.name, PasteIssue.Failed)
        }
      }
      return PasteResult(completed, destinations, failed = failed, skipped = skipped, stopped = cancelled(),
        verified = failed.isEmpty() && skipped.isEmpty() && completed.size == items.size)
    }
  }
}
