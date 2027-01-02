package com.local.filemanager.ui.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.ui.home.*
import com.local.filemanager.ui.theme.letter

private val xboxType = TextStyle(fontFamily = xboxFont, color = Color(0xffc1ef6d),
  shadow = Shadow(Color(0xaa74d133), Offset.Zero, 6f), letterSpacing = .25.sp)
private val handsetType = letter(Style.Walkman, 19, 23, 620).copy(color = Color.White, shadow = walkShadow)
private val playlistType = TextStyle(color = Color(0xff00ff08), fontSize = 17.sp, fontWeight = FontWeight.Medium)
private val amber = Brush.verticalGradient(0f to Color(0xffffd66b), .44f to Color(0xffffa31a),
  .47f to Color(0xfff98100), 1f to Color(0xffffad04))

@Composable
private fun Caption(value: String, type: TextStyle, point: Int, modifier: Modifier = Modifier) {
  BasicText(value, modifier, style = type, maxLines = 1, overflow = TextOverflow.Ellipsis,
    autoSize = TextAutoSize.StepBased(12.sp, point.sp, 1.sp))
}

@Composable
internal fun AudioHeading(style: Style, title: String, back: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  val label = stringResource(R.string.player_back)
  val background = when (style) {
    Style.Xbox -> listOf(Color(0xff021a04), Color(0xff0a3105), Color(0xff011102))
    Style.Ps2 -> listOf(Color.Black, Color(0xff060b2b), Color(0xff020526))
    Style.Walkman -> listOf(Color(0xff871a01), Color(0xfffe6202), Color(0xffbd2700))
    else -> listOf(Color(0xff202030), Color(0xff535677), Color(0xff2b2c44))
  }
  val button = Modifier.size(52.dp).background(if (down || focused) Color(0x55ffffff) else Color.Transparent)
    .clickable(source, null, role = Role.Button, onClick = back).clearAndSetSemantics { contentDescription = label }
  val highlight = Modifier.semantics { heading() }
  Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(background)).statusBarsPadding()
    .padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(button, contentAlignment = Alignment.Center) {
      when (style) {
        Style.Xbox -> Box(Modifier.size(33.dp).xboxBall(down, Color(0xffff7550)), contentAlignment = Alignment.Center) {
          BasicText("B", style = xboxType.copy(fontSize = 19.sp, color = Color(0xffff9867)))
        }
        Style.Ps2 -> Box(Modifier.size(34.dp).background(Color.Black, CircleShape)
          .border(1.dp, Color(0xff565a6c), CircleShape).padding(6.dp)
          .border(3.dp, Color(0xfffd8185), CircleShape))
        Style.Winamp -> WinampSprite(R.drawable.winamp30_cbuttons, 0, if (down) 18 else 0, 23, 18,
          Modifier.size(46.dp, 36.dp))
        else -> Caption(label, handsetType, 16)
      }
    }
    val center = Modifier.weight(1f).then(highlight).padding(horizontal = 5.dp)
    when (style) {
      Style.Xbox -> {
        Caption(title, xboxType.copy(textAlign = TextAlign.Center), 25, center)
        XboxOrb(Modifier.size(52.dp), title.length)
      }
      Style.Ps2 -> {
        Ps2Text(title, 24, Color.White, center, glow = true)
        Ps2Clock(Modifier.size(52.dp))
      }
      Style.Winamp -> {
        Row(center, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
          WinampSprite(R.drawable.winamp30_pledit, 127, 0, 25, 20, Modifier.weight(1f).height(30.dp))
          Caption(title.uppercase(), TextStyle(fontWeight = FontWeight.Black, color = Color.White,
            letterSpacing = .8.sp, shadow = Shadow(Color.Black, Offset(1f, 2f))), 16,
            Modifier.weight(4f, fill = false).padding(horizontal = 5.dp))
          WinampSprite(R.drawable.winamp30_pledit, 127, 0, 25, 20, Modifier.weight(1f).height(30.dp))
        }
        Image(painterResource(R.drawable.winamp30_icon), null, Modifier.size(52.dp).padding(6.dp))
      }
      else -> {
        Caption(title, handsetType.copy(textAlign = TextAlign.Center), 22, center)
        Image(painterResource(R.drawable.walk29_settings), null, Modifier.size(52.dp).padding(4.dp))
      }
    }
  }
}

@Composable
internal fun AudioPreferences(style: Style, sections: List<Pair<Int, List<Preference>>>) {
  var selected by rememberSaveable(style) { mutableIntStateOf(sections.firstOrNull()?.second?.firstOrNull()?.title ?: 0) }
  Box(Modifier.fillMaxWidth()) {
    if (style == Style.Xbox) XboxBackdrop(Modifier.matchParentSize())
    if (style == Style.Walkman) {
      WalkmanBackdrop(Modifier.matchParentSize())
      Spacer(Modifier.matchParentSize().background(Color(0x46000000)))
    }
    Column(Modifier.fillMaxWidth()) {
      var index = 0
      for ((key, items) in sections) {
        val label = stringResource(key)
        val start = index
        index += items.size
        val entries = @Composable {
          items.forEachIndexed { i, item ->
            val title = stringResource(item.title)
            val active = item.title == selected
            val focus: () -> Unit = { selected = item.title }
            val open: () -> Unit = {
              focus()
              item.open()
            }
            if (style == Style.Xbox) {
              val inset = if (i == 0 || i == items.lastIndex) 12.dp else 21.dp
              Node(title, active, true, Modifier.padding(start = inset, end = 16.dp).fillMaxWidth()
                .height(50.dp), focus, open, null)
            } else {
              val source = remember { MutableInteractionSource() }
              val pressed by source.collectIsPressedAsState()
              val button = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) focus() }
                .clickable(source, null, role = Role.Button, onClick = open)
              when (style) {
                Style.Winamp -> Track(button, title, start + i + 1, pressed || active)
                Style.Ps2 -> SystemLine(button, title, pressed || active)
                else -> HandsetLine(button, title, item.icon, pressed || active)
              }
            }
          }
        }
        if (style == Style.Winamp) {
          WinampFrame(label, Modifier.fillMaxWidth()) { entries() }
        } else {
          DividerLabel(style, label)
          entries()
        }
      }
    }
  }
}

@Composable
private fun DividerLabel(style: Style, label: String) {
  val band = Modifier.fillMaxWidth().semantics { heading() }
  when (style) {
    Style.Ps2 -> Row(band.padding(vertical = 7.dp), horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically) {
      val edges = listOf(Color.Transparent, Color(0xff6fa4ed))
      Spacer(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(edges)))
      Ps2Text(label, 17, ps2Blue, Modifier.weight(3f, fill = false).padding(horizontal = 10.dp), glow = true)
      Spacer(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(edges.reversed())))
    }
    Style.Xbox -> Row(band.padding(start = 16.dp, end = 12.dp, top = 7.dp, bottom = 3.dp),
      verticalAlignment = Alignment.CenterVertically) {
      Caption(label, xboxType.copy(color = Color(0xffe6f9a0)), 17, Modifier.fillMaxWidth(.65f))
      Spacer(Modifier.padding(start = 8.dp).weight(1f).height(1.dp)
        .background(Brush.horizontalGradient(listOf(Color(0xff74a137), Color.Transparent))))
    }
    else -> Caption(label, handsetType.copy(color = Color(0xffffd888)), 15,
      band.background(Brush.verticalGradient(listOf(Color(0x5cfc6800), Color(0xa34b0900))))
        .padding(horizontal = 14.dp, vertical = 4.dp))
  }
}

@Composable
private fun Track(modifier: Modifier, title: String, number: Int, active: Boolean) {
  val text = playlistType.copy(color = if (active) Color.White else playlistType.color)
  Row(modifier.background(if (active) Color(0xff0000bc) else Color.Black).heightIn(min = 48.dp)
    .padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
    BasicText("$number.", Modifier.width(30.dp), style = text.copy(textAlign = TextAlign.End))
    BasicText(title, Modifier.padding(start = 8.dp), style = text)
  }
}

@Composable
private fun SystemLine(modifier: Modifier, title: String, active: Boolean) {
  val beam = Brush.horizontalGradient(listOf(Color.Transparent, Color(0x90244897),
    Color(0xab3570b5), Color(0x90244897), Color.Transparent))
  Row(modifier.then(if (active) Modifier.background(beam) else Modifier).heightIn(min = 49.dp)
    .padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
    for (side in 0..1) {
      if (side == 1) Ps2Text(title, 21, if (active) Color(0xffffc24e) else Color.White, Modifier.weight(1f),
        glow = active, outline = active)
      Box(Modifier.size(25.dp), contentAlignment = Alignment.Center) {
        if (active) Box(Modifier.size(20.dp).background(Brush.radialGradient(listOf(
          Color.White, Color(0xff6fcdff), Color(0x721357fe), Color.Transparent))))
      }
    }
  }
}

@Composable
private fun HandsetLine(modifier: Modifier, title: String, icon: String, active: Boolean) {
  val curve = RoundedCornerShape(8.dp)
  val focus = if (active) Modifier.background(amber, curve).border(1.dp, Color(0xffffec9a), curve) else Modifier
  Row(modifier.heightIn(min = 50.dp).padding(horizontal = 4.dp, vertical = 1.dp).then(focus)
    .padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    Image(painterResource(walkmanArt(icon) ?: R.drawable.walk29_settings), null, Modifier.size(39.dp))
    BasicText(title, style = if (active) handsetType.copy(color = Color(0xff401600), shadow = null) else handsetType)
  }
}
