package com.local.filemanager.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.transfer.*
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.icons.StudioIcon
import com.local.filemanager.ui.theme.BackHandler
import com.local.filemanager.ui.theme.LocalMotion
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*

private val past = Color(0xffffaa00)
private val future = Color(0xff00aaff)

@Composable
private fun Jump(previous: Boolean, label: Int, click: () -> Unit) {
  Row(Modifier.fillMaxWidth().background(if (previous) past else future)
    .clickable(role = Role.Button, onClick = click).heightIn(min = 48.dp).padding(horizontal = 15.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Text(stringResource(label).uppercase(), Modifier.weight(1f), color = Color.Black, maxLines = 1,
      fontWeight = FontWeight.Bold, overflow = TextOverflow.Ellipsis)
    Icon(if (previous) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null, tint = Color.Black)
  }
}

@Composable
internal fun Pebble(s: Places) {
  val pager = rememberPagerState(initialPage = 1) { 3 }
  val scope = rememberCoroutineScope()
  val motion = LocalMotion.current
  fun go(page: Int) {
    scope.launch { if (motion) pager.animateScrollToPage(page) else pager.scrollToPage(page) }
  }
  BackHandler(pager.currentPage != 1) { go(1) }
  Column(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent {
    if (it.type != KeyEventType.KeyDown) false
    else when (it.key) {
      Key.PageUp -> { go((pager.currentPage - 1).coerceAtLeast(0)); true }
      Key.PageDown -> { go((pager.currentPage + 1).coerceAtMost(2)); true }
      else -> false
    }
  }) {
    if (pager.currentPage > 0) Jump(true, if (pager.currentPage == 1) R.string.transfer_history else R.string.home) {
      go(pager.currentPage - 1)
    }
    VerticalPager(pager, Modifier.fillMaxWidth().weight(1f)) { page ->
      when (page) {
        0 -> Pins(s, false)
        2 -> Pins(s, true)
        else -> Now(s)
      }
    }
    if (pager.currentPage < 2) Jump(false, if (pager.currentPage == 1) R.string.transfer_scheduled else R.string.home) {
      go(pager.currentPage + 1)
    }
  }
}

@Composable
private fun Now(s: Places) {
  val queue by TransferService.queue.collectAsStateWithLifecycle()
  val show = LocalPanel.current
  val recent = s.desk.recent
  Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text(clock(), Modifier.weight(1f).padding(horizontal = 13.dp), fontWeight = FontWeight.Black,
        fontSize = 34.sp, lineHeight = 38.sp, maxLines = 1, color = Color.White)
      IconButton(s.desk.search.run) { Icon(Icons.Rounded.Search, s.desk.search.label, tint = Color.White) }
      IconButton(s.menu) { Icon(Icons.Rounded.Menu, stringResource(R.string.menu), tint = Color.White) }
    }
    LazyColumn(Modifier.fillMaxSize().background(Color.White)) {
      queue.firstOrNull()?.let { job ->
        item {
          val progress by job.progress.collectAsStateWithLifecycle()
          Column(Modifier.fillMaxWidth().background(Color(0xff55ff55))
            .clickable { show { done -> CopyHistory(false, done) } }.padding(16.dp)) {
            Text(stringResource(R.string.transfers).uppercase(), fontWeight = FontWeight.Bold)
            Text(progress.bytes, fontSize = 17.sp)
            Box(Modifier.fillMaxWidth(progress.fraction).height(5.dp).background(Color.Black))
          }
        }
      }
      item {
        Row(Modifier.fillMaxWidth().background(Color(0xff0055aa))
          .clickable(role = Role.Button, onClick = s.desk.storage.run).padding(horizontal = 15.dp, vertical = 17.dp),
          verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f).padding(end = 9.dp)) {
            Text(s.desk.storage.label, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 24.sp)
            if (s.desk.storage.note.isNotBlank()) Text(s.desk.storage.note, color = Color.White)
          }
          StudioIcon(s.style, "drive", Modifier.size(46.dp))
        }
      }
      items((recent + (s.list + s.all).filter { it !== s.desk.storage && it.file == null }).unique()) {
        Place(s, it)
      }
      item { s.drives() }
    }
  }
}

@Composable
internal fun Pins(s: Places, upcoming: Boolean?) {
  val context = LocalContext.current.applicationContext
  val settings = SettingsStore.get(context)
  val hidden by settings.hidden.collectAsStateWithLifecycle()
  val paused by settings.paused.collectAsStateWithLifecycle()
  val omitted by settings.omissions.collectAsStateWithLifecycle()
  val refresh by TransferService.revision.collectAsStateWithLifecycle()
  val queue by TransferService.queue.collectAsStateWithLifecycle()
  val reveal = LocalReveal.current
  val show = LocalPanel.current
  val reconnect = LocalReconnect.current
  val enabled = s.access && !paused && settings.recording
  val pins by produceState<List<Receipt>?>(null, enabled, hidden, refresh, omitted) {
    value = null
    value = if (!enabled) emptyList() else withContext(Dispatchers.IO) {
      runCatching { Receipts.get(context).list(hidden).filter { !settings.omitted(it.folder.path) } }
        .getOrElse { emptyList() }
    }
  }
  val rows = pins.orEmpty().filter { job ->
    !settings.omitted(job.folder.path) && when (upcoming) {
      true -> job.scheduled
      false -> !job.active
      null -> true
    }
  }.let { if (upcoming == true) it.sortedBy { job -> job.time } else it }
  val dates = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
  val arena = upcoming == null
  var opened by rememberSaveable(omitted, hidden) { mutableStateOf("") }
  val ink = if (arena) s.p.ink else Color.Black
  val lead = if (upcoming == true) future else if (arena) s.p.panel else past
  Column(Modifier.fillMaxSize().background(if (arena) Color.Transparent else Color.White)) {
    if (!arena) Row(Modifier.fillMaxWidth().background(Color.Black).padding(14.dp),
      verticalAlignment = Alignment.CenterVertically) {
      Text(clock(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
      Text(stringResource(if (upcoming == true) R.string.transfer_scheduled else R.string.transfer_history),
        Modifier.weight(1f).padding(start = 16.dp), color = Color.White)
    }
    LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
      if (arena) items(queue.toList()) { job ->
        val progress by job.progress.collectAsStateWithLifecycle()
        Text(progress.bytes, Modifier.padding(12.dp), color = ink)
        Box(Modifier.fillMaxWidth(progress.fraction).height(5.dp).background(s.p.accent))
      }
      if (!enabled || pins == null || rows.isEmpty()) item {
        Text(stringResource(when {
          !s.access -> R.string.permission_grant
          !enabled -> R.string.find_paused
          pins == null -> R.string.loading
          else -> R.string.verify_empty
        }), Modifier.fillMaxWidth().padding(16.dp).then(if (!s.access) Modifier.clickable(onClick = s.desk.storage.run) else Modifier),
          color = ink)
      }
      if (enabled) items(rows, key = { it.id }) { row ->
        val selected = opened == row.id
        val title = when {
          row.cancelled -> R.string.transfer_cancelled
          row.scheduled -> R.string.transfer_scheduled
          row.remaining > 0 && !row.active -> R.string.verify_pending
          row.active -> R.string.transfers
          row.verify -> R.string.verify_passed
          else -> R.string.verify_copied
        }
        val stripe = if (row.remaining > 0 && !row.active) Color(0xffff5555) else lead
        Row(Modifier.fillMaxWidth().background(if (selected) stripe else Color.Transparent)
          .height(IntrinsicSize.Min).clickable { opened = if (selected) "" else row.id },
          verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f).padding(14.dp, 13.dp)) {
            Text(dates.format(Date(row.time)), fontWeight = FontWeight.Bold, color = ink)
            Text(folderLabel(row.folder), maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
              color = ink, fontSize = 19.sp)
            Text(stringResource(title) + " · " + (row.completed + row.remaining), color = ink,
              style = MaterialTheme.typography.labelLarge)
            if (selected && row.remaining > 0) Waiting(row)
          }
          Box(Modifier.fillMaxHeight().width(64.dp).background(stripe), contentAlignment = Alignment.Center) {
            StudioIcon(s.style, if (row.scheduled) "recent" else "folder", Modifier.size(42.dp))
          }
        }
        if (selected) Row(Modifier.fillMaxWidth().background(stripe).horizontalScroll(rememberScrollState())) {
          TextButton({ show { done -> Report(row, hidden, done, done) } }) {
            Text(stringResource(R.string.transfer_more), color = ink)
          }
          if (reveal != null) TextButton({ reveal(row.folder.path) }) {
            Text(stringResource(R.string.quick_open), color = ink)
          }
        }
      }
    }
    if (enabled) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).background(Color.Black)) {
      TextButton({ show { done -> CopyHistory(hidden, done) } }) {
        Text(stringResource(R.string.transfer_history), color = Color.White)
      }
      TextButton({ show { done -> Attention(done, reconnect) } }) {
        Text(stringResource(R.string.workflow_attention), color = Color.White)
      }
    }
  }
}
