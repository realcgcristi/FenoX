package com.local.filemanager

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.data.FindIndex
import com.local.filemanager.data.IndexPlan
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Tags
import com.local.filemanager.ui.browser.Choice
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.AquaRadio
import com.local.filemanager.ui.theme.ToolButton
import com.local.filemanager.ui.theme.ground
import kotlinx.coroutines.*

class CollectionSettings : FenoXActivity() {
  private val id by lazy { intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) }
  private val reply by lazy { Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id) }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setResult(RESULT_CANCELED, reply)
    if (!WidgetForm.collection(this, id)) finish()
  }

  private suspend fun save(form: WidgetForm) {
    check(WidgetForm.collection(this, id))
    val records = WidgetForm.records(this)
    val previous = records.getString(id.toString(), null)
    try {
      check(form.save(this, id))
      CollectionWidget().update(this, AppWidgetManager.getInstance(this), id)
    } catch (error: Exception) {
      records.edit().putString(id.toString(), previous).commit()
      throw error
    }
  }

  @Composable
  override fun Content(settings: SettingsStore) {
    val scope = rememberCoroutineScope()
    val current = remember { WidgetForm.read(this, id) }
    var selected by rememberSaveable { mutableStateOf(current?.slots?.singleOrNull()) }
    var names by rememberSaveable { mutableStateOf(current?.names == true) }
    var busy by remember { mutableStateOf(false) }
    val tags by Tags.get(this).all.collectAsStateWithLifecycle()
    val folders by settings.folders.collectAsStateWithLifecycle()
    val searches = remember(folders) { folders.filter { it.preview() != null } }
    val revision by FindIndex.revision.collectAsStateWithLifecycle()
    val paused by settings.paused.collectAsStateWithLifecycle()
    val indexed by produceState(false, revision, paused) {
      value = withContext(Dispatchers.IO) {
        IndexPlan.read(applicationContext).local && FindIndex.drives(applicationContext).any { it.key == FindIndex.local }
      }
    }
    val valid = when (selected?.kind) {
      "tag" -> tags.any { it.id == selected?.key }
      "search" -> indexed && searches.any { it.id == selected?.key }
      else -> false
    }

    fun finishSetup() {
      val item = selected ?: return
      if (busy || !valid) return
      busy = true
      scope.launch {
        try {
          withContext(Dispatchers.IO) { save(WidgetForm(listOf(item), names = names)) }
          setResult(RESULT_OK, reply)
          finish()
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: Exception) {
          Toast.makeText(this@CollectionSettings, R.string.provider_unavailable, Toast.LENGTH_SHORT).show()
        } finally { busy = false }
      }
    }

    @Composable fun option(item: WidgetItem, label: String) {
      Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
        .selectable(selected == item, !busy, Role.RadioButton) { selected = item }, verticalAlignment = Alignment.CenterVertically) {
        AquaRadio(selected == item, null)
        Text(label, Modifier.padding(start = 12.dp))
      }
    }

    Scaffold(topBar = {
      CompactBar(
        title = { Text(stringResource(R.string.widget_collection)) },
        navigationIcon = {
          ToolButton({ finish() }, enabled = !busy) { Icon(Icons.Rounded.Close, stringResource(R.string.rename_cancel)) }
        },
        actions = { ActionButton(::finishSetup, enabled = valid && !busy) { Text(stringResource(R.string.editor_save)) } },
      )
    }) { insets ->
      Box(Modifier.fillMaxSize().ground().padding(insets), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
          Choice(R.string.widget_names, names) { if (!busy) names = it }
          if (!settings.recording) Text(stringResource(R.string.find_paused))
          Text(stringResource(R.string.tags), Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
          if (tags.isEmpty()) Text(stringResource(R.string.tag_hint))
          for (tag in tags) option(WidgetItem("tag", tag.id), tag.name)
          Text(stringResource(R.string.search_saved), Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
          when {
            !indexed -> Text(stringResource(R.string.find_disconnected, stringResource(R.string.find_index)))
            searches.isEmpty() -> Text(stringResource(R.string.search_no_match))
            else -> {
              Text(stringResource(R.string.find_scope), style = MaterialTheme.typography.bodySmall)
              for (folder in searches) option(WidgetItem("search", folder.id), folder.title)
            }
          }
        }
      }
    }
  }
}
