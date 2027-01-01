package com.local.filemanager.ui.viewer

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.Keep
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.*
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.*
import kotlin.coroutines.resume

@Keep
class ReceiverOptions : OptionsProvider {
  override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
    .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
    .setEnableReconnectionService(false).setResumeSavedSession(false).build()

  override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

private data class Target(val name: String, val route: MediaRouter.RouteInfo? = null, val dlna: Dlna? = null)

private suspend fun MediaRouter.RouteInfo.connect(context: CastContext): CastSession {
  if (!isSelected) select()
  repeat(100) {
    val session = context.sessionManager.currentCastSession
    if (isSelected && session?.isConnected == true && session.remoteMediaClient != null) return session
    delay(200)
  }
  error("cast")
}

private suspend fun CastSession.load(item: FileEntry, source: LocalStream) {
  val client = checkNotNull(remoteMediaClient)
  val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_GENERIC).apply {
    putString(MediaMetadata.KEY_TITLE, item.name)
  }
  val info = MediaInfo.Builder(source.url)
    .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED).setContentType(source.mime).setMetadata(metadata).build()
  val request = MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).build()
  val ok = suspendCancellableCoroutine<Boolean> { result ->
    client.load(request).setResultCallback { result.resume(it.status.isSuccess) }
  }
  check(ok)
}

private suspend fun Target.play(
  app: Context, item: FileEntry, context: CastContext?, ready: ((suspend (Boolean) -> Unit) -> Unit),
) = coroutineScope {
  val session = route?.connect(checkNotNull(context))
  val peer = checkNotNull(dlna?.address ?: session?.castDevice?.inetAddress)
  val network = app.homeNetwork()
  var stream: LocalStream? = null
  var loaded = false
  try {
    withContext(Dispatchers.IO) { stream = LocalStream(app, item, network, peer) }
    val serving = checkNotNull(stream)
    launch(Dispatchers.IO) { serving.listen() }
    if (session != null) withTimeout(30000) { session.load(item, serving) }
    else withContext(Dispatchers.IO) { checkNotNull(dlna).start(serving, item.name) }
    loaded = true
    ready { play ->
      if (session == null) withContext(Dispatchers.IO) { checkNotNull(dlna).play(play) }
      else {
        val client = checkNotNull(session.remoteMediaClient)
        require(client.mediaInfo?.contentId == serving.url)
        if (play) client.play() else client.pause()
      }
    }
    repeat(8 * 60 * 12) {
      delay(5000)
      if (app.homeNetwork() != network) error("network changed")
      if (session != null && (!session.isConnected || session.remoteMediaClient?.mediaInfo?.contentId != serving.url)) error("cast ended")
    }
  } finally {
    val serving = stream
    serving?.close()
    if (loaded && serving != null) withContext(NonCancellable) {
      if (dlna != null) withContext(Dispatchers.IO) { runCatching { dlna.stop(serving.url) } }
      else if (session?.remoteMediaClient?.mediaInfo?.contentId == serving.url) context?.sessionManager?.endCurrentSession(true)
    }
  }
}

@Composable
internal fun Receiver(item: FileEntry, close: () -> Unit) {
  val app = LocalContext.current.applicationContext
  if (Build.VERSION.SDK_INT >= 37) {
    val permission = Manifest.permission.ACCESS_LOCAL_NETWORK
    var granted by remember { mutableStateOf(app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) }
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    if (!granted) {
      BrowserSheet(stringResource(R.string.studio_cast), close) {
        Run(R.string.remote_local) { grant.launch(permission) }
      }
      return
    }
  }
  var generation by remember { mutableIntStateOf(0) }
  var context by remember { mutableStateOf<CastContext?>(null) }
  var routes by remember { mutableStateOf(emptyList<Target>()) }
  var renderers by remember { mutableStateOf(emptyList<Target>()) }
  var current by remember { mutableStateOf<Target?>(null) }
  var searching by remember { mutableStateOf(true) }
  var failed by remember { mutableStateOf(false) }
  var controls by remember { mutableStateOf<(suspend (Boolean) -> Unit)?>(null) }
  val scope = rememberCoroutineScope()
  LaunchedEffect(generation) {
    try { context = CastContext.getSharedInstance(app, Dispatchers.IO.asExecutor()).result32() }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { context = null }
  }
  val cast = context
  if (cast != null && current == null) DisposableEffect(cast) {
    val router = MediaRouter.getInstance(app)
    val selector = cast.mergedSelector ?: androidx.mediarouter.media.MediaRouteSelector.Builder().addControlCategory(
      CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
    ).build()
    fun update() {
      routes = router.routes.filter { it.isEnabled && !it.isDefault && it.matchesSelector(selector) }
        .map { Target(it.name.toString(), it) }
    }
    val callback = object : MediaRouter.Callback() {
      override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = update()
      override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = update()
      override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = update()
    }
    router.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
    update()
    onDispose { router.removeCallback(callback) }
  }
  LaunchedEffect(generation, current == null) {
    if (current != null) return@LaunchedEffect
    searching = true
    try {
      renderers = app.homeNetwork().receivers().map { Target(it.name, dlna = it) }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { renderers = emptyList() }
    searching = false
  }
  val target = current
  LaunchedEffect(target) {
    controls = null
    if (target != null) {
      failed = false
      try { target.play(app, item, cast) { controls = it } }
      catch (_: TimeoutCancellationException) { failed = true }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { failed = true }
      current = null
    }
  }
  BrowserSheet(stringResource(R.string.studio_cast), close) {
    Detail(item.name)
    if (failed) Detail(stringResource(R.string.remote_unreachable))
    if (target == null) {
      Detail(stringResource(R.string.studio_receiver))
      if (searching) LoadingBar(Modifier.fillMaxWidth())
      else if (routes.isEmpty() && renderers.isEmpty()) Detail(stringResource(R.string.search_no_match))
      for (device in routes + renderers) {
        BorderButton({ current = device }, Modifier.fillMaxWidth()) {
          Text(device.name + if (device.dlna == null) " · Chromecast" else " · DLNA")
        }
      }
      Run(R.string.refresh, !searching) { generation++; failed = false }
    } else {
      Detail(target.name)
      val play = controls
      if (play == null) LoadingBar(Modifier.fillMaxWidth())
      else Row(Modifier.fillMaxWidth()) {
        for (resume in listOf(true, false)) PearlButton({
          scope.launch {
            try { play(resume) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
          }
        }, Modifier.weight(1f)) { Text(stringResource(if (resume) R.string.player_play else R.string.player_pause)) }
      }
      Run(R.string.remote_disconnect, true) { current = null }
    }
    PearlButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
}
