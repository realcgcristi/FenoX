package com.local.filemanager.ui.settings

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.SystemClock
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.localizedContext
import java.io.File
import java.io.IOException
import java.text.NumberFormat
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val periodic = "update-check"
private const val download = "update-download"
private const val notification = 171
private const val downloading = "downloading"
internal const val updateChannel = "updates"

internal class Updater private constructor(private val app: Application) {
  companion object {
    @Volatile private var instance: Updater? = null

    fun get(context: Context): Updater = instance ?: synchronized(this) {
      instance ?: Updater(context.applicationContext as Application).also { instance = it }
    }
  }

  private val prefs = app.getSharedPreferences("fm_updates", Context.MODE_PRIVATE)
  private val manager = WorkManager.getInstance(app)
  private val notifications = requireNotNull(app.getSystemService(NotificationManager::class.java))
  private val installed = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
  private val lock = Mutex()
  val automatic = MutableStateFlow(prefs.getBoolean("auto", app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0))
  val status = MutableStateFlow(restore())

  private fun restore(): Status? {
    if (prefs.getString("notice", null) == downloading) dismiss()
    val encoded = prefs.getString("pending", null) ?: return null
    val apk = runCatching { Release.decode(encoded).takeIf { it.newer(installed) } }.getOrNull()
    if (apk == null) {
      forget()
      return null
    }
    return available(apk)
  }

  private fun available(apk: Release) = Status(
    R.string.updates_new, apk.tag, release = apk, ready = apk.file(app).length() == apk.size,
  )

  private fun forget() {
    prefs.edit { remove("pending") }
    dismiss()
  }

  private fun dismiss() {
    notifications.cancel(notification)
    prefs.edit { remove("notice") }
  }

  suspend fun start() = withContext(Dispatchers.IO) {
    lock.withLock {
      clean(status.value?.release)
      if (automatic.value) schedule()
    }
  }

  private fun clean(keep: Release?) {
    File(app.cacheDir, "updates").listFiles()?.forEach {
      if (it != keep?.file(app)) it.delete()
    }
  }

  private fun schedule() {
    val request = PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS)
      .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
      .build()
    manager.enqueueUniquePeriodicWork(periodic, ExistingPeriodicWorkPolicy.KEEP, request)
  }

  @Synchronized
  fun enable(value: Boolean) {
    automatic.value = value
    prefs.edit { putBoolean("auto", value) }
    if (value) {
      schedule()
    } else {
      manager.cancelUniqueWork(periodic)
      manager.cancelAllWorkByTag(download)
      dismiss()
    }
  }

  fun prompt(): Boolean {
    if (!automatic.value || prefs.getBoolean("asked", false)) return false
    prefs.edit { putBoolean("asked", true) }
    return true
  }

  fun download(manual: Boolean) {
    val apk = status.value?.release ?: return
    val request = OneTimeWorkRequestBuilder<UpdateWorker>()
      .setInputData(workDataOf("hash" to apk.hash, "manual" to manual))
    if (!manual) {
      request.addTag(download)
      request.setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
    }
    manager.enqueueUniqueWork(download, ExistingWorkPolicy.REPLACE, request.build())
  }

  suspend fun refresh(manual: Boolean) = lock.withLock {
    val previous = status.value
    if (manual) status.value = Status(R.string.updates_checking)
    val result = try {
      check(installed)
    } catch (cancelled: CancellationException) {
      status.value = previous
      throw cancelled
    } catch (_: IOException) {
      Status(R.string.updates_unavailable, retry = true)
    } catch (_: Exception) {
      Status(R.string.updates_invalid, retry = true)
    }
    if (!manual && !automatic.value) return@withLock
    val apk = result.release
    if (apk == null) {
      if (result.message == R.string.updates_current) {
        forget()
        clean(null)
        status.value = if (manual) result else null
      } else if (manual) status.value = result
      return@withLock
    }

    clean(apk)
    prefs.edit { putString("pending", apk.encode()) }
    val found = available(apk)
    status.value = found
    if (found.ready) remind()
    else if (automatic.value) {
      if (app.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered != false) remind()
      download(manual = false)
    }
  }

  suspend fun fetch(hash: String, manual: Boolean): Boolean = lock.withLock {
    val apk = status.value?.release ?: return true
    if (apk.hash != hash || (!manual && !automatic.value)) return true
    val found = available(apk)
    try {
      if (!found.ready) {
        var next = 0L
        fun progress(bytes: Long) {
          val percent = (bytes * 100 / apk.size).toInt()
          if (percent == status.value?.progress) return
          status.value = found.copy(progress = percent)
          val now = SystemClock.elapsedRealtime()
          if (now >= next) {
            next = now + 500
            remind(manual, bytes)
          }
        }
        progress(0)
        apk.fetch(app, ::progress)
      }
      status.value = found.copy(ready = true)
      remind(manual)
      true
    } catch (cancelled: CancellationException) {
      status.value = found
      if (prefs.getString("notice", null) == downloading) dismiss()
      throw cancelled
    } catch (_: IOException) {
      status.value = found.copy(message = R.string.update_error)
      remind(manual)
      false
    } catch (_: Exception) {
      invalid(apk)
      true
    }
  }

  fun invalid(apk: Release) {
    if (apk != status.value?.release) return
    apk.file(app).delete()
    forget()
    status.value = Status(R.string.update_verify, retry = true)
  }

  fun allowed(): Boolean {
    if (!notifications.areNotificationsEnabled()) return false
    return Build.VERSION.SDK_INT < 26 ||
      notifications.getNotificationChannel(updateChannel)?.importance != NotificationManager.IMPORTANCE_NONE
  }

  @Synchronized
  fun remind(manual: Boolean = false, bytes: Long? = null) {
    val state = status.value ?: return
    val apk = state.release ?: return
    if ((!manual && !automatic.value) || !allowed() || (state.progress != null && bytes == null)) return
    if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val key = if (bytes != null) downloading else apk.hash + state.ready
    val previous = prefs.getString("notice", null)
    if (bytes == null && key == previous) return
    val context = SettingsStore.readAppLanguage(app).localizedContext(app)
    if (Build.VERSION.SDK_INT >= 26 && previous != downloading) {
      val name = context.getString(R.string.update_auto)
      notifications.createNotificationChannel(NotificationChannel(updateChannel, name, NotificationManager.IMPORTANCE_DEFAULT))
    }
    val intent = Intent(app, UpdateActivity::class.java).putExtra("install", if (state.ready) apk.hash else null)
    val action = PendingIntent.getActivity(app, notification, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val notice = NotificationCompat.Builder(app, updateChannel).setContentIntent(action)
    if (bytes != null && state.progress != null) {
      val percent = NumberFormat.getPercentInstance(context.resources.configuration.locales[0])
      val done = Formatter.formatShortFileSize(context, bytes)
      val total = Formatter.formatShortFileSize(context, apk.size)
      notice.setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(context.getString(R.string.remote_download) + " · FenoX " + apk.tag)
        .setContentText("$done / $total")
        .setSubText(percent.format(state.progress / 100.0))
        .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        .setProgress(100, state.progress, false)
        .setOngoing(true)
        .setSilent(true)
        .setOnlyAlertOnce(true)
        .setTimeoutAfter(TimeUnit.MINUTES.toMillis(6))
    } else {
      val detail = context.getString(when {
        state.ready -> R.string.update_ready
        state.message == R.string.update_error -> R.string.update_error
        else -> R.string.update_policy
      })
      notice.setSmallIcon(if (state.ready) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_sync)
        .setContentTitle(context.getString(R.string.updates_new, apk.tag))
        .setContentText(detail)
        .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
        .setOnlyAlertOnce(previous != downloading)
        .setAutoCancel(true)
    }
    notifications.notify(notification, notice.build())
    if (key != previous) prefs.edit { putString("notice", key) }
  }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    val updater = Updater.get(applicationContext)
    val manual = inputData.getBoolean("manual", false)
    if (!manual && !updater.automatic.value) return@withContext Result.success()
    val hash = inputData.getString("hash")
    if (hash == null) updater.refresh(manual = false)
    else if (!updater.fetch(hash, manual) && !manual && runAttemptCount < 2) return@withContext Result.retry()
    Result.success()
  }
}
