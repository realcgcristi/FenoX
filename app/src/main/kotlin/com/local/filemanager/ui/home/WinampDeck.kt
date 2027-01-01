package com.local.filemanager.ui.home

import android.database.ContentObserver
import android.media.AudioManager
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.local.filemanager.R
import com.local.filemanager.data.formatDuration
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.playback.AudioPlaybackState
import com.local.filemanager.playback.Mixer
import com.local.filemanager.ui.player.EqualizerPanel
import com.local.filemanager.ui.theme.LocalMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal fun winampArt(name: String): Int? = when (name) {
  "audio", "music", "launcher", "disc", "headset", "home" -> R.drawable.winamp30_icon
  else -> lunaArt(name)
}

private val green = Color(0xff00ff08)

@Composable
internal fun WinampSprite(id: Int, x: Int, y: Int, width: Int, height: Int, modifier: Modifier) {
  val image = ImageBitmap.imageResource(id)
  val source = remember(image, x, y, width, height) {
    BitmapPainter(image, IntOffset(x, y), IntSize(width, height), FilterQuality.None)
  }
  Image(source, null, modifier, contentScale = ContentScale.FillBounds)
}

private const val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ\"@   " +
  "0123456789….:()-'!_+\\/[]^&%,=\$#ÅÖÄ?*"

private class Deck(val u: Dp) {
  fun at(x: Int, y: Int, w: Int, h: Int) = Modifier.offset(u * x, u * y).size(u * w, u * h)

  @Composable
  fun key(x: Int, y: Int, w: Int, h: Int, label: String, action: (() -> Unit)?,
          pad: Int = 0, content: (@Composable (Boolean) -> Unit)? = null) {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    Box(at(x, y - pad, w, h + 2 * pad).clickable(source, null, action != null,
      role = Role.Button) { action?.invoke() }.semantics { contentDescription = label },
      contentAlignment = Alignment.Center) {
      content?.invoke(down)
    }
  }

  @Composable
  fun label(text: String, x: Int, y: Int, width: Int, marquee: Boolean = false) {
    if (text.isEmpty()) return
    val font = with(LocalDensity.current) { (u * 7.5f).toSp() }
    val motion = marquee && LocalMotion.current
    val scroll = if (motion) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier
    val bitmap = text.length <= 384 && text.all { it in letters }
    Box(at(x, y, width, 11).clipToBounds(), contentAlignment = if (marquee) Alignment.CenterStart else Alignment.Center) {
      if (bitmap) {
        val sheet = ImageBitmap.imageResource(R.drawable.winamp30_text)
        Canvas(scroll.size(u * 5 * text.length, u * 6).semantics { contentDescription = text }) {
          val step = (u * 5).toPx()
          for ((i, char) in text.withIndex()) {
            if (char == ' ') continue
            val n = letters.indexOf(char)
            val left = (i * step).roundToInt()
            drawImage(sheet, IntOffset(n % 31 * 5, n / 31 * 6), IntSize(5, 6), IntOffset(left, 0),
              IntSize(((i + 1) * step).roundToInt() - left, size.height.roundToInt()), filterQuality = FilterQuality.None)
          }
        }
      } else BasicText(text, scroll,
        style = TextStyle(color = green, fontFamily = FontFamily.Monospace, fontSize = font, fontWeight = FontWeight.Bold,
          lineHeight = font), maxLines = 1)
    }
  }

  @Composable
  fun bar(x: Int, y: Int, w: Int, label: String, value: Float, change: ((Float) -> Unit)?,
          content: @Composable (Float, Boolean) -> Unit) {
    var moving by remember { mutableStateOf<Float?>(null) }
    val update by rememberUpdatedState(change)
    val adjust = if (change == null) Modifier else Modifier.pointerInput(Unit) {
      awaitEachGesture {
        val first = awaitFirstDown()
        first.consume()
        val travel = if (w == 248) 29 else 14
        val thumb = size.width * travel.toFloat() / w
        fun ratio(px: Float) = ((px - thumb / 2) / (size.width - thumb).coerceAtLeast(1f)).coerceIn(0f, 1f)
        moving = ratio(first.position.x)
        try {
          while (true) {
            val p = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
            if (p.isConsumed) break
            p.consume()
            val next = ratio(p.position.x)
            moving = next
            if (!p.pressed || w != 248) update?.invoke(next)
            if (!p.pressed) break
          }
        } finally {
          moving = null
        }
      }
    }.semantics {
      contentDescription = label
      setProgress { change(it.coerceIn(0f, 1f)); true }
    }.progressSemantics(value)
    Box(at(x, y - 2, w, 17).then(adjust), contentAlignment = Alignment.CenterStart) {
      content(moving ?: value, moving != null)
    }
  }
}

private data class Info(val bitrate: String = "", val rate: String = "", val channels: Int = 0)

@Composable
private fun info(uri: String?): Info {
  val context = LocalContext.current.applicationContext
  return key(uri) {
    val result by produceState(Info()) {
      if (uri == null) return@produceState
      val input = Uri.parse(uri)
      if (input.scheme != "file" && input.scheme != "android.resource") return@produceState
      value = withContext(Dispatchers.IO) {
        runCatching {
          val reader = MediaExtractor()
          try {
            reader.setDataSource(context, input, null)
            val audio = (0 until reader.trackCount).map(reader::getTrackFormat)
              .first { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            fun number(key: String) = if (audio.containsKey(key)) audio.getInteger(key) else 0
            fun thousands(key: String) = (number(key) / 1000).takeIf { it > 0 }?.toString().orEmpty()
            Info(thousands(MediaFormat.KEY_BIT_RATE), thousands(MediaFormat.KEY_SAMPLE_RATE),
              number(MediaFormat.KEY_CHANNEL_COUNT))
          } finally {
            reader.release()
          }
        }.getOrDefault(Info())
      }
    }
    result
  }
}

@Composable
private fun Deck.levels(state: AudioPlaybackState) {
  val context = LocalContext.current
  val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
  val stream = AudioManager.STREAM_MUSIC
  val max = remember(audio) { audio?.getStreamMaxVolume(stream)?.coerceAtLeast(1) ?: 1 }
  fun volume() = (audio?.getStreamVolume(stream) ?: 0).coerceIn(0, max)
  var level by remember(audio) { mutableIntStateOf(volume()) }
  DisposableEffect(context) {
    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
      override fun onChange(selfChange: Boolean) { level = volume() }
    }
    context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
    onDispose { context.contentResolver.unregisterContentObserver(observer) }
  }
  fun set(v: Float) {
    val next = (v * max).roundToInt()
    if (level != next) {
      runCatching { audio?.setStreamVolume(stream, next, 0) }
      level = volume()
    }
  }
  bar(107, 57, 68, stringResource(R.string.player_volume), level.toFloat() / max,
    if (audio?.isVolumeFixed == false) ::set else null) { v, down ->
    WinampSprite(R.drawable.winamp30_volume, 0, (v * 27).roundToInt() * 15, 68, 13, Modifier.size(u * 68, u * 13))
    WinampSprite(R.drawable.winamp30_volume, if (down) 0 else 15, 422, 14, 11,
      Modifier.offset(x = u * (54 * v)).size(u * 14, u * 11))
  }
  val rate = if (state.speed <= 1f) state.speed - .5f else state.speed / 2f
  bar(177, 57, 38, stringResource(R.string.audio_speed), rate.coerceIn(0f, 1f),
    if (state.adjustable) { v -> AudioPlayback.speed(((if (v <= .5f) v + .5f else v * 2f) * 20).roundToInt() / 20f) }
    else null) { v, down ->
    WinampSprite(R.drawable.winamp30_balance, 9, (kotlin.math.abs(v - .5f) * 54).roundToInt() * 15, 38, 13,
      Modifier.size(u * 38, u * 13))
    WinampSprite(R.drawable.winamp30_balance, if (down) 0 else 15, 422, 14, 11,
      Modifier.offset(x = u * (24 * v)).size(u * 14, u * 11))
  }
}

@Composable
private fun Deck.display(state: AudioPlaybackState, idle: String, remaining: Boolean, toggle: () -> Unit) {
  val total = state.durationMs.coerceAtLeast(0)
  val elapsed = state.positionMs.coerceAtLeast(0)
  val position = if (remaining && total > 0) (total - elapsed).coerceAtLeast(0) else elapsed
  val seconds = position / 1000
  val title = if (state.hasTrack) {
    val rate = if (state.speed != 1f) state.speed.toString() + "X  " else ""
    rate + listOfNotNull(state.artist, state.title).joinToString(" - ") + if (total > 0) "  (" + formatDuration(total) + ")" else ""
  } else idle
  val meta = info(state.queue.getOrNull(state.currentIndex)?.mediaId)
  label(title.uppercase(), 112, 24, 152, marquee = true)
  label(meta.bitrate.takeIf { it.length <= 3 }.orEmpty(), 109, 40, 18)
  label(meta.rate, 154, 40, 13)
  WinampSprite(R.drawable.winamp30_monoster, 0, if (meta.channels > 1) 0 else 12, 29, 12, at(239, 41, 29, 12))
  WinampSprite(R.drawable.winamp30_monoster, 29, if (meta.channels == 1) 0 else 12, 29, 12, at(210, 41, 29, 12))
  if (state.hasTrack) {
    val digits = if (seconds < 6000) seconds / 60 * 100 + seconds % 60 else seconds / 3600 * 100 + seconds / 60 % 60
    val text = digits.toString().padStart(4, '0').takeLast(4)
    for ((i, x) in listOf(48, 60, 78, 90).withIndex()) {
      WinampSprite(R.drawable.winamp30_numbers, text[i].digitToInt() * 9, 0, 9, 13, at(x, 26, 9, 13))
    }
    if (remaining && total > 0) Box(at(39, 32, 6, 1).background(green))
    WinampSprite(R.drawable.winamp30_playpaus, if (state.isPlaying) 0 else 9, 0, 9, 9, at(26, 28, 9, 9))
  }
  val progress = if (total == 0L) 0f else (elapsed.toFloat() / total).coerceIn(0f, 1f)
  val time = if (state.hasTrack) formatDuration(elapsed) + " / " + formatDuration(total) else ""
  key(16, 23, 86, 39, time, toggle.takeIf { total > 0 })
  val bands = remember { Brush.verticalGradient(listOf(Color.Red, Color.Yellow, green)) }
  Canvas(at(24, 43, 76, 16)) {
    val px = size.width / 76f
    for (i in 0 until 19) {
      val height = if (i < progress * 19) (i * .68f + 2f) * px else px
      drawRect(bands, androidx.compose.ui.geometry.Offset(4 * i * px, size.height - height),
        androidx.compose.ui.geometry.Size(3 * px, height))
    }
  }
  bar(16, 71, 248, stringResource(R.string.player_seek), progress,
    if (state.seekable && total > 0) { ratio -> AudioPlayback.seekTo((total * ratio.toDouble()).toLong()) } else null) { v, down ->
    WinampSprite(R.drawable.winamp30_posbar, 0, 0, 248, 10, Modifier.size(u * 248, u * 10))
    if (state.hasTrack) WinampSprite(R.drawable.winamp30_posbar, if (down) 278 else 248, 0, 29, 10,
      Modifier.offset(x = u * (219 * v)).size(u * 29, u * 10))
  }
}

@Composable
internal fun WinampDeck(
  state: AudioPlaybackState,
  idle: String,
  playlist: Boolean,
  play: () -> Unit,
  queue: () -> Unit,
  open: () -> Unit,
  menu: () -> Unit,
  close: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var eq by rememberSaveable { mutableStateOf(false) }
  val equalized by Mixer.enabled.collectAsStateWithLifecycle()
  var remaining by rememberSaveable { mutableStateOf(false) }
  var shade by rememberSaveable { mutableStateOf(false) }
  if (eq) EqualizerPanel { eq = false }
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(275f / if (shade) 28 else 116).clipToBounds()) {
      val d = remember(maxWidth) { Deck(maxWidth / 275) }
      with(d) {
        if (shade) {
          Box(Modifier.fillMaxSize().background(Color(0xff333349)), contentAlignment = Alignment.Center) {
            WinampSprite(R.drawable.winamp30_titlebar, 27, 29, 275, 13, Modifier.fillMaxWidth().height(u * 23))
          }
          key(0, 0, 275, 28, stringResource(R.string.preview_expand), { shade = false })
        } else {
          WinampSprite(R.drawable.winamp30_main, 0, 0, 275, 116, Modifier.fillMaxSize())
          WinampSprite(R.drawable.winamp30_titlebar, 27, 0, 275, 14, at(0, 0, 275, 14))
          key(0, 0, 32, 22, stringResource(R.string.menu), menu)
          key(32, 0, 222, 22, stringResource(R.string.preview_collapse), { shade = true })
          key(254, 0, 21, 22, stringResource(R.string.properties_close), close)
          display(state, idle, remaining) { remaining = !remaining }
          key(109, 22, 158, 30, stringResource(R.string.queue_title), queue)
          levels(state)
          key(219, 58, 23, 12, stringResource(R.string.sound_tools), { eq = true }, 3) { down ->
            WinampSprite(R.drawable.winamp30_shufrep, if (down) 46 else 0, if (equalized || eq) 73 else 61, 23, 12,
              Modifier.size(u * 23, u * 12))
          }
          key(242, 58, 23, 12, stringResource(R.string.queue_title), queue, 3) { down ->
            WinampSprite(R.drawable.winamp30_shufrep, if (down) 69 else 23, if (playlist) 73 else 61, 23, 12,
              Modifier.size(u * 23, u * 12))
          }
          fun stop() {
            if (state.isPlaying) AudioPlayback.togglePlayPause()
            if (state.seekable) AudioPlayback.seekTo(0L)
          }
          val actions = listOf(
            R.string.player_previous to AudioPlayback::skipPrevious.takeIf { state.hasTrack },
            R.string.player_play to if (!state.hasTrack) play else AudioPlayback::togglePlayPause.takeUnless { state.isPlaying },
            R.string.player_pause to AudioPlayback::togglePlayPause.takeIf { state.isPlaying },
            R.string.player_pause to ::stop.takeIf { state.hasTrack },
            R.string.player_next to AudioPlayback::skipNext.takeIf { state.hasNext },
            R.string.quick_open to open,
          )
          actions.forEachIndexed { index, (id, action) ->
            val w = if (index >= 4) 22 else 23
            val x = if (index == 5) 136 else 16 + 23 * index
            val h = if (index == 5) 16 else 18
            val caption = if (index == 3) stringResource(id) + " / 00:00" else stringResource(id)
            key(x, 88, w, 18, caption, action, 5) { down ->
              WinampSprite(R.drawable.winamp30_cbuttons, if (index == 5) 114 else 23 * index, if (down) h else 0,
                w, h, Modifier.size(u * w, u * h))
            }
          }
          val repeat = when (state.repeatMode) {
            Player.REPEAT_MODE_ONE -> R.string.player_repeat_one
            Player.REPEAT_MODE_ALL -> R.string.player_repeat_all
            else -> R.string.player_repeat_off
          }
          key(164, 89, 46, 15, stringResource(R.string.player_shuffle),
            AudioPlayback::toggleShuffle.takeIf { state.hasTrack }, 6) { down ->
            WinampSprite(R.drawable.winamp30_shufrep, 28, (if (state.shuffle) 30 else 0) + (if (down) 15 else 0),
              46, 15, Modifier.size(u * 46, u * 15))
          }
          key(210, 89, 28, 15, stringResource(repeat), AudioPlayback::cycleRepeat.takeIf { state.hasTrack }, 6) { down ->
            WinampSprite(R.drawable.winamp30_shufrep, 0, (if (state.repeatMode != Player.REPEAT_MODE_OFF) 30 else 0) +
              (if (down) 15 else 0), 28, 15, Modifier.size(u * 28, u * 15))
          }
          if (state.repeatMode == Player.REPEAT_MODE_ONE) label("1", 237, 91, 8)
          key(245, 84, 28, 29, stringResource(R.string.menu), menu)
        }
      }
    }
  }
}
