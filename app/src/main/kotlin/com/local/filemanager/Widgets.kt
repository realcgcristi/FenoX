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
import android.os.Bundle
import android.widget.RemoteViews
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import java.io.File

private const val signal = 0xffe53027.toInt()

private fun Context.target(key: String, code: Int): PendingIntent {
  val intent = Intent(this, MainActivity::class.java)
    .setAction("$packageName.shortcut")
    .putExtra("shortcut", key)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
  return PendingIntent.getActivity(this, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

private fun dots(columns: Int, rows: Int, color: (Int, Int) -> Int): Bitmap {
  val image = Bitmap.createBitmap(columns * 12, rows * 12, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(image)
  val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  for (row in 0 until rows) for (column in 0 until columns) {
    paint.color = color(column, row)
    canvas.drawCircle(column * 12f + 6, row * 12f + 6, 4.5f, paint)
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
    for (id in ids) {
      val views = RemoteViews(context.packageName, R.layout.widget_storage)
      val options = manager.getAppWidgetOptions(id)
      val wide = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) > 210
      val columns = if (wide) 20 else 10
      val total = if (wide) 200 else 100
      val filled = info.usedPercent * total / 100
      val meter = dots(columns, 10) { x, y ->
        val i = x * 10 + 9 - y
        when {
          i == filled - 1 -> signal
          i < filled -> Color.WHITE
          else -> 0xff515153.toInt()
        }
      }
      val title = if (info.totalBytes > 0) app.getString(R.string.analysis_free_space, formatSize(info.freeBytes))
        else app.getString(R.string.unknown)
      views.setTextViewText(R.id.widget_free, title)
      views.setTextViewText(R.id.widget_title, app.getString(R.string.cat_internal_storage))
      views.setImageViewBitmap(R.id.widget_level, meter)
      views.setContentDescription(R.id.widget_level, app.getString(R.string.storage_used_percent, info.usedPercent))
      views.setOnClickPendingIntent(R.id.widget_storage, context.target("analysis", 20))
      manager.updateAppWidget(id, views)
    }
  }
}

class ActionsWidget : AppWidgetProvider() {
  override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
    val app = SettingsStore.readAppLanguage(context).localizedContext(context)
    val settings = SettingsStore.get(context)
    val layout = settings.home.value
    val favorite = layout.pins.firstOrNull {
      it in settings.bookmarks.value && it !in layout.hidden && !it.contains("/.")
    }
    val views = RemoteViews(context.packageName, R.layout.widget_actions)
    fun key(button: Int, label: Int, text: String, action: String) {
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
    }
    manager.updateAppWidget(ids, views)
  }
}

internal fun refreshWidgets(context: Context) {
  val manager = AppWidgetManager.getInstance(context)
  for (provider in listOf(StorageWidget(), ActionsWidget())) {
    val ids = manager.getAppWidgetIds(ComponentName(context, provider.javaClass))
    if (ids.isNotEmpty()) provider.onUpdate(context, manager, ids)
  }
}
