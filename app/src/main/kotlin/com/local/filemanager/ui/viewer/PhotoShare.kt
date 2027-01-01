package com.local.filemanager.ui.viewer

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.data.FileSharing
import com.local.filemanager.data.formatSize
import com.local.filemanager.ui.browser.Choice
import com.local.filemanager.ui.theme.*
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

class PhotoCleanup(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    val id = runCatching { UUID.fromString(inputData.getString("album")) }.getOrNull()
      ?: return@withContext Result.failure()
    val folder = File(applicationContext.cacheDir, "photo-shares/$id")
    if (!folder.exists() || folder.deleteRecursively()) Result.success() else Result.retry()
  }
}

internal fun shareFolder(context: Context): File {
  val folder = File(context.cacheDir, "photo-shares/${UUID.randomUUID()}")
  val request = OneTimeWorkRequestBuilder<PhotoCleanup>().setInitialDelay(1, TimeUnit.DAYS)
    .setInputData(workDataOf("album" to folder.name)).build()
  WorkManager.getInstance(context).enqueue(request).result.get()
  check(folder.mkdirs())
  return folder
}

@Composable
internal fun PhotoShare(repo: FileRepository, entries: List<FileEntry>, recipe: Recipe, motion: Boolean, close: () -> Unit) {
  var number by remember { mutableStateOf("10") }
  var mb by remember { mutableStateOf(true) }
  var gps by remember { mutableStateOf(false) }
  var format by remember { mutableStateOf(if (recipe.format == Encoding.JPEG) Encoding.JPEG else Encoding.WebP) }
  var review by remember { mutableStateOf(false) }
  val bytes = (number.toLongOrNull() ?: 0L) * if (mb) 1_000_000L else 1000L
  val valid = bytes in 1000L..500_000_000L
  if (review) {
    ReviewShare(repo, entries, recipe.copy(format = format), bytes, gps, { review = false }, close)
    return
  }
  WindowPrompt(close, title = { Text(stringResource(R.string.share_limit)) }, text = {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(stringResource(R.string.selected_count, entries.size) + " · " + formatSize(entries.sumOf { it.sizeBytes }))
      if (motion) Text(stringResource(R.string.media_motion_hint), style = MaterialTheme.typography.bodySmall)
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (n in listOf(5, 10, 20, 25)) ScopeButton(mb && number == "$n", { mb = true; number = "$n" }, { Text("$n MB") })
      }
      EntryField(number, { if (it.length <= 6 && it.all(Char::isDigit)) number = it }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.share_limit)) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = !valid,
        suffix = { Text(if (mb) "MB" else "KB") },
        supportingText = { Text(if (mb) "1–500 MB" else "1–500000 KB") })
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ScopeButton(!mb, { mb = false }, { Text("KB") })
        ScopeButton(mb, { mb = true }, { Text("MB") })
        Spacer(Modifier.width(6.dp))
        for (codec in listOf(Encoding.JPEG, Encoding.WebP)) ScopeButton(format == codec, { format = codec }, { Text(codec.name) })
      }
      Choice(R.string.share_gps, gps) { gps = it }
      Text(stringResource(R.string.images_limit_hint), style = MaterialTheme.typography.bodySmall)
      if (!gps) Text(stringResource(R.string.images_private), style = MaterialTheme.typography.bodySmall)
      if (format == Encoding.JPEG) Text(stringResource(R.string.images_alpha), style = MaterialTheme.typography.bodySmall)
    }
  }, dismissButton = { PearlButton(close) { Text(stringResource(R.string.delete_cancel)) } },
    confirmButton = { ActionButton({ review = true }, enabled = valid) { Text(stringResource(R.string.sync_preview)) } })
}

@Composable
private fun ReviewShare(
  repo: FileRepository, entries: List<FileEntry>, recipe: Recipe, cap: Long, gps: Boolean,
  back: () -> Unit, close: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var sent by remember { mutableStateOf(false) }
  var sending by remember { mutableStateOf(false) }
  var attachments by remember { mutableStateOf<List<SharedPhoto>?>(null) }
  var error by remember { mutableIntStateOf(0) }
  var index by remember { mutableIntStateOf(0) }
  LaunchedEffect(Unit) {
    var pending: File? = null
    try {
      attachments = withContext(encoder) {
        val folder = shareFolder(repo.context)
        pending = folder
        recipe.attach(repo, entries, folder.canonicalFile, cap, gps) { index = it }
      }
      awaitCancellation()
    } catch (failure: Throwable) {
      error = failure.problem()
    } finally {
      if (!sent) withContext(Dispatchers.IO + NonCancellable) { pending?.deleteRecursively() }
    }
  }
  Dialog(back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    DialogBars()
    Surface(Modifier.fillMaxSize()) {
      Column(Modifier.fillMaxSize().ground().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        val items = attachments
        val total = items?.sumOf { it.copy.bytes }
        PhotoHeader(stringResource(R.string.share_limit), total?.let {
          val numbers = java.text.NumberFormat.getIntegerInstance()
          numbers.format(it) + " / " + numbers.format(cap) + " B"
        }, {
          PhotoKey(Icons.Rounded.Close, R.string.properties_close, back, header = true)
        }) {}
        if (items == null) {
          Spacer(Modifier.weight(1f))
          if (error == 0) {
            Spinner()
            Text(stringResource(R.string.review_position, index + 1, entries.size), Modifier.padding(12.dp))
          } else Text(stringResource(error), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
          PearlButton(back) { Text(stringResource(R.string.player_back)) }
          Spacer(Modifier.weight(1f))
        } else {
          val pager = rememberPagerState { items.size }
          val current = items[pager.currentPage]
          PhotoLayout(content = {
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
              val file = items[page].copy
              Preview(remember(file) { file.entry() }, null, active = pager.currentPage == page)
            }
          }, tools = {
            Text(current.copy.name + " · " + formatSize(current.copy.bytes), style = MaterialTheme.typography.labelLarge)
            Text(recipe.format.name + " · " + current.dimensions + " · " +
              stringResource(R.string.images_quality) + " " + current.quality + if (current.gps) " · GPS" else "",
              style = MaterialTheme.typography.bodySmall)
            if (items.size > 1) Pages(pager.currentPage, items.size, Modifier, compact = true) {
              scope.launch { pager.scrollToPage(it) }
            }
            ActionButton({
              sending = true
              scope.launch {
                val intent = withContext(Dispatchers.IO) {
                  if (items.all { it.copy.matches() } && items.sumOf { it.copy.bytes } <= cap)
                    FileSharing.buildShareIntent(context, items.map { File(it.copy.path) }) else null
                }
                if (intent != null && runCatching { context.startActivity(intent) }.isSuccess) {
                  sent = true
                  close()
                } else {
                  sending = false
                  Toast.makeText(context, R.string.share_failed, Toast.LENGTH_SHORT).show()
                }
              }
            }, Modifier.fillMaxWidth(), enabled = !sending) {
              Text(stringResource(R.string.action_share) + " · " + formatSize(checkNotNull(total)))
            }
          })
        }
      }
    }
  }
}
