package com.local.filemanager.data

import android.content.Context
import android.os.Environment
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class IndexPlan(
  val local: Boolean, val providers: Boolean, val servers: Boolean, val exclusions: String,
  val hours: Int, val charging: Boolean,
  val folders: Set<String> = emptySet(),
) {
  fun allows(key: String) = when {
    key == FindIndex.local -> local
    key.startsWith("catalog/") -> servers
    else -> providers
  }

  fun reset(previous: IndexPlan) = exclusions.trim() != previous.exclusions ||
    previous.local && !local || previous.providers && !providers || previous.servers && !servers

  fun filter(key: String): (String) -> Boolean {
    val root = if (key == FindIndex.local) Environment.getExternalStorageDirectory().path + "/" else "/"
    val patterns = exclusions.lineSequence().map {
      it.trim().removePrefix("./").removePrefix(root).trim('/').removeSuffix("/**")
    }.filter { it.isNotEmpty() }.distinct().toList()
    if (patterns.isEmpty()) return { true }
    return { absolute ->
      val relative = absolute.removePrefix(root)
      var end = relative.length
      var included = true
      while (end > 0) {
        val path = relative.substring(0, end)
        val name = path.substringAfterLast('/')
        if (patterns.any { glob(it, if ('/' in it) path else name) }) {
          included = false
          break
        }
        end = relative.lastIndexOf('/', end - 1)
      }
      included
    }
  }

  fun save(context: Context) {
    require(hours in listOf(0, 1, 24) && exclusions.length <= 4096)
    val previous = read(context)
    val manager = WorkManager.getInstance(context)
    if (!local || hours == 0) manager.cancelUniqueWork(work).result.get()
    else {
      val request = PeriodicWorkRequestBuilder<IndexWorker>(hours.toLong(), TimeUnit.HOURS)
        .setInitialDelay(hours.toLong(), TimeUnit.HOURS)
        .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true)
          .setRequiresCharging(charging).build())
        .build()
      manager.enqueueUniquePeriodicWork(work, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request).result.get()
    }
    check(prefs(context).edit().putBoolean("local", local).putBoolean("providers", providers)
      .putBoolean("servers", servers).putString("exclusions", exclusions.trim())
      .putStringSet("texts", if (local) folders else emptySet())
      .putInt("hours", if (local) hours else 0).putBoolean("charging", charging).commit())
    if (reset(previous) || !folders.containsAll(previous.folders)) FindIndex.restrict(context, previous, this)
  }

  companion object {
    private const val work = "filename-catalog"
    private fun prefs(context: Context) = context.getSharedPreferences(work, Context.MODE_PRIVATE)

    fun read(context: Context): IndexPlan {
      val store = prefs(context)
      return IndexPlan(store.getBoolean("local", true), store.getBoolean("providers", true),
        store.getBoolean("servers", true), store.getString("exclusions", "").orEmpty(),
        store.getInt("hours", 0), store.getBoolean("charging", true), store.getStringSet("texts", emptySet()).orEmpty().toSet())
    }
  }
}

class IndexWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    val context = applicationContext
    val plan = IndexPlan.read(context)
    if (!plan.local || plan.hours == 0 || FindIndex.token(context) == null) return@withContext Result.success()
    try {
      val drive = DriveScanner.locations(context).single { it.key == FindIndex.local }
      if (!drive.available) return@withContext Result.success()
      val result = DriveScanner.scan(context, listOf(drive), "", false, catalog = true) {}
      if (result.skipped.values.any { it != com.local.filemanager.R.string.skip_android } && runAttemptCount < 1)
        Result.retry() else Result.success()
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      if (runAttemptCount < 1) Result.retry() else Result.failure()
    }
  }
}
