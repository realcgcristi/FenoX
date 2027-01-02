package com.local.filemanager.transfer

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.local.filemanager.R
import com.local.filemanager.data.FileOperations
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.conceals
import com.local.filemanager.data.ordinary
import java.io.File
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class InputName(val path: String, val size: Long, val folder: Boolean, val modified: Long = 0)
internal class Proposal(val item: InputName, val path: String, val risk: Int?, val chunks: Int = 0)
internal class OutputNames(val items: List<Proposal>, val uncertain: Boolean, val destination: File?) {
  val problems = items.filter { it.risk != null }
  val obstacles = items.filter { it.risk == R.string.copy_fat && it.chunks == 0 }
  fun keep(skip: Set<String>) = items.filter { row ->
    var path = row.item.path
    while (path.isNotEmpty() && path !in skip) path = path.substringBeforeLast('/', "")
    path.isEmpty()
  }
}

private val dosName = Regex("(?i)(con|prn|aux|nul|com[1-9]|lpt[1-9])")
private fun portable(name: String): String {
  val clean = name.map { if (it.code < 32 || it in "<>:\"|?*") '_' else it }.joinToString("").trim().trimEnd('.', ' ')
  val value = clean.ifBlank { "_" }
  return if (dosName.matches(value.substringBefore('.').trimEnd())) "_$value" else value
}

internal const val chunkSize = 2L * 1024 * 1024 * 1024

internal fun outputs(
  items: List<InputName>, destination: File?, strict: Boolean, limited: Boolean, unknown: Boolean,
  reserved: Set<String> = emptySet(),
): OutputNames {
  val parents = hashMapOf("" to "")
  val names = HashMap<String, MutableSet<String>>()
  fun key(name: String) = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFC).lowercase(Locale.ROOT)
  names[""] = reserved.mapTo(hashSetOf(), ::key)
  val result = ArrayList<Proposal>()
  for (item in items.sortedBy { it.path }) {
    val original = item.path.substringAfterLast('/')
    require(FileOperations.isValidName(original))
    val parent = parents.getValue(item.path.substringBeforeLast('/', ""))
    var clean = if (strict) portable(original) else original
    val needsSplit = !item.folder && limited && item.size >= 0x1_0000_0000L
    val parts = if (needsSplit && item.size <= chunkSize * 256) ((item.size - 1) / chunkSize + 1).toInt() else 0
    val limit = if (parts > 0) 251 else 255
    fun fit(name: String): String {
      var end = name.length
      while (name.substring(0, end).toByteArray().size > limit) end = name.offsetByCodePoints(end, -1)
      return name.take(end).trimEnd(' ', '.').ifBlank { "_" }
    }
    clean = fit(clean)
    val used = names.getOrPut(parent) { hashSetOf() }
    var name = clean
    var index = 0
    while (key(name) in used || parts > 0 && (1..parts).any { key(name + "." + it.toString().padStart(3, '0')) in used }) {
      index++
      name = if (parts == 0) FileOperations.numberedName(clean, item.folder, index)
        else "($index) " + fit(clean).let { full ->
          var part = full
          while (part.toByteArray().size + index.toString().length + 3 > limit)
            part = part.substring(0, part.offsetByCodePoints(part.length, -1))
          part
        }
    }
    require(FileOperations.isValidName(name))
    val path = if (parent.isEmpty()) name else "$parent/$name"
    require(path.length <= 4096)
    if (item.folder) parents[item.path] = path
    used.add(key(name))
    for (number in 1..parts) used.add(key(name + "." + number.toString().padStart(3, '0')))
    val risk = when {
      needsSplit -> R.string.copy_fat
      clean != original -> R.string.copy_bad_name
      name != original -> if (parent.isEmpty() && original in reserved) R.string.paste_keep else R.string.copy_case
      else -> null
    }
    result.add(Proposal(item, path, risk, parts))
  }
  return OutputNames(result, unknown, destination)
}

internal suspend fun DeviceCopy.review(context: Context): OutputNames {
  val root = File(checkNotNull(source.path))
  val base = checkNotNull(root.parentFile)
  val guard = SettingsStore.get(context)
  val volume = Destination.device(context, destination)
  val input = ArrayList<InputName>()
  val pending = ArrayDeque<File>()
  pending.add(root)
  while (pending.isNotEmpty()) {
    currentCoroutineContext().ensureActive()
    val file = pending.removeFirst()
    require(file.ordinary(base) && (file.isDirectory || file.isFile) && file.canRead())
    require(!guard.conceals(file))
    val dir = file.isDirectory
    input.add(InputName(file.relativeTo(base).path, if (dir) 0L else file.length(), dir, file.lastModified()))
    if (dir) for (child in checkNotNull(file.listFiles())) {
      if (!FileOperations.staging(child.path)) pending.addLast(child)
    }
  }
  val children = DocumentsContract.buildChildDocumentsUriUsingTree(destination, DocumentsContract.getDocumentId(destination))
  val taken = hashSetOf<String>()
  checkNotNull(context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)).use {
    check(!it.extras.getBoolean(DocumentsContract.EXTRA_LOADING) && !it.extras.containsKey(DocumentsContract.EXTRA_ERROR))
    while (it.moveToNext()) it.getString(0)?.let(taken::add)
  }
  return outputs(input, volume.folder, volume.portable, volume.limited, volume.unknown, taken)
}
