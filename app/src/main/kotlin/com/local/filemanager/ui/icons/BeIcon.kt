package com.local.filemanager.ui.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.PathParser

private const val ink = 0x13151b
private const val white = 0xffffff
private const val steel = 0x9199a3
private const val silver = 0xd6d9db
private const val blue = 0x2368bc
private const val sky = 0x71c8ff
private const val navy = 0x143667
private const val gold = 0xffcd28
private const val orange = 0xe38508
private const val red = 0xe5281c
private const val green = 0x65b73c

private fun icon(name: String, size: Int = 32): ImageBitmap {
  val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(bitmap).apply { scale(size / 32f, size / 32f) }
  val brush = Paint().apply { isAntiAlias = size > 32; strokeWidth = 1f; strokeJoin = Paint.Join.ROUND }
  fun draw(color: Int, path: String, edge: Boolean = false, stroke: Boolean = false) {
    val shape = requireNotNull(PathParser.createPathFromPathData(path))
    brush.color = color or 0xff000000.toInt()
    brush.style = if (stroke) Paint.Style.STROKE else Paint.Style.FILL
    canvas.drawPath(shape, brush)
    if (edge) {
      brush.color = ink or 0xff000000.toInt()
      brush.style = Paint.Style.STROKE
      canvas.drawPath(shape, brush)
    }
  }
  fun line(color: Int, path: String) = draw(color, path, stroke = true)
  fun badge(color: Int, path: String) = draw(color, path, true)
  fun oval(color: Int, x: Int, y: Int, r: Int, h: Int = r) {
    brush.style = Paint.Style.FILL
    brush.color = color or 0xff000000.toInt()
    canvas.drawOval((x-r).toFloat(), (y-h).toFloat(), (x+r).toFloat(), (y+h).toFloat(), brush)
  }
  fun page() {
    badge(steel, "M5,3L19,1L27,7V27L6,31Z")
    badge(white, "M4,3L19,1L26,7V26L4,30Z")
    badge(silver, "M19,1V8L26,7Z")
    line(steel, "M6,27L24,24")
  }
  fun folder() {
    badge(blue, "M2,5L10,3L14,6L26,4V24L6,29L2,26Z")
    line(sky, "M3,7L10,5L13,8L25,6")
    badge(white, "M4,11L24,6L27,19L6,26Z")
    line(steel, "M5,13L26,8")
    badge(sky, "M5,15L8,13L28,8L30,10L26,25L5,30Z")
    draw(0x398ada, "M7,17L29,11L25,24L6,29Z")
    draw(blue, "M7,25L26,20L25,24L6,29Z")
    line(white, "M6,15L28,10")
    line(navy, "M5,29L3,12M7,28L25,24L29,11")
    draw(0xbde8ff, "M9,17L17,15V17L9,19Z")
  }
  fun disk() {
    badge(steel, "M1,14L20,6L30,11V21L11,29L1,23Z")
    badge(white, "M1,14L19,5L30,11L11,20Z")
    badge(silver, "M1,14L11,20V29L1,23Z")
    draw(0x585f67, "M11,24L30,15V20L11,28Z")
    line(white, "M2,16L10,21M12,21L29,13")
    draw(ink, "M13,22L27,16V18L13,24Z")
    line(0x62ff47, "M14,26L17,25")
    draw(steel, "M4,18L8,20V23L4,21Z")
    line(ink, "M2,21L10,26M12,27L29,19")
  }
  fun window() {
    badge(white, "M2,10H29V28H2Z")
    badge(gold, "M2,5H20V10H2Z")
    draw(silver, "M3,11H28V15H3Z")
    draw(ink, "M4,7h2v2H4Z M8,7h9v1H8Z M4,12h6v1H4Z M12,12h6v1h-6Z")
    line(steel, "M3,15H28M26,16V27")
  }
  fun lens() {
    badge(0x525962, "M13,17L16,20L6,30L2,29L1,26Z")
    line(silver, "M3,26L11,19")
    oval(ink, 20, 12, 11)
    oval(steel, 20, 12, 10)
    oval(white, 19, 11, 9)
    oval(blue, 20, 12, 8)
    oval(sky, 20, 11, 7)
    draw(0xbcecff, "M14,13L21,5Q28,6 26,12L20,17Q15,18 14,13Z")
    line(white, "M14,10L17,7L20,6M16,11L18,9")
  }
  when (name) {
    "logo" -> {
      draw(0x0053b0, "M1,6H10Q20,6 15,15Q22,25 11,26H1Z")
      draw(white, "M6,10V14H10Q14,12 10,10Z M6,18V22H10Q15,20 10,18Z")
      draw(red, "M31,19H21Q21,24 27,22L30,21V25Q19,29 17,21Q15,11 24,10Q32,10 31,19Z")
      draw(white, "M21,16Q24,10 27,16Z")
    }
    "drive", "volume", "disk" -> disk()
    "folder", "folders", "inbox" -> folder()
    "downloads", "update", "restore" -> {
      disk()
      badge(0x158523, "M11,1H20V10H25L15,21L5,10H11Z")
      draw(0x6cdc42, "M12,2H18V12H22L15,18L8,11H12Z")
      line(0xc5ff9b, "M13,3V12H10M11,13L15,17")
    }
    "documents", "text", "file", "other", "code", "spreadsheet", "pdf", "copy", "edit", "rename" -> {
      page()
      line(navy, "M7,10L17,8M7,13L23,10M7,16L23,13M7,19L23,16M7,22L17,20")
      if (name == "edit" || name == "rename") {
        badge(gold, "M9,30L11,23L26,5L31,9L15,28Z")
        badge(red, "M24,8L27,4L31,8L28,12Z")
        line(orange, "M14,25L26,11")
        draw(ink, "M9,30L11,26L13,28Z")
      } else if (name == "pdf") {
        badge(red, "M1,21L21,18V26L1,29Z")
        draw(white, "M4,23H8V25H5V27H4Z M10,22H13V26H10Z M15,21H19V22H16V23H18V24H16V25H15Z")
      }
    }
    "image", "pictures", "photo", "camera", "scan" -> {
      badge(silver, "M1,8L24,3L30,23L7,29Z")
      badge(white, "M1,7L24,2L30,22L6,28Z")
      badge(sky, "M4,9L23,5L27,20L8,25Z")
      oval(gold, 18, 11, 3)
      draw(0x2d8460, "M6,16L10,11L17,17L23,13L26,20L8,24Z")
      draw(0x81b73c, "M7,19L12,15L19,18L24,14L26,19L8,24Z")
      line(0x285627, "M9,22L25,18")
      line(white, "M6,12L9,11M11,10L14,10")
    }
    "audio", "disc", "music" -> {
      oval(ink, 14, 19, 13, 11)
      oval(steel, 14, 18, 12, 10)
      oval(silver, 14, 17, 12, 9)
      draw(white, "M3,14L14,17L8,10L12,8L14,17L25,20L20,24L14,17L4,21Z")
      draw(sky, "M4,13L8,10L14,17L20,24L17,26L14,17Z")
      oval(ink, 14, 17, 4, 3)
      oval(white, 14, 17, 2, 1)
      badge(0x143a89, "M13,6L29,1V18H26V9L16,12V24H13Z")
      line(sky, "M14,7L28,3")
      oval(ink, 11, 25, 6, 4)
      oval(blue, 11, 24, 5, 3)
      oval(ink, 24, 19, 6, 4)
      oval(blue, 24, 18, 5, 3)
      line(sky, "M8,24L12,22M21,18L25,16")
    }
    "movies", "video" -> {
      badge(0x303743, "M3,12L29,9V27L3,30Z")
      badge(white, "M2,10L26,1L29,6L4,15Z")
      draw(ink, "M5,9L9,7L14,11L9,13Z M14,5L18,4L23,8L18,10Z M22,3L26,1L29,5L27,6Z")
      line(white, "M5,17L27,14M5,27L27,24")
      draw(gold, "M13,17L21,20L13,25Z")
      oval(silver, 5, 12, 1)
    }
    "archive", "shelf", "box", "zips", "package" -> {
      badge(orange, "M2,8L19,2L30,8V24L14,30L2,24Z")
      badge(gold, "M2,8L14,14V30L2,24Z")
      badge(0xffe6a1, "M2,8L19,2L30,8L14,14Z")
      badge(0xc3924a, "M8,6L13,4L24,10V16L20,17V12Z")
      line(white, "M4,11L12,15M15,15L18,14")
      draw(white, "M5,16L11,19V23L5,20Z")
      line(ink, "M7,18L10,20")
    }
    "apps", "applications", "grid", "interface", "appearance" -> {
      fun cube(x: Int, y: Int, color: Int, shade: Int) {
        canvas.save()
        canvas.translate(x.toFloat(), y.toFloat())
        badge(shade, "M0,4L7,0L14,4V12L7,16L0,12Z")
        badge(color, "M0,4L7,8V16L0,12Z")
        badge(color, "M0,4L7,0L14,4L7,8Z")
        line(white, "M2,4L7,1L12,4M1,6V11")
        canvas.restore()
      }
      cube(2, 10, 0x72ce35, 0x2f7623)
      cube(16, 13, red, 0x98211a)
      cube(10, 1, gold, orange)
    }
    "remote", "server" -> {
      badge(0x646e7d, "M3,7L18,1L28,5V23L13,30L3,25Z")
      badge(white, "M3,7L18,1L28,5L13,12Z")
      badge(silver, "M3,7L13,12V30L3,25Z")
      line(white, "M4,9L12,13M4,10V24")
      for (i in 0..2) {
        canvas.save()
        canvas.translate(0f, 5f * i)
        badge(navy, "M14,13L27,7V11L14,17Z")
        line(sky, "M19,12L25,9")
        line(if (i == 1) gold else 0x7dff38, "M15,14L17,13")
        canvas.restore()
      }
      line(ink, "M6,14L10,16M6,16L10,18M6,18L10,20")
      badge(blue, "M5,21L10,23V26L5,24Z")
    }
    "network", "language", "cloud" -> {
      oval(ink, 16, 15, 14)
      oval(navy, 16, 15, 13)
      oval(blue, 15, 14, 12)
      draw(green, "M5,9L11,4L15,4L13,8L9,9L10,13L14,15L19,15L17,19L14,22L13,26L11,22L11,18L8,16Z M17,5L21,4L26,9L24,13L20,11L17,13L18,16L21,18L24,15L26,20L20,23L17,20L14,12L17,9Z")
      line(0x9fe5ee, "M4,10Q14,14 27,10M4,19Q15,23 27,18M14,3Q3,14 15,27M18,3Q28,14 17,27")
      if (name != "language") {
        line(ink, "M1,25L8,28H30M2,24L8,27H30")
        badge(gold, "M18,25H24V30H18Z")
      }
    }
    "home", "computer", "tracker", "desktop" -> {
      badge(steel, "M5,3L22,1L29,5V22L22,25V27L27,28L23,31L7,29V26L11,24L4,22Z")
      badge(silver, "M3,4L21,2L23,4V23L3,22Z")
      badge(blue, "M6,7L20,6V19L6,18Z")
      draw(sky, "M7,8L18,7L7,15Z")
      badge(white, "M9,11H18V17H9Z")
      badge(gold, "M9,9H15V11H9Z")
      line(white, "M4,5L20,3M5,6V21M9,27L20,28")
      line(ink, "M25,7L28,6M25,10L28,9M25,13L28,12M6,24L20,25")
      draw(green, "M18,20H21V22H18Z")
    }
    "settings", "preferences", "tools", "tune" -> {
      badge(steel, "M2,8L24,2L30,5V24L8,30L2,27Z")
      badge(silver, "M2,8L24,2V23L2,28Z")
      line(white, "M3,10L23,4M3,10V26")
      for (i in 0..2) {
        val x = 6 + i * 7
        val y = listOf(14, 18, 9)[i]
        canvas.save()
        canvas.translate(x.toFloat(), y.toFloat())
        line(ink, "M0,-6V6M1,-6V6")
        badge(if (i == 1) red else blue, "M-3,-1L3,-3L5,-1V2L-1,4L-3,3Z")
        line(white, "M-2,0L3,-2")
        canvas.restore()
      }
    }
    "new", "latest" -> {
      page()
      line(steel, "M7,10L16,8M7,13L22,10M7,16L15,14M7,19L12,18")
      badge(orange, "M21,9L24,15L30,13L28,19L31,22L26,24L27,30L21,27L16,31L15,25L9,24L13,19L10,14L17,15Z")
      draw(gold, "M21,12L23,17L28,15L26,19L29,22L24,23L25,28L21,25L17,28L17,23L12,23L15,19L13,16L18,17Z")
      draw(white, "M19,17H22V19H25V22H22V25H19V22H16V19H19Z")
    }
    "recent", "clock", "history", "time", "bell" -> {
      oval(ink, 16, 16, 14)
      oval(steel, 16, 16, 13)
      oval(ink, 15, 15, 12)
      oval(white, 15, 15, 11)
      line(ink, "M15,5V8M15,22V25M5,15H8M22,15H25M8,8L9,9M21,9L22,8M8,22L9,21M21,21L22,22")
      line(navy, "M14,9V16L20,18M15,9V15L20,17")
      line(red, "M10,19L20,11")
      oval(ink, 15, 15, 2)
    }
    "trash", "delete" -> {
      badge(steel, "M4,9L28,8L25,26Q16,33 7,26Z")
      draw(silver, "M5,10H19L18,28L8,26Z")
      line(ink, "M8,12L10,24M12,13L13,26M17,14V26M22,13L21,25M25,12L24,23")
      line(white, "M6,11L8,24M10,13L11,25M15,14V27")
      oval(ink, 16, 9, 14, 5)
      oval(silver, 16, 8, 13, 4)
      oval(white, 15, 7, 11, 3)
      badge(steel, "M11,7V4L13,2H20L22,4V7H19V5H14V7Z")
    }
    "tags", "tag", "pin", "unpin", "favorites", "bookmark" -> {
      badge(blue, "M11,8L27,5L31,20L18,28L8,18Z")
      badge(gold, "M2,14V3H14L26,15L15,27Z")
      line(white, "M3,13V4H13")
      line(orange, "M5,15L15,25L24,16")
      oval(ink, 8, 9, 3)
      oval(white, 8, 9, 2)
      line(ink, "M9,16L15,10M11,18L17,12M14,20L18,16")
    }
    "storage", "analysis" -> {
      oval(ink, 16, 20, 15, 10)
      oval(navy, 16, 19, 14, 10)
      oval(ink, 16, 14, 15, 10)
      oval(blue, 16, 14, 14, 9)
      badge(0x70cc37, "M16,14L3,17Q-1,5 16,5Z")
      badge(gold, "M16,14L21,5Q28,7 30,12Z")
      badge(red, "M14,11V2Q21,2 24,4Z")
      line(sky, "M4,19Q14,26 28,18")
    }
    "search", "find", "smart" -> lens()
    "panes" -> {
      window()
      draw(silver, "M4,14H28V27H4Z")
      draw(blue, "M5,15H14V26H5Z")
      draw(white, "M17,15H27V26H17Z")
      line(ink, "M15,14V27M19,18H25M19,22H23")
      line(white, "M7,18H12M7,22H10")
    }
    "activity" -> {
      window()
      draw(navy, "M4,14H28V27H4Z")
      line(green, "M5,22H10L12,18L15,25L19,15L22,21H27")
    }
    "tabs", "newtab", "preview", "list", "sort" -> {
      window()
      if (name == "tabs" || name == "newtab") {
        canvas.translate(9f, 9f)
        canvas.scale(.72f, .72f)
        window()
      }
      draw(blue, "M5,17H10V20H5Z M5,22H10V25H5Z")
      line(ink, "M12,18H23M12,23H19")
      if (name == "preview") draw(green, "M12,17H24V25H12Z")
    }
    "refresh", "back", "forward" -> {
      if (name == "forward") canvas.scale(-1f, 1f, 16f, 16f)
      if (name == "refresh") {
        badge(green, "M5,17Q4,28 18,25L15,22L27,20L25,31L22,28Q3,34 5,17Z")
        canvas.scale(.95f, .75f)
      }
      badge(navy, "M2,16L15,4V10Q31,8 30,27Q24,18 15,21V28Z")
      draw(blue, "M4,16L14,6V12Q25,10 28,22Q22,17 13,19V25Z")
      line(sky, "M5,16L13,8M15,13Q24,12 26,18")
    }
    "keyboard" -> {
      badge(steel, "M1,14L22,7L31,15V19L9,27L1,19Z")
      badge(silver, "M1,14L22,7L31,15L9,23Z")
      line(ink, "M5,15L22,9M7,17L24,11M10,19L26,13M12,20L20,17")
      line(white, "M6,16L23,10M8,18L25,12")
    }
    "more" -> for (x in 6..26 step 10) oval(ink, x, 16, 3)
    else -> {
      page()
      oval(blue, 15, 16, 8)
      draw(white, "M14,10H17V13H14Z M13,15H17V20H19V22H13V20H14V17H13Z")
    }
  }
  return bitmap.asImageBitmap()
}

private val art = object : LruCache<String, ImageBitmap>(64) {
  override fun create(key: String) = icon(key)
}

@Composable
internal fun BeIcon(name: String, modifier: Modifier, large: Boolean = false) {
  val bitmap = remember(name, large) { if (large) icon(name, 384) else requireNotNull(art.get(name)) }
  val mirror = LocalLayoutDirection.current == LayoutDirection.Rtl && (name == "back" || name == "forward")
  Image(bitmap, null, modifier.graphicsLayer { scaleX = if (mirror) -1f else 1f }, filterQuality = if (large) FilterQuality.Low else FilterQuality.None)
}
