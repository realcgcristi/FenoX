package com.local.filemanager

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import java.io.File
import kotlin.math.roundToInt

private const val signal = 0xffec232b.toInt()

private fun Context.target(key: String, code: Int): PendingIntent {
  val intent = Intent(this, MainActivity::class.java)
    .setAction("$packageName.shortcut")
    .putExtra("shortcut", key)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
  return PendingIntent.getActivity(this, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

private fun AppWidgetManager.resize(ids: IntArray, small: SizeF, large: SizeF, layout: (Boolean) -> RemoteViews) {
  if (Build.VERSION.SDK_INT >= 31) {
    updateAppWidget(ids, RemoteViews(mapOf(small to layout(false), large to layout(true))))
  } else {
    for (id in ids) {
      val options = getAppWidgetOptions(id)
      val wide = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) >= large.width
      val tall = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) >= large.height
      updateAppWidget(id, layout(wide && tall))
    }
  }
}

private fun dots(filled: Int, wide: Boolean, rtl: Boolean): Bitmap {
  val columns = if (wide) 20 else 10
  val rows = 100 / columns
  val step = if (wide) 24 else 18
  val image = Bitmap.createBitmap(columns * 24, rows * step, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(image)
  val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  for (i in 0 until 100) {
    paint.color = when {
      i == filled - 1 -> signal
      i < filled -> Color.WHITE
      else -> 0xff454547.toInt()
    }
    val x = (i / rows + .5f) * 24
    val y = (rows - i % rows - .5f) * step
    canvas.drawCircle(if (rtl) image.width - x else x, y, 5.5f, paint)
  }
  return image
}

class StorageWidget : AppWidgetProvider() {
  override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
    onUpdate(context, manager, intArrayOf(id))
  }

  override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
    val app = SettingsStore.readAppLanguage(context).localizedContext(context)
    val info = FileRepository(app).storageInfo()
    val rtl = app.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
    val filled = if (info.totalBytes > 0) info.usedPercent.coerceIn(1, 100) else 0
    val usage = if (info.totalBytes > 0) app.getString(R.string.storage_used_percent, info.usedPercent) else null
    val title = if (info.totalBytes > 0) app.getString(R.string.analysis_free_space, formatSize(info.freeBytes))
      else app.getString(R.string.unknown)
    manager.resize(ids, SizeF(130f, 100f), SizeF(220f, 100f)) { wide ->
      val views = RemoteViews(context.packageName, R.layout.widget_storage)
      views.setTextViewText(R.id.widget_free, title)
      views.setTextViewText(R.id.widget_title, app.getString(R.string.cat_internal_storage))
      views.setImageViewBitmap(R.id.widget_level, dots(filled, wide, rtl))
      views.setContentDescription(R.id.widget_level, usage)
      views.setOnClickPendingIntent(R.id.widget_storage, context.target("analysis", 20))
      views
    }
  }
}

class ActionsWidget : AppWidgetProvider() {
  override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
    onUpdate(context, manager, intArrayOf(id))
  }

  override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
    val app = SettingsStore.readAppLanguage(context).localizedContext(context)
    val settings = SettingsStore.get(context)
    val layout = settings.home.value
    val favorite = layout.pins.firstOrNull {
      it in settings.bookmarks.value && it !in layout.hidden && !it.contains("/.") && File(it).isDirectory
    }
    val padding = (8 * app.resources.displayMetrics.density).roundToInt()
    val height = 68f + 28f * app.resources.configuration.fontScale
    manager.resize(ids, SizeF(240f, 48f), SizeF(240f, height)) { labels ->
      val views = RemoteViews(context.packageName, R.layout.widget_actions)
      val inset = if (labels) padding else 0
      views.setViewPadding(R.id.widget_actions, padding, inset, padding, inset)
      fun key(button: Int, label: Int, text: String, action: String) {
        views.setViewVisibility(label, if (labels) View.VISIBLE else View.GONE)
        views.setTextViewText(label, text)
        views.setContentDescription(button, text)
        views.setOnClickPendingIntent(button, context.target(action, button))
      }
      key(R.id.widget_downloads, R.id.widget_text0, app.getString(R.string.cat_downloads), "downloads")
      key(R.id.widget_just_added, R.id.widget_text1, app.getString(R.string.just_added), "latest")
      key(R.id.widget_scan, R.id.widget_text2, app.getString(R.string.scan_document), "scan")
      if (favorite != null) {
        key(R.id.widget_favorite, R.id.widget_text3, File(favorite).name, shortcutId(favorite))
        views.setImageViewResource(R.id.widget_icon3, R.drawable.widget_folder)
      } else {
        key(R.id.widget_favorite, R.id.widget_text3, app.getString(R.string.search), "search")
        views.setImageViewResource(R.id.widget_icon3, R.drawable.widget_search)
      }
      views
    }
  }
}

internal fun refreshWidgets(context: Context) {
  val manager = AppWidgetManager.getInstance(context)
  for (provider in listOf(StorageWidget(), ActionsWidget())) {
    val ids = manager.getAppWidgetIds(ComponentName(context, provider.javaClass))
    if (ids.isNotEmpty()) provider.onUpdate(context, manager, ids)
  }
}
