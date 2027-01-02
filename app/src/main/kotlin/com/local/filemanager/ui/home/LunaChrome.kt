package com.local.filemanager.ui.home

import com.local.filemanager.data.Style
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.local.filemanager.R
import com.local.filemanager.ui.theme.letter

internal fun lunaArt(name: String): Int? = when (name) {
  "computer", "home", "launcher" -> R.drawable.luna29_computer
  "drive" -> R.drawable.aero_drive
  "storage" -> R.drawable.luna29_disk_space
  "downloads" -> R.drawable.luna29_folder_go
  "update", "refresh" -> R.drawable.luna29_arrow_refresh
  "camera", "image" -> R.drawable.luna29_photos
  "pictures" -> R.drawable.luna29_folder_picture
  "audio", "music", "disc" -> R.drawable.luna29_music
  "video", "movies" -> R.drawable.luna29_film
  "documents" -> R.drawable.luna29_folder_page_white
  "text", "file" -> R.drawable.aero_document
  "pdf" -> R.drawable.aqua_pdf
  "apps", "applications" -> R.drawable.aero_apps
  "recent", "history" -> R.drawable.luna29_clock
  "bell", "new" -> R.drawable.aero_new_file
  "tags" -> R.drawable.luna29_tag_blue
  "trash" -> R.drawable.luna29_bin_recycle
  "folder" -> R.drawable.luna29_folder
  "folders" -> R.drawable.luna29_folders
  "smart" -> R.drawable.luna29_folder_star
  "archive", "zips" -> R.drawable.luna29_folder_vertical_zipper
  "network" -> R.drawable.luna29_network_folder
  "language", "globe" -> R.drawable.luna29_world
  "remote" -> R.drawable.aero_network
  "settings", "preferences" -> R.drawable.luna29_control_panel
  "appearance", "edit" -> R.drawable.luna29_folder_wrench
  "details" -> R.drawable.aero_info
  "search" -> R.drawable.luna29_magnifier
  "location" -> R.drawable.luna29_network_wireless
  "grid" -> R.drawable.luna29_application_view_icons
  "list" -> R.drawable.luna29_application_view_list
  "favorites", "pinned" -> R.drawable.luna29_star
  "tabs" -> R.drawable.luna29_application_xp
  "back" -> R.drawable.luna29_arrow_left
  "forward" -> R.drawable.luna29_arrow_right
  "up" -> R.drawable.luna29_arrow_up
  else -> null
}

internal object LunaPaint {
  val caption = letter(Style.Luna, 15, 20, 715).copy(
    shadow = Shadow(Color(0xff002870), Offset(1.4f, 1.5f), 1.5f))
  val start = letter(Style.Luna, 20, 25, 760).copy(fontStyle = FontStyle.Italic,
    shadow = Shadow(Color(0xaa163500), Offset(1.5f, 1.7f), 2f))
  val body = letter(Style.Luna, 14, 17, 460)
  val small = letter(Style.Luna, 12, 15, 460)
  val section = letter(Style.Luna, 13, 16, 710)
  val title = Brush.verticalGradient(0f to Color(0xff469bfe), .045f to Color(0xff69a8fd),
    .12f to Color(0xff1a78f7), .27f to Color(0xff005bed), .6f to Color(0xff0052dd),
    .87f to Color(0xff0864f3), .96f to Color(0xff0751db), 1f to Color(0xff003caf))
  val bar = Brush.verticalGradient(0f to Color(0xff0847bf), .035f to Color(0xff4088f3),
    .09f to Color(0xff4a92ef), .18f to Color(0xff2762df), .42f to Color(0xff245edb),
    .81f to Color(0xff245cda), .93f to Color(0xff1b50c9), 1f to Color(0xff123c9b))
  val tray = Brush.verticalGradient(0f to Color(0xff0a57b9), .07f to Color(0xff29b9ed),
    .23f to Color(0xff118fee), .83f to Color(0xff087de0), 1f to Color(0xff095bc3))
  val green = Brush.verticalGradient(0f to Color(0xff618a49), .08f to Color(0xff95c994),
    .18f to Color(0xff69ad5e), .39f to Color(0xff42963e), .65f to Color(0xff319430),
    .83f to Color(0xff3d9d36), .96f to Color(0xff237022), 1f to Color(0xff104207))
  val blue = Color(0xff316ac5)
  val dark @Composable get() = MaterialTheme.colorScheme.surface.luminance() < .5f
  val paper @Composable get() = if (dark) MaterialTheme.colorScheme.surface else Color.White
  val text @Composable get() = if (dark) MaterialTheme.colorScheme.onSurface else Color(0xff101010)
  val quiet @Composable get() = if (dark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xff555962)
  val chrome @Composable get() = if (dark) MaterialTheme.colorScheme.surfaceVariant else Color(0xffece9d8)
  val link @Composable get() = if (dark) Color(0xffc7e4ff) else Color(0xff104fbe)
}

@Composable
internal fun LunaIcon(key: String, edge: Dp, modifier: Modifier = Modifier) {
  Image(painterResource(lunaArt(key) ?: R.drawable.luna29_folder), null, modifier.size(edge))
}

@Composable
internal fun LunaLabel(title: String, modifier: Modifier = Modifier, style: TextStyle = LunaPaint.body,
  color: Color = LunaPaint.text, lines: Int = 1) {
  Text(title, modifier, style = style, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis)
}

internal fun Modifier.lunaRule() = drawWithCache {
  val line = .75.dp.toPx().coerceAtLeast(1f)
  onDrawWithContent {
    drawContent()
    drawRect(Color.White.copy(.66f), size = Size(size.width, line))
    drawRect(Color.Black.copy(.19f), Offset(0f, size.height - line), Size(size.width, line))
  }
}

@Composable
internal fun LunaKey(label: Int, click: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
  active: Boolean = false, content: @Composable RowScope.() -> Unit) {
  val title = stringResource(label)
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val pressed = down || active
  val shape = RoundedCornerShape(3.dp)
  Row(modifier.heightIn(min = 40.dp).clip(shape).then(if (pressed) Modifier
    .background(Color(0x30245092)).border(1.dp, Color(0xff7992b5), shape) else Modifier)
    .clickable(source, null, enabled = enabled, role = Role.Button, onClick = click)
    .semantics { contentDescription = title }.alpha(if (enabled) 1f else .52f).padding(horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, content = content)
}

@Composable
internal fun LunaArrow(angle: Float, modifier: Modifier = Modifier, enabled: Boolean = true) {
  val fill = if (enabled) listOf(Color(0xffe6ffd0), Color(0xff73cb4b), Color(0xff46a62d), Color(0xff20741c))
    else listOf(Color.White, Color(0xffd5d5d5), Color(0xffbababa), Color(0xff989898))
  Box(modifier.size(24.dp).shadow(1.dp, CircleShape)
    .background(Brush.verticalGradient(fill), CircleShape)
    .border(.8.dp, if (enabled) Color(0xff408340) else Color(0xff808080), CircleShape),
    contentAlignment = Alignment.Center) {
    Canvas(Modifier.size(15.dp).rotate(angle)) {
      val w = size.width
      val h = size.height
      val line = size.minDimension * .18f
      drawLine(Color.White, Offset(w * .08f, h * .5f), Offset(w * .95f, h * .5f), line)
      for (y in listOf(.07f, .93f)) drawLine(Color.White, Offset(w * .54f, h * y), Offset(w * .08f, h * .5f), line)
    }
  }
}

@Composable
internal fun LunaFrameButton(kind: Int, click: () -> Unit) {
  val label = stringResource(when (kind) {
    0 -> R.string.preview_collapse
    1 -> R.string.preview_expand
    2 -> R.string.restore
    else -> R.string.properties_close
  })
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val shape = RoundedCornerShape(4.dp)
  Box(Modifier.size(35.dp, 38.dp).clickable(source, null, role = Role.Button, onClick = click)
    .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
    val colors = if (kind == 3) listOf(Color(0xffffb29d), Color(0xfff56d45), Color(0xffd54116), Color(0xffbd270c))
      else listOf(Color(0xffadceff), Color(0xff729ffa), Color(0xff336afd), Color(0xff1741c2))
    Canvas(Modifier.size(28.dp).shadow(1.dp, shape).background(Brush.linearGradient(
      if (pressed) colors.reversed() else colors), shape).border(1.dp, Color.White, shape).padding(7.dp)) {
      val w = size.width
      val h = size.height
      val edge = size.minDimension * .1f
      fun window(x: Float, y: Float, length: Float) {
        drawRect(Color.White, Offset(w * x, h * y), Size(w * length, h * length), style = Stroke(edge))
        drawRect(Color.White, Offset(w * x, h * y), Size(w * length, 2 * edge))
      }
      when (kind) {
        0 -> drawRect(Color.White, Offset(0f, h * .76f), Size(w * .69f, h * .24f))
        1 -> window(.05f, .05f, .9f)
        2 -> {
          window(.35f, .04f, .61f)
          drawRect(colors[2], Offset(w * .04f, h * .38f), Size(w * .62f, h * .59f))
          window(.04f, .38f, .61f)
        }
        else -> {
          drawLine(Color.White, Offset.Zero, Offset(w, h), edge * 2.2f)
          drawLine(Color.White, Offset(w, 0f), Offset(0f, h), edge * 2.2f)
        }
      }
    }
  }
}

@Composable
internal fun LunaDisclosure(shown: Boolean) {
  Box(Modifier.size(18.dp).shadow(2.dp, CircleShape)
    .background(Brush.verticalGradient(listOf(Color.White, Color(0xffcfdbfb))), CircleShape)
    .border(1.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
    Canvas(Modifier.size(10.dp).rotate(if (shown) 0f else 180f)) {
      val w = size.width
      val h = size.height
      for (y in listOf(.08f, .52f)) {
        drawLine(Color(0xff17489d), Offset(.11f * w, (y + .32f) * h), Offset(w / 2, y * h), 1.3.dp.toPx())
        drawLine(Color(0xff17489d), Offset(.89f * w, (y + .32f) * h), Offset(w / 2, y * h), 1.3.dp.toPx())
      }
    }
  }
}
