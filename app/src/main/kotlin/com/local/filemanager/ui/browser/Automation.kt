package com.local.filemanager.ui.browser

import android.content.Context
import android.os.Environment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.work.*
import com.local.filemanager.R
import com.local.filemanager.ui.theme.ActionButton as Button
import com.local.filemanager.ui.theme.PearlButton as TextButton
import com.local.filemanager.ui.theme.ToolButton as IconButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import com.local.filemanager.ui.theme.ScopeButton as FilterChip
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import com.local.filemanager.data.*
import com.local.filemanager.ui.viewer.viewable
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

internal data class Routine(
  val id: String, val source: String, val ext: String, val prefix: String, val hours: Int,
  val action: Action, val preset: String, val paused: Boolean = false,
) {
  fun json() = JSONObject().put("source", source).put("ext", ext).put("prefix", prefix).put("hours", hours)
    .put("paused", paused).put("action", action.json()).put("preset", preset).toString()

  fun hidden(app: Context): Boolean {
    val settings = SettingsStore.get(app)
    return settings.omitted(source) || settings.omitted(action.path) || "/." in source || "/." in action.path
  }

  fun allows(other: Routine) = source != other.action.path && other.source != action.path
}

internal class Routines(private val app: Context) {
  private val prefs = app.getSharedPreferences("routines", Context.MODE_PRIVATE)
  private val results = app.getSharedPreferences("routine_runs", Context.MODE_PRIVATE)
  private val work = WorkManager.getInstance(app)
  private val root = FileRepository(app).root
  private fun ledger(id: String) = app.getSharedPreferences("routine_$id", Context.MODE_PRIVATE)
  private fun name(id: String) = "fenox.automation.$id"

  companion object { private val mutex = Mutex() }

  fun list() = prefs.all.mapNotNull { (id, value) ->
    runCatching {
      val row = JSONObject(value as String)
      Routine(id, row.getString("source"), row.getString("ext"), row.getString("prefix"), row.getInt("hours"),
        Action.read(row.getJSONObject("action")), row.getString("preset"), row.optBoolean("paused"))
    }.getOrNull()
  }.sortedBy { it.source }

  fun status(id: String): String {
    val result = results.getString(id, null) ?: return ""
    val row = JSONObject(result)
    return DateFormat.getDateTimeInstance().format(Date(row.getLong("time"))) + " · " +
      app.getString(R.string.connected_partial, row.getInt("done"), row.getInt("failed"))
  }

  private fun validate(rule: Routine) {
    val folder = File(rule.source)
    val destination = File(rule.action.path)
    check(!rule.hidden(app))
    check(folder != root && folder.available(root) && destination.available(root) && folder != destination)
    check(!rule.action.move && rule.hours in setOf(-1, 0, 1, 24))
    check(list().filterNot { it.id == rule.id }.all(rule::allows))
    if (rule.action.tag != null) check(Tags.get(app).all.value.any { it.id == rule.action.tag })
  }

  suspend fun save(rule: Routine) = mutex.withLock {
    val previous = list().find { it.id == rule.id }
    if (!rule.paused || previous?.copy(paused = true) != rule) validate(rule)
    val changed = previous != null && previous.copy(paused = rule.paused, hours = rule.hours) != rule
    check(prefs.edit().putString(rule.id, rule.json()).commit())
    try {
      if (rule.hours != 0 && !rule.paused) {
        val minutes = if (rule.hours < 0) 15L else rule.hours * 60L
        val request = PeriodicWorkRequestBuilder<AutomationWorker>(minutes, TimeUnit.MINUTES)
          .setInputData(workDataOf("id" to rule.id))
          .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build())
          .build()
        work.enqueueUniquePeriodicWork(name(rule.id), ExistingPeriodicWorkPolicy.UPDATE, request).result.get()
      } else work.cancelUniqueWork(name(rule.id)).result.get()
      work.cancelUniqueWork("arrival.${rule.id}").result.get()
      if (changed) {
        app.revoke(rule.id)
        results.edit().remove(rule.id).apply()
        ledger(rule.id).edit().clear().apply()
      }
      watch(app)
    } catch (e: Exception) {
      prefs.edit().putString(rule.id, previous?.json()).commit()
      throw e
    }
  }

  suspend fun remove(rule: Routine) {
    work.cancelUniqueWork(name(rule.id)).result.get()
    work.cancelUniqueWork("arrival.${rule.id}").result.get()
    app.revoke(rule.id)
    mutex.withLock {
      check(prefs.edit().remove(rule.id).commit())
      watch(app)
      results.edit().remove(rule.id).apply()
      ledger(rule.id).edit().clear().apply()
    }
  }

  suspend fun review(rule: Routine): List<FileEntry> {
    validate(rule)
    val types = rule.ext.split(',', ' ').map { it.trim().trimStart('.').lowercase() }.filter { it.isNotBlank() }.toSet()
    val cutoff = System.currentTimeMillis() - 60_000
    val known = ledger(rule.id).takeIf { list().any { it.copy(paused = rule.paused, hours = rule.hours) == rule } }
    val settings = SettingsStore.get(app)
    return checkNotNull(File(rule.source).listFiles()).mapNotNull { file ->
      currentCoroutineContext().ensureActive()
      if (settings.omitted(file.path) || file.name.startsWith('.') || !file.name.startsWith(rule.prefix, true) ||
        types.isNotEmpty() && file.extension.lowercase() !in types ||
        rule.action.format != null && (!viewable(file.name) || file.name.endsWith(".pdf", true))) return@mapNotNull null
      val stat = tagged(file.path) ?: return@mapNotNull null
      if (file.lastModified() > cutoff || known?.getString(file.name, null) == stat.stamp()) return@mapNotNull null
      FileEntry(file.name, file.path, false, stat.st_size, file.lastModified())
    }.sortedBy { it.name }
  }

  suspend fun run(id: String, ticket: String? = null) = mutex.withLock {
    if (ticket != null && app.grants.getString(id, null) != ticket) return@withLock
    val rule = list().find { it.id == id } ?: return@withLock
    if (rule.paused || rule.hidden(app)) return@withLock
    var done = 0
    var failed = 0
    try {
      val items = review(rule)
      val identity = items.map { tagged(it.path)?.stamp() }
      val known = ledger(id)
      rule.action.run(app, items) { n, out ->
        val item = items[n - 1]
        if (out != null && identity[n - 1] != null && identity[n - 1] == tagged(item.path)?.stamp()) {
          check(known.edit().putString(item.name, identity[n - 1]).commit())
          done++
        } else failed++
      }
    } catch (e: CancellationException) { throw e }
    catch (e: Exception) { failed++; throw e }
    finally {
      val row = JSONObject().put("time", System.currentTimeMillis()).put("done", done).put("failed", failed)
      results.edit().putString(id, row.toString()).apply()
    }
  }
}

class AutomationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
  override suspend fun doWork() = withContext(Dispatchers.IO) {
    val id = inputData.getString("id") ?: return@withContext Result.failure()
    try { Routines(applicationContext).run(id, inputData.getString("ticket")); Result.success() }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { if (runAttemptCount == 0) Result.retry() else Result.failure() }
  }
}

@Composable
internal fun Automations(initial: String?, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  val repo = remember { Routines(app) }
  val scope = rememberCoroutineScope()
  val root = Environment.getExternalStorageDirectory().path
  val presets = remember {
    app.getSharedPreferences("custom_actions", Context.MODE_PRIVATE).all.mapNotNull { (name, value) ->
      runCatching { name to Action.read(JSONObject(value as String)).copy(move = false) }.getOrNull()
    }
  }
  var revision by remember { mutableIntStateOf(0) }
  val settings = SettingsStore.get(app)
  val omissions by settings.omissions.collectAsState()
  val saved = remember(revision, omissions) { repo.list() }
  var draft by remember(omissions) { mutableStateOf<Routine?>(null) }
  var picker by remember { mutableIntStateOf(0) }
  var preview by remember(draft) { mutableStateOf<List<FileEntry>?>(null) }
  var job by remember { mutableStateOf<Job?>(null) }
  var failed by remember { mutableStateOf(false) }
  fun run(block: suspend () -> Unit) {
    if (job != null) return
    failed = false
    job = scope.launch {
      try { withContext(Dispatchers.IO) { block() } }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { failed = true }
      finally { job = null; revision++ }
    }
  }
  val rule = draft
  if (picker > 0 && rule != null) {
    Destination(if (picker == 1) rule.source else rule.action.path, { picker = 0 }, source = picker == 1) {
      draft = if (picker == 1) rule.copy(source = it) else rule.copy(action = rule.action.copy(path = it))
      picker = 0
    }
    return
  }
  BrowserSheet(stringResource(R.string.automation), { job?.cancel(); close() }) {
    if (failed) Detail(stringResource(R.string.version_failed))
    if (job != null) {
      LinearProgressIndicator(Modifier.fillMaxWidth())
      Option(R.string.delete_cancel, Icons.Rounded.Close) { job?.cancel() }
      return@BrowserSheet
    }
    Detail(stringResource(R.string.automation_hint))
    if (rule == null) {
      Option(R.string.rule_new, Icons.Rounded.Add) {
        draft = Routine(UUID.randomUUID().toString(), initial ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path,
          "", "", 0, Action(root), "")
      }
      for (item in saved) {
        HorizontalDivider()
        val blocked = item.hidden(app)
        Text(if (blocked) stringResource(R.string.backup_skip) else item.source + " → " + item.action.path, Modifier.padding(12.dp))
        if (item.paused || blocked) Detail(stringResource(R.string.transfer_paused))
        if (!blocked) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
          IconButton({ draft = item }) { Icon(Icons.Rounded.Edit, stringResource(R.string.rule_edit)) }
          IconButton({ draft = item.copy(id = UUID.randomUUID().toString(), paused = false) }) {
            Icon(Icons.Rounded.ContentCopy, stringResource(R.string.action_copy))
          }
          IconButton({ run { repo.save(item.copy(paused = !item.paused)) } }) {
            Icon(if (item.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
              stringResource(if (item.paused) R.string.transfer_resume else R.string.player_pause))
          }
        }
        val interval = stringResource(when (item.hours) { -1 -> R.string.sync_auto; 1 -> R.string.sync_hourly; 24 -> R.string.sync_daily; else -> R.string.sync_manual })
        if (!blocked) Detail(listOf(interval, item.preset, item.prefix, item.ext, repo.status(item.id)).filter { it.isNotEmpty() }.joinToString(" · "))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          TextButton({ run { repo.run(item.id) } }, Modifier.weight(1f), enabled = !blocked && !item.paused) { Text(stringResource(R.string.automation_run)) }
          if (app.grants.contains(item.id)) IconButton({
            app.revoke(item.id)
            revision++
          }) { Icon(Icons.Rounded.LinkOff, stringResource(R.string.provider_remove, "Tasker / MacroDroid")) }
          IconButton({ run { repo.remove(item) } }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.action_delete)) }
        }
      }
      Option(R.string.properties_close, Icons.Rounded.Close, close)
    } else {
      Option(R.string.automation_source, Icons.Rounded.FolderOpen) { picker = 1 }
      Detail(rule.source)
      if (presets.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          for ((name, preset) in presets) FilterChip(rule.preset == name, {
            draft = if (rule.preset == name) rule.copy(action = Action(rule.action.path), preset = "")
              else rule.copy(action = preset, preset = name)
          }, { Text(name) })
        }
      }
      Option(R.string.automation_target, Icons.Rounded.FolderOpen) { picker = 2 }
      Detail(rule.action.path)
      OutlinedTextField(rule.ext, { draft = rule.copy(ext = it.take(128)) }, Modifier.fillMaxWidth(),
        singleLine = true, label = { Text(stringResource(R.string.rule_extension)) })
      OutlinedTextField(rule.prefix, { draft = rule.copy(prefix = it.take(128)) }, Modifier.fillMaxWidth(),
        singleLine = true, label = { Text(stringResource(R.string.rule_prefix)) })
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((hours, label) in listOf(0 to R.string.sync_manual, -1 to R.string.sync_auto, 1 to R.string.sync_hourly, 24 to R.string.sync_daily))
          FilterChip(rule.hours == hours, { draft = rule.copy(hours = hours) }, { Text(stringResource(label)) })
      }
      if (rule.source == root || !rule.allows(rule) || saved.any { it.id != rule.id && !rule.allows(it) }) {
        Detail(stringResource(R.string.automation_conflict))
      } else {
        Option(R.string.automation_preview, Icons.Rounded.Preview) { run { preview = repo.review(rule) } }
        preview?.let { rows ->
          if (rows.isEmpty()) Detail(stringResource(R.string.search_no_match))
          else Detail(rows.take(6).mapIndexed { i, file -> file.name + " → " + rule.action.name(file, i) }.joinToString("\n"))
          Button({ run { repo.save(rule); draft = null } }, Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.automation_save) + " · " + rows.size)
          }
        }
      }
      Option(R.string.delete_cancel, Icons.Rounded.Close) { draft = null }
    }
  }
}
