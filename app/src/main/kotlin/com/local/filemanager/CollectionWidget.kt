package com.local.filemanager

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.local.filemanager.data.*
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.ui.analysis.Constraints
import com.local.filemanager.ui.analysis.filters
import java.io.File
import java.util.PriorityQueue
import java.util.UUID
import kotlinx.coroutines.*

private const val count = 20
private val updates = java.util.concurrent.ConcurrentHashMap<Int, Any>()

private class Visibility(private val app: Context) {
  private val settings = SettingsStore.get(app)
  private val recording = settings.recording
  private val omitted = settings.omissions.value
  private val hidden = settings.home.value.hidden
  private val access = FileRepository(app).hasStorageAccess()
  private val plan = IndexPlan.read(app)

  fun current() = recording == settings.recording && omitted == settings.omissions.value &&
    hidden == settings.home.value.hidden && access == FileRepository(app).hasStorageAccess() && plan == IndexPlan.read(app)
}

internal fun refreshCollections(app: Context) {
  CoroutineScope(Dispatchers.IO).launch {
    runCatching {
      val manager = AppWidgetManager.getInstance(app)
      val ids = manager.getAppWidgetIds(android.content.ComponentName(app, CollectionWidget::class.java))
      if (ids.isNotEmpty()) {
        manager.partiallyUpdateAppWidget(ids, RemoteViews(app.packageName, R.layout.widget_collection).apply {
          setTextViewText(R.id.widget_title, app.getString(R.string.widget_collection))
          setViewVisibility(R.id.widget_rows, android.view.View.INVISIBLE)
        })
        CollectionWidget().onUpdate(app, manager, ids)
      }
    }
  }
}

internal class Members(val files: List<FileEntry> = emptyList(), val empty: Int = R.string.widget_unavailable)

internal fun FileEntry.member(form: WidgetForm) = UUID.nameUUIDFromBytes(
  "${form.token}:$inode:$changed:$sizeBytes:$lastModified:$path".toByteArray()
).toString()

internal fun SmartFolder.preview() = filters(query)?.takeUnless { it.scanning || it.invalid || it.pattern }

private suspend fun recent(app: Context, form: WidgetForm): Members {
  val settings = SettingsStore.get(app)
  if (!settings.recording) return Members(empty = R.string.find_paused)
  if (!FileRepository(app).hasStorageAccess()) return Members(empty = R.string.permission_denied)
  val item = form.slots.singleOrNull() ?: return Members()
  val plan = IndexPlan.read(app)
  val included = plan.filter(FindIndex.local)
  val tags = Tags.get(app).all.value
  val newest = compareBy<FileEntry> { it.lastModified }.thenBy { it.path }
  val files = PriorityQueue(count, newest)
  val job = currentCoroutineContext()
  val now = System.currentTimeMillis()
  val analyzer = StorageAnalyzer(app)
  val query = when (item.kind) {
    "search" -> settings.folders.value.find { it.id == item.key }?.preview() ?: return Members()
    "tag" -> null
    else -> return Members()
  }
  val rules = query?.let { Constraints(it.rules, tags) }
  fun collect(path: String): Boolean {
    job.ensureActive()
    if (!included(path) || settings.omitted(path) || path in settings.home.value.hidden ||
      TransferService.inUse(path)) return false
    val stat = tagged(path) ?: return false
    val file = File(path)
    if (query != null && rules != null) {
      val storage = StorageItem(file.parent ?: return false, file.name, analyzer.categoryFor(file.name), stat)
      if (!query.accepts(storage, now) || !rules.accepts(storage)) return false
    }
    files.add(stat.entry(file.name, path))
    if (files.size > count) files.remove()
    return true
  }
  if (query == null) {
    val tag = tags.find { it.id == item.key } ?: return Members()
    for (path in tag.paths) collect(path)
  } else {
    if (!plan.local || FindIndex.drives(app).none { it.key == FindIndex.local }) return Members()
    rules?.prepare(app)
    if (rules?.unavailable == true) return Members()
    FindIndex.find(app, FindIndex.local, query.text, limit = count) { row ->
      !row.folder && collect(row.path)
    }
  }
  if (!settings.recording) return Members(empty = R.string.find_paused)
  return Members(files.sortedWith(newest.reversed()), if (query == null) R.string.tag_empty else R.string.search_no_match)
}

internal suspend fun members(app: Context, form: WidgetForm): Members = try {
  withTimeoutOrNull(2500L) { recent(app, form) } ?: Members()
} catch (cancelled: CancellationException) {
  throw cancelled
} catch (_: Exception) {
  Members()
}

private suspend fun rows(app: Context, form: WidgetForm, style: WidgetStyle): List<RemoteViews> {
  val source = members(app, form)
  return source.files.ifEmpty { listOf(null) }.map { file ->
    RemoteViews(app.packageName, R.layout.widget_member).apply {
      setTextColor(R.id.widget_member, style.ink)
      if (file == null) setTextViewText(R.id.widget_member, app.getString(source.empty))
      else {
        val label = if (form.names) file.name else formatDate(file.lastModified) + " · " + formatSize(file.sizeBytes)
        setTextViewText(R.id.widget_member, label)
        setOnClickFillInIntent(R.id.widget_member, Intent().putExtra("member", file.member(form)))
      }
    }
  }
}

class CollectionRows : RemoteViewsService() {
  override fun onGetViewFactory(intent: Intent) = object : RemoteViewsFactory {
    private var list = emptyList<RemoteViews>()
    override fun onCreate() = Unit
    override fun onDestroy() { list = emptyList() }
    override fun getCount() = list.size
    override fun getItemId(position: Int) = position.toLong()
    override fun hasStableIds() = false
    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 1
    override fun getViewAt(position: Int): RemoteViews? = list.getOrNull(position)
    override fun onDataSetChanged() {
      list = emptyList()
      val app = SettingsStore.readAppLanguage(applicationContext).localizedContext(applicationContext)
      val id = intent.getIntExtra("fenoxWidget", -1)
      if (!WidgetForm.collection(app, id)) return
      val form = WidgetForm.read(app, id) ?: return
      if (form.token != intent.getStringExtra("token")) return
      val visibility = Visibility(app)
      val loaded = runBlocking(Dispatchers.IO) { rows(app, form, WidgetStyle.read(app, form)) }
      if (visibility.current() && WidgetForm.read(app, id)?.token == form.token) list = loaded
    }
  }
}

class CollectionWidget : FenoXWidget(false) {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != context.packageName + ".refreshCollection") return super.onReceive(context, intent)
    val id = intent.getIntExtra("fenoxWidget", -1)
    if (WidgetForm.collection(context, id)) onUpdate(context, AppWidgetManager.getInstance(context), intArrayOf(id))
  }

  override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
    val pending = goAsync()
    val app = context.applicationContext
    val token = Any()
    val batch = ids.distinct()
    for (id in batch) updates[id] = token
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val localized = SettingsStore.readAppLanguage(app).localizedContext(app)
        withTimeoutOrNull(7_000L) {
          val pool = Dispatchers.IO.limitedParallelism(3)
          for (id in batch) launch(pool) refresh@{
            if (updates[id] !== token) return@refresh
            try { update(localized, manager, id, token) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { }
          }
        }
      } finally {
        for (id in batch) updates.remove(id, token)
        pending?.finish()
      }
    }
  }

  @Suppress("DEPRECATION")
  internal suspend fun update(app: Context, manager: AppWidgetManager, id: Int, token: Any? = null) {
    val visibility = Visibility(app)
    val form = WidgetForm.read(app, id) ?: return
    val item = form.slots.singleOrNull() ?: return
    val style = WidgetStyle.read(app, form)
    val immutable = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    val mutable = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
    fun target(action: String, type: Class<*> = MainActivity::class.java) = Intent(app, type)
      .setAction(app.packageName + ".shortcut")
      .setData(Uri.Builder().scheme("fenox").authority("collection").appendPath(id.toString())
        .appendPath(form.token).appendPath(action).build())
      .putExtra("fenoxWidget", id).putExtra("token", form.token).putExtra("slot", 0)
    val views = RemoteViews(app.packageName, R.layout.widget_collection).apply {
      style.panel(this, R.id.widget_collection)
      setViewVisibility(R.id.widget_rows, android.view.View.VISIBLE)
      val title = if (form.names && SettingsStore.get(app).recording && FileRepository(app).hasStorageAccess())
        WidgetCatalog(app).label(item) else app.getString(R.string.widget_collection)
      setTextViewText(R.id.widget_title, title)
      setTextColor(R.id.widget_title, style.ink)
      setTextColor(R.id.widget_refresh, style.ink)
      val refresh = target("refresh", CollectionWidget::class.java).setAction(app.packageName + ".refreshCollection")
      setOnClickPendingIntent(R.id.widget_refresh, PendingIntent.getBroadcast(app, id, refresh, immutable))
      fun launch(action: String) = target(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      setOnClickPendingIntent(R.id.widget_title, PendingIntent.getActivity(app, id, launch("open"), immutable))
      setPendingIntentTemplate(R.id.widget_rows, PendingIntent.getActivity(app, id, launch("file"), mutable))
      if (Build.VERSION.SDK_INT >= 31) {
        val items = RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1)
        rows(app, form, style).forEachIndexed { index, row -> items.addItem(index.toLong(), row) }
        setRemoteAdapter(R.id.widget_rows, items.build())
      } else setRemoteAdapter(R.id.widget_rows, target("rows", CollectionRows::class.java))
    }
    if (WidgetForm.read(app, id)?.token != form.token || !WidgetForm.collection(app, id)) return
    currentCoroutineContext().ensureActive()
    if (token != null && updates[id] !== token || !visibility.current()) return
    manager.updateAppWidget(id, views)
    if (Build.VERSION.SDK_INT < 31) manager.notifyAppWidgetViewDataChanged(id, R.id.widget_rows)
  }
}
