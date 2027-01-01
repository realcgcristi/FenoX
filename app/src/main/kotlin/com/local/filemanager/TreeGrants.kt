package com.local.filemanager

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.local.filemanager.data.ConnectedPlaces
import com.local.filemanager.transfer.DeviceCopies
import com.local.filemanager.transfer.TransferService

internal object TreeGrants {
  private val active = mutableMapOf<Uri, Int>()
  private fun owned(context: Context) = context.getSharedPreferences("owned_trees", Context.MODE_PRIVATE)

  @Synchronized
  fun take(context: Context, tree: Uri, modes: Int) {
    require(DocumentsContract.isTreeUri(tree))
    val resolver = context.contentResolver
    val current = resolver.persistedUriPermissions.firstOrNull { it.uri == tree }
    var missing = modes
    if (current?.isReadPermission == true) missing = missing and Intent.FLAG_GRANT_READ_URI_PERMISSION.inv()
    if (current?.isWritePermission == true) missing = missing and Intent.FLAG_GRANT_WRITE_URI_PERMISSION.inv()
    if (missing != 0) {
      val prefs = owned(context)
      val old = prefs.getLong(tree.toString(), 0)
      val previous = if (old ushr 2 == current?.persistedTime) old.toInt() and 3 else 0
      resolver.takePersistableUriPermission(tree, missing)
      val now = resolver.persistedUriPermissions.first { it.uri == tree }
      prefs.edit().putLong(tree.toString(), (now.persistedTime shl 2) or (previous or missing).toLong()).apply()
    }
    active[tree] = (active[tree] ?: 0) + 1
  }

  @Synchronized
  fun done(context: Context, held: List<Uri> = emptyList(), finished: String? = null) {
    for (tree in held) {
      val count = active[tree] ?: continue
      if (count > 1) active[tree] = count - 1 else active.remove(tree)
    }
    runCatching {
      val prefs = owned(context)
      val records = prefs.all
      if (records.isEmpty()) return
      val used = WidgetForm.records(context).all.keys.flatMap { key ->
        val form = WidgetForm.read(context, key.toInt()) ?: return
        listOf(form.volume) + form.slots.filter { it.kind == "volume" }.map { it.key }
      }.filter { it != "primary" }.toSet()
      val devices = DeviceCopies.pending(context).map { it.provider } +
        TransferService.queue.value.mapNotNull { it.device?.takeIf { job -> job.id != finished }?.provider } +
        ConnectedPlaces.all(context).filter { !it.server }.flatMap { it.path }.map(Uri::parse)
      val resolver = context.contentResolver
      for ((key, proof) in records) {
        val tree = Uri.parse(key)
        if (tree in active || used.any(tree::matchesVolume)) continue
        if (devices.any { it.authority == tree.authority && DocumentsContract.isTreeUri(it) &&
            DocumentsContract.getTreeDocumentId(it) == DocumentsContract.getTreeDocumentId(tree) }) continue
        val grant = resolver.persistedUriPermissions.find { it.uri == tree }
        if (proof is Long && grant?.persistedTime == proof ushr 2) {
          val flags = proof.toInt() and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
          if (flags != 0) resolver.releasePersistableUriPermission(tree, flags)
        }
        prefs.edit().remove(key).apply()
      }
    }
  }
}
