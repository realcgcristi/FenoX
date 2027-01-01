package com.local.filemanager.ui.theme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.SystemClock
import android.view.View
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoundEffect
import androidx.compose.ui.platform.SoundEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.AudioAttributes as MediaAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.local.filemanager.R
import com.local.filemanager.data.Style
import kotlinx.coroutines.flow.drop

internal val LocalSounds = staticCompositionLocalOf<Sounds?> { null }

private object Silent : SoundEffect {
  override fun playClickSound() = Unit
}

internal class Sounds(private val view: View) : SoundEffect {
  private val audio = view.context.getSystemService(AudioManager::class.java)
  private lateinit var pool: SoundPool
  private var tap = 0
  private var enter = 0
  private var exit = 0
  private var page = 0
  private var scroll = 0
  private var start = 0
  private var edit = 0
  private var done = 0
  private var hover = 0
  private var bubble = 0
  private var gain = 1f
  private var last = 0L
  private val click = Runnable { play(tap) }

  fun load(style: Style) {
    val attributes = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
      .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    pool = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(attributes).build()
    fun sample(id: Int) = pool.load(view.context, id, 1)
    when (style) {
      Style.Win98 -> {
        tap = sample(R.raw.w98_31_tap)
        enter = sample(R.raw.w98_31_open)
        exit = sample(R.raw.w98_31_back)
        page = tap
        scroll = tap
      }
      Style.Switch -> {
        tap = sample(R.raw.switch31_tap)
        enter = sample(R.raw.switch31_open)
        exit = sample(R.raw.switch31_back)
        page = tap
        scroll = tap
      }
      Style.Ps4 -> {
        tap = sample(R.raw.ps431_tap)
        enter = sample(R.raw.ps431_open)
        exit = sample(R.raw.ps431_back)
        page = tap
        scroll = tap
      }
      Style.Unity -> {
        tap = sample(R.raw.unity_31_tap)
        enter = sample(R.raw.unity_31_open)
        exit = sample(R.raw.unity_31_back)
        page = tap
        scroll = tap
      }
      Style.Luna -> {
        tap = sample(R.raw.luna30_tap)
        enter = sample(R.raw.luna30_open)
        exit = sample(R.raw.luna30_back)
        page = tap
      }
      Style.Win11 -> {
        tap = sample(R.raw.win30_tap)
        enter = sample(R.raw.win30_open)
        exit = sample(R.raw.win30_back)
        page = tap
      }
      Style.Ipod, Style.Ios6 -> {
        scroll = sample(R.raw.ios30_tap)
        tap = sample(R.raw.ios30_tap)
        enter = sample(R.raw.ios30_open)
        exit = sample(R.raw.ios30_back)
        page = tap
      }
      Style.Platinum -> {
        tap = sample(R.raw.platinum30_tap)
        enter = sample(R.raw.platinum30_open)
        exit = sample(R.raw.platinum30_back)
        scroll = sample(R.raw.platinum30_scroll)
        page = scroll
      }
      Style.Xbox -> {
        tap = sample(R.raw.xbox30_tap)
        enter = sample(R.raw.xbox30_open)
        exit = sample(R.raw.xbox30_back)
        scroll = sample(R.raw.xbox30_scroll)
        page = scroll
      }
      Style.Ps2 -> {
        tap = sample(R.raw.ps230_tap)
        enter = sample(R.raw.ps230_open)
        exit = sample(R.raw.ps230_back)
        page = tap
      }
      Style.Walkman -> {
        tap = sample(R.raw.walk30_tap)
        enter = sample(R.raw.walk30_open)
        exit = sample(R.raw.walk30_back)
      }
      Style.TouchWiz -> {
        tap = sample(R.raw.touch30_tap)
        enter = sample(R.raw.touch30_open)
        exit = tap
      }
      Style.Holo -> {
        tap = sample(R.raw.holo30_tap)
        enter = tap
        exit = tap
      }
      Style.Sense -> {
        gain = 1.8f
        tap = sample(R.raw.sense30_tap)
        enter = sample(R.raw.sense30_open)
        scroll = sample(R.raw.sense30_scroll)
        page = scroll
        exit = tap
      }
      Style.Vita -> {
        tap = sample(R.raw.vita_tap)
        enter = sample(R.raw.vita_open)
        exit = sample(R.raw.vita_back)
        page = sample(R.raw.vita_swipe)
        bubble = tap
        edit = sample(R.raw.vita_edit)
        done = sample(R.raw.vita_done)
      }
      Style.ThreeDS -> {
        tap = sample(R.raw.ds_touch)
        page = sample(R.raw.ds_tap)
        scroll = sample(R.raw.ds_scroll)
        start = sample(R.raw.ds_start)
        enter = sample(R.raw.ds_open)
        exit = sample(R.raw.ds_back)
      }
      Style.Wii -> {
        tap = sample(R.raw.wii_tap)
        enter = sample(R.raw.wii_open)
        exit = sample(R.raw.wii_back)
        page = sample(R.raw.wii_page)
        hover = sample(R.raw.wii_hover)
      }
      Style.Blades -> {
        tap = sample(R.raw.blade28_select)
        enter = sample(R.raw.blade28_open)
        exit = sample(R.raw.blade28_back)
        page = sample(R.raw.blade28_page)
        hover = sample(R.raw.blade28_hover)
        scroll = hover
      }
      Style.Palm -> {
        tap = sample(R.raw.palm28_panel)
        enter = sample(R.raw.palm28_tap)
        exit = tap
        page = tap
        edit = tap
        done = enter
      }
      Style.Xmb -> {
        tap = sample(R.raw.xmb_move)
        enter = sample(R.raw.xmb_open)
        exit = sample(R.raw.xmb_back)
      }
      Style.Metro -> {
        tap = sample(R.raw.metro_tap)
        enter = sample(R.raw.metro_open)
        exit = enter
      }
      Style.Aero -> {
        tap = sample(R.raw.aero_tap)
        enter = sample(R.raw.aero_open)
        exit = enter
      }
      else -> Unit
    }
  }

  fun release() {
    view.removeCallbacks(click)
    pool.release()
  }

  private fun play(id: Int) {
    view.removeCallbacks(click)
    val now = SystemClock.uptimeMillis()
    if (id == 0 || now - last < 55 || audio?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
    last = now
    val volume = (if (id == tap) .33f else .50f) * gain
    pool.play(id, volume, volume, 1, 0, 1f)
  }

  // give a route change the first chance to play its own sound
  override fun playClickSound() {
    view.removeCallbacks(click)
    view.postDelayed(click, 32)
  }

  fun move() = play(if (page == 0) tap else page)
  fun scroll() = play(scroll)
  fun hover() = play(hover)
  fun edit(active: Boolean) = play(if (active) edit else done)
  fun preview(closed: Boolean) = play(if (closed) exit else if (bubble != 0) bubble else enter)
  fun open(back: Boolean = false, home: Boolean = false) = play(if (back) exit else if (home && start != 0) start else enter)
}

@Composable
internal fun InterfaceSounds(style: Style, enabled: Boolean, content: @Composable () -> Unit) {
  val view = LocalView.current
  val custom = style == Style.Xmb || style == Style.Metro || style == Style.Aero || style.console
  val system = style == Style.Next || style == Style.Newton || style == Style.S60 || style == Style.Mobile65 || style == Style.Beos
  val player = remember(view, style, enabled) { if (custom && enabled && !system) Sounds(view) else null }
  DisposableEffect(player) {
    player?.load(style)
    onDispose { player?.release() }
  }
  val click = if (!custom || system && enabled) LocalSoundEffect.current else player ?: Silent
  CompositionLocalProvider(LocalSounds provides player, LocalSoundEffect provides click, content = content)
}

@Composable
internal fun MenuMusic(style: Style, active: Boolean, homebrew: Boolean) {
  val tracks = remember(style, homebrew) {
    when (style) {
      Style.Vita -> listOf(R.raw.vita_intro, R.raw.vita_music)
      Style.ThreeDS -> listOf(R.raw.ds_intro, R.raw.ds_music)
      Style.Wii -> if (homebrew) listOf(R.raw.hbc_intro, R.raw.hbc_music) else listOf(R.raw.wii_intro, R.raw.wii_music)
      else -> emptyList()
    }
  }
  if (tracks.isEmpty()) return
  var playing by rememberSaveable { mutableIntStateOf(tracks.first()) }
  var wiiItem by rememberSaveable { mutableIntStateOf(0) }
  var wiiPosition by rememberSaveable { mutableLongStateOf(0L) }
  var item by rememberSaveable { mutableIntStateOf(0) }
  var position by rememberSaveable { mutableLongStateOf(0L) }
  if (!active) return
  val context = LocalContext.current.applicationContext
  val audio = remember(context) { context.getSystemService(AudioManager::class.java) } ?: return
  var player by remember { mutableStateOf<ExoPlayer?>(null) }
  LifecycleResumeEffect(audio) {
    fun stop() {
      val current = player ?: return
      player = null
      item = current.currentMediaItemIndex
      position = current.currentPosition
      current.release()
    }
    fun start() {
      if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return stop()
      if (player != null || audio.isMusicActive || audio.mode != AudioManager.MODE_NORMAL) return
      val attributes = MediaAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
      val music = ExoPlayer.Builder(context).setAudioAttributes(attributes, true)
        .setHandleAudioBecomingNoisy(true).build()
      music.volume = .26f
      music.addListener(object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
          if (music.currentMediaItemIndex == 1) music.repeatMode = Player.REPEAT_MODE_ONE
        }
      })
      player = music
    }
    val receiver = object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) = start()
    }
    ContextCompat.registerReceiver(context, receiver, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION),
      ContextCompat.RECEIVER_NOT_EXPORTED)
    start()
    onPauseOrDispose {
      context.unregisterReceiver(receiver)
      stop()
    }
  }
  val music = player ?: return
  LaunchedEffect(music, tracks) {
    val fresh = music.mediaItemCount == 0
    if (playing != tracks.first()) {
      if (playing == R.raw.wii_intro && homebrew) {
        wiiItem = if (fresh) item else music.currentMediaItemIndex
        wiiPosition = if (fresh) position else music.currentPosition
      }
      val returning = playing == R.raw.hbc_intro && tracks.first() == R.raw.wii_intro
      item = if (returning) wiiItem else 0
      position = if (returning) wiiPosition else 0L
      playing = tracks.first()
    }
    music.repeatMode = if (item == 1) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    music.setMediaItems(tracks.map { MediaItem.fromUri("android.resource://${context.packageName}/$it") }, item, position)
    music.prepare()
    if (fresh) music.play()
  }
}

@Composable
internal fun gate(key: String?) {
  val sounds = LocalSounds.current ?: return
  var previous by remember(sounds) { mutableStateOf(key) }
  LaunchedEffect(key, sounds) {
    if (previous != key) sounds.preview(closed = key == null)
    previous = key
  }
}

@Composable
internal fun ticks(position: () -> Any) {
  val sounds = LocalSounds.current ?: return
  val current by rememberUpdatedState(position)
  LaunchedEffect(sounds) {
    snapshotFlow { current() }.drop(1).collect { sounds.move() }
  }
}
