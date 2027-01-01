package com.local.filemanager.data

import android.content.Context
import android.net.Uri
import com.google.re2j.Pattern as Expression
import com.local.filemanager.transfer.Step
import com.local.filemanager.transfer.TransferService
import com.local.filemanager.transfer.stamp
import com.local.filemanager.transfer.version
import com.local.filemanager.ui.editor.editable
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.*

private const val limit = 2 * 1024 * 1024
private val mediaLists = setOf("m3u", "m3u8", "cue", "pls")
private val markup = setOf("md", "mdx", "markdown", "mdown", "mkd", "html", "htm", "xml", "svg", "css", "scss", "rst")
private val link = Expression.compile("""(?im)(?:\]\(\s*<?|^\s*\[[^]\r\n]+\]:\s*<?|(?:src|href|poster)\s*=\s*['"]|url\(\s*['"]?)([^'"\s)<>]+)""")
private val playlistLine = Expression.compile("""(?m)^[ \t]*([^#\r\n \t][^\r\n]*)""")
private val track = Expression.compile("""(?im)^\s*(?:FILE\s+"|File\d+=)([^"\r\n]+)""")
private val scheme = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

internal data class ProjectRule(
  val repair: Boolean, val query: String, val replacement: String, val regex: Boolean,
  val exact: Boolean, val extensions: String,
) {
  val pattern by lazy {
    if (repair || query.isEmpty()) null else runCatching {
      Expression.compile(if (regex) query else Expression.quote(query), if (exact) 0 else Expression.CASE_INSENSITIVE)
    }.getOrNull()
  }
  val groups by lazy { if (regex) Regex("""\$(\d+)""").findAll(replacement).toList() else emptyList() }
  val valid get() = repair || (pattern != null && groups.all {
    (it.groupValues[1].toIntOrNull() ?: Int.MAX_VALUE) <= checkNotNull(pattern).matcher("").groupCount()
  })
  private val filters by lazy {
    extensions.lowercase().split(',', ' ', ';').map { it.trim().removePrefix("*.").removePrefix(".") }.filter { it.isNotBlank() }.toSet()
  }
  fun accept(file: File): Boolean {
    val ext = file.extension.lowercase()
    if (filters.isNotEmpty() && ext !in filters) return false
    return if (repair) ext in markup || ext in mediaLists
      else filters.isNotEmpty() || editable(file.name) || ext in markup || ext in mediaLists
  }
}

private data class Edit(val data: ByteArray, val count: Int, val samples: List<String>, val missing: Int)
internal class Patch(val file: File, val identity: String, val before: ByteArray, val after: ByteArray,
  val count: Int, val samples: List<String>, val missing: Int)
internal class Project(val rows: List<Patch>, val skipped: Int, val rule: ProjectRule,
  val folder: File, val names: Map<String, File>)

private fun unique(files: List<File>): Map<String, File> {
  val names = mutableMapOf<String, File>()
  val conflicts = mutableSetOf<String>()
  for (file in files) {
    val key = file.name.lowercase()
    if (names.put(key, file) != null) conflicts.add(key)
  }
  names.keys.removeAll(conflicts)
  return names
}

private fun File.readProject(): ByteArray {
  require(length() in 1..limit.toLong())
  return inputStream().use { input ->
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(16384)
    while (true) {
      val count = input.read(buffer)
      if (count < 0) break
      require(bytes.size() + count <= limit)
      bytes.write(buffer, 0, count)
    }
    bytes.toByteArray()
  }
}

private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)

private fun revise(file: File, bytes: ByteArray, base: File, rule: ProjectRule, names: Map<String, File>): Edit? {
  val message = bytes.decodeToString(throwOnInvalidSequence = true)
  require(message.none { it < ' ' && it != '\t' && it != '\r' && it != '\n' && it != '\u000c' })
  val ext = file.extension.lowercase()
  val expression = when {
    !rule.repair -> checkNotNull(rule.pattern)
    ext == "cue" || ext == "pls" -> track
    ext in mediaLists -> playlistLine
    else -> link
  }
  val matcher = expression.matcher(message)
  val result = StringBuilder()
  val examples = mutableListOf<String>()
  var missing = 0
  fun fix(raw: String): String? {
    val value = raw.trimEnd()
    if (value.startsWith("#") || value.startsWith("//") || scheme.containsMatchIn(value)) return null
    val token = if (ext in mediaLists) value else value.substringBefore('#').substringBefore('?')
    if (token.isEmpty() || token.endsWith('/') || token.length > 4096) return null
    val decoded = if (ext in mediaLists) token else Uri.decode(token)
    val absolute = decoded.startsWith('/')
    val from = checkNotNull(file.parentFile)
    val path = if (absolute) File(decoded) else File(from, decoded)
    if (!path.normalize().startsWith(base) || path.exists()) return null
    val target = names[path.name.lowercase()]
    if (target == null || target == file || !target.ordinary(base) || !target.isFile) {
      missing++
      if (examples.size < 6) examples.add("? " + value.take(145))
      return null
    }
    val local = if (absolute) target.path else target.relativeTo(from).path
    val safe = if (ext in mediaLists) local else Uri.encode(local, "/").replace(")", "%29").replace("(", "%28").replace("'", "%27")
    return safe + raw.drop(token.length)
  }
  var previous = 0
  var count = 0
  var attempts = 0
  while (matcher.find()) {
    require(++attempts <= 100000)
    val group = if (rule.repair) 1 else 0
    val start = matcher.start(group)
    val end = matcher.end(group)
    val original = message.substring(start, end)
    val replacement = if (rule.repair) fix(original) ?: continue else if (rule.groups.isEmpty()) rule.replacement
      else buildString {
        var offset = 0
        for (reference in rule.groups) {
          append(rule.replacement, offset, reference.range.first)
          append(matcher.group(reference.groupValues[1].toInt()).orEmpty())
          require(length <= limit)
          offset = reference.range.last + 1
        }
        append(rule.replacement, offset, rule.replacement.length)
      }
    if (original == replacement) continue
    require(result.length + start - previous + replacement.length <= limit)
    result.append(message, previous, start).append(replacement)
    previous = end
    count++
    if (examples.size < 6) examples.add(original.take(110) + " → " + replacement.take(110))
  }
  if (count == 0 && missing == 0) return null
  result.append(message, previous, message.length)
  val encoded = result.toString().encodeToByteArray(throwOnInvalidSequence = true)
  require(encoded.size <= limit)
  return Edit(encoded, count, examples, missing)
}

internal suspend fun inspectProject(root: File, base: File, rule: ProjectRule, status: (String) -> Unit): Project {
  require(rule.valid)
  val files = visibleFiles(root, base, status)
  val names = if (rule.repair) unique(files) else emptyMap()
  val rows = mutableListOf<Patch>()
  var skipped = 0
  for ((index, file) in files.withIndex()) {
    currentCoroutineContext().ensureActive()
    if (!rule.accept(file) || file.length() == 0L) continue
    if (index % 12 == 0) status(file.name)
    try {
      val id = checkNotNull(version(file))
      val bytes = file.readProject()
      val edit = revise(file, bytes, base, rule, names) ?: continue
      check(version(file) == id)
      rows.add(Patch(file, id, digest(bytes), digest(edit.data), edit.count, edit.samples, edit.missing))
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { skipped++ }
  }
  return Project(rows.sortedBy { it.file.path }, skipped, rule, base, names)
}

internal suspend fun Project.apply(context: Context, selected: Set<File>, status: (String) -> Unit): Pair<Int, Undo.Action?> {
  val repo = FileRepository(context)
  val job = currentCoroutineContext()
  val history = Undo.Recorder(Undo.Kind.Copy)
  val done = mutableListOf<String>()
  val tags = Tags.get(context)
  val candidates = if (rule.repair) unique(visibleFiles(repo.root, folder, status)) else names
  try {
    for (row in rows) {
      if (row.count == 0 || row.file !in selected) continue
      job.ensureActive()
      val file = row.file
      status(file.name)
      try {
        check(folder.ordinary(repo.root) && file.ordinary(folder) && file.isFile)
        val parent = checkNotNull(file.parentFile)
        val directory = checkNotNull(stamp(parent.path, true))
        check(row.identity == version(file) && !TransferService.inUse(file.path))
        val bytes = file.readProject()
        check(row.before.contentEquals(digest(bytes)))
        val edit = checkNotNull(revise(file, bytes, folder, rule, candidates))
        check(row.after.contentEquals(digest(edit.data)))
        val signature = Trash.signature(file)
        check(row.identity == version(file))
        val temp = File.createTempFile(".fenox-replace-", ".tmp", parent)
        try {
          temp.outputStream().use { it.write(edit.data); it.fd.sync() }
          val step = Step(temp, file, 0, checkNotNull(version(temp)), directory, signature)
          val labels = tags.all.value.filter { file.path in it.paths }.map { it.id }.toSet()
          step.publish(context, temp, {}) { job.isActive && !TransferService.inUse(file.path) }
          done.add(file.path)
          history.add(file, file, checkNotNull(step.backup))
          history.checkpoint(context, true)
          labels.forEach { tags.assign(it, setOf(file.path), true) }
        } finally { temp.delete() }
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { continue }
    }
  } finally {
    history.save(context)
    if (done.isNotEmpty()) { repo.notifyFilesChanged(done); TransferService.changed() }
  }
  return done.size to history.save(context)
}
