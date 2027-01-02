package com.local.filemanager.transfer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.local.filemanager.MainActivity
import com.local.filemanager.R
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.PasteResult
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.localizedContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class Schedule(val time: Long, val charging: Boolean) {
  val date get() = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(time))

  suspend fun enqueue(context: Context, destination: File, plan: PastePlan) = withContext(Dispatchers.IO) {
    check(plan.retry == null && plan.merged.isEmpty() && plan.entries.all {
      it.replace == null && !it.target.exists() && (if (it.media == null) it else it.copy(media = null)).ready()
    })
    val delay = time - System.currentTimeMillis()
    check(delay > 0)
    val limits = plan.limits ?: CopyLimits.defaults(context)
    val request = OneTimeWorkRequestBuilder<CopyWorker>()
      .setInputData(androidx.work.workDataOf("limit" to limits.rate, "workers" to limits.workers))
      .addTag("transfer:${limits.rate}:${limits.workers}")
      .setInitialDelay(delay, TimeUnit.MILLISECONDS)
      .setConstraints(Constraints.Builder().setRequiresCharging(charging).build())
      .build()
    val key = request.id.toString()
    val log = Receipts.get(context)
    registering.add(key)
    try {
      log.start(key, destination, checkNotNull(stamp(destination.path, true)), plan, Receipts.verify(context),
        moving = false, queued = time, scheduled = true)
      WorkManager.getInstance(context).enqueue(request).result.get()
      TransferService.changed()
    } catch (error: Exception) {
      log.unschedule(key, failed = false)
      throw error
    } finally {
      registering.remove(key)
    }
  }

  companion object {
    private val registering = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun reconcile(context: Context, key: String? = null) {
      val log = Receipts.get(context)
      for (job in log.list()) {
        if (!job.scheduled || key != null && job.id != key || job.id in registering) continue
        val state = try {
          WorkManager.getInstance(context).getWorkInfoById(UUID.fromString(job.id)).get()?.state
        } catch (_: Exception) { continue }
        if (state == null || state.isFinished)
          log.unschedule(job.id, failed = state != androidx.work.WorkInfo.State.CANCELLED)
      }
    }

    suspend fun now(context: Context, job: Receipt) = withContext(Dispatchers.IO) {
      val manager = WorkManager.getInstance(context)
      val settings = SettingsStore.get(context)
      val store = Receipts.get(context)
      check(job.scheduled && job in store.visible(settings, settings.hidden.value))
      val info = checkNotNull(manager.getWorkInfoById(UUID.fromString(job.id)).get())
      check(info.state == androidx.work.WorkInfo.State.ENQUEUED)
      val tag = info.tags.single { it.startsWith("transfer:") }
      val fields = tag.split(':')
      val limits = CopyLimits(fields[1].toInt(), fields[2].toInt())
      check(FileRepository(context).hasStorageAccess() && store.planned(job).entries.isNotEmpty())
      val request = OneTimeWorkRequestBuilder<CopyWorker>().setId(info.id)
        .setInputData(androidx.work.workDataOf("limit" to limits.rate, "workers" to limits.workers))
        .build()
      check(manager.updateWork(request).get() == WorkManager.UpdateResult.APPLIED_IMMEDIATELY)
      TransferService.changed()
    }

    suspend fun cancel(context: Context, job: Receipt) = withContext(Dispatchers.IO) {
      check(job.scheduled)
      Receipts.get(context).unschedule(job.id, failed = false)
      WorkManager.getInstance(context).cancelWorkById(UUID.fromString(job.id)).result.get()
      TransferService.changed()
    }
  }
}

class CopyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    val context = SettingsStore.readAppLanguage(applicationContext).localizedContext(applicationContext)
    val log = Receipts.get(context)
    val key = id.toString()
    val job = log.list().firstOrNull { it.id == key && it.scheduled } ?: return@withContext Result.success()
    if (TransferService.queue.value.isNotEmpty()) return@withContext Result.retry()
    val repo = FileRepository(context)
    val notice = notification(context)
    var running: Transfer? = null
    var outcome = PasteResult(stopped = true)
    try {
      check(repo.hasStorageAccess())
      try {
        foreground(notice.setProgress(0, 0, true))
      } catch (_: IllegalStateException) {
        currentCoroutineContext().ensureActive()
        return@withContext Result.retry()
      }
      val plan = log.planned(job)
      currentCoroutineContext().ensureActive()
      val defaults = CopyLimits.defaults(context)
      plan.limits = CopyLimits(inputData.getInt("limit", defaults.rate), inputData.getInt("workers", defaults.workers))
      withContext(NonCancellable + Dispatchers.Main.immediate) {
        running = TransferService.begin(applicationContext, plan)
      }
      val transfer = running ?: return@withContext Result.retry()
      val updates = launch {
        var last = 0L
        transfer.progress.collect { progress ->
          val now = SystemClock.elapsedRealtime()
          if (now - last >= 600L) {
            last = now
            notice.setContentText(progress.file).setSubText(if (progress.total > 0) progress.bytes else null)
              .setProgress(100, (100 * progress.fraction).toInt(), progress.total == 0L)
            runCatching { foreground(notice) }
          }
        }
      }
      try {
        outcome = transfer.execute()
      } finally {
        updates.cancel()
      }
      if (outcome.pastedCount > 0) repo.notifyFilesChanged(outcome.completedDestinations)
      if (outcome.stopped || outcome.failed.isNotEmpty()) Result.failure() else Result.success()
    } catch (error: CancellationException) {
      running?.stop(interrupted = true)
      if (running == null) withContext(NonCancellable) { runCatching { Schedule.reconcile(context, key) } }
      throw error
    } catch (_: Exception) {
      if (running == null) log.unschedule(key, failed = true)
      Result.failure()
    } finally {
      withContext(NonCancellable) {
        running?.let { transfer ->
          runCatching { transfer.conclude(outcome) }
          runCatching { log.unschedule(key, failed = true) }
          withContext(Dispatchers.Main.immediate) { TransferService.complete(transfer, outcome) }
        }
        TransferService.changed()
      }
    }
  }

  private fun notification(context: Context): NotificationCompat.Builder {
    val channel = "transfers"
    if (Build.VERSION.SDK_INT >= 26) {
      context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
        NotificationChannel(channel, context.getString(R.string.transfers), NotificationManager.IMPORTANCE_LOW))
    }
    val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    return NotificationCompat.Builder(context, channel)
      .setSmallIcon(android.R.drawable.stat_sys_download)
      .setCategory(NotificationCompat.CATEGORY_PROGRESS)
      .setContentTitle(context.getString(R.string.transfer_scheduled))
      .setContentIntent(PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE))
      .setOnlyAlertOnce(true).setOngoing(true)
      .addAction(0, context.getString(R.string.rename_cancel), WorkManager.getInstance(context).createCancelPendingIntent(id))
  }

  private suspend fun foreground(notice: NotificationCompat.Builder) {
    val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
    setForeground(ForegroundInfo(id.hashCode() or 1, notice.build(), type))
  }
}
