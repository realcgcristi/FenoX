package com.local.filemanager

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.formatSize
import kotlin.math.roundToInt

internal class WidgetRenderer(
  private val app: Context, private val catalog: WidgetCatalog, private val storage: Boolean,
  private val id: Int, private val form: WidgetForm?,
) {
  private val settings = form ?: WidgetForm.defaults(storage)
  private val style = WidgetStyle.read(app, form)
  private val padding = (8 * app.resources.displayMetrics.density).roundToInt()

  private fun RemoteViews.target(view: Int, slot: Int, item: WidgetItem) {
    if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
    val intent = Intent(app, MainActivity::class.java)
      .setAction(app.packageName + ".shortcut")
      .setData(Uri.Builder().scheme("fenox").authority("widget").appendPath(id.toString()).appendPath(slot.toString()).build())
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    when {
      item.kind == "action" -> intent.putExtra("shortcut", item.key)
      form == null -> intent.putExtra("shortcut", shortcutId(item.key))
      else -> intent.putExtra("fenoxWidget", id).putExtra("slot", slot).putExtra("token", form.token)
    }
    setOnClickPendingIntent(view, PendingIntent.getActivity(app, slot, intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
  }

  private fun usage(wide: Boolean): RemoteViews {
    val info = catalog.volumes.find { it.id == settings.volume }
    val total = info?.total ?: 0L
    val free = info?.free ?: 0L
    val used = if (total > 0) ((1 - free.toDouble() / total) * 100).roundToInt().coerceIn(0, 100) else 0
    val title = info?.name ?: app.getString(R.string.widget_unavailable)
    val room = if (total > 0) app.getString(R.string.analysis_free_space, formatSize(free)) else app.getString(R.string.unknown)
    val usage = if (total > 0) app.getString(R.string.storage_used_percent, used) else null
    val rtl = app.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
    val item = catalog.resolved(settings.slots.first(), settings.volume)
    val label = catalog.label(item)
    return RemoteViews(app.packageName, R.layout.widget_storage).apply {
      style.panel(this, R.id.widget_storage)
      setTextViewText(R.id.widget_free, room)
      setTextViewText(R.id.widget_title, title)
      setTextColor(R.id.widget_free, style.ink)
      setTextColor(R.id.widget_title, style.ink)
      val show = settings.slots.first().kind != "default"
      setViewVisibility(R.id.widget_jump, if (show) View.VISIBLE else View.GONE)
      setTextViewText(R.id.widget_jump, label)
      setTextColor(R.id.widget_jump, style.ink)
      setImageViewBitmap(R.id.widget_level, style.meter(used, wide, rtl))
      setContentDescription(R.id.widget_level, usage)
      setContentDescription(R.id.widget_storage, listOfNotNull(title, room, usage, label).joinToString(", "))
      target(R.id.widget_storage, 0, item)
    }
  }

  private fun actions(labels: Boolean) = RemoteViews(app.packageName, R.layout.widget_actions).apply {
    val buttons = intArrayOf(R.id.widget_downloads, R.id.widget_just_added, R.id.widget_scan, R.id.widget_favorite)
    val captions = intArrayOf(R.id.widget_text0, R.id.widget_text1, R.id.widget_text2, R.id.widget_text3)
    val icons = intArrayOf(R.id.widget_icon0, R.id.widget_icon1, R.id.widget_icon2, R.id.widget_icon3)
    val inset = if (labels) padding else 0
    style.panel(this, R.id.widget_actions)
    setViewPadding(R.id.widget_actions, padding, inset, padding, inset)
    for (i in buttons.indices) {
      val item = catalog.resolved(settings.slots[i])
      val label = catalog.label(item)
      setViewVisibility(captions[i], if (labels) View.VISIBLE else View.GONE)
      setTextViewText(captions[i], label)
      setTextColor(captions[i], style.ink)
      setContentDescription(buttons[i], label)
      style.icon(app, this, icons[i], item)
      target(buttons[i], i, item)
    }
  }

  fun render(wide: Boolean): RemoteViews = if (storage) usage(wide) else actions(wide)

  fun update(manager: AppWidgetManager) {
    val height = 68f + 28f * app.resources.configuration.fontScale
    val small = if (storage) SizeF(130f, 100f) else SizeF(240f, 48f)
    val large = if (storage) SizeF(220f, 100f) else SizeF(240f, height)
    if (Build.VERSION.SDK_INT >= 31) {
      manager.updateAppWidget(id, RemoteViews(mapOf(small to render(false), large to render(true))))
    } else {
      val options = manager.getAppWidgetOptions(id)
      val wide = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) >= large.width
      val tall = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) >= large.height
      manager.updateAppWidget(id, render(wide && tall))
    }
  }
}

abstract class FenoXWidget(private val storage: Boolean) : AppWidgetProvider() {
  override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
    onUpdate(context, manager, intArrayOf(id))
  }

  override fun onDeleted(context: Context, ids: IntArray) {
    val edit = WidgetForm.records(context).edit()
    ids.forEach { edit.remove(it.toString()) }
    edit.apply()
    val pending = goAsync()
    kotlin.concurrent.thread(name = "widget-grants") {
      try { TreeGrants.done(context.applicationContext) } finally { pending?.finish() }
    }
  }

  override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) {
    val records = WidgetForm.records(context)
    val edit = records.edit()
    oldIds.forEach { edit.remove(it.toString()) }
    oldIds.zip(newIds).forEach { (old, new) ->
      records.getString(old.toString(), null)?.let { edit.putString(new.toString(), it) }
    }
    edit.apply()
  }

  override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
    val app = SettingsStore.readAppLanguage(context).localizedContext(context)
    val catalog = WidgetCatalog(app)
    for (id in ids) {
      val form = WidgetForm.read(app, id)?.takeIf { it.slots.size == if (storage) 1 else 4 }
      WidgetRenderer(app, catalog, storage, id, form).update(manager)
    }
  }
}

class StorageWidget : FenoXWidget(true)
class ActionsWidget : FenoXWidget(false)

internal fun refreshWidgets(context: Context) {
  val manager = AppWidgetManager.getInstance(context)
  for (provider in listOf(StorageWidget(), ActionsWidget(), CollectionWidget())) {
    val ids = manager.getAppWidgetIds(ComponentName(context, provider.javaClass))
    if (ids.isNotEmpty()) provider.onUpdate(context, manager, ids)
  }
}
