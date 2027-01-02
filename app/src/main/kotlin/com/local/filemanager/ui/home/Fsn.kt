package com.local.filemanager.ui.home

import android.graphics.Paint
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.theme.*
import java.io.File
import java.util.Date
import kotlin.math.*
import kotlinx.coroutines.*

private val ages = listOf(7, 14, 30, 90, 180, 365)
private val pigments = listOf(0xffb6201c, 0xff8a4118, 0xff74670b, 0xff14696a, 0xff224fa8, 0xff78278b, 0xff4a153c).map { Color(it) }
private fun StorageItem.tint(now: Long) = pigments[ages.count { (now - modified) / 86_400_000 > it }]

@Composable
internal fun Fsn(s: Places) {
  val app = LocalContext.current.applicationContext
  val repo = remember(app) { FileRepository(app) }
  val settings = SettingsStore.get(app)
  val hidden by settings.hidden.collectAsState()
  val omitted by settings.omissions.collectAsState()
  val tabs = LocalTabs.current
  val panel = LocalPanel.current
  val reveal = LocalReveal.current
  val launch = LocalShelfFile.current
  val root = repo.root.path
  var folder by rememberSaveable { mutableStateOf(root) }
  var bird by rememberSaveable { mutableStateOf(false) }
  var refresh by remember { mutableIntStateOf(0) }
  var selected by remember(hidden, omitted, refresh, s.access) { mutableStateOf<StorageItem?>(null) }
  val index by produceState<Result<Map<String, List<StorageItem>>>?>(null, repo.version, s.access, hidden, omitted, refresh) {
    value = null
    if (s.access) value = withContext(Dispatchers.IO) {
      runCatching {
        val records = repo.loadAnalysis(force = refresh > 0, filesOnly = true).files
        val directories = records.groupByTo(HashMap()) { it.parent }
        directories.values.forEach {
          currentCoroutineContext().ensureActive()
          if (it.size > 1) it.sortByDescending(StorageItem::bytes)
        }
        directories
      }
    }
  }
  val tree = index?.getOrNull()
  val rows = tree?.get(folder).orEmpty()
  val now = remember(index) { System.currentTimeMillis() }
  val canGoUp = folder != root
  fun up() { folder = File(folder).parent ?: root }
  fun open() { if (folder == root) s.desk.storage.run() else tabs?.new(folder) ?: reveal?.invoke(folder) }
  fun pick(item: StorageItem) {
    if (item.folder) folder = item.path else selected = item
  }
  BackHandler(canGoUp && selected == null, ::up)
  LaunchedEffect(omitted, hidden, s.access) {
    if (!s.access || settings.omitted(folder) || !hidden && "/." in folder) folder = root
  }
  Column(Modifier.fillMaxSize().background(Color(0xffa4a4a4)).padding(3.dp)) {
    Row(Modifier.fillMaxWidth().irix().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
      IconButton(if (canGoUp) ::up else s.menu) {
        Icon(if (canGoUp) Icons.Rounded.ArrowUpward else Icons.Rounded.Remove, stringResource(if (canGoUp) R.string.navigate_up else R.string.menu))
      }
      Text("fsn", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, fontSize = 17.sp)
      IconButton(s.desk.search.run) { Icon(Icons.Rounded.Search, s.desk.search.label) }
      IconButton(s.desk.prefs.run) { Icon(Icons.Rounded.Settings, s.desk.prefs.label) }
      IconButton(s.menu, Modifier.irix()) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.menu)) }
    }
    Row(Modifier.heightIn(min = 42.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
      for (item in (s.list + s.all).distinct().take(18)) {
        Text(item.label, Modifier.clickable(onClick = item.run).padding(horizontal = 10.dp, vertical = 10.dp),
          fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold, fontSize = 15.sp)
      }
    }
    Row(Modifier.fillMaxWidth().irix(true).background(Color(0xff874946)).clickable(onClick = ::open).padding(horizontal = 9.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically) {
      Text(if (s.access) folder else s.desk.storage.label, Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, fontSize = 14.sp)
      Text("↗", color = Color.White, fontWeight = FontWeight.Bold)
    }
    BoxWithConstraints(Modifier.weight(1f)) {
      val wide = maxWidth > maxHeight * 1.2f
      val list = @Composable {
        key(folder) {
          Box(Modifier.fillMaxSize().background(Color(0xffd0d0cb)).irix(true).padding(2.dp)) {
            LazyColumn {
              if (canGoUp) item {
                Row(Modifier.fillMaxWidth().clickable(onClick = ::up).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.navigate_up), Modifier.size(20.dp))
                  Text("  ..")
                }
              }
              if (rows.isEmpty()) item {
                val text = when {
                  !s.access -> s.desk.storage.label
                  index == null -> stringResource(R.string.analysis_scanning)
                  tree == null -> stringResource(R.string.analysis_failed)
                  else -> stringResource(R.string.empty_folder)
                }
                Text(text, Modifier.fillMaxWidth().clickable(onClick = ::open).padding(12.dp))
              }
              items(rows, key = { it.path }) { item ->
                Row(Modifier.fillMaxWidth().combinedClickable(onClick = { pick(item) }, onLongClick = { selected = item })
                  .heightIn(min = 44.dp).padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                  if (item.folder) Icon(Icons.Rounded.Folder, stringResource(R.string.properties_type_folder), Modifier.size(21.dp), tint = s.p.accent)
                  else Box(Modifier.width(20.dp).height(18.dp).background(item.tint(now)).irix())
                  Text(item.name, Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 1, overflow = TextOverflow.MiddleEllipsis, fontSize = 14.sp)
                  Text(formatSize(item.bytes), fontSize = 12.sp)
                }
              }
            }
          }
        }
      }
      Row {
        Column(Modifier.weight(1f)) {
          Row(Modifier.weight(if (wide) 1f else .55f)) {
            Column(Modifier.width(49.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
              IconButton({ folder = root }, Modifier.irix()) { Icon(Icons.Rounded.Home, s.desk.storage.label) }
              IconButton({ bird = !bird }, Modifier.irix(bird)) { Icon(Icons.Rounded.Layers, stringResource(R.string.luna_view)) }
              IconButton({ refresh++ }, Modifier.irix()) { Icon(Icons.Rounded.Refresh, s.desk.refresh.label) }
              IconButton(s.palette, Modifier.irix()) { Icon(Icons.Rounded.Bolt, stringResource(R.string.home_actions)) }
            }
            Landscape(folder, rows, tree.orEmpty(), bird, now, ::pick, Modifier.weight(1f).fillMaxHeight().irix(true).padding(2.dp))
          }
          Row(Modifier.heightIn(min = 26.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.styles_age), Modifier.padding(horizontal = 5.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            pigments.forEachIndexed { index, color ->
              Text((ages.getOrNull(index)?.toString() ?: "365+"), Modifier.background(color).irix().padding(horizontal = 8.dp, vertical = 2.dp),
                color = Color.White, fontSize = 12.sp)
            }
          }
          if (!wide) Box(Modifier.weight(.45f)) { list() }
        }
        if (wide) Box(Modifier.weight(.72f)) { list() }
      }
    }
  }
  selected?.let { item ->
    fun close() { selected = null }
    val status by produceState<Int?>(null, item) {
      value = withContext(Dispatchers.IO) { backupStatus(app, File(item.path)) }
    }
    BrowserSheet(item.name, ::close) {
      Detail(item.path)
      Detail(formatSize(item.bytes) + "  ·  " + "%,d B".format(item.bytes))
      Detail(DateFormat.getMediumDateFormat(app).format(Date(item.modified)) + "  " + DateFormat.getTimeFormat(app).format(Date(item.modified)))
      status?.let { Detail(stringResource(it)) }
      Option(R.string.coverage_check, Icons.Rounded.Verified) {
        close()
        panel { done -> Coverage(File(item.path), null, done) }
      }
      Option(R.string.quick_open, Icons.Rounded.OpenInNew) {
        close()
        if (item.folder) pick(item) else launch?.invoke(item.entry()) ?: reveal?.invoke(item.path)
      }
      if (reveal != null) Option(R.string.open_location, Icons.Rounded.FolderOpen) { close(); reveal(item.path) }
    }
  }
}


private data class Node(val item: StorageItem?, val stacks: List<StorageItem>, val links: Int)

@Composable
private fun Landscape(
  folder: String, rows: List<StorageItem>, tree: Map<String, List<StorageItem>>, bird: Boolean,
  now: Long, choose: (StorageItem) -> Unit, modifier: Modifier,
) {
  val motion = LocalMotion.current
  val tilt by animateFloatAsState(if (bird) 1f else 0f, if (motion) tween(320) else snap())
  val fly = remember { Animatable(1f) }
  val sites = remember(rows, tree) {
    fun node(item: StorageItem?, list: List<StorageItem>) =
      Node(item, list.asSequence().filterNot { it.folder }.take(30).toList()
        .ifEmpty { list.asSequence().filter { it.folder && it.bytes > 0L }.take(18).toList() }, list.count { it.folder })
    rows.asSequence().filter { it.folder }.take(5).map { node(it, tree[it.path].orEmpty()) }.toList() + node(null, rows)
  }
  val targets = remember { ArrayList<Pair<Rect, StorageItem>>() }
  val pick by rememberUpdatedState(choose)
  var origin by remember { mutableStateOf(Offset(.5f, .5f)) }
  LaunchedEffect(folder) {
    if (motion) {
      fly.snapTo(0f)
      fly.animateTo(1f, tween(430, easing = LinearOutSlowInEasing))
    }
  }
  val paint = remember {
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      textAlign = Paint.Align.CENTER
      color = android.graphics.Color.WHITE
      setShadowLayer(2f, 1f, 2f, android.graphics.Color.BLACK)
    }
  }
  Canvas(modifier.clipToBounds().pointerInput(folder) {
    detectTapGestures { point ->
      val hit = targets.lastOrNull { (rect, _) -> rect.contains(point) }?.second ?: return@detectTapGestures
      origin = Offset(point.x / size.width, point.y / size.height)
      pick(hit)
    }
  }) {
    val w = size.width
    val h = size.height
    val focal = .28f * (1f - tilt)
    val ground = h * focal
    if (focal > 0) drawRect(Brush.verticalGradient(listOf(Color(0xff0080bd), Color(0xff13aae9), Color(0xffacfffa)), 0f, ground))
    drawRect(Brush.verticalGradient(listOf(Color(0xff398b60), Color(0xff236e38), Color(0xff17512c)), ground, h),
      Offset(0f, ground), Size(w, h - ground))
    val q = fly.value
    fun project(x: Float, y: Float) = Offset(w * (x * q + (1f - q) * origin.x), h * (y * q + (1f - q) * origin.y))
    val near = project(.5f, .77f)
    val points = sites.indices.map { index ->
      if (index == sites.lastIndex) near else {
        val n = sites.lastIndex
        val ratio = if (n <= 1) .5f else index.toFloat() / (n - 1)
        project(.12f + ratio * .76f, .39f - .14f * tilt + .095f * abs(ratio - .5f) + if (n > 3 && index % 2 == 0) .095f else 0f)
      }
    }
    val wire = Color(0xff94d8ad)
    targets.clear()
    points.dropLast(1).forEachIndexed { index, point ->
      val links = sites[index].links.coerceAtMost(7)
      repeat(links) { i ->
        val far = Offset(point.x + (.5f - (i + .5f) / links) * w * .3f, ground + h * .04f)
        drawLine(wire, far, point, 1.dp.toPx())
        drawRect(Color(0xffbdc8b7), far, Size(w * .028f, h * .016f))
      }
      for (t in -2..2) drawLine(wire, near + Offset(w * .024f * t, 0f), point + Offset(w * .01f * t, 0f), .7.dp.toPx())
    }
    val max = sites.maxOf { it.stacks.firstOrNull()?.bytes ?: 1L }.coerceAtLeast(1)
    sites.forEachIndexed { index, node ->
      val center = points[index]
      val width = w * if (node.item == null) .41f else min(.21f, .74f / sites.lastIndex)
      val thick = width * .09f
      val depth = min(h * .14f, width * (.27f + tilt * .26f))
      val left = center.x - width * .5f
      val bottom = center.y + depth * .5f
      val top = bottom - depth
      val edge = width * .11f
      drawRect(Color.Black.copy(.15f), Offset(left + thick, bottom), Size(width, thick * 1.65f))
      drawRect(if (node.item == null) Color.White else Color(0xffb0b0ac), Offset(left, bottom), Size(width, thick))
      val cap = Path().apply {
        moveTo(left, bottom)
        lineTo(left + edge, top)
        lineTo(left + width - edge, top)
        lineTo(left + width, bottom)
        close()
      }
      drawPath(cap, if (node.item == null) Color(0xffccd7d3) else Color(0xff80817e))
      if (node.item != null) {
        targets += Rect(left, top - h * .11f, left + width, bottom + thick + 18.dp.toPx()) to node.item
      }
      val step = width / 8.5f
      node.stacks.asReversed().forEachIndexed { slot, item ->
        val y = top + depth * ((slot / 6 + 1) * .17f)
        val x = center.x + (slot % 6 - (minOf(node.stacks.size, 6) - 1) * .5f) * step
        val height = (.04f + .95f * sqrt(item.bytes.toFloat() / max)) * h * (if (node.item != null) .14f else if (sites.size > 1) .21f else .35f) * (1f - tilt * .42f) * q
        val c = item.tint(now)
        val side = step * .64f
        val start = Offset(x - side * .5f, y - height)
        drawRect(c, start, Size(side, height))
        drawRect(Color.Black.copy(.28f), start, Size(side * .24f, height))
        drawRect(lerp(c, Color.White, .46f), start, Size(side, side * .44f))
        if (node.item == null) targets += Rect(start.x, start.y, start.x + side, y + 3.dp.toPx()) to item
      }
      val name = node.item?.name ?: folder
      paint.textSize = (if (node.item == null) 15.sp else 11.sp).toPx()
      val text = android.text.TextUtils.ellipsize(name, android.text.TextPaint(paint),
        if (node.item == null) w * .93f else width + 10.dp.toPx(), android.text.TextUtils.TruncateAt.MIDDLE)
      drawContext.canvas.nativeCanvas.drawText(text.toString(), center.x, bottom + thick + paint.textSize + 2.dp.toPx(), paint)
    }
  }
}
