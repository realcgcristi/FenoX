package com.local.filemanager.transfer

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.local.filemanager.MainActivity
import com.local.filemanager.R
import com.local.filemanager.data.ClipboardMode
import com.local.filemanager.data.FileClipboard
import com.local.filemanager.data.FileClipboardState
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.formatSize
import com.local.filemanager.data.PasteFailure
import com.local.filemanager.data.PasteIssue
import com.local.filemanager.data.PasteResult
import com.local.filemanager.data.Location
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Tags
import com.local.filemanager.data.Undo
import com.local.filemanager.localizedContext
import com.local.filemanager.ui.browser.available
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal object DeviceUse {
  private val counts = MutableStateFlow(emptyMap<String, Int>())
  val active = counts.asStateFlow()

  private fun volume(uri: Uri?) = uri?.takeIf { it.authority == "com.android.externalstorage.documents" }
    ?.let { android.provider.DocumentsContract.getTreeDocumentId(it).substringBefore(':').lowercase() }

  private fun Location?.volume() = volume((this as? Location.Device)?.folder)

  fun busy(uri: Uri, queue: List<Transfer> = TransferService.queue.value, ongoing: Map<String, Int> = active.value): Boolean {
    val key = volume(uri) ?: return false
    return key in ongoing || queue.any { job ->
      volume(job.device?.provider) == key || job.server?.origin.volume() == key || job.server?.target.volume() == key
    }
  }

  inline fun <T> use(location: Location, action: () -> T): T {
    val key = location.volume() ?: return action()
    counts.update { it + (key to (it.getOrDefault(key, 0) + 1)) }
    try {
      return action()
    } finally {
      counts.update { if (it.getValue(key) == 1) it - key else it + (key to (it.getValue(key) - 1)) }
    }
  }
}

internal data class Progress(
  val index: Int = 0,
  val file: String,
  val copied: Long = 0,
  val total: Long = 0,
  val paused: Boolean = false,
  val stopping: Boolean = false,
  val checking: Boolean = false,
  val speed: Long = 0,
  val finishing: Boolean = false,
  val count: Int? = null,
) {
  val controllable get() = !stopping && !finishing
  val bytes get() = formatSize(copied) + " / " + formatSize(total)
  val fraction get() = if (total > 0) (copied.toFloat() / total).coerceIn(0f, 1f) else 0f
}

internal data class Attachment(val name: String, val uri: Uri?, val bytes: Long?, val text: String? = null)

internal class Transfer(
  val id: Int,
  val clipboard: FileClipboardState,
  val destination: File,
  private val context: Context,
  recovery: Interrupted?,
  val incoming: List<Attachment>? = null,
  val plan: PastePlan? = null,
  val device: DeviceCopy? = null,
  val server: ServerCopy? = null,
) {
  val cut = clipboard.mode == ClipboardMode.Cut
  val destinationToken = SettingsStore.get(context).destinationToken?.takeIf {
    recovery == null && server?.retry != true && (plan == null || plan.destinationToken == it)
  }
  val scheduled = plan?.retry?.scheduled == true
  val speed = Speed(plan?.limits ?: CopyLimits.defaults(context))
  val canParallel = MutableStateFlow(false)
  var undo: Undo.Action? = null
    private set
  private val resolver = context.contentResolver
  private val paths = plan?.paths ?: clipboard.paths
  private val queued = TransferService.queue.value.isNotEmpty()
  @Volatile private var budget: Budget? = plan?.budget
  @Volatile private var interrupted = false
  var shortage: Space? = null
    private set
  private val journal = if (recovery == null) null else Journal(context, id)
  private val state = MutableStateFlow(Progress(file = File(clipboard.paths.first()).name))
  val progress = state.asStateFlow()
  @Volatile private var lastPhase = 0L
  private val session = if (plan == null) null else CopySession(context, plan, cut) { checking ->
    val now = SystemClock.elapsedRealtime()
    if (checking != state.value.checking && (!checking || now - lastPhase >= 180L)) {
      lastPhase = now
      state.update { it.copy(checking = checking) }
    }
  }

  private val originals = CoroutineScope(Dispatchers.IO).async {
    if (server != null) {
      server.record(context) { !isActive || state.value.stopping }
      return@async null to emptyMap<String, String?>()
    }
    val target = if (device != null) null else recovery?.id ?: stamp(destination.path, true)
    if (target != null) session?.start(destination, target)
    if (device != null) device.record(context)
    if (incoming != null) {
      val volume = Volume(destination)
      incoming.forEach { volume.inspect(it.name, it.bytes ?: -1); volume.add(it.bytes) }
      budget = volume.budget()
    }
    val sources = if (incoming != null || device != null) emptyMap() else recovery?.paths ?: paths.associateWith {
      ensureActive()
      stamp(it)
    }
    if (target != null) journal?.save(destination, target, sources)
    canParallel.value = independent()
    target to sources
  }

  private fun independent() = plan != null && !cut && (plan.retry == null || scheduled) && plan.merged.isEmpty() && paths.size > 1 &&
      plan.bySource.size == paths.size && plan.entries.all {
        it.replace == null && it.media == null && it.dependency == null && it.proof == null && it.partial == null &&
          it.source.isFile && !it.target.exists()
      } && plan.entries.map { it.target.path.lowercase() }.toSet().size == paths.size

  fun reservation(): Budget? {
    if (server != null && server.localTarget == null) return null
    if (device != null && !device.localTarget) return null
    val cost = budget ?: device?.budget ?: server?.budget ?: return Budget(null, 0L, 0L, false)
    val written = session?.written ?: if (device != null) device.written else progress.value.copied
    return cost.copy(needed = (cost.needed - written).coerceAtLeast(0L))
  }

  fun prioritize(last: Boolean = false) {
    if (session != null) CoroutineScope(Dispatchers.IO).launch {
      runCatching { originals.await(); session.prioritize(last) }
    }
  }

  fun discard() {
    if (!interrupted) originals.cancel()
    originals.invokeOnCompletion {
      CoroutineScope(Dispatchers.IO).launch {
        if (!interrupted && device?.fresh == true) DeviceCopies.forget(context, device.id)
        forget(PasteResult(stopped = true))
      }
    }
  }

  fun forget(result: PasteResult) {
    journal?.clear()
    runCatching { session?.finish(result, shortage) }
    runCatching { server?.finish(context, if (state.value.stopping) result.copy(stopped = true) else result) }
  }
  suspend fun conclude(result: PasteResult) {
    runCatching { originals.await() }
    forget(result)
  }
  val label = if (cut) R.string.transfer_moving else R.string.transfer_progress

  fun matches(selection: FileClipboardState, path: String) =
    device == null && server == null && (cut || destination.path == path) && clipboard == selection

  fun pause(paused: Boolean) {
    state.update { if (!it.controllable || it.paused == paused) it else it.copy(paused = paused, speed = 0L) }
  }

  fun stop(interrupted: Boolean = false) {
    if (interrupted && !state.value.stopping) {
      this.interrupted = true
      session?.interrupted = true
      server?.interrupted = true
    }
    state.update { it.copy(stopping = true, paused = false) }
    if (device != null) CoroutineScope(Dispatchers.IO).launch { device.cancel() }
    if (server != null) CoroutineScope(Dispatchers.IO).launch { server.cancel() }
  }

  suspend fun execute(): PasteResult {
    val (target, sources) = originals.await()
    val resumed = AtomicBoolean()
    val owner = currentCoroutineContext()[Job]
    fun cancelled(): Boolean {
      while (state.value.paused && owner?.isActive != false) {
        runBlocking { withTimeoutOrNull(500) { state.first { !it.paused } } }
        resumed.set(true)
      }
      if (owner?.isActive == false && !state.value.stopping) stop(interrupted = true)
      return state.value.stopping
    }

    if (device != null || server != null) {
      val throttle: (Int) -> Unit = { speed.pace(it, ::cancelled) }
      device?.throttle = throttle
      server?.throttle = throttle
      fun publish(progress: Progress) {
        state.update { progress.copy(paused = it.paused && !progress.finishing, stopping = it.stopping) }
      }
      val result = device?.execute(context, ::cancelled, ::publish)
        ?: checkNotNull(server).execute(context, ::cancelled, ::publish)
      shortage = device?.shortage ?: server?.shortage
      return result
    }
    val volume = Volume(destination)
    val cost = when {
      plan != null -> plan.budget?.takeIf { !queued } ?: volume.measure(plan.entries, cut, ::cancelled)
      incoming != null -> checkNotNull(budget)
      else -> {
        volume.add(FileOperations.bytes(paths, ::cancelled))
        volume.budget()
      }
    }
    if (cancelled()) return PasteResult(stopped = true, cut = cut)
    budget = cost
    val room = volume.check(cost)
    if (room.blocked) {
      shortage = room
      return PasteResult(failed = paths.map { PasteFailure(it, PasteIssue.Failed) }, cut = cut)
    }
    if (room.uncertain && (plan == null || plan.retry != null)) room.warn(context)
    val total = if (cost.known) cost.bytes else 0L
    var copied = 0L
    var index = 0
    var last = 0L
    var started = SystemClock.elapsedRealtime()
    var previous = 0L
    var rate = 0L
    fun report(file: File) {
      val now = SystemClock.elapsedRealtime()
      if (resumed.getAndSet(false)) {
        started = now
        previous = copied
        rate = 0L
      }
      if (now - last < 180L && (total == 0L || copied != total)) return
      last = now
      val source = clipboard.paths[index]
      val name = if (file.path == source) file.name else File(source).name + " / " + file.name
      if (now - started >= 750L) {
        rate = (copied - previous) * 1000L / (now - started)
        previous = copied
        started = now
      }
      state.update { it.copy(index = index, file = name, copied = copied, total = total, speed = rate) }
    }
    if (incoming != null) {
      val imports = Imports(context, destination, incoming.size)
      return FileOperations.receive(
        clipboard.paths, destination,
        valid = {
          target != null && stamp(destination.path, true) == target &&
            destination.available(android.os.Environment.getExternalStorageDirectory())
        },
        cancelled = ::cancelled,
        report = { position, count ->
          speed.pace(count, ::cancelled)
          index = position
          copied += count
          report(File(clipboard.paths[index]))
        },
        open = { position ->
          val item = incoming[position]
          if (item.uri != null) checkNotNull(resolver.openInputStream(item.uri))
          else checkNotNull(item.text).byteInputStream()
        },
        length = { incoming[it].bytes }, imports = imports,
      ).also { undo = imports.finish(destinationToken) }
    }
    val recorder = Undo.Recorder(if (cut) Undo.Kind.Move else Undo.Kind.Copy)
    val parallel = canParallel.value && independent()
    var completed = 0
    fun batch(selection: List<String>, lane: CopySession?, buffer: ByteArray = ByteArray(65536)): PasteResult {
      val publish = plan?.let { prepared ->
        { source: File, staged: File ->
          prepared.bySource.getValue(source.path).publish(context, staged,
            { backup -> checkNotNull(lane).saved(source, backup) }) { !state.value.stopping }
          runCatching { lane?.committed(source) }
          Unit
        }
      }
      return FileOperations.paste(
        selection, destination, cut,
        cancelled = ::cancelled,
        progress = { position ->
          synchronized(recorder) {
            val path = selection[position]
            index = plan?.bySource?.get(path)?.root ?: position
            report(File(path))
          }
        },
        transferred = { file, count ->
          speed.pace(count, ::cancelled)
          synchronized(recorder) {
            if (parallel) index = plan?.bySource?.get(file.path)?.root ?: index
            copied += count
            report(file)
          }
        },
        unchangedSource = { path ->
          target != null && stamp(destination.path, true) == target && sources[path]?.let { it == stamp(path) } == true &&
            plan?.bySource?.get(path)?.ready() != false
        },
        preparing = { position, file, stage -> journal?.start(position, file, stage) },
        completed = { source, destination ->
          synchronized(recorder) {
            if (++completed == paths.size) {
              state.update { it.copy(index = index, file = source.name, copied = copied, total = total,
                finishing = true, paused = false, checking = false, speed = 0L) }
            }
            val backup = plan?.bySource?.get(source.path)?.backup
            recorder.add(source, destination, backup)
            if (cut || backup != null) recorder.checkpoint(context, backup != null)
          }
        },
        destination = { plan?.bySource?.get(it.path)?.target },
        publish = publish,
        session = lane,
        buffer = buffer,
      )
    }
    val result = if (parallel && session != null) coroutineScope {
      val next = AtomicInteger()
      val results = arrayOfNulls<PasteResult>(paths.size)
      List(minOf(4, paths.size)) { slot ->
        async(Dispatchers.IO) {
          val lane = if (slot == 0) session else session.fork()
          val buffer = ByteArray(65536)
          while (next.get() < paths.size && !cancelled()) {
            if (slot >= speed.workers.value) {
              delay(100)
              continue
            }
            val i = next.getAndIncrement()
            if (i >= paths.size) break
            results[i] = batch(listOf(paths[i]), lane, buffer)
          }
        }
      }.awaitAll()
      val done = results.filterNotNull()
      PasteResult(
        completedSources = done.flatMap { it.completedSources },
        completedDestinations = done.flatMap { it.completedDestinations },
        stopped = done.size != paths.size || done.any { it.stopped },
        failed = done.flatMap { it.failed },
      )
    } else batch(paths, session)
    undo = recorder.save(context)
    return result.copy(skipped = plan?.skipped.orEmpty(), verified = session?.verify == true)
  }
}

class TransferService : Service() {
  companion object {
    private const val CHANNEL = "transfers"
    private const val NOTIFICATION = 42
    private var next = 0
    private val pending = MutableStateFlow<List<Transfer>>(emptyList())
    internal val queue = pending.asStateFlow()
    private val changes = MutableStateFlow(0)
    val revision = changes.asStateFlow()
    internal fun changed() = changes.update { it + 1 }
    private val results = Channel<Triple<PasteResult, FileClipboardState?, Undo.Action?>>(Channel.BUFFERED)
    internal val finished = results.receiveAsFlow()

    internal fun begin(context: Context, plan: PastePlan): Transfer? {
      if (pending.value.isNotEmpty()) return null
      val job = checkNotNull(plan.retry)
      check(job.scheduled && !job.review)
      val clipboard = FileClipboardState(ClipboardMode.Copy, plan.paths)
      val transfer = Transfer(++next, clipboard, job.folder, context, null, plan = plan)
      pending.value = listOf(transfer)
      return transfer
    }

    internal fun complete(transfer: Transfer, result: PasteResult? = null) {
      if (result != null) results.trySend(Triple(result, null, transfer.undo))
      pending.value -= transfer
      changed()
    }

    internal fun enqueue(
      context: Context, clipboard: FileClipboardState, destination: File, recovery: Interrupted? = null,
      incoming: List<Attachment>? = null, plan: PastePlan? = null, device: DeviceCopy? = null,
      server: ServerCopy? = null,
    ): Boolean {
      if (!clipboard.isActive) return false
      if (server == null && device == null && plan == null && incoming == null && recovery == null)
        return Paste.request(context, clipboard, destination) != null
      val current = pending.value
      if (server?.request != null && current.any { it.server?.request == server.request }) return false
      if (server?.ticket != null && current.any { it.server?.ticket == server.ticket }) return false
      if (plan?.retry != null && current.any { it.plan?.retry?.id == plan.retry.id }) return false
      if (current.firstOrNull()?.scheduled == true && clipboard.paths.any(::inUse)) return false
      if (current.all { it.scheduled } || incoming != null) {
        try {
          val start = Intent(context, TransferService::class.java)
          val uris = incoming.orEmpty().mapNotNull { it.uri }
          if (uris.isNotEmpty()) {
            start.clipData = ClipData.newRawUri(null, uris.first()).apply {
              uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            start.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
          ContextCompat.startForegroundService(context, start)
        } catch (_: RuntimeException) {
          return false
        }
      } else {
        val sources = clipboard.paths.toMutableSet().apply { addAll(plan?.paths.orEmpty()) }
        val duplicate = current.any {
          if (server != null && it.server != null) {
            server.origin == it.server.origin && server.target == it.server.target && it.clipboard.paths.any(sources::contains)
          } else if (device != null && it.device != null) {
            device.source == it.device.source && device.destination == it.device.destination
          } else (it.cut || clipboard.mode == ClipboardMode.Cut || it.destination == destination) &&
            (it.clipboard.paths.any(sources::contains) || it.plan?.paths?.any(sources::contains) == true)
        }
        if (duplicate) return false
      }
      pending.value = current + Transfer(++next, clipboard, destination, context.applicationContext, recovery, incoming, plan, device, server)
      return true
    }

    fun inUse(path: String) = pending.value.any { job ->
      val target = job.destination.path
      fun overlaps(other: String) = other == path || other.startsWith("$path/") || path.startsWith("$other/")
      target == path || target.startsWith("$path/") || job.clipboard.paths.any(::overlaps) ||
        job.plan?.entries?.any { overlaps(it.source.path) || overlaps(it.target.path) } == true
    }

    internal fun next(transfer: Transfer) {
      pending.update { jobs ->
        if (jobs.indexOf(transfer) < 2) jobs else jobs.toMutableList().apply {
          remove(transfer)
          add(1, transfer)
        }
      }
      if (pending.value.indexOf(transfer) == 1) transfer.prioritize()
    }

    internal fun last(transfer: Transfer) {
      pending.update { jobs ->
        if (jobs.indexOf(transfer) <= 0) jobs else (jobs - transfer) + transfer
      }
      if (pending.value.lastOrNull() === transfer) transfer.prioritize(last = true)
    }

    internal fun cancel(transfer: Transfer) {
      if (!transfer.progress.value.controllable) return
      if (pending.value.firstOrNull() === transfer) transfer.stop()
      else {
        pending.value -= transfer
        transfer.discard()
      }
    }
  }

  private val scope = MainScope()
  private var worker: Job? = null
  private val manager by lazy { getSystemService(NotificationManager::class.java)!! }
  private val lock by lazy {
    getSystemService(PowerManager::class.java)!!.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FenoX:copy").apply {
      setReferenceCounted(false)
    }
  }

  private fun release() {
    if (lock.isHeld) lock.release()
  }

  override fun attachBaseContext(newBase: Context) {
    super.attachBaseContext(SettingsStore.readAppLanguage(newBase).localizedContext(newBase))
  }

  override fun onBind(intent: Intent?) = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val active = pending.value.firstOrNull { !it.scheduled }
    if (active == null) {
      stopSelf(startId)
      return START_NOT_STICKY
    }
    if (intent != null && intent.getIntExtra("id", -1) == active.id) {
      when (intent.action) {
        "pause" -> active.pause(true)
        "resume" -> active.pause(false)
        "cancel" -> cancel(active)
      }
    }
    if (worker?.isActive == true) return START_NOT_STICKY
    if (Build.VERSION.SDK_INT >= 26) {
      manager.createNotificationChannel(
        NotificationChannel(CHANNEL, getString(R.string.transfers), NotificationManager.IMPORTANCE_LOW)
      )
    }
    try {
      startForeground(NOTIFICATION, notification(active, active.progress.value))
    } catch (_: RuntimeException) {
      interrupt()
      return START_NOT_STICKY
    }
    worker = scope.launch {
      val repository = FileRepository(applicationContext)
      while (true) {
        val transfer = pending.first { it.size <= 1 || !it.first().scheduled }.firstOrNull { !it.scheduled } ?: break
        val updates = launch {
          var renewed = 0L
          transfer.progress.collect {
            val now = SystemClock.elapsedRealtime()
            if (it.paused || it.stopping) release()
            else if (!lock.isHeld || now - renewed >= 60_000L) {
              lock.acquire(120_000L)
              renewed = now
            }
            if (Build.VERSION.SDK_INT < 33 ||
              checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            ) {
              runCatching { manager.notify(NOTIFICATION, notification(transfer, it)) }
            }
          }
        }
        val result = try {
          withContext(Dispatchers.IO) {
            val outcome = try {
              transfer.execute()
            } catch (_: Exception) {
              PasteResult(
                failed = transfer.clipboard.paths.map { PasteFailure(it, PasteIssue.Failed) },
                cut = transfer.cut,
              )
            }
            if (outcome.pastedCount > 0) {
              val removed = if (outcome.cut) outcome.completedSources else emptyList()
              if (outcome.cut) {
                val moves = removed.zip(outcome.completedDestinations).toMap()
                Tags.get(applicationContext).moved(moves)
                SettingsStore.get(applicationContext).renamed(moves)
              }
              repository.notifyFilesChanged(outcome.completedDestinations + removed)
            }
            transfer.forget(outcome)
            ensureActive()
            outcome
          }
        } finally {
          updates.cancel()
          release()
        }
        if (result.pastedCount > 0 && transfer.device?.importing != false && transfer.device?.fresh != false &&
          (transfer.server == null || transfer.server.localTarget != null)) {
          SettingsStore.get(applicationContext).destination(transfer.destination.path, transfer.destinationToken)
        }
        val shortage = transfer.shortage
        if (shortage != null) {
          val detail = getString(shortage.title) + "\n" + shortage.message(this@TransferService)
          android.widget.Toast.makeText(this@TransferService, detail, android.widget.Toast.LENGTH_LONG).show()
        } else if (transfer.server != null) {
          transfer.server.notice(this@TransferService, result)
        } else if (transfer.device != null) {
          val message = when {
            result.stopped -> R.string.transfer_cancelled
            result.verified -> R.string.verify_passed
            result.failed.any { it.issue == PasteIssue.Changed } -> R.string.transfer_changed
            else -> R.string.device_retry
          }
          android.widget.Toast.makeText(this@TransferService,
            if (message == R.string.device_retry) getString(message) else transfer.device.name + " · " + getString(message),
            android.widget.Toast.LENGTH_LONG).show()
        } else if (transfer.incoming == null) {
          val retry = FileClipboard.finish(transfer.clipboard, result, transfer.plan?.merged.orEmpty())
          if (result.cut) FileClipboard.prune(result.completedSources)
          results.trySend(Triple(result, retry, transfer.undo))
        } else {
          val message = getString(R.string.received, result.pastedCount, transfer.clipboard.count)
          android.widget.Toast.makeText(this@TransferService, message, android.widget.Toast.LENGTH_LONG).show()
        }
        complete(transfer)
      }
      worker = null
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
    }
    return START_NOT_STICKY
  }

  private fun notification(transfer: Transfer, progress: Progress): Notification {
    fun action(name: String): PendingIntent {
      val intent = Intent(this, TransferService::class.java).setAction(name).putExtra("id", transfer.id)
      return PendingIntent.getService(this, transfer.id, intent, PendingIntent.FLAG_IMMUTABLE)
    }
    val open = Intent(this, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val title = when {
      progress.finishing -> getString(R.string.transfer_finishing)
      progress.stopping -> getString(R.string.transfer_stopping)
      progress.paused -> getString(R.string.transfer_paused)
      progress.checking -> getString(R.string.verify_checking)
      else -> getString(transfer.label, progress.index + 1, progress.count ?: transfer.clipboard.count)
    }
    return NotificationCompat.Builder(this, CHANNEL)
      .setSmallIcon(android.R.drawable.stat_sys_download)
      .setContentTitle(title)
      .setContentText(progress.file)
      .setSubText(if (progress.total > 0) progress.bytes else transfer.destination.name)
      .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
      .setCategory(NotificationCompat.CATEGORY_PROGRESS)
      .setOnlyAlertOnce(true)
      .setOngoing(true)
      .setProgress(100, (progress.fraction * 100).toInt(), progress.total == 0L && !progress.paused)
      .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
      .apply {
        if (progress.controllable) {
          addAction(0, getString(if (progress.paused) R.string.transfer_resume else R.string.player_pause),
            action(if (progress.paused) "resume" else "pause"))
          addAction(0, getString(R.string.rename_cancel), action("cancel"))
        }
      }
      .build()
  }

  private fun interrupt() {
    pending.value.filterNot { it.scheduled }.forEachIndexed { index, transfer ->
      transfer.stop(interrupted = true)
      if (index > 0 || worker == null || pending.value.firstOrNull()?.scheduled == true) transfer.discard()
    }
    pending.value = pending.value.filter { it.scheduled }
    worker?.cancel()
    release()
    worker = null
    changes.value++
    results.trySend(Triple(PasteResult(stopped = true), null, null))
    stopSelf()
  }

  override fun onTimeout(startId: Int, fgsType: Int) = interrupt()

  override fun onDestroy() {
    if (worker != null) interrupt()
    scope.cancel()
    super.onDestroy()
  }
}
