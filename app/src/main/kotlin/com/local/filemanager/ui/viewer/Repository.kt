package com.local.filemanager.ui.viewer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import com.local.filemanager.ui.browser.Destination
import com.local.filemanager.ui.browser.ReviewRows
import com.local.filemanager.ui.browser.Run
import com.local.filemanager.ui.browser.ShortField
import com.local.filemanager.ui.browser.Workshop
import com.local.filemanager.ui.browser.saveText
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ScopeButton
import com.local.filemanager.ui.theme.ToolButton
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.dircache.DirCacheIterator
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.Repository as LocalRepo
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.storage.file.FileRepositoryBuilder
import org.eclipse.jgit.submodule.SubmoduleWalk.IgnoreSubmoduleMode
import org.eclipse.jgit.treewalk.CanonicalTreeParser
import org.eclipse.jgit.treewalk.EmptyTreeIterator
import org.eclipse.jgit.treewalk.FileTreeIterator
import org.eclipse.jgit.treewalk.filter.PathFilter
import org.eclipse.jgit.util.FS_POSIX

internal fun repository(folder: File): Boolean = File(folder, ".git/HEAD").isFile

private class LocalFiles : FS_POSIX() {
  override fun newInstance() = LocalFiles()
  override fun discoverGitExe(): File? = null
  override fun runInShell(cmd: String, args: Array<out String>): ProcessBuilder = throw IOException()
}

private fun File.openRepo(): LocalRepo {
  val git = resolve(".git")
  require(canonicalFile == this && git.canonicalFile == git && repository(this))
  for (name in listOf("HEAD", "config", "index", "objects", "refs", "packed-refs")) {
    val part = git.resolve(name)
    require(part.canonicalFile == part)
  }
  require(!git.resolve("objects/info/alternates").exists())
  return FileRepositoryBuilder().setFS(LocalFiles()).setGitDir(git).setWorkTree(this)
    .setMustExist(true).build().also { repo ->
      // ignore external clean filters in this in-memory config only
      val config = repo.config
      config.getSubsections("filter").toList().forEach { config.unsetSection("filter", it) }
      config.setBoolean("core", null, "filemode", false)
    }
}

private enum class Layer { Staged, Work, New, History }
private data class Delta(val name: String, val kind: String, val layer: Layer)
private class Revision(val id: String, val author: String, val title: String, val date: String)
private class Listing(val branch: String, val changes: List<Delta>, val history: List<Revision>, val message: String,
  val head: String?, val index: String?)
private const val logSize = 50
private const val patchLimit = 384 * 1024

private class TooBig : IOException()
private class PatchStream : ByteArrayOutputStream() {
  override fun write(b: Int) {
    if (size() >= patchLimit) throw TooBig()
    super.write(b)
  }
  override fun write(bytes: ByteArray, off: Int, len: Int) {
    if (len > patchLimit - size()) throw TooBig()
    super.write(bytes, off, len)
  }
}

private fun DiffFormatter.history(repo: LocalRepo, id: String): Pair<String, List<DiffEntry>> =
  RevWalk(repo).use { walk ->
    val commit = walk.parseCommit(requireNotNull(repo.resolve(id)))
    val parent = if (commit.parentCount == 0) null else walk.parseCommit(commit.getParent(0)).tree
    commit.fullMessage to scan(parent, commit.tree)
  }

private fun LocalRepo.listing(history: Boolean, page: Int, id: String?): Listing {
  val changes = mutableListOf<Delta>()
  val entries = mutableListOf<Revision>()
  var message = ""
  val head = resolve(Constants.HEAD)
  when {
    id != null -> DiffFormatter(PatchStream()).use { formatter ->
      formatter.setRepository(this)
      val (body, diff) = formatter.history(this, id)
      message = body
      for (item in diff) changes.add(Delta(if (item.newPath == DiffEntry.DEV_NULL) item.oldPath else item.newPath,
        item.changeType.name.take(1), Layer.History))
    }
    history -> if (head != null) RevWalk(this).use { walk ->
      val formatter = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
      walk.markStart(walk.parseCommit(head))
      val start = page * logSize
      for ((index, commit) in walk.withIndex()) {
        if (index < start) continue
        entries.add(Revision(commit.name, commit.authorIdent?.name.orEmpty(), commit.shortMessage,
          formatter.format(Date(commit.commitTime * 1000L))))
        if (entries.size > logSize) break
      }
    }
    else -> {
      val status = Git.wrap(this).status().setIgnoreSubmodules(IgnoreSubmoduleMode.ALL).call()
      fun add(paths: Set<String>, type: String, layer: Layer) {
        paths.forEach { changes.add(Delta(it, type, layer)) }
      }
      add(status.added, "A", Layer.Staged)
      add(status.changed, "M", Layer.Staged)
      add(status.removed, "D", Layer.Staged)
      add(status.modified, "M", Layer.Work)
      add(status.missing, "D", Layer.Work)
      add(status.conflicting, "U", Layer.Work)
      add(status.untracked, "?", Layer.New)
      changes.sortWith(compareBy({ it.layer }, { it.name }))
    }
  }
  val branch = fullBranch?.let { LocalRepo.shortenRefName(it) }.orEmpty()
  return Listing(branch, changes, entries, message, head?.name, com.local.filemanager.transfer.version(indexFile))
}

private fun LocalRepo.patch(change: Delta, id: String?): ByteArray? {
  val output = PatchStream()
  return try {
    DiffFormatter(output).use { formatter ->
      formatter.setRepository(this)
      formatter.setBinaryFileThreshold(512 * 1024)
      formatter.setPathFilter(PathFilter.create(change.name))
      when (change.layer) {
        Layer.History -> formatter.format(formatter.history(this, requireNotNull(id)).second)
        Layer.Staged -> {
          val head = resolve("HEAD^{tree}")
          newObjectReader().use { reader ->
            val start = if (head == null) EmptyTreeIterator() else CanonicalTreeParser(null, reader, head)
            formatter.format(start, DirCacheIterator(readDirCache()))
          }
        }
        Layer.New, Layer.Work -> {
          val file = File(workTree, change.name)
          require(file.canonicalFile == file && file.startsWith(workTree))
          val start = if (change.layer == Layer.New) EmptyTreeIterator() else DirCacheIterator(readDirCache())
          formatter.format(start, FileTreeIterator(this))
        }
      }
      formatter.flush()
    }
    output.toByteArray()
  } catch (_: TooBig) { null }
}

@Composable
private fun <T> repoData(folder: File, revision: Int, vararg keys: Any?, load: LocalRepo.() -> T) =
  key(folder, revision, keys.toList()) {
    produceState<Result<T>?>(null) {
      value = withContext(Dispatchers.IO) {
        runCatching { folder.openRepo().use { it.load() } }.also { ensureActive() }
      }
    }.value
  }

@Composable
internal fun Repository(folder: File, close: () -> Unit) {
  var revision by remember { mutableIntStateOf(0) }
  var manage by remember { mutableStateOf(false) }
  var exporting by remember { mutableStateOf(false) }
  var history by rememberSaveable { mutableStateOf(false) }
  var page by rememberSaveable { mutableIntStateOf(0) }
  var commit by rememberSaveable { mutableStateOf<String?>(null) }
  var selected by remember { mutableStateOf<Delta?>(null) }
  val id = commit
  val current = selected
  val listing = repoData(folder, revision, history, page, id) { listing(history, page, id) }
  fun back() {
    when {
      selected != null -> selected = null
      commit != null -> commit = null
      else -> close()
    }
  }
  val branch = listing?.getOrNull()?.branch.orEmpty()
  val subtitle = listOf("Git", branch).filter { it.isNotBlank() }.joinToString(" · ")
  if (exporting) listing?.getOrNull()?.let { data -> Export(folder, data) { exporting = false; revision++ } }
  if (manage) listing?.getOrNull()?.let { data -> GitChanges(folder, data) { revision++; manage = false } }
  Inspect(current?.name ?: id?.take(12) ?: folder.name, subtitle, ::back, { revision++ }) {
    if (current != null) {
      val patch = repoData(folder, revision, current, id) { patch(current, id) }
      if (patch?.isSuccess == true && patch.getOrNull() == null) {
        Text(stringResource(R.string.git_diff_limit), Modifier.padding(12.dp))
      } else Inspection(patch?.map { it?.decodeToString()?.lines().orEmpty() }) { lines -> Patch(lines) }
      return@Inspect
    }
    if (id == null) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
      ScopeButton(!history, { history = false }, { Text(stringResource(R.string.git_status)) })
      ScopeButton(history, { history = true }, { Text(stringResource(R.string.git_log)) })
      if (!history && listing?.isSuccess == true) ScopeButton(false, { manage = true }, { Text("Git") })
      if (!history && listing?.getOrNull()?.changes?.isNotEmpty() == true)
        ScopeButton(false, { exporting = true }, { Text(".patch") })
      if (history) {
        ToolButton({ page-- }, enabled = page > 0) {
          Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.player_previous))
        }
        Text((page + 1).toString())
        ToolButton({ page++ }, enabled = (listing?.getOrNull()?.history?.size ?: 0) > logSize) {
          Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.player_next))
        }
      }
    }
    Inspection(listing) { data ->
      val colors = MaterialTheme.colorScheme
      LazyColumn(Modifier.fillMaxSize()) {
        if (id != null) item {
          SelectionContainer { Text(data.message, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium) }
        }
        if (data.history.isEmpty() && data.changes.isEmpty()) item {
          Text(stringResource(if (history) R.string.quick_empty else R.string.git_clean), Modifier.padding(14.dp))
        }
        items(data.history.take(logSize), key = { it.id }) { row ->
          Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { commit = row.id }.padding(14.dp)) {
            Text(row.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(row.id.take(8) + " · " + row.author + " · " + row.date, color = colors.onSurfaceVariant,
              style = MaterialTheme.typography.bodySmall)
          }
        }
        items(data.changes) { row ->
          Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { selected = row }.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(row.kind, color = if (row.kind == "D" || row.kind == "U") colors.error else colors.primary,
              fontFamily = FontFamily.Monospace)
            Column(Modifier.weight(1f)) {
              Text(row.name, maxLines = 3, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
              if (row.layer == Layer.Staged || row.layer == Layer.New) {
                Text(stringResource(if (row.layer == Layer.Staged) R.string.git_staged else R.string.git_untracked),
                  style = MaterialTheme.typography.labelSmall, color = colors.primary)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Patch(lines: List<String>) {
  val colors = MaterialTheme.colorScheme
  SelectionContainer {
    LazyColumn(Modifier.fillMaxSize()) {
      items(lines) { line ->
        val tint = when {
          line.startsWith('+') -> colors.tertiaryContainer
          line.startsWith('-') -> colors.errorContainer
          line.startsWith("@@") -> colors.secondaryContainer
          else -> colors.surface
        }
        Text(line, Modifier.fillMaxWidth().background(tint).padding(horizontal = 8.dp, vertical = 2.dp),
          style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
      }
    }
  }
}

internal fun gitCommit(
  folder: File, branch: String, head: String?, index: String, title: String, author: String, email: String,
): String = folder.openRepo().use { repo ->
  require(listOf(author, email, title).all { it.isNotBlank() && it.none(Char::isISOControl) })
  require(listOf(author, email).none { '<' in it || '>' in it } && '@' in email)
  check(repo.fullBranch == Constants.R_HEADS + branch && repo.repositoryState == org.eclipse.jgit.lib.RepositoryState.SAFE)
  check(repo.resolve(Constants.HEAD)?.name == head && index == com.local.filemanager.transfer.version(repo.indexFile))
  Git.wrap(repo).commit().setAuthor(author, email).setCommitter(author, email).setMessage(title).setAllowEmpty(false).call().name
}

@Composable
private fun GitChanges(folder: File, data: Listing, close: () -> Unit) {
  val branch = data.branch
  val paths = data.changes.filter { it.layer == Layer.Work || it.layer == Layer.New }.map { it.name }
  val staged = data.changes.filter { it.layer == Layer.Staged }.map { it.name }
  var title by remember { mutableStateOf("") }
  var author by remember { mutableStateOf("") }
  var email by remember { mutableStateOf("") }
  var name by remember { mutableStateOf("") }
  var selected by remember { mutableStateOf(emptySet<String>()) }
  var result by remember { mutableStateOf("") }
  com.local.filemanager.ui.browser.Workshop(R.string.git_open, close) { work ->
    com.local.filemanager.ui.browser.Detail(branch)
    if (result.isNotEmpty()) {
      com.local.filemanager.ui.browser.Detail(result)
      com.local.filemanager.ui.browser.SheetDone(close)
    } else {
      if (paths.isNotEmpty()) {
        com.local.filemanager.ui.browser.ReviewRows(paths.map { (if (it in selected) "✓  " else "○  ") + it }) { i ->
          val file = paths[i]
          selected = if (file in selected) selected - file else selected + file
        }
        com.local.filemanager.ui.browser.Run(R.string.git_staged, selected.isNotEmpty()) {
          val targets = selected.toList()
          work.run({
            folder.openRepo().use { repo ->
              val add = Git(repo).add()
              for (path in targets) {
                val file = folder.resolve(path)
                check(path != "." && file.startsWith(folder) && file.canonicalFile == file &&
                  !file.isDirectory && file != folder && !file.startsWith(folder.resolve(".git")))
                add.addFilepattern(path)
              }
              add.call()
            }
            targets.joinToString("\n")
          }) { result = it }
        }
      }
      if (staged.isNotEmpty() && data.index != null) {
        com.local.filemanager.ui.browser.Detail(stringResource(R.string.git_staged))
        com.local.filemanager.ui.browser.ReviewRows(staged)
        com.local.filemanager.ui.browser.ShortField(R.string.meta_title, title) { title = it }
        com.local.filemanager.ui.theme.EntryField(author, { author = it }, Modifier.fillMaxWidth(),
          singleLine = true, label = { Text("user.name") })
        com.local.filemanager.ui.theme.EntryField(email, { email = it }, Modifier.fillMaxWidth(),
          singleLine = true, label = { Text("user.email") })
        com.local.filemanager.ui.theme.BorderButton({
          work.run({ gitCommit(folder, branch, data.head, data.index, title.trim(), author.trim(), email.trim()) }) { result = it }
        }, Modifier.fillMaxWidth(), enabled = author.isNotBlank() && '@' in email && title.isNotBlank()) { Text("git commit") }
        if (data.head != null) com.local.filemanager.ui.theme.BorderButton({
          work.run({
            folder.openRepo().use { repo ->
              check(repo.resolve(Constants.HEAD)?.name == data.head && com.local.filemanager.transfer.version(repo.indexFile) == data.index)
              val reset = Git.wrap(repo).reset()
              staged.forEach(reset::addPath)
              reset.call()
            }
            staged.joinToString("\n")
          }) { result = it }
        }, Modifier.fillMaxWidth()) { Text("git restore --staged") }
      }
      com.local.filemanager.ui.browser.ShortField(R.string.batch_name, name) { name = it.trim() }
      val valid = name.isNotEmpty() && !name.startsWith("-") && LocalRepo.isValidRefName("refs/heads/" + name)
      com.local.filemanager.ui.theme.BorderButton({
        work.run({ folder.openRepo().use { repo -> Git(repo).branchCreate().setName(name).call().name } }) { result = it }
      }, Modifier.fillMaxWidth(), enabled = valid) { Text("git branch") }
      com.local.filemanager.ui.theme.BorderButton({
        work.run({ folder.openRepo().use { repo -> Git(repo).tag().setName(name).setSigned(false).setAnnotated(false).call().name } }) { result = it }
      }, Modifier.fillMaxWidth(), enabled = valid) { Text("git tag") }
    }
  }
}

private fun LocalRepo.export(data: Listing, changes: List<Delta>): String {
  require(changes.isNotEmpty() && changes.map { it.layer == Layer.Staged }.distinct().size == 1)
  fun checkBase() {
    check(data.head == resolve(Constants.HEAD)?.name && data.index == com.local.filemanager.transfer.version(indexFile))
  }
  checkBase()
  val output = PatchStream()
  for (change in changes) {
    require(change.kind != "U" && change.layer != Layer.History)
    val raw = checkNotNull(patch(change, null))
    require(raw.isNotEmpty())
    output.write(raw, 0, raw.size)
  }
  checkBase()
  return output.toByteArray().decodeToString(throwOnInvalidSequence = true).also { text ->
    require(text.startsWith("diff --git ") && text.lineSequence().none {
      it.startsWith("Binary files ") || it == "GIT binary patch" || it.startsWith("Binary file ")
    })
    require(text.none { it.isISOControl() && it !in "\r\n\t" || it in '\u202a'..'\u202e' })
  }
}

@Composable
private fun Export(folder: File, data: Listing, close: () -> Unit) {
  val app = LocalContext.current
  var staged by remember { mutableStateOf(data.changes.all { it.layer == Layer.Staged }) }
  var selected by remember(staged) { mutableStateOf(emptySet<Delta>()) }
  val changes = data.changes.filter { (it.layer == Layer.Staged) == staged }
  var name by remember { mutableStateOf(folder.name + ".patch") }
  var picking by remember { mutableStateOf(false) }
  var preview by remember { mutableStateOf<String?>(null) }
  var saved by remember { mutableStateOf<String?>(null) }
  Workshop(R.string.git_status, { if (preview != null && saved == null) preview = null else close() }) { work ->
    val patch = preview
    if (saved != null) {
      Text(saved.orEmpty())
      com.local.filemanager.ui.browser.SheetDone(close)
    } else if (patch == null) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ScopeButton(!staged, { staged = false }, { Text(stringResource(R.string.git_status)) })
        ScopeButton(staged, { staged = true }, { Text(stringResource(R.string.git_staged)) })
      }
      ReviewRows(changes.map { (if (it in selected) "✓  " else "○  ") + it.kind + "  " + it.name }) { i ->
        val change = changes[i]
        selected = if (change in selected) selected - change else selected + change
      }
      if (work.failed) Text(stringResource(R.string.patch_invalid), color = MaterialTheme.colorScheme.error)
      Run(R.string.project_preview, selected.isNotEmpty()) {
        val batch = changes.filter { it in selected }
        work.run({ folder.openRepo().use { it.export(data, batch) } }) { preview = it }
      }
    } else {
      ShortField(R.string.batch_name, name) { name = it }
      Text(".patch · " + com.local.filemanager.data.formatSize(patch.toByteArray().size.toLong()))
      Box(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
        Patch(remember(patch) { patch.replace("\r", "␍").split('\n') })
      }
      Run(R.string.editor_save, name.endsWith(".patch") && name.length > 6 &&
        com.local.filemanager.data.FileOperations.isValidName(name)) { picking = true }
      if (picking) Destination(folder.path, { picking = false }) { path ->
        picking = false
        val batch = changes.filter { it in selected }
        work.run({
          val base = File(path)
          require(!base.startsWith(folder.resolve(".git")))
          check(folder.openRepo().use { it.export(data, batch) } == patch)
          saveText(app, base, name, patch)
        }) { saved = it }
      }
    }
  }
}
