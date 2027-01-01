package com.local.filemanager

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.playback.AudioTrack
import com.local.filemanager.playback.audioTitleFromFileName
import com.local.filemanager.playback.playlist
import com.local.filemanager.transfer.Attachment
import com.local.filemanager.ui.player.AudioPlayerScreen
import com.local.filemanager.ui.player.VideoPlayerScreen
import com.local.filemanager.ui.player.VideoPlayerViewModel
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.Spinner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun FenoXActivity.granted(): Uri {
  require(intent.action == Intent.ACTION_VIEW)
  val uri = requireNotNull(intent.data)
  val authority = requireNotNull(uri.authority)
  require(uri.scheme == "content" && '@' !in authority && !authority.startsWith("$packageName."))
  val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
  require(intent.flags and read != 0 && checkUriPermission(uri, Process.myPid(), Process.myUid(), read) == PackageManager.PERMISSION_GRANTED)
  return uri
}

class MediaActivity : FenoXActivity() {
  private var restored = false

  override fun onCreate(savedInstanceState: Bundle?) {
    restored = savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
    super.onCreate(savedInstanceState)
  }

  private fun load(): Pair<Attachment, Boolean> {
    val uri = granted()
    val mime = (contentResolver.getType(uri)?.takeUnless { it == "application/octet-stream" } ?: intent.type)
      ?.substringBefore(';')?.lowercase()
    require(mime != null && (mime.startsWith("audio/") || mime.startsWith("video/")))
    val file = attachment(uri)
    require(!playlist(file.name) && "mpegurl" !in mime)
    return file to mime.startsWith("video/")
  }

  @Composable
  override fun Content(settings: SettingsStore) {
    val result by produceState<Pair<Attachment, Boolean>?>(null) {
      try {
        value = withContext(Dispatchers.IO) { load() }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        Toast.makeText(this@MediaActivity, R.string.viewer_failed, Toast.LENGTH_LONG).show()
        finish()
      }
    }
    val media = result
    if (media == null) {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
      return
    }
    val (file, video) = media
    val uri = file.uri.toString()
    if (video) {
      val model = viewModel { VideoPlayerViewModel(applicationContext, uri, file.name, attachment = true) }
      VideoPlayerScreen(model, ::finish, autoplay = !restored)
      return
    }
    val title = audioTitleFromFileName(file.name)
    val state by AudioPlayback.state.collectAsStateWithLifecycle()
    var start by remember { mutableStateOf(!restored) }
    if (start || state.queue.getOrNull(state.currentIndex)?.mediaId == uri) {
      LaunchedEffect(Unit) {
        if (start) AudioPlayback.playQueue(listOf(AudioTrack(uri, title, attachment = true)), 0)
      }
      AudioPlayerScreen(::finish)
    } else {
      Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 3,
          textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
        ActionButton({ start = true }) { Text(stringResource(R.string.player_play)) }
      }
    }
  }
}
