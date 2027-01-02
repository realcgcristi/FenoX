package com.local.filemanager.transfer

import android.content.Context
import android.util.AtomicFile
import com.local.filemanager.data.Delivery
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Trash
import com.local.filemanager.data.Undo
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal class Imports private constructor(private val context: Context, private val record: AtomicFile, private val log: JSONObject) {
  constructor(context: Context, folder: File, count: Int) : this(context,
    AtomicFile(File(context.noBackupFilesDir, "imports/$process-" + UUID.randomUUID())),
    JSONObject().put("folder", folder.path).put("owner", checkNotNull(stamp(folder.path, true)))
      .put("count", count).put("done", JSONArray()).put("history", SettingsStore.get(context).recording))

  val folder = File(log.getString("folder"))
  val total = log.getInt("count")
  private val done = log.getJSONArray("done")
  val paths get() = List(done.length()) { File(folder, done.getJSONArray(it).getString(0)).path }
  val partial get() = log.optString("stage").isNotEmpty()
  private val recorder = Undo.Recorder(Undo.Kind.Copy)
  private val deliveries = ArrayDeque<Delivery>()

  private fun persist() {
    val stream = record.startWrite()
    try {
      stream.write(log.toString().toByteArray())
      record.finishWrite(stream)
    } catch (e: Exception) {
      record.failWrite(stream)
      throw e
    }
  }

  fun stage(file: File, destination: File) {
    log.put("stage", file.name).put("id", checkNotNull(stamp(file.path, true))).put("target", destination.name)
    persist()
  }

  fun added(file: File) {
    check(stamp(file.path, true) == log.getString("id"))
    done.put(JSONArray().put(file.name).put(Trash.signature(file)))
    log.remove("stage")
    persist()
    if (log.getBoolean("history")) {
      recorder.add(file, file)
      recorder.checkpoint(context, false)
      runCatching { Delivery.capture(context, file, log.getString("id"), true) }.getOrNull()?.let {
        if (deliveries.size == Delivery.limit) deliveries.removeFirst()
        deliveries.addLast(it)
      }
    }
  }

  fun finish(token: Int? = null): Undo.Action? {
    val undo = recorder.save(context)
    if (done.length() == total || !log.getBoolean("history")) record.delete()
    else {
      log.put("finished", true)
      persist()
    }
    if (token != null && deliveries.isNotEmpty()) runCatching {
      SettingsStore.get(context).deliveries.add(token, deliveries)
    }
    return undo
  }

  fun discard(): Boolean = runCatching {
    if (partial && stamp(folder.path, true) == log.getString("owner") && folder.canonicalFile == folder) {
      val file = File(folder, log.getString("stage"))
      if (file.parentFile == folder && file.name.matches(Regex("""\.fenox-[0-9a-f-]{36}\.part""")) &&
        stamp(file.path, true) == log.getString("id") && file.isFile && !FileOperations.staging(file.path)) {
        check(Trash.move(context, listOf(file.path)).isNotEmpty())
      }
    }
    record.delete()
  }.isSuccess

  fun available(path: String): Boolean {
    val index = paths.indexOf(path)
    return index >= 0 && runCatching { Trash.signature(File(path)) == done.getJSONArray(index).getString(1) }.getOrDefault(false)
  }

  companion object {
    private val process = UUID.randomUUID().toString()

    fun pending(context: Context, hidden: Boolean): List<Imports> =
      File(context.noBackupFilesDir, "imports").listFiles().orEmpty().filterNot { it.name.endsWith(".new") }
        .sortedByDescending { it.lastModified() }.mapNotNull { file ->
          runCatching {
            val record = AtomicFile(file)
            val log = JSONObject(record.readFully().decodeToString())
            if (!log.optBoolean("finished") && file.name.startsWith(process)) return@runCatching null
            val receipt = Imports(context, record, log)
            if (!log.optBoolean("finished")) {
              if (receipt.partial && stamp(receipt.folder.path, true) == log.getString("owner")) {
                val last = File(receipt.folder, log.getString("target"))
                if (last.isFile && last.parentFile == receipt.folder && stamp(last.path, true) == log.getString("id"))
                  receipt.added(last)
              }
              if (log.optBoolean("history")) {
                val known = Undo.list(context).flatMap { it.changes }.mapTo(hashSetOf()) { it.after }
                receipt.paths.filterNot { it in known }.filter(receipt::available).forEach {
                  receipt.recorder.add(File(it), File(it))
                }
                receipt.recorder.save(context)
              }
              log.put("finished", true)
              receipt.persist()
            }
            val settings = com.local.filemanager.data.SettingsStore.get(context)
            if (settings.omitted(receipt.folder.path) || receipt.paths.any(settings::omitted)) return@runCatching null
            if (!hidden && ("/." in receipt.folder.path || receipt.paths.any { "/." in it })) return@runCatching null
            receipt
          }.getOrNull()
        }
  }
}
