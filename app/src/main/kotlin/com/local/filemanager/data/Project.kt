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
  val redirect: Pair<File, File>? = null,
  val moving: Pair<File, File>? = null,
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
    val move = rule.redirect
    val folder = rule.moving
    if (folder != null) {
      val actual = path.normalize()
      val incoming = actual.startsWith(folder.first)
      if (!incoming && (absolute || !from.startsWith(folder.first))) return null
      if (!actual.startsWith(base) || !actual.ordinary(base) || !actual.exists() || path.canonicalFile != actual) {
        missing++
        return null
      }
      fun relocated(item: File) = if (item.startsWith(folder.first))
        folder.second.resolve(item.relativeTo(folder.first)).normalize() else item
      val target = relocated(actual)
      val relative = if (absolute) target.path else target.relativeTo(relocated(from)).path
      if (relative == decoded || !absolute && incoming && from.startsWith(folder.first) &&
        relocated(from).resolve(decoded).normalize() == target) return null
      val name = if (ext in mediaLists) (if (relative.startsWith("#")) "./$relative" else relative)
        else Uri.encode(relative, "/").replace(")", "%29").replace("(", "%28").replace("'", "%27")
      if (name.any { it == '"' || it.isISOControl() }) return null
      return name + raw.drop(token.length)
    }
    if (move != null) {
      if (path.normalize() != move.first || file == move.first || path.canonicalFile != move.first) return null
    } else if (!path.normalize().startsWith(base) || path.exists()) return null
    val target = move?.second ?: names[path.name.lowercase()]
    if (target == null || target == file || !target.ordinary(base) || move == null && !target.isFile) {
      missing++
      if (examples.size < 6) examples.add("? " + value.take(145))
      return null
    }
    val name = if (absolute) target.path else target.relativeTo(from).path
    val local = if (ext in mediaLists && name.startsWith("#")) "./$name" else name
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
    if (original == replacement && rule.redirect == null) continue
    require(result.length + start - previous + replacement.length <= limit)
    result.append(message, previous, start).append(replacement)
    previous = end
    count++
    if (examples.size < 6) examples.add(if (original == replacement) original.take(145) else original.take(110) + " → " + replacement.take(110))
  }
  if (count == 0 && missing == 0) return null
  result.append(message, previous, message.length)
  val encoded = result.toString().encodeToByteArray(throwOnInvalidSequence = true)
  require(encoded.size <= limit)
  return Edit(encoded, count, examples, missing)
}

internal suspend fun inspectProject(root: File, base: File, rule: ProjectRule, exclude: (String) -> Boolean = { false }, status: (String) -> Unit): Project {
  require(rule.valid)
  val files = visibleFiles(root, base, status).filterNot { exclude(it.path) }
  val names = if (rule.repair && rule.redirect == null && rule.moving == null) unique(files) else emptyMap()
  val rows = mutableListOf<Patch>()
  var skipped = 0
  for ((index, file) in files.withIndex()) {
    currentCoroutineContext().ensureActive()
    if (!rule.accept(file) || file.length() == 0L) continue
    if (index % 12 == 0) status(file.name)
    try {
      val id = checkNotNull(version(file))
      val bytes = file.readProject()
      val edit = revise(file, bytes, if (rule.moving != null) root else base, rule, names) ?: continue
      check(version(file) == id)
      rows.add(Patch(file, id, digest(bytes), digest(edit.data), edit.count, edit.samples, edit.missing))
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { skipped++ }
  }
  return Project(rows.sortedBy { it.file.path }, skipped, rule, base, names)
}

internal suspend fun Project.apply(context: Context, selected: Set<File>, status: (String) -> Unit): Pair<Int, Undo.Action?> {
  check(rule.redirect?.let { it.first != it.second && !it.first.exists() && it.second.isFile } != false)
  val repo = FileRepository(context)
  val job = currentCoroutineContext()
  val history = Undo.Recorder(Undo.Kind.Copy)
  val done = mutableListOf<String>()
  val tags = Tags.get(context)
  val candidates = if (rule.repair && rule.redirect == null && rule.moving == null) unique(visibleFiles(repo.root, folder, status)) else names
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
  } catch (e: Exception) {
    if (rule.redirect != null || rule.moving != null) history.save(context)?.let { Undo.restore(context, it) }
    throw e
  } finally {
    history.save(context)
    if (done.isNotEmpty()) { repo.notifyFilesChanged(done); TransferService.changed() }
  }
  return done.size to history.save(context)
}

internal class Redirect(val project: Project, private val identity: String) {
  suspend fun commit(context: Context, status: (String) -> Unit) {
    val (source, target) = checkNotNull(project.rule.redirect)
    val repo = FileRepository(context)
    check(source.ordinary(project.folder) && target.ordinary(project.folder) && target.parentFile == source.parentFile)
    check(source != target && source.isFile && !target.exists() && project.folder.ordinary(repo.root))
    fun ready() = !TransferService.inUse(source.path) && !TransferService.inUse(target.path) && version(source) == identity
    val paths = project.rows.map { row ->
      currentCoroutineContext().ensureActive()
      check(row.file.ordinary(project.folder) && !TransferService.inUse(row.file.path))
      check(row.identity == version(row.file) && row.before.contentEquals(digest(row.file.readProject())))
      row.file
    }.toSet()
    check(ready())
    val undo = withContext(NonCancellable) {
      rename(source, target, false, ::ready)
      val record = Undo.Recorder(Undo.Kind.Rename).apply { add(source, target) }.save(context)
      if (record == null) {
        val moved = checkNotNull(version(target))
        rename(target, source, false) { moved == version(target) }
        error("undo")
      }
      val changes = mapOf(source.path to target.path)
      Tags.get(context).moved(changes)
      SettingsStore.get(context).renamed(changes)
      FileClipboard.renamed(source.path, target.path)
      repo.notifyFilesChanged(listOf(source.path, target.path))
      TransferService.changed()
      record
    }
    try {
      val (count, edits) = project.apply(context, paths, status)
      if (count < paths.size) {
        if (edits != null) Undo.restore(context, edits)
        error("links")
      }
    } catch (e: Exception) {
      Undo.restore(context, undo)
      throw e
    }
  }
}

internal suspend fun references(root: File, base: File, file: File, name: String, status: (String) -> Unit): Redirect {
  check(base.ordinary(root) && file.ordinary(base) && file.isFile)
  require(FileOperations.isValidName(name) && name.none { it.isISOControl() || it == '"' })
  val target = File(file.parentFile, name)
  check(target == file || !target.exists())
  val id = checkNotNull(version(file))
  val rule = ProjectRule(true, "", "", false, true, "", file to target)
  val project = inspectProject(root, base, rule, status = status)
  return Redirect(project, id)
}

private val documents = setOf("md", "mdx", "markdown", "mdown", "mkd")
private val reference = Expression.compile(
  """(?im)(?:\]\(\s*|^\s*\[[^]\r\n]+\]:\s*)(?:<([^>\r\n]+)>|((?:[^\s()<>]|\([^()\r\n]*\))+))|(?:src|href)\s*=\s*['"]([^'"\r\n]+)['"]"""
)

internal fun projectFile(name: String) = name.substringAfterLast('.', "").lowercase() in documents ||
  com.local.filemanager.playback.playlist(name)

private fun File.relink(resolve: (File) -> String?): String {
  val playlist = com.local.filemanager.playback.playlist(name)
  val text = readProject().decodeToString(throwOnInvalidSequence = true)
  val bom = text.startsWith('\uFEFF')
  val body = if (bom) text.substring(1) else text
  val matcher = (if (playlist) playlistLine else reference).matcher(body)
  val result = StringBuilder()
  if (bom) result.append('\uFEFF')
  var previous = 0
  var count = 0
  while (matcher.find()) {
    require(++count <= 100_000)
    val group = (1..matcher.groupCount()).first { matcher.start(it) >= 0 }
    val raw = matcher.group(group).trimEnd()
    val token = if (playlist) raw else raw.substringBefore('#').substringBefore('?')
    if (token.isBlank() || token.startsWith("//") || token.length > 4096) continue
    val path = when {
      token.startsWith("file:///", true) -> Uri.parse(token).path ?: continue
      scheme.containsMatchIn(token) -> continue
      playlist -> token.replace('\\', '/')
      else -> Uri.decode(token)
    }
    if (path.any(Char::isISOControl)) continue
    val file = (if (path.startsWith('/')) File(path) else File(parentFile, path)).normalize()
    val name = resolve(file) ?: continue
    val start = matcher.start(group)
    result.append(body, previous, start)
    if (playlist) result.append("./").append(name)
    else result.append(Uri.encode(name).replace("(", "%28").replace(")", "%29").replace("'", "%27"))
    previous = start + token.length
    require(result.length <= limit * 2)
  }
  return result.append(body, previous, body.length).toString()
}

internal class ProjectPart(val file: File, val name: String, val revision: String) {
  fun current(root: File) = file.ordinary(root) && !TransferService.inUse(file.path) && revision == version(file)
}

internal class ProjectBundle(val parts: List<ProjectPart>, val skipped: Int) {
  suspend fun save(repo: FileRepository, folder: File, name: String, excluded: Set<File>, status: (String) -> Unit): File {
    val job = currentCoroutineContext()
    val selected = parts.filterNot { it.file in excluded }.associateBy { it.file }
    require(folder.ordinary(repo.root) && selected.isNotEmpty())
    val output = Archives.save(folder, name) { stage ->
      val buffer = ByteArray(128 * 1024)
      java.util.zip.ZipOutputStream(stage.outputStream().buffered()).use { zip ->
        for ((file, part) in selected) {
          job.ensureActive()
          check(part.current(repo.root))
          status(file.name)
          zip.putNextEntry(java.util.zip.ZipEntry(part.name).apply { time = file.lastModified() })
          if (projectFile(file.name)) {
            zip.write(file.relink { selected[it]?.name }.toByteArray())
          } else file.inputStream().use { input ->
            while (true) {
              job.ensureActive()
              val n = input.read(buffer)
              if (n < 0) break
              zip.write(buffer, 0, n)
            }
          }
          zip.closeEntry()
          check(part.current(repo.root))
        }
      }
      job.ensureActive()
    }
    repo.notifyFilesChanged(listOf(output.path))
    TransferService.changed()
    return output
  }
}

internal suspend fun bundle(root: File, entries: List<FileEntry>, status: (String) -> Unit): ProjectBundle {
  val parts = linkedMapOf<File, ProjectPart>()
  val pending = ArrayDeque<ProjectPart>()
  val names = mutableSetOf<String>()
  val job = currentCoroutineContext()
  var skipped = 0
  fun include(file: File): String? {
    job.ensureActive()
    parts[file]?.let { return it.name }
    val path = file.path
    val revision = runCatching {
      if (!file.ordinary(root) || !file.isFile || !file.canRead() || TransferService.inUse(path) ||
        "/." in path || path.startsWith("${root.path}/Android/data/", true) || path.startsWith("${root.path}/Android/obb/", true) ||
        !FileOperations.isValidName(file.name) || file.name.getOrNull(1) == ':' || file.name.any(Char::isISOControl)) null
      else version(file)
    }.getOrNull()
    if (revision == null) { skipped++; return null }
    require(parts.size < 10_000)
    var name = file.name
    var number = 1
    while (!names.add(name.lowercase())) name = FileOperations.numberedName(file.name, false, number++)
    require(FileOperations.isValidName(name))
    val part = ProjectPart(file, name, revision)
    parts[file] = part
    if (projectFile(name)) pending.add(part)
    return name
  }
  for (entry in entries) {
    val file = File(entry.path)
    if (entry.isDirectory) visibleFiles(root, file, status).filter { projectFile(it.name) }.forEach { include(it) }
    else check(include(file) != null)
  }
  while (pending.isNotEmpty()) {
    job.ensureActive()
    val part = pending.removeFirst()
    status(part.file.name)
    check(part.current(root))
    part.file.relink(::include)
    check(part.current(root))
  }
  return ProjectBundle(parts.values.toList(), skipped)
}

internal class FolderMove(
  val edits: Project,
  val links: List<Pair<String, String>>,
  private val sourceId: String,
  private val parentId: String,
) {
  suspend fun move(context: Context, selected: Set<File>, status: (String) -> Unit): List<Undo.Action> {
    val (source, target) = checkNotNull(edits.rule.moving)
    val settings = SettingsStore.get(context)
    val root = edits.folder
    fun ready() = source.ordinary(root) && source.isDirectory && stamp(source.path, true) == sourceId &&
      target.ordinary(root) && stamp(target.parent!!, true) == parentId &&
      !settings.omitted(source.path) && !settings.omitted(target.path) &&
      !TransferService.inUse(source.path) && !TransferService.inUse(target.path)
    check(ready() && !target.exists())
    val paths = edits.rows.filter { it.file in selected && !settings.omitted(it.file.path) &&
      version(it.file) == it.identity }.mapTo(hashSetOf()) { it.file }
    check(paths.size == selected.size)
    val (count, change) = edits.apply(context, paths, status)
    val moved = try {
      check(count == paths.size && (count == 0 || change != null))
      currentCoroutineContext().ensureActive()
      withContext(NonCancellable) {
        check(ready() && !target.exists())
        Trash.transfer(source, target, true, ::ready)
        val record = Undo.moves(context, listOf(source.path to target.path))
        if (record == null) {
          Trash.transfer(target, source, true) { stamp(target.path, true) == sourceId }
          error("undo")
        }
        record
      }
    } catch (error: Exception) {
      if (change != null && stamp(source.path, true) == sourceId) Undo.restore(context, change)
      throw error
    }
    withContext(NonCancellable) {
      val changes = mapOf(source.path to target.path)
      Tags.get(context).moved(changes)
      settings.renamed(changes)
      FileClipboard.renamed(source.path, target.path)
      FileRepository(context).notifyFilesChanged(listOf(source.path, target.path))
      TransferService.changed()
    }
    return listOfNotNull(moved, change)
  }
}

internal suspend fun inspectMove(
  context: Context, source: File, target: File, scope: File, status: (String) -> Unit,
): FolderMove {
  val root = FileRepository(context).root
  val settings = SettingsStore.get(context)
  val parent = checkNotNull(target.parentFile)
  require(scope.ordinary(root) && source.ordinary(scope) && source != root && source.isDirectory)
  require(parent.isDirectory && target.ordinary(root) && !target.exists() && !target.startsWith(source))
  require(!settings.omitted(source.path) && !settings.omitted(target.path) && FileOperations.isValidName(target.name))
  val sourceId = checkNotNull(stamp(source.path, true))
  val parentId = checkNotNull(stamp(parent.path, true))
  val rule = ProjectRule(true, "", "", false, true, "", moving = source to target)
  val project = inspectProject(root, scope, rule, settings::omitted, status)
  val links = settings.links(source.path, source.path).mapNotNull { item ->
    val start = item.indexOf(":" + source.path)
    if (start < 0 || settings.omitted(item.substring(start + 1))) null
    else item.take(start) to item.substring(start + 1)
  }
  return FolderMove(Project(project.rows, project.skipped, rule, root, emptyMap()), links, sourceId, parentId)
}
