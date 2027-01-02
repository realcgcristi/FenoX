package com.local.filemanager.ui.browser

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.FileObserver
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.work.*
import com.local.filemanager.FenoXActivity
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.theme.PearlButton
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*

private const val locale = "com.twofortyfouram.locale.intent."
private const val edit = locale + "action.EDIT_SETTING"
private const val fire = locale + "action.FIRE_SETTING"
private const val bundle = locale + "extra.BUNDLE"
private const val blurb = locale + "extra.BLURB"
private const val shortcut = "android.intent.action.CREATE_SHORTCUT"
private const val token = "fenox.ticket"
private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private val observed = mutableMapOf<String, Routine>()
private val observers = mutableMapOf<String, FileObserver>()

internal val Context.grants get() = getSharedPreferences("routine_triggers", Context.MODE_PRIVATE)

internal fun Context.revoke(id: String) {
  grants.edit().remove(id).apply()
  WorkManager.getInstance(this).cancelUniqueWork("plugin.$id")
}

private fun Context.trigger(ticket: String?) {
  if (ticket?.length != 36) return
  val id = grants.all.entries.firstOrNull { it.value == ticket }?.key ?: return
  val work = OneTimeWorkRequestBuilder<AutomationWorker>()
    .setInputData(workDataOf("id" to id, "ticket" to ticket))
    .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build())
    .build()
  WorkManager.getInstance(this).enqueueUniqueWork("plugin.$id", ExistingWorkPolicy.KEEP, work).result.get()
}

class RoutineTrigger : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != fire) return
    val ticket = runCatching { intent.getBundleExtra(bundle)?.getString(token) }.getOrNull() ?: return
    val result = goAsync()
    scope.launch {
      try { runCatching { context.applicationContext.trigger(ticket) } }
      finally { result.finish() }
    }
  }
}

class RoutinePicker : FenoXActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setResult(RESULT_CANCELED)
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    window.decorView.filterTouchesWhenObscured = true
    if (intent.action == "$packageName.automation") {
      val ticket = runCatching { intent.getStringExtra(token) }.getOrNull()
      scope.launch { runCatching { applicationContext.trigger(ticket) } }
      finish()
    } else if (intent.action !in setOf(edit, shortcut) || callingPackage == null) finish()
  }

  private fun approve(rule: Routine) {
    if (rule.paused || rule.hidden(applicationContext) || rule !in Routines(applicationContext).list()) return finish()
    val key = grants.getString(rule.id, null) ?: UUID.randomUUID().toString()
    if (!grants.edit().putString(rule.id, key).commit()) return finish()
    val title = listOf(rule.preset, File(rule.source).name, "→", File(rule.action.path).name)
      .filter { it.isNotBlank() }.joinToString(" ")
    val result = if (intent.action == edit) Intent()
      .putExtra(bundle, Bundle().apply { putString(token, key) }).putExtra(blurb, title)
    else Intent().putExtra(Intent.EXTRA_SHORTCUT_NAME, title)
      .putExtra(Intent.EXTRA_SHORTCUT_INTENT, Intent(this, RoutinePicker::class.java)
        .setAction("$packageName.automation").putExtra(token, key))
      .putExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE, Intent.ShortcutIconResource.fromContext(this, applicationInfo.icon))
    setResult(RESULT_OK, result)
    finish()
  }

  @Composable
  override fun Content(settings: SettingsStore) {
    if (isFinishing || intent.action !in setOf(edit, shortcut)) return
    val rules = remember { Routines(applicationContext).list().filterNot { it.paused || it.hidden(applicationContext) } }
    var selected by remember { mutableStateOf<Routine?>(null) }
    val item = selected
    BrowserSheet(stringResource(R.string.automation), ::finish) {
      Detail(callingPackage.orEmpty())
      Detail(stringResource(R.string.automation_hint))
      if (item == null) {
        if (rules.isEmpty()) Detail(stringResource(R.string.search_no_match))
        for (rule in rules) SheetAction({
          Column {
            Text(rule.source + " → " + rule.action.path)
            Detail(listOf(rule.preset, rule.prefix, rule.ext).filter { it.isNotBlank() }.joinToString(" · "))
          }
        }, { androidx.compose.material3.Icon(Icons.Rounded.Schedule, null) }) { selected = rule }
      } else {
        Text(item.source + " → " + item.action.path, Modifier.padding(12.dp))
        Detail(listOf(item.preset, item.prefix, item.ext).filter { it.isNotBlank() }.joinToString(" · "))
        Run(R.string.permission_grant) { approve(item) }
      }
      PearlButton(::finish, Modifier.fillMaxWidth()) { Text(stringResource(R.string.rename_cancel)) }
    }
  }
}

internal fun watch(context: Context) {
  val app = context.applicationContext
  scope.launch {
    synchronized(observers) {
      val rules = runCatching { Routines(app).list() }.getOrNull()?.filter { it.hours == -1 && !it.paused && !it.hidden(app) }
        ?.associateBy { it.id } ?: return@synchronized
      for (id in observers.keys.toList()) if (observed[id] != rules[id]) {
        observers.remove(id)?.stopWatching()
        observed.remove(id)
      }
      for ((id, rule) in rules) if (id !in observers) {
        val observer = object : FileObserver(rule.source, FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO) {
          private var pending: Job? = null

          @Synchronized
          override fun onEvent(event: Int, path: String?) {
            if (path == null || path.startsWith('.') || !path.startsWith(rule.prefix, true)) return
            val owner = this
            pending?.cancel()
            pending = scope.launch arrival@{
              delay(65_000)
              if (synchronized(observers) { observers[id] !== owner }) return@arrival
              val request = OneTimeWorkRequestBuilder<AutomationWorker>()
                .setInputData(workDataOf("id" to id))
                .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build())
                .build()
              WorkManager.getInstance(app).enqueueUniqueWork("arrival.$id", ExistingWorkPolicy.KEEP, request)
            }
          }
        }
        runCatching { observer.startWatching(); observers[id] = observer; observed[id] = rule }
      }
    }
  }
}
