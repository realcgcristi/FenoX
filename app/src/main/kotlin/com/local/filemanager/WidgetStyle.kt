package com.local.filemanager

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.core.graphics.ColorUtils
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.data.ThemeMode
import com.local.filemanager.ui.theme.accents
import com.local.filemanager.ui.theme.appearance
import com.local.filemanager.ui.theme.waves
import com.local.filemanager.ui.theme.surface
import kotlin.math.roundToInt

internal val WidgetItem.symbol: String get() = if (kind == "action") key else kind
internal fun WidgetItem.vector(): ImageVector = when (symbol) {
  "downloads" -> Icons.Rounded.Download
  "latest" -> Icons.Rounded.History
  "scan" -> Icons.Rounded.DocumentScanner
  "folder" -> Icons.Rounded.Folder
  "volume", "storage" -> Icons.Rounded.Storage
  "tag" -> Icons.Rounded.Sell
  "analysis" -> Icons.Rounded.PieChart
  else -> Icons.Rounded.Search
}

internal class WidgetStyle(
  private val style: Style?,
  private val face: Int,
  val ink: Int,
  private val key: Int,
  private val glyph: Int,
  private val accent: Int,
) {
  private fun artwork(symbol: String) = when (style) {
    Style.Dots -> when (symbol) {
      "folder" -> R.drawable.widget_folder
      "downloads" -> R.drawable.widget_download
      "latest" -> R.drawable.widget_recent
      "scan" -> R.drawable.widget_scan
      "search" -> R.drawable.widget_search
      else -> 0
    }
    Style.Aero -> when (symbol) {
      "folder" -> R.drawable.aero_folder
      "downloads" -> R.drawable.aero_download
      "latest" -> R.drawable.aero_history
      "scan" -> R.drawable.aero_scan
      "search" -> R.drawable.aero_search
      "tag" -> R.drawable.aero_tag
      else -> R.drawable.aero_drive
    }
    Style.Aqua -> when (symbol) {
      "folder" -> R.drawable.aqua_smart
      "downloads" -> R.drawable.aqua_update
      "latest" -> R.drawable.aqua_recent
      "search" -> R.drawable.aqua_search
      "tag" -> R.drawable.aqua_tags
      "volume", "storage", "analysis" -> R.drawable.aqua_drive
      else -> 0
    }
    Style.Xmb -> when (symbol) {
      "folder" -> R.drawable.xmb_folder
      "downloads" -> R.drawable.xmb_download
      "latest" -> R.drawable.xmb_whatsnew
      "scan" -> R.drawable.xmb_photo
      "search" -> R.drawable.xmb_inet_search
      "tag" -> R.drawable.xmb_playlist
      else -> R.drawable.xmb_storage
    }
    Style.Vita -> when (symbol) {
      "folder" -> R.drawable.vita27_c_folder
      "downloads" -> R.drawable.vita27_mail
      "latest" -> R.drawable.vita27_calendar
      "scan" -> R.drawable.vita27_photo
      "search" -> R.drawable.vita27_browser
      "tag" -> R.drawable.vita27_friend
      else -> R.drawable.vita27_cm
    }
    Style.ThreeDS -> when (symbol) {
      "folder" -> R.drawable.ds27_folder_close
      "downloads" -> R.drawable.ds27_downloadplay
      "latest" -> R.drawable.ds27_notes
      "scan" -> R.drawable.ds27_camera
      "search" -> R.drawable.ds27_online
      "tag" -> R.drawable.ds27_friends
      else -> R.drawable.ds27_activity
    }
    Style.TouchWiz -> com.local.filemanager.ui.home.touchArt(symbol) ?: 0
    Style.Winamp -> com.local.filemanager.ui.home.winampArt(symbol) ?: 0
    Style.Xbox -> com.local.filemanager.ui.home.xboxArt(symbol) ?: 0
    Style.Holo -> com.local.filemanager.ui.home.holoArt(symbol) ?: 0
    Style.Win11 -> com.local.filemanager.ui.home.win11Art(symbol) ?: 0
    Style.Win98 -> com.local.filemanager.ui.home.win98Art(symbol) ?: 0
    Style.Next -> com.local.filemanager.ui.icons.nextArt(symbol)
    Style.Unity -> com.local.filemanager.ui.home.unityArt(symbol) ?: 0
    Style.Platinum -> com.local.filemanager.ui.home.platinumArt(symbol) ?: 0
    Style.Walkman -> com.local.filemanager.ui.home.walkmanArt(symbol) ?: 0
    Style.Luna -> com.local.filemanager.ui.home.lunaArt(symbol) ?: 0
    Style.Palm, Style.Blades -> {
      val key = when (symbol) {
        "volume", "analysis" -> "drive"
        "latest" -> "recent"
        "tag" -> "tags"
        "scan" -> "camera"
        else -> symbol
      }
      (if (style == Style.Palm) com.local.filemanager.ui.home.palmArt(key)
        else com.local.filemanager.ui.home.bladeArt(key)) ?: 0
    }
    Style.Wii -> when (symbol) {
      "downloads", "storage", "volume" -> R.drawable.wii27_sd
      "scan" -> R.drawable.wii27_photo_fore
      "latest" -> R.drawable.wii27_mail
      else -> 0
    }
    else -> 0
  }

  private fun RemoteViews.tint(view: Int, color: Int) {
    if (Build.VERSION.SDK_INT >= 31 && style != Style.Metro) {
      setColorStateList(view, "setBackgroundTintList", ColorStateList.valueOf(color))
    } else if (style != Style.Dots || face != 0xff1b1b1d.toInt()) setInt(view, "setBackgroundColor", color)
  }

  fun panel(views: RemoteViews, root: Int) = views.tint(root, face)

  fun icon(context: Context, views: RemoteViews, id: Int, item: WidgetItem) {
    val drawable = artwork(item.symbol)
    val pixels = if (drawable == 0 || style == Style.Dots) 12 else 6
    val padding = (pixels * context.resources.displayMetrics.density).roundToInt()
    views.setViewPadding(id, padding, padding, padding, padding)
    views.tint(id, key)
    if (drawable != 0) {
      views.setImageViewResource(id, drawable)
      views.setInt(id, "setColorFilter", if (style == Style.Dots) glyph else Color.TRANSPARENT)
      return
    }
    views.setInt(id, "setColorFilter", Color.TRANSPARENT)
    views.setImageViewBitmap(id, vector(item))
  }

  private fun vector(item: WidgetItem): Bitmap {
    val shape = item.vector()
    val image = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    canvas.scale(96 / shape.viewportWidth, 96 / shape.viewportHeight)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = glyph }
    fun draw(group: VectorGroup) {
      for (node in group) when (node) {
        is VectorPath -> canvas.drawPath(node.pathData.toPath().asAndroidPath(), paint)
        is VectorGroup -> draw(node)
      }
    }
    draw(shape.root)
    return image
  }

  val palette get() = 31 * key + glyph

  fun shortcut(context: Context, item: WidgetItem): Bitmap {
    val bitmap = androidx.core.graphics.createBitmap(192, 192)
    val canvas = Canvas(bitmap)
    val color = ColorUtils.setAlphaComponent(key, 255)
    if (Build.VERSION.SDK_INT >= 26) canvas.drawColor(color)
    else canvas.drawCircle(96f, 96f, 96f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    val id = artwork(item.symbol)
    val icon = if (id == 0) null else androidx.core.content.ContextCompat.getDrawable(context, id)?.mutate()
    if (icon == null) canvas.drawBitmap(vector(item), 48f, 48f, null)
    else {
      if (style == Style.Dots) icon.setTint(glyph)
      val width = icon.intrinsicWidth.coerceAtLeast(1)
      val height = icon.intrinsicHeight.coerceAtLeast(1)
      val scale = 50f / maxOf(width, height)
      val x = (scale * width).roundToInt()
      val y = (scale * height).roundToInt()
      icon.setBounds(96 - x, 96 - y, 96 + x, 96 + y)
      icon.draw(canvas)
    }
    return bitmap
  }

  fun meter(filled: Int, wide: Boolean, rtl: Boolean): Bitmap {
    val cells = if (wide) 20 else 10
    val rows = 100 / cells
    val step = if (wide) 24 else 18
    val dots = style == Style.Dots
    val image = Bitmap.createBitmap(cells * 24, if (dots) rows * step else 48, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    if (rtl) canvas.scale(-1f, 1f, image.width / 2f, image.height / 2f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    if (dots) {
      for (i in 0 until 100) {
        paint.color = when {
          i == filled - 1 -> accent
          i < filled -> ink
          else -> ColorUtils.blendARGB(face, ink, .18f)
        }
        canvas.drawCircle((i / rows + .5f) * 24, (rows - i % rows - .5f) * step, 5.5f, paint)
      }
    } else {
      val radius = if (style == Style.Metro) 0f else 10f
      paint.color = ColorUtils.blendARGB(face, ink, .18f)
      canvas.drawRoundRect(0f, 12f, image.width.toFloat(), 36f, radius, radius, paint)
      paint.color = accent
      canvas.drawRoundRect(0f, 12f, image.width * filled / 100f, 36f, radius, radius, paint)
    }
    return image
  }

  companion object {
    fun read(context: Context, form: WidgetForm?): WidgetStyle {
      val settings = SettingsStore.get(context)
      val system = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
      val mode = settings.style.value.appearance(settings.themeMode.value)
      val dark = when {
        form == null -> true
        form.launcher || mode == ThemeMode.System -> system
        else -> mode != ThemeMode.Light
      }
      fun tone(day: Long, night: Long) = (if (dark) night else day).toInt()
      val style = when {
        form == null -> Style.Dots
        form.launcher -> null
        else -> settings.style.value
      }
      val ink = tone(0xff17171a, 0xfff8f8f9)
      val face = tone(0xfff8f8f8, 0xff1b1b1d)
      val key = tone(0xffe6e6e8, 0xff38383a)
      val white = Color.WHITE
      fun theme(base: Int, buttons: Int, accent: Int, content: Int = ink, icons: Int = content) =
        WidgetStyle(style, if (mode == ThemeMode.Amoled && form?.launcher == false) Color.BLACK else base,
          content, buttons, icons, accent)
      return when (style) {
        null -> if (Build.VERSION.SDK_INT >= 31) {
          val surface = context.getColor(if (dark) android.R.color.system_neutral1_900 else android.R.color.system_neutral1_50)
          val tile = context.getColor(if (dark) android.R.color.system_accent1_800 else android.R.color.system_accent1_100)
          val text = context.getColor(if (dark) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900)
          val primary = context.getColor(if (dark) android.R.color.system_accent1_100 else android.R.color.system_accent1_800)
          theme(surface, tile, primary, text, primary)
        } else theme(face, key, ink)
        Style.Dots -> theme(face, key, 0xffec232b.toInt())
        Style.Material -> theme(face, key, ink)
        Style.Glass -> theme(tone(0xeff4f7fb, 0xed181a21), tone(0xbfffffff, 0xa6404650), ink)
        Style.Metro -> {
          val accent = accents.getOrNull(settings.accent.value)?.second?.toArgb() ?: 0xff0050ef.toInt()
          theme(tone(0xffffffff, 0xff000000), accent, accent, icons = white)
        }
        Style.Aero -> theme(tone(0xffd9e8f5, 0xff10293e), tone(0xfff3f8fc, 0xff284560), 0xff19b944.toInt())
        Style.Aqua -> theme(tone(0xffececec, 0xff272728), tone(0xffffffff, 0xff414142), 0xff3f97ea.toInt())
        Style.ThreeDS -> theme(tone(0xffe3e1df, 0xff202126), tone(0xffffffff, 0xff47474e), tone(0xff009f83, 0xff39eda6))
        Style.Wii -> theme(tone(0xfff7f7f7, 0xff252930), tone(0xffdfe6ea, 0xff434b52), 0xff0099d9.toInt())
        Style.Blades -> theme(tone(0xff9fdb94, 0xff17331e), tone(0xffdcf6c3, 0xff39753f), tone(0xff204b13, 0xffa4ed60))
        Style.Palm -> theme(tone(0xffdfdfdf, 0xff313234), tone(0xfffdfdfd, 0xff454649), tone(0xff287eb4, 0xff90daff))
        Style.Luna -> theme(tone(0xffece9d8, 0xff172335), tone(0xffffffff, 0xff29374d), tone(0xff165bc5, 0xff86bbff))
        Style.Ios6 -> theme(tone(0xffc7cfda, 0xff222934), tone(0xffffffff, 0xff333c4a), tone(0xff254977, 0xff8fc3ff))
        Style.TouchWiz -> theme(0xff152839.toInt(), 0xff20394a.toInt(), 0xff99d330.toInt(), white)
        Style.Winamp -> theme(0xff171723.toInt(), 0xff353452.toInt(), 0xff5dff37.toInt(), white)
        Style.Xbox -> theme(0xff030903.toInt(), 0xff11200c.toInt(), 0xffa1fd2f.toInt(), white)
        Style.Holo -> theme(0xff111111.toInt(), 0xff262626.toInt(), 0xff33b5e5.toInt(), white)
        Style.Win11 -> theme(0xfff5f8fc.toInt(), 0xffe3eaf3.toInt(), 0xff1870c6.toInt(), Color.BLACK)
        Style.Win98 -> theme(Color.WHITE, 0xffc0c0c0.toInt(), 0xff000080.toInt(), Color.BLACK)
        Style.Switch -> theme(0xffebebeb.toInt(), Color.WHITE, 0xff007074.toInt(), 0xff282828.toInt())
        Style.Ps4 -> theme(0xff073e9e.toInt(), 0xff1456b3.toInt(), 0xff7fe9ff.toInt(), Color.WHITE)
        Style.Ipod -> theme(Color.WHITE, 0xffe6e9ec.toInt(), 0xff1866ac.toInt(), Color.BLACK)
        Style.Silica, Style.Inbox, Style.Tape, Style.Garmin, Style.Gear, Style.Vim,
        Style.Kin, Style.Fsn, Style.Timescape, Style.Arena, Style.Pebble, Style.Risc, Style.Courier -> with(style.surface()) { theme(page.toArgb(), panel.toArgb(), accent.toArgb(), this.ink.toArgb()) }
        Style.Mobile65 -> theme(0xff102245.toInt(), 0xff09112a.toInt(), 0xff95d8ff.toInt(), Color.WHITE)
        Style.S60 -> theme(0xff0752b6.toInt(), 0xff064698.toInt(), 0xff9edbff.toInt(), Color.WHITE)
        Style.Beos -> theme(tone(0xffd8d8d8, 0xff232323), tone(0xffefefef, 0xff373737), tone(0xff245dad, 0xffffcc00), ink)
        Style.Newton -> {
          val pen = tone(0xff192319, 0xffc7d4a9)
          theme(tone(0xffc7d4a9, 0xff192319), tone(0xffabb991, 0xff303c2c), pen, pen)
        }
        Style.Next -> theme(tone(0xffaaaaaa, 0xff161616), tone(0xffc7c7c7, 0xff444444), ink)
        Style.Unity -> theme(0xfff2f1f0.toInt(), 0xffe4e0dc.toInt(), 0xffb53a0d.toInt(), Color.BLACK)
        Style.Platinum -> theme(0xffefefef.toInt(), 0xffcecece.toInt(), 0xff444499.toInt(), Color.BLACK)
        Style.Walkman -> theme(0xff692203.toInt(), 0xff85360a.toInt(), 0xffffb232.toInt(), white)
        Style.Ps2 -> theme(0xff050925.toInt(), 0xff122964.toInt(), 0xff6adeff.toInt(), white)
        Style.Sense -> theme(0xff0a0a0a.toInt(), 0xff383838.toInt(), 0xff99cf35.toInt(), white)
        Style.Vita -> theme(0xff073c75.toInt(), 0xff1762a9.toInt(), 0xff80edf3.toInt(), white)
        Style.Xmb -> {
          val wave = waves[settings.wave.value].toArgb()
          theme(ColorUtils.blendARGB(wave, Color.BLACK, .7f), ColorUtils.blendARGB(wave, Color.BLACK, .5f),
            white, white)
        }
      }
    }
  }
}
