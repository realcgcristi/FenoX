package com.local.filemanager.ui.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.PathParser

internal val lcd = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
  .15f, .49f, .05f, 0f, 25f,
  .15f, .49f, .05f, 0f, 35f,
  .12f, .40f, .04f, 0f, 25f,
  0f, 0f, 0f, 1f, 0f,
)))

private fun stamp(symbol: String) = Bitmap.createBitmap(32, 32, Bitmap.Config.ALPHA_8).apply {
  val canvas = Canvas(this)
  val pen = Paint().apply {
    strokeWidth = 2f
    strokeJoin = Paint.Join.ROUND
    strokeCap = Paint.Cap.ROUND
  }
  fun draw(path: String, solid: Boolean = false) {
    pen.style = if (solid) Paint.Style.FILL else Paint.Style.STROKE
    canvas.drawPath(requireNotNull(PathParser.createPathFromPathData(path)), pen)
  }
  when (symbol) {
    "names", "tags", "contacts" -> {
      draw("M10,19L5,20L1,11L16,8L18,12 M7,15L26,11L31,22L12,26Z")
      draw("M15,24l-1,-3l3,-1l2,3 M23,23l-1,-3l3,-1l2,3")
    }
    "dates", "new", "latest" -> {
      draw("M4,11L18,6L29,20L14,25Z M3,15L13,28Q20,25 28,24 M6,10Q4,4 9,7 M14,7Q12,2 17,5")
      draw("M13,13l3,-1l6,7l-4,1Z", true)
    }
    "extras", "archive", "box", "package" -> {
      draw("M2,9L18,6L30,9V22L15,27L2,23Z M2,9L15,13L30,9 M15,13V27 M5,14l6,2")
      draw("M2,9L18,6L30,9L15,13Z", true)
    }
    "undo" -> {
      draw("M14,5L6,9L13,15 M6,9C34,7 27,23 14,21C4,20 11,15 21,19Q29,22 20,28")
    }
    "search", "find", "smart" -> {
      draw("M10,19L4,28M6,27L11,20 M27,13a9,9 0,1 0,-18,0a9,9 0,1 0,18,0 M16,18q5,1 7,-5")
    }
    "assist", "tips" -> {
      draw("M13,22C12,18 7,17 8,12C9,3 23,3 24,12C24,16 21,17 20,20 M14,24l5,2 M15,28l3,1 M16,20l-2,-7q5,-3 4,2 M16,1v2 M5,5l2,2 M27,5l-2,2 M2,13h2 M28,13h2 M4,21l2,-2")
    }
    "up" -> draw("M1,18L16,3L31,18H24V27H8V18Z", true)
    "down" -> draw("M1,14L16,29L31,14H24V5H8V14Z", true)
    "overview" -> draw("M26,16a10,10 0,1 0,-20,0a10,10 0,1 0,20,0", true)
    "info", "details" -> draw("M12,4h7v6h-7z M9,13h10v12h4v3H9v-3h4v-9H9z", true)
    "letter" -> draw("M2,28v-3h3L14,4h5l9,21h3v3H18v-3h4l-2,-5H10l-2,5h4v3z M11,17h8l-4,-10z", true)
    "keyboard" -> {
      repeat(3) { row ->
        val y = 6 + row * 5
        repeat(6) { col ->
          val x = 1 + col * 5 + row % 2
          draw("M$x,$y h3v3h-3z", true)
        }
      }
      draw("M6,22h20v4H6z", true)
    }
    "route", "share", "mail" -> draw("M3,6H29V26H3Z M3,6L16,19L29,6")
    "folder", "folders", "pin", "bookmark" -> draw("M2,6H13L16,9H30V26H2Z")
    "close" -> draw("M5,5l22,22M27,5L5,27")
    "drive", "storage", "volume" -> {
      draw("M3,20L9,6H23L29,20V26H3Z M3,20H29 M8,23h9 M23,23h2 M11,12h10M10,15h12")
    }
    "downloads", "inbox" -> {
      draw("M3,17L10,14M22,14L29,17V25L18,29L3,25V17L18,21L29,17M18,21V29")
      draw("M14,2h5v9h5l-8,7l-8,-7h6z", true)
    }
    "image", "pictures", "photo", "camera" -> draw("M2,6h28v21H2Z M5,23L14,13L21,20L24,17L28,23Z M25,12a3,3 0,1 0,-6,0a3,3 0,1 0,6,0")
    "movies", "video" -> draw("M3,4h26v24H3Z M8,4V28M24,4V28 M3,9h5M3,14h5M3,19h5M3,24h5 M24,9h5M24,14h5M24,19h5M24,24h5 M13,11L20,16L13,21Z")
    "music", "audio", "disc" -> draw("M11,8L27,3V21C27,27 17,28 17,23Q17,18 25,19V10L13,14V25C13,31 2,31 2,26Q2,21 11,22Z", true)
    "apps", "applications", "grid" -> draw("M2,2h11v11H2Z M19,2h11v11H19Z M2,19h11v11H2Z M19,19h11v11H19Z M6,5h4 M22,5h4 M6,22h4 M22,22h4")
    "settings", "preferences", "tune" -> draw("M6,6h5v5H6z M16,8h11 M6,16h5v5H6z M16,18h11 M6,26h21 M18,4l3,4l6,-6")
    "trash", "delete" -> draw("M7,9h18l-2,20H9Z M4,6h24 M13,6V3h6v3 M12,13l1,12 M16,13v12 M20,13l-1,12")
    "network", "remote", "server", "computer" -> draw("M4,4h24v18H4Z M8,7h16v12H8Z M13,22v4H7v2h18v-2h-6v-4")
    "recent", "history", "time" -> draw("M29,16a13,13 0,1 0,-26,0a13,13 0,1 0,26,0 M16,6v10l6,3 M6,16h1M25,16h1M16,25v1")
    "home" -> draw("M2,16L16,3L30,16 M6,13v15h7V18h6v10h7V13")
    "tabs", "newtab", "copy", "panes" -> draw("M6,20H2V3H23v5 M9,11h21v17H9Z M10,15h19")
    "pen", "edit", "rename" -> {
      draw("M3,29L6,20L23,3Q26,0 30,6L12,26Z M6,20l6,6 M20,6l6,6 M9,23L22,9")
      draw("M3,29l2,-6l4,4Z", true)
    }
    "refresh", "update" -> draw("M5,10Q16,-3 27,10l1,4l-8,-3 M27,22Q16,35 5,22l-1,-4l8,3")
    "select", "check" -> draw("M1,17L6,14L12,21L28,3L31,5L12,29Z", true)
    else -> draw("M4,3H28V29H4Z M9,9h14 M9,14h14 M9,19h14 M9,24h9")
  }
}.asImageBitmap()

@Composable
internal fun NewtonIcon(name: String, modifier: Modifier, color: Color = LocalContentColor.current) {
  val glyph = remember(name) { stamp(name) }
  Image(glyph, null, modifier, colorFilter = ColorFilter.tint(color), filterQuality = FilterQuality.None)
}
