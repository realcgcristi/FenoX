package com.local.filemanager

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.browser.Option
import com.local.filemanager.ui.browser.SheetAction
import com.local.filemanager.ui.home.CompactBar
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.AquaRadio
import com.local.filemanager.ui.theme.EntryField
import com.local.filemanager.ui.theme.LoadingBar
import com.local.filemanager.ui.theme.ToolButton
import com.local.filemanager.ui.theme.ground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val none = -2

class WidgetSettings : FenoXActivity() {
  private val id by lazy { intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) }
  private val reply by lazy { Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id) }
  private val storage by lazy { WidgetForm.provider(this, id) }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setResult(RESULT_CANCELED, reply)
    if (storage == null) finish()
  }

  private fun apply(form: WidgetForm, disk: Boolean, trees: Map<String, String>) {
    check(WidgetForm.provider(this, id) == disk)
    val records = WidgetForm.records(this)
    val previous = records.getString(id.toString(), null)
    val held = mutableListOf<Uri>()
    try {
      val used = form.slots.filter { it.kind == "volume" }.map { it.key } + form.volume
      for ((volume, value) in trees) if (volume in used) {
        val tree = Uri.parse(value)
        require(tree.matchesVolume(volume))
        TreeGrants.take(this, tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        held += tree
      }
      check(form.save(this, id))
      val widget = if (disk) StorageWidget() else ActionsWidget()
      widget.onUpdate(this, AppWidgetManager.getInstance(this), intArrayOf(id))
    } catch (error: Exception) {
      records.edit().putString(id.toString(), previous).commit()
      throw error
    } finally {
      TreeGrants.done(this, held)
    }
  }

  @Composable
  override fun Content(settings: SettingsStore) {
    val disk = storage ?: return
    val scope = rememberCoroutineScope()
    var form by rememberSaveable {
      mutableStateOf(WidgetForm.read(this, id)?.takeIf { it.slots.size == if (disk) 1 else 4 } ?: WidgetForm.defaults(disk))
    }
    var revision by remember { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableIntStateOf(none) }
    var browse by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf("") }
    var trees by rememberSaveable { mutableStateOf(hashMapOf<String, String>()) }
    var busy by remember { mutableStateOf(false) }
    val catalog by produceState<WidgetCatalog?>(null, revision) {
      value = withContext(Dispatchers.IO) {
        WidgetCatalog(this@WidgetSettings).also {
          it.volumes
          it.bookmarks
        }
      }
    }
    val preview by produceState<RemoteViews?>(null, form, catalog) {
      val source = catalog ?: return@produceState
      value = withContext(Dispatchers.IO) {
        WidgetRenderer(this@WidgetSettings, source, disk, AppWidgetManager.INVALID_APPWIDGET_ID, form).render(true)
      }
    }

    fun unavailable() {
      Toast.makeText(this, R.string.provider_unavailable, Toast.LENGTH_SHORT).show()
    }

    fun choose(item: WidgetItem) {
      if (editing != none) form = form.choose(editing, item)
      editing = none
      browse = false
    }

    val volumePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      val wanted = pending
      pending = ""
      if (result.resultCode != RESULT_OK) return@rememberLauncherForActivityResult
      runCatching {
        val intent = checkNotNull(result.data)
        val uri = checkNotNull(intent.data)
        require(uri.matchesVolume(wanted))
        check(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        trees = HashMap(trees).apply { put(wanted, uri.toString()) }
        choose(WidgetItem("volume", wanted))
        revision++
      }.onFailure { unavailable() }
    }

    fun select(item: WidgetItem) {
      if (item.kind != "volume" || item.key == "primary") return choose(item)
      val source = catalog?.volumes?.find { it.id == item.key } ?: return unavailable()
      if (source.tree != null || item.key in trees) return choose(item)
      pending = item.key
      runCatching {
        val intent = if (Build.VERSION.SDK_INT >= 29) checkNotNull(source.device).createOpenDocumentTreeIntent()
          else Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        volumePicker.launch(intent)
      }.onFailure { pending = ""; unavailable() }
    }

    fun finishSetup() {
      if (busy) return
      busy = true
      scope.launch {
        try {
          withContext(Dispatchers.IO) { apply(form, disk, trees) }
          setResult(RESULT_OK, reply)
          finish()
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: Exception) {
          unavailable()
        } finally {
          busy = false
        }
      }
    }

    Scaffold(topBar = {
      CompactBar(
        title = { Text(stringResource(R.string.widget_setup), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
          ToolButton({ finish() }, enabled = !busy) { Icon(Icons.Rounded.Close, stringResource(R.string.rename_cancel)) }
        },
        actions = { ActionButton(::finishSetup, enabled = !busy && preview != null) { Text(stringResource(R.string.editor_save)) } },
      )
    }) { insets ->
      Box(Modifier.fillMaxSize().ground().padding(insets), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
          val source = catalog
          val views = preview
          if (source == null || views == null) {
            LoadingBar(Modifier.fillMaxWidth())
            return@Column
          }
          AndroidView(factory = { FrameLayout(it) }, modifier = Modifier.fillMaxWidth().wrapContentHeight()) { frame ->
            if (frame.tag !== views) {
              frame.removeAllViews()
              frame.addView(views.apply(frame.context, frame))
              frame.tag = views
            }
          }
          if (disk) {
            Heading(stringResource(R.string.widget_volume))
            val current = source.volumes.find { it.id == form.volume }?.name ?: stringResource(R.string.widget_unavailable)
            SheetAction({ Text(current) }, { Icon(Icons.Rounded.Storage, null) }) { editing = -1 }
          }
          Heading(stringResource(if (disk) R.string.widget_open else R.string.home_actions))
          form.slots.forEachIndexed { index, item ->
            val selected = source.resolved(item, form.volume.takeIf { disk })
            val label = if (!disk && item.kind == "default") stringResource(R.string.widget_pin) else source.label(selected)
            SheetAction({
              Column {
                if (!disk) Text(stringResource(R.string.widget_button, index + 1), style = MaterialTheme.typography.labelMedium)
                Text(label, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
              }
            }, { Icon(selected.vector(), null) }) { editing = index }
          }
          Heading(stringResource(R.string.interface_style))
          listOf(R.string.widget_follow, R.string.widget_launcher).forEachIndexed { i, label ->
            val selected = form.launcher == (i == 1)
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
              .selectable(selected, !busy, Role.RadioButton) { form = form.copy(launcher = i == 1) },
              verticalAlignment = Alignment.CenterVertically) {
              AquaRadio(selected, null)
              Text(stringResource(label), Modifier.padding(start = 12.dp))
            }
          }
        }
      }
    }
    if (browse) {
      val current = form.slots.getOrNull(editing)?.takeIf { it.kind == "folder" }?.key
      Destination(current ?: Environment.getExternalStorageDirectory().path, { browse = false }) {
        choose(WidgetItem("folder", it))
      }
    } else if (editing != none && pending.isEmpty()) catalog?.let { source ->
      Targets(source, form, editing, disk, { editing = none }, { browse = true }, ::select)
    }
  }
}

@Composable
private fun Heading(label: String) {
  Text(label, Modifier.padding(top = 18.dp, bottom = 6.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Targets(
  source: WidgetCatalog, form: WidgetForm, index: Int, disk: Boolean, close: () -> Unit,
  folder: () -> Unit, choose: (WidgetItem) -> Unit,
) {
  val volumes = index < 0
  val title = when {
    volumes -> stringResource(R.string.widget_volume)
    disk -> stringResource(R.string.widget_open)
    else -> stringResource(R.string.widget_button, index + 1)
  }
  val groups = remember(source, volumes) {
    buildMap {
      if (!volumes) {
        put(R.string.home_actions, widgetActions.keys.map { WidgetItem("action", it) })
        put(R.string.bookmarks, source.bookmarks.map { WidgetItem("folder", it) })
        put(R.string.tags, source.tags.map { WidgetItem("tag", it.id) })
        put(R.string.search_saved, source.searches.map { WidgetItem("search", it.id) })
      }
      put(R.string.widget_volume, source.volumes.map { WidgetItem("volume", it.id) })
    }.mapValues { (_, entries) -> entries.map { it to source.label(it) } }
  }
  BrowserSheet(title, close) {
    var query by rememberSaveable { mutableStateOf("") }
    if (groups.values.sumOf { it.size } > 12) {
      EntryField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.search)) })
    }
    if (!volumes && query.isEmpty()) {
      Option(R.string.choose_destination, Icons.Rounded.FolderOpen, folder)
      val default = WidgetItem("default")
      val name = if (disk) source.label(source.resolved(default, form.volume)) else stringResource(R.string.widget_pin)
      SheetAction({ Text(name) }, { Icon(Icons.Rounded.AutoAwesome, null) }) { choose(default) }
    }
    for ((label, values) in groups) {
      val entries = values.filter { it.second.contains(query.trim(), true) }
      if (entries.isEmpty()) continue
      Heading(stringResource(label))
      for ((entry, text) in entries) {
        val matches = if (volumes) form.volume == entry.key else form.slots[index] == entry
        SheetAction({ Text(text, maxLines = 2, overflow = TextOverflow.MiddleEllipsis) }, {
          Icon(if (matches) Icons.Rounded.Check else entry.vector(), null)
        }) { choose(entry) }
      }
    }
  }
}
