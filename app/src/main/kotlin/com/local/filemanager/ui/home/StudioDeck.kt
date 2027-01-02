package com.local.filemanager.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.HomeStats
import com.local.filemanager.data.Style
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.browser.Inbox
import com.local.filemanager.ui.browser.LocalPalette
import com.local.filemanager.ui.browser.LocalPanel
import com.local.filemanager.ui.browser.inbox
import com.local.filemanager.ui.icons.StudioIcon
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.*
import kotlin.math.*

private val keys = listOf(Color(0xff12a8d7), Color(0xff69b457), Color(0xffedac40), Color(0xfff26736))
private val oled = Color(0xff101617)

@Composable
internal fun Reels(track: Int, count: Int, modifier: Modifier = Modifier.height(152.dp), position: () -> Float) {
  val lane = track % keys.size
  val tone = keys[lane]
  Box(Modifier.fillMaxWidth().padding(8.dp).then(modifier).clip(RoundedCornerShape(6.dp)).background(oled)) {
    Canvas(Modifier.fillMaxSize().padding(top = 5.dp, bottom = 36.dp)) {
      val percent = position().coerceIn(0f, 1f)
      val center = center
      val r = min(size.width * .148f, size.height * .438f)
      val axle = min(size.width * .235f, r * 1.65f)
      val paper = Color(0xfff1f3eb)
      val y = center.y
      fun spool(x: Float, turn: Float, amount: Float) {
        val c = Offset(x, y)
        val outer = r * (.42f + .44f * amount)
        drawLine(tone, c + Offset(0f, outer), Offset(center.x + (x - center.x) * .32f, y + r), 1.5.dp.toPx())
        drawCircle(paper, r, c, style = Stroke(1.7.dp.toPx()))
        drawCircle(paper, outer, c)
        drawCircle(oled, outer - 2.dp.toPx(), c)
        drawCircle(paper, r * .38f, c)
        drawCircle(oled, r * .22f, c)
        rotate(turn, c) {
          repeat(6) { i ->
            rotate(i * 60f, c) {
              drawLine(paper, c + Offset(0f, r * .35f), c + Offset(0f, r * .96f), r * .092f)
              drawLine(oled, c + Offset(0f, r * .18f), c + Offset(0f, r * .27f), r * .066f)
            }
          }
        }
      }
      spool(center.x - axle, -percent * 480f, 1 - percent)
      spool(center.x + axle, -percent * 480f, percent)
      drawLine(tone, Offset(center.x - axle * .32f, y + r), Offset(center.x + axle * .32f, y + r), 1.5.dp.toPx())
      drawRect(paper, Offset(center.x - r * .25f, y + r * .75f), Size(r * .50f, r * .2f))
    }
    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp, 8.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
      Text("T" + (track + 1), color = tone, style = MaterialTheme.typography.titleMedium)
      Canvas(Modifier.weight(1f).height(18.dp)) {
        repeat(4) { i ->
          val h = size.height / 4
          val bars = count.coerceIn(1, 24)
          repeat(bars) { k ->
            val w = size.width / bars
            drawRect(if (lane == i) tone else Color(0xff495253), Offset(w * k, i * h), Size(max(1f, w - 2), h * .72f))
          }
        }
        val head = size.width * position().coerceIn(0f, 1f)
        drawLine(Color.White, Offset(head, -3f), Offset(head, size.height + 3f), 1.5.dp.toPx())
      }
      Text(count.toString().padStart(3, '0'), color = Color.White, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
    }
  }
}

@Composable
internal fun Tape(s: Places) {
  val titles = listOf(R.string.glass_device, R.string.recent_opened, R.string.cat_network, R.string.home_actions)
  val d = s.desk
  val tracks = listOf(s.list, d.recent + d.windows + d.tabs, s.sections[R.string.cat_network].orEmpty() +
    s.sections[R.string.smart_folders].orEmpty() + s.sections[R.string.bookmarks].orEmpty(),
    s.sections[R.string.home_actions].orEmpty() + d.customize + d.prefs)
  var track by rememberSaveable { mutableIntStateOf(0) }
  val list = rememberLazyListState()
  val lane = tracks[track]
  val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 490
  BackHandler(track != 0) { track = 0 }
  LaunchedEffect(track) { list.scrollToItem(0) }
  Row(Modifier.fillMaxSize()) {
    @Composable fun console() {
      Reels(track, lane.size) {
        (list.firstVisibleItemIndex + list.firstVisibleItemScrollOffset.toFloat() /
          max(1, list.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 1)) / max(1, lane.size)
      }
      Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        keys.forEachIndexed { index, color ->
          val active = track == index
          val label = stringResource(titles[index])
          val shape = RoundedCornerShape(8.dp)
          Column(Modifier.weight(1f).shadow(if (active) 1.dp else 3.dp, shape)
            .background(if (active) Color(0xffcdcdc7) else Color(0xfff4f3ee), shape).clip(shape)
            .semantics { contentDescription = label; selected = active }
            .clickable(role = Role.Tab) { track = index }.padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(31.dp)) {
              drawCircle(lerp(color, Color.Black, .26f))
              drawCircle(color, size.width * .47f, center - Offset(0f, 1.dp.toPx()))
              rotate((index - 1) * 55f) {
                drawLine(Color.White, Offset(center.x, size.height * .08f), Offset(center.x, size.height * .36f), 2.dp.toPx())
              }
            }
            Text("T" + (index + 1), style = MaterialTheme.typography.labelSmall)
          }
        }
      }
    }
    if (wide) Column(Modifier.width(minOf(300.dp, androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp * .42f))
      .verticalScroll(rememberScrollState())) { console() }
    Column(Modifier.weight(1f)) {
      if (!wide) console()
      Row(Modifier.padding(13.dp, 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(keys[track], CircleShape))
        Text(stringResource(titles[track]), Modifier.weight(1f).padding(start = 9.dp), style = MaterialTheme.typography.titleMedium,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("FenoX", color = Color(0xff64635c), style = MaterialTheme.typography.labelLarge)
      }
      LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp), state = list, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        itemsIndexed(lane) { index, item ->
          Place(s, item, Modifier.clip(RoundedCornerShape(5.dp)).background(s.p.panel)) {
            Text((index + 1).toString().padStart(2, '0'), color = Color(0xff696a65), style = MaterialTheme.typography.labelSmall)
          }
          if (index == 0 && track == 0) s.drives()
        }
        if (lane.isEmpty()) item { Place(s, d.customize) }
      }
      Controls(s)
    }
  }
}
