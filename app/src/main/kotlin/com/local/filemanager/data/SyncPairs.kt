package com.local.filemanager.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Environment
import android.system.Os
import androidx.core.database.sqlite.transaction
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.Volume
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class SyncPair(
  val first: String,
  val second: String,
  val hidden: Boolean,
  val id: String = "",
  val serial: String = "",
  val forward: Boolean? = true,
  val exclusions: String = "",
  val hours: Int = 0,
  val charging: Boolean = true,
  val unmetered: Boolean = true,
  val automatic: Boolean = false,
  val budget: Long = 0,
  val retention: Long = 0,
  val minimum: Long = 0,
  val maximum: Long = 0,
  val days: Int = 0,
) {
  fun relevant(row: SyncChange) = forward == null || forward == row.forward || row.previous != null || row.conflict || row.moved != null
}

internal enum class SyncState { Preview, Applied, Cancelled, Failed, Limited }
internal class SyncRun(
  val time: Long, val state: SyncState, val copied: Int, val pending: Int, val skipped: Int, val bytes: Long,
  val moved: Int,
)
internal class SyncTotals(val copied: Int, val moved: Int, val skipped: Int)
internal class Revision(val item: TrashItem, val bytes: Long, val signature: String)
internal class OverBudget : Exception()

internal class SyncPairs private constructor(private val context: Context) {
  private val db = SQLiteDatabase.openOrCreateDatabase(File(context.noBackupFilesDir, "pairs-v1.db"), null).apply {
    enableWriteAheadLogging()
    execSQL("""CREATE TABLE IF NOT EXISTS pairs (
      id TEXT PRIMARY KEY, a TEXT, b TEXT, hidden INTEGER, serial TEXT, direction INTEGER, exclusions TEXT,
      hours INTEGER, charging INTEGER, unmetered INTEGER, automatic INTEGER, budget INTEGER, retention INTEGER,
      previewed INTEGER DEFAULT 0, UNIQUE(a,b))""")
    execSQL("CREATE TABLE IF NOT EXISTS matches (pair TEXT, path TEXT, hash BLOB, PRIMARY KEY(pair,path))")
    execSQL("""CREATE TABLE IF NOT EXISTS identities (
      pair TEXT, path TEXT, device INTEGER, a INTEGER, b INTEGER, PRIMARY KEY(pair,path))""")
    execSQL("""CREATE TABLE IF NOT EXISTS runs (
      pair TEXT, time INTEGER, state TEXT, copied INTEGER, pending INTEGER, skipped INTEGER, bytes INTEGER, moved INTEGER DEFAULT 0)""")
    if (rawQuery("SELECT * FROM runs LIMIT 0", null).use { it.getColumnIndex("moved") < 0 }) {
      execSQL("ALTER TABLE runs ADD COLUMN moved INTEGER DEFAULT 0")
    }
    execSQL("CREATE TABLE IF NOT EXISTS versions (pair TEXT, backup TEXT PRIMARY KEY, bytes INTEGER, signature TEXT)")
    execSQL("CREATE TABLE IF NOT EXISTS filters (pair TEXT PRIMARY KEY, minimum INTEGER, maximum INTEGER, days INTEGER)")
  }
  private val gate = Mutex()
  private val working = MutableStateFlow<String?>(null)
  val active = working.asStateFlow()
  private val changes = MutableStateFlow(0)
  val revision = changes.asStateFlow()
  private val work get() = WorkManager.getInstance(context)

  private fun identity(pair: SyncPair): String {
    val root = Environment.getExternalStorageDirectory()
    fun identify(path: String): Long {
      val file = File(path)
      check(file.startsWith(root) && file.canonicalFile == file && file.isDirectory && file.canRead())
      check(!Trash.reserved(path) && !FileOperations.staging(path))
      val stat = Os.lstat(path)
      check(stat.st_dev == Os.lstat(root.path).st_dev)
      return stat.st_ino
    }
    val a = identify(pair.first)
    val b = identify(pair.second)
    check(a != b && !pair.first.startsWith(pair.second + "/", true) && !pair.second.startsWith(pair.first + "/", true))
    return "$a:$b"
  }

  fun list(hidden: Boolean): List<SyncPair> = db.rawQuery(
    """SELECT a,b,hidden,id,serial,direction,exclusions,hours,charging,unmetered,automatic,budget,retention
      ,minimum,maximum,days FROM pairs LEFT JOIN filters ON filters.pair=pairs.id ORDER BY pairs.rowid DESC""", null,
  ).use { rows ->
    buildList {
      while (rows.moveToNext()) {
        val a = rows.getString(0)
        val b = rows.getString(1)
        if (!hidden && ("/." in a || "/." in b || rows.getInt(2) != 0)) continue
        val direction = when (rows.getInt(5)) { 1 -> true; -1 -> false; else -> null }
        add(SyncPair(a, b, rows.getInt(2) != 0, rows.getString(3), rows.getString(4), direction,
          rows.getString(6), rows.getInt(7), rows.getInt(8) != 0, rows.getInt(9) != 0, rows.getInt(10) != 0,
          rows.getLong(11), rows.getLong(12), rows.getLong(13), rows.getLong(14), rows.getInt(15)))
      }
    }
  }

  private fun schedule(pair: SyncPair) {
    val key = "pair/" + pair.id
    if (pair.hours == 0) {
      work.cancelUniqueWork(key)
      return
    }
    val conditions = Constraints.Builder().setRequiresCharging(pair.charging)
      .setRequiredNetworkType(if (pair.unmetered) NetworkType.UNMETERED else NetworkType.NOT_REQUIRED).build()
    val request = PeriodicWorkRequestBuilder<SyncWorker>(pair.hours.toLong(), TimeUnit.HOURS)
      .setInputData(workDataOf("pair" to pair.id)).setConstraints(conditions).build()
    work.enqueueUniquePeriodicWork(key, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
  }

  suspend fun save(pair: SyncPair): SyncPair = gate.withLock {
    require(pair.hours in listOf(0, 1, 24) && pair.exclusions.length <= 4096)
    require(pair.minimum >= 0 && (pair.maximum == 0L || pair.maximum >= pair.minimum) && pair.days >= 0)
    val serial = identity(pair)
    val previous = list(true).firstOrNull { it.first == pair.first && it.second == pair.second }
    val current = pair.copy(id = previous?.id ?: UUID.randomUUID().toString(), serial = serial,
      forward = if (pair.budget > 0) true else pair.forward)
    val direction = when (current.forward) { true -> 1; false -> -1; null -> 0 }
    db.transaction(exclusive = false) {
      if (previous != null && previous.serial != serial) {
        delete("matches", "pair=?", arrayOf(current.id))
        delete("identities", "pair=?", arrayOf(current.id))
      }
      execSQL("INSERT OR REPLACE INTO pairs VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,0)",
        arrayOf<Any>(current.id, current.first, current.second, current.hidden, serial, direction, current.exclusions,
          current.hours, current.charging, current.unmetered, current.automatic, current.budget, current.retention))
      execSQL("INSERT OR REPLACE INTO filters VALUES (?,?,?,?)",
        arrayOf<Any>(current.id, current.minimum, current.maximum, current.days))
    }
    schedule(current)
    changes.update { it + 1 }
    current
  }

  fun stop(pair: SyncPair) {
    db.execSQL("UPDATE pairs SET hours=0, automatic=0 WHERE id=?", arrayOf(pair.id))
    work.cancelUniqueWork("pair/" + pair.id)
    changes.update { it + 1 }
  }

  suspend fun forget(pair: SyncPair) = gate.withLock {
    work.cancelUniqueWork("pair/" + pair.id)
    db.transaction(exclusive = false) {
      for (table in listOf("versions", "runs", "matches", "identities", "filters")) delete(table, "pair=?", arrayOf(pair.id))
      delete("pairs", "id=?", arrayOf(pair.id))
    }
    changes.update { it + 1 }
  }

  fun clear(pair: SyncPair) {
    db.delete("runs", "pair=?", arrayOf(pair.id))
    changes.update { it + 1 }
  }

  fun history(pair: SyncPair): List<SyncRun> = db.rawQuery(
    "SELECT time,state,copied,pending,skipped,bytes,moved FROM runs WHERE pair=? ORDER BY rowid DESC", arrayOf(pair.id),
  ).use { rows -> buildList {
    while (rows.moveToNext()) add(SyncRun(rows.getLong(0), SyncState.valueOf(rows.getString(1)), rows.getInt(2),
      rows.getInt(3), rows.getInt(4), rows.getLong(5), rows.getInt(6)))
  } }

  fun pinned(): Set<String> = db.rawQuery("SELECT backup FROM versions", null).use { rows ->
    buildSet { while (rows.moveToNext()) add(rows.getString(0)) }
  }

  fun versions(pair: SyncPair): List<Revision> {
    if (pair.id.isEmpty()) return emptyList()
    val items by lazy { Trash.list().associateBy { it.id } }
    return db.rawQuery("SELECT backup,bytes,signature FROM versions WHERE pair=? ORDER BY rowid DESC", arrayOf(pair.id))
      .use { rows -> buildList {
        while (rows.moveToNext()) {
          val item = items[rows.getString(0)] ?: continue
          add(Revision(item, rows.getLong(1), rows.getString(2)))
        }
      } }
  }

  fun restore(pair: SyncPair, old: Revision): File = synchronized(Trash) {
    check(identity(pair) == pair.serial && pair in list(true))
    check(!TransferService.inUse(old.item.path) && old.item.id in pinned())
    check(Trash.backup(old.item).signature == old.signature)
    val saved = checkNotNull(Trash.restore(context, old.item))
    db.delete("versions", "backup=?", arrayOf(old.item.id))
    FileRepository(context).notifyFilesChanged(listOf(saved.path))
    TransferService.changed()
    changes.update { it + 1 }
    saved
  }

  private fun record(pair: SyncPair, plan: SyncPlan?, state: SyncState, completed: List<SyncChange> = emptyList(),
    skipped: Int = 0) {
    if (pair.id.isEmpty()) return
    val remaining = (plan?.changes?.count(pair::relevant) ?: 0) - completed.size
    db.transaction(exclusive = false) {
      if (list(true).none { it.id == pair.id }) return@transaction
      val complete = state == SyncState.Preview || state == SyncState.Applied
      if (plan != null && (complete || completed.isNotEmpty())) {
        val copied = if (complete) null else completed.mapTo(hashSetOf()) { it.path }
        for (row in completed) {
          if (row.mirror) copied?.add(checkNotNull(row.spare))
          val old = row.moved ?: continue
          delete("matches", "pair=? AND path=?", arrayOf(pair.id, old.path))
          delete("identities", "pair=? AND path=?", arrayOf(pair.id, old.path))
        }
        compileStatement("INSERT OR REPLACE INTO matches VALUES(?,?,?)").use { insert ->
          compileStatement("INSERT OR REPLACE INTO identities VALUES(?,?,?,?,?)").use { ids ->
            insert.bindString(1, pair.id)
            ids.bindString(1, pair.id)
            for ((path, match) in plan.matches) {
              if (copied != null && path !in copied) continue
              insert.bindString(2, path)
              insert.bindString(3, match.hash)
              insert.executeInsert()
              ids.bindString(2, path)
              ids.bindLong(3, match.device)
              ids.bindLong(4, match.a)
              ids.bindLong(5, match.b)
              ids.executeInsert()
            }
          }
        }
      }
      val moved = completed.count { it.moved != null }
      execSQL("INSERT INTO runs VALUES (?,?,?,?,?,?,?,?)", arrayOf<Any>(pair.id, System.currentTimeMillis(),
        state.name, completed.size - moved, remaining.coerceAtLeast(0), skipped + (plan?.skipped ?: 0),
        plan?.projected(completed) ?: 0L, moved))
      execSQL("""DELETE FROM runs WHERE pair=? AND rowid NOT IN
        (SELECT rowid FROM runs WHERE pair=? ORDER BY rowid DESC LIMIT 30)""", arrayOf(pair.id, pair.id))
    }
    changes.update { it + 1 }
  }

  private suspend fun compare(pair: SyncPair, progress: (Int) -> Unit): Pair<FolderSync, SyncPlan> {
    if (pair.id.isNotEmpty()) check(pair in list(true) && pair.serial == identity(pair))
    val baseline = db.rawQuery("""SELECT path,hash,device,a,b FROM matches
      LEFT JOIN identities USING(pair,path) WHERE pair=?""", arrayOf(pair.id)).use { rows ->
      buildMap {
        while (rows.moveToNext()) put(rows.getString(0),
          SyncMatch(rows.getString(1), rows.getLong(2), rows.getLong(3), rows.getLong(4)))
      }
    }
    val engine = FolderSync(File(pair.first), File(pair.second), pair.hidden, TransferService::inUse, baseline,
      pair.exclusions, pair.minimum, pair.maximum, pair.days)
    return engine to engine.compare(pair.budget > 0, progress)
  }

  suspend fun preview(pair: SyncPair, progress: (Int) -> Unit) = gate.withLock {
    val result = compare(pair, progress)
    record(pair, result.second, SyncState.Preview)
    result
  }

  private suspend fun transfer(pair: SyncPair, engine: FolderSync, plan: SyncPlan, selected: List<SyncChange>,
    progress: (Int, String) -> Unit): SyncTotals {
    val completed = mutableListOf<SyncChange>()
    try {
      if (pair.id.isNotEmpty()) check(pair in list(true) && pair.serial == identity(pair))
      if (pair.budget > 0 && (plan.skipped > 0 || selected.any { !it.forward } ||
          plan.projected(selected, engine.footprint()) > pair.budget)) {
        throw OverBudget()
      }
      if (pair.retention > 0 && selected.any { it.previous != null }) {
        val kept = versions(pair).sumOf { it.bytes }
        if (kept + selected.sumOf { it.previous?.bytes ?: 0L } > pair.retention) throw OverBudget()
      }
      val volume = Volume(File(pair.second))
      for (row in selected) {
        if (row.moved != null) continue
        volume.add(row.source.bytes, row.source.folder)
        if (row.keep) {
          val bytes = checkNotNull(row.previous).bytes
          volume.add(bytes)
          if (row.mirror) volume.add(bytes)
        }
      }
      val space = volume.check(volume.budget(), TransferService.queue.value)
      if (space.short || space.uncertain) throw OverBudget()
      val skipped = engine.apply(selected, FileRepository(context), plan.matches, { item, bytes ->
        if (pair.retention > 0) {
          val saved = Trash.backup(item)
          db.execSQL("INSERT INTO versions VALUES(?,?,?,?)", arrayOf<Any>(pair.id, item.id, bytes, saved.signature))
        }
      }, { completed.add(it) }, progress)
      record(pair, plan, SyncState.Applied, completed, skipped)
      val moved = completed.count { it.moved != null }
      return SyncTotals(completed.size - moved, moved, skipped)
    } catch (failure: Exception) {
      val state = when (failure) {
        is CancellationException -> SyncState.Cancelled
        is OverBudget -> SyncState.Limited
        else -> SyncState.Failed
      }
      record(pair, plan, state, completed)
      throw failure
    } finally {
      if (completed.isNotEmpty()) TransferService.changed()
    }
  }

  suspend fun apply(pair: SyncPair, engine: FolderSync, plan: SyncPlan, selected: List<SyncChange>,
    progress: (Int, String) -> Unit) = gate.withLock { transfer(pair, engine, plan, selected, progress) }

  suspend fun scheduled(id: String) = gate.withLock {
    val pair = list(true).find { it.id == id && it.hours > 0 } ?: return@withLock
    working.value = id
    try {
      val (engine, plan) = try {
        compare(pair) {}
      } catch (error: Exception) {
        record(pair, null, if (error is CancellationException) SyncState.Cancelled else SyncState.Failed)
        throw error
      }
      val dry = db.rawQuery("SELECT previewed FROM pairs WHERE id=?", arrayOf(id)).use {
        !it.moveToFirst() || it.getInt(0) == 0
      }
      val fresh = plan.changes.filter { !it.conflict && it.moved == null && it.previous == null && pair.relevant(it) }
      if (dry || !pair.automatic || fresh.isEmpty() || plan.skipped != 0) {
        record(pair, plan, SyncState.Preview)
        if (plan.skipped == 0) db.execSQL("UPDATE pairs SET previewed=1 WHERE id=?", arrayOf(id))
      } else transfer(pair, engine, plan, fresh) { _, _ -> }
    } finally {
      working.value = null
    }
  }

  companion object {
    @Volatile private var instance: SyncPairs? = null
    fun get(context: Context): SyncPairs = instance ?: synchronized(this) {
      instance ?: SyncPairs(context.applicationContext).also { instance = it }
    }
  }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    try {
      val id = inputData.getString("pair") ?: return@withContext Result.failure()
      SyncPairs.get(applicationContext).scheduled(id)
      Result.success()
    } catch (cancel: CancellationException) {
      throw cancel
    } catch (_: OverBudget) {
      Result.success()
    } catch (_: Exception) {
      if (runAttemptCount < 2) Result.retry() else Result.success()
    }
  }
}
