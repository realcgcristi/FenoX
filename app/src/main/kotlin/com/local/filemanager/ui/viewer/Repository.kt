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

private class ReadOnly : FS_POSIX() {
  override fun newInstance() = ReadOnly()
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
  return FileRepositoryBuilder().setFS(ReadOnly()).setGitDir(git).setWorkTree(this)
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
private class Listing(val branch: String, val changes: List<Delta>, val history: List<Revision>, val message: String)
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
  return Listing(branch, changes, entries, message)
}

private fun LocalRepo.patch(change: Delta, id: String?): List<String>? {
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
    output.toString("UTF-8").lines()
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
  val subtitle = listOf("Git", branch, stringResource(R.string.drive_read_only)).filter { it.isNotBlank() }.joinToString(" · ")
  Inspect(current?.name ?: id?.take(12) ?: folder.name, subtitle, ::back, { revision++ }) {
    if (current != null) {
      val patch = repoData(folder, revision, current, id) { patch(current, id) }
      if (patch?.isSuccess == true && patch.getOrNull() == null) {
        Text(stringResource(R.string.git_diff_limit), Modifier.padding(12.dp))
      } else Inspection(patch?.map { it.orEmpty() }) { lines -> Patch(lines) }
      return@Inspect
    }
    if (id == null) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
      ScopeButton(!history, { history = false }, { Text(stringResource(R.string.git_status)) })
      ScopeButton(history, { history = true }, { Text(stringResource(R.string.git_log)) })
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
