package com.local.filemanager.ui.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.os.Build
import android.util.Rational
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.provider.Settings
import android.view.TextureView
import android.view.WindowManager
import android.widget.Toast
import com.local.filemanager.ui.theme.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ZoomOutMap
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import com.local.filemanager.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import com.local.filemanager.ui.theme.Meter as LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.formatDuration
import com.local.filemanager.ui.icons.BackArrowGlyph
import com.local.filemanager.ui.icons.label
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.LocalMotion
import com.local.filemanager.data.Style
import com.local.filemanager.ui.theme.AeroOrb
import com.local.filemanager.ui.theme.Signal
import com.local.filemanager.ui.theme.Symbol
import com.local.filemanager.ui.theme.crystal
import java.text.NumberFormat
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class DragSide { None, Brightness, Volume }

private data class DragHint(val kind: DragSide, val value: Float)

/** Double-tap feedback, shown on the side of the screen that was tapped. */
private data class SeekHint(val forward: Boolean, val text: String)

private enum class VideoPanel { Tracks, Speed, Chapters, Moments }

/**
 * Built-in video player: full-screen playback with an auto-hiding HUD,
 * double-tap ±10s, vertical swipe for brightness (left half) / volume (right half)
 * and a rotate button.
 */
@Composable
fun VideoPlayerScreen(
  viewModel: VideoPlayerViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  autoplay: Boolean = true,
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val activity = remember(context) { context.findActivity() }
  val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
  val canFloat = remember(activity) {
    Build.VERSION.SDK_INT >= 26 && activity is ComponentActivity &&
      context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
  }
  var floating by remember(activity) { mutableStateOf(activity?.isInPictureInPictureMode == true) }
  var opened by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(viewModel) {
    viewModel.start(autoplay && !opened)
    opened = true
  }
  DisposableEffect(activity) {
    val host = activity as? ComponentActivity
    val observer = Consumer<PictureInPictureModeChangedInfo> { floating = it.isInPictureInPictureMode }
    host?.addOnPictureInPictureModeChangedListener(observer)
    onDispose { host?.removeOnPictureInPictureModeChangedListener(observer) }
  }

  // HUD visibility: any interaction re-arms the auto-hide timer.
  var hudVisible by remember { mutableStateOf(true) }
  var interaction by remember { mutableIntStateOf(0) }
  var panel by rememberSaveable { mutableStateOf<VideoPanel?>(null) }
  val tracks by viewModel.tracks.state.collectAsStateWithLifecycle()
  val cues by viewModel.tracks.cues.collectAsStateWithLifecycle()
  val secondary by viewModel.tracks.second.collectAsStateWithLifecycle()
  val caption = remember(cues, secondary) { (secondary + cues).mapNotNull { it.text }.joinToString("\n") }
  var captionSize by rememberSaveable { mutableIntStateOf(viewModel.memory.size) }
  var resume by rememberSaveable { mutableStateOf(false) }
  var second by rememberSaveable { mutableStateOf(false) }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) viewModel.tracks.open(uri, secondary = second)
    second = false
    if (resume) viewModel.resume()
    resume = false
  }
  var fill by rememberSaveable { mutableStateOf(false) }
  var locked by rememberSaveable { mutableStateOf(false) }
  val glass = LocalGlass.current
  val style = playerStyle()
  val xmb = style == Style.Xmb
  val aqua = style == Style.Aqua
  val deck = style?.takeIf { it.deck }
  val motion = LocalMotion.current

  // Seek-bar scrubbing; non-null while the thumb is being dragged (0..1).
  var scrubFraction by remember { mutableStateOf<Float?>(null) }
  val scrubbing = scrubFraction != null

  // Transient overlays for double-tap seek and swipe brightness/volume.
  var seekHint by remember { mutableStateOf<SeekHint?>(null) }
  var dragHint by remember { mutableStateOf<DragHint?>(null) }

  var brightness by remember { mutableFloatStateOf(readInitialBrightness(activity)) }
  var dragSide by remember { mutableStateOf(DragSide.None) }

  fun touch() {
    interaction++
  }

  fun unlock() {
    locked = false
    hudVisible = true
    touch()
  }

  BackHandler(enabled = locked) { unlock() }

  fun jump(forward: Boolean) {
    if (locked) return
    if (!viewModel.state.value.seekable) return
    touch()
    viewModel.seekBy(if (forward) 10_000L else -10_000L)
    if (!hudVisible) seekHint = SeekHint(forward, if (forward) "+10s" else "−10s")
  }

  if (style == Style.Ipod) com.local.filemanager.ui.home.IpodControls(
    turn = { if (!locked && state.seekable) { hudVisible = true; touch(); viewModel.seekBy(it * 5_000L) } },
    click = { if (locked) unlock() else { hudVisible = !hudVisible; touch() } },
    play = {
      if (!locked) {
        touch()
        if (state.hasEnded) viewModel.replay() else viewModel.togglePlayPause()
      }
    },
    previous = { jump(false) }, next = { jump(true) },
  )
  val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
    originalTimeoutMillis = 3500L,
    containsIcons = true,
    containsText = true,
    containsControls = true,
  ) ?: 3500L
  LaunchedEffect(hudVisible, interaction, state.isPlaying, scrubbing, panel, timeout) {
    if (hudVisible && state.isPlaying && !scrubbing && panel == null) {
      delay(timeout)
      hudVisible = false
    }
  }

  // Always show the HUD when playback ends or fails.
  LaunchedEffect(state.hasEnded, state.error) {
    if (state.hasEnded || state.error) unlock()
  }

  LaunchedEffect(seekHint, interaction) {
    if (seekHint != null) {
      delay(650L)
      seekHint = null
    }
  }

  LaunchedEffect(dragHint) {
    if (dragHint != null) {
      delay(900L)
      dragHint = null
    }
  }

  // Immersive playback: hide system bars, keep the screen on, and restore everything on exit.
  DisposableEffect(activity) {
    val window = activity?.window
    var controller: WindowInsetsControllerCompat? = null
    if (window != null) {
      window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      if (style != Style.Ipod) controller = WindowCompat.getInsetsController(window, window.decorView).also { c ->
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
      }
    }
    onDispose {
      if (window != null) {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        controller?.show(WindowInsetsCompat.Type.systemBars())
        window.attributes = window.attributes.apply {
          screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      }
    }
  }

  LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.pause() }

  Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
      val aspect = state.videoAspect
      val containerAspect = if (maxHeight > 0.dp && maxWidth > 0.dp) maxWidth / maxHeight else aspect
      val scale = if (fill) maxOf(aspect / containerAspect, containerAspect / aspect) else 1f
      val surfaceModifier = if (aspect >= containerAspect) {
        Modifier.fillMaxWidth().aspectRatio(aspect)
      } else {
        Modifier.fillMaxHeight().aspectRatio(aspect)
      }
      AndroidView(
        factory = { ctx ->
          TextureView(ctx).apply {
            // Do NOT set a background color on the video view (and use TextureView
            // so video renders inside Compose's layer without SurfaceView hole-punch glitches).
            viewModel.attachSurface(this)
          }
        },
        onRelease = { view -> viewModel.detachSurface(view) },
        modifier = surfaceModifier.graphicsLayer(scaleX = scale, scaleY = scale),
      )
      val wide = maxWidth >= (if (deck != null) 660.dp else 600.dp)
      AnimatedVisibility(
        visible = hudVisible && !locked && !aqua && !floating,
        enter = if (motion) fadeIn() else EnterTransition.None,
        exit = if (locked || floating || !motion) ExitTransition.None else fadeOut(),
        modifier = Modifier.matchParentSize(),
      ) {
        val scrim = Color.Black.copy(alpha = if (glass) 0.20f else 0.76f)
        Box(Modifier.fillMaxSize()) {
          Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(104.dp)
              .background(Brush.verticalGradient(0.55f to scrim, 1f to Color.Transparent)),
          )
          Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (wide) 140.dp else 190.dp)
              .background(Brush.verticalGradient(0f to Color.Transparent, 0.55f to scrim)),
          )
        }
      }
      if (!state.error && tracks.enabled) {
        val controls = when {
          !hudVisible || locked || floating -> 0.dp
          deck != null -> if (wide) 72.dp else if (maxWidth >= 460.dp) 120.dp else 168.dp
          aqua -> if (wide) 138.dp else 186.dp
          style != null && !wide && maxHeight >= 520.dp -> 210.dp
          style != null && wide && maxHeight >= 340.dp -> 142.dp
          wide -> 60.dp
          else -> 116.dp
        }
        val letterbox = if (fill) 0.dp else (maxHeight - maxWidth / aspect) / 2f
        val size = if (floating) captionSize.coerceAtMost(14) else captionSize
        val area = Modifier.matchParentSize().displayCutoutPadding().padding(bottom = maxOf(controls, letterbox - 60.dp))
        if (tracks.secondary == null || !tracks.primary) {
          Captions(if (tracks.primary) cues else secondary, size, area)
        } else androidx.compose.foundation.layout.Column(area) {
          Captions(secondary, size, Modifier.fillMaxWidth().weight(1f))
          Captions(cues, size, Modifier.fillMaxWidth().weight(1f))
        }
      }
    }

    if (floating) return@Box

    // Gesture layer: single tap toggles HUD, double tap seeks ±10s,
    // vertical swipe adjusts brightness (left half) or volume (right half).
    Box(
      modifier = Modifier
        .fillMaxSize()
        .label(R.string.player_video_title)
        .semantics {
          if (tracks.enabled && caption.isNotBlank()) text = AnnotatedString(caption)
          onClick {
            hudVisible = !hudVisible
            true
          }
        }
        .pointerInput(locked) {
          detectTapGestures(
            onTap = {
              hudVisible = !hudVisible
              if (hudVisible) interaction++
            },
            onDoubleTap = if (locked) null else ({ offset -> jump(offset.x >= size.width / 2f) }),
          )
        }
        .pointerInput(locked) {
          if (locked) return@pointerInput
          detectVerticalDragGestures(
            onDragStart = { offset ->
              dragSide = if (offset.x < size.width / 2f) DragSide.Brightness else DragSide.Volume
              if (hudVisible) interaction++
            },
            onDragEnd = { dragSide = DragSide.None },
            onDragCancel = { dragSide = DragSide.None },
          ) { change, dragAmount ->
            change.consume()
            val span = size.height.coerceAtLeast(1) * 0.65f
            val delta = -dragAmount / span
            when (dragSide) {
              DragSide.Brightness -> {
                brightness = (brightness + delta).coerceIn(0.01f, 1f)
                activity?.window?.let { window ->
                  window.attributes = window.attributes.apply { screenBrightness = brightness }
                }
                dragHint = DragHint(DragSide.Brightness, brightness)
              }
              DragSide.Volume -> {
                dragHint = DragHint(DragSide.Volume, viewModel.adjust(delta))
              }
              DragSide.None -> Unit
            }
          }
        },
    )

    // Buffering indicator.
    if (state.isBuffering && !state.error && !hudVisible) {
      CircularProgressIndicator(
        color = Color.White,
        strokeWidth = 3.dp,
        modifier = Modifier.align(Alignment.Center).size(46.dp),
      )
    }

    // Double-tap seek feedback, anchored on the tapped side so it never
    // covers the center play button.
    seekHint?.let { hint ->
      Box(
        modifier = Modifier
          .align(if (hint.forward) Alignment.CenterEnd else Alignment.CenterStart)
          .padding(horizontal = 64.dp),
        contentAlignment = Alignment.Center,
      ) {
        Box(
          modifier = Modifier
            .plate()
            .padding(horizontal = 22.dp, vertical = 12.dp),
        ) {
          Text(
            text = hint.text,
            color = Color.White,
            style = MaterialTheme.typography.titleLarge,
          )
        }
      }
    }

    // Playback failure message.
    if (state.error) {
      Column(
        modifier = Modifier
          .align(Alignment.Center)
          .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = stringResource(if (viewModel.streaming) R.string.nas_error else R.string.player_video_error),
          color = Color.White,
          style = MaterialTheme.typography.titleLarge,
          textAlign = TextAlign.Center,
        )
        if (viewModel.streaming) {
          TextButton(onClick = viewModel::retry, modifier = Modifier.plate()) {
            Text(stringResource(R.string.folder_retry), color = Color.White)
          }
        }
        state.errorDetail?.let { detail ->
          Spacer(Modifier.height(8.dp))
          Text(
            text = detail,
            color = Color.White.copy(alpha = 0.65f),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    AnimatedVisibility(
      visible = locked && hudVisible,
      enter = if (motion) fadeIn() else EnterTransition.None,
      exit = if (motion) fadeOut() else ExitTransition.None,
      modifier = Modifier.align(Alignment.TopEnd).displayCutoutPadding().padding(12.dp),
    ) {
      TextButton(onClick = ::unlock, modifier = Modifier.plate()) {
        Icon(Icons.Rounded.LockOpen, null, tint = Color.White)
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.video_unlock), color = Color.White)
      }
    }

    // Auto-hiding HUD.
    AnimatedVisibility(
      visible = hudVisible && !locked,
      enter = if (motion) fadeIn() else EnterTransition.None,
      exit = if (locked || !motion) ExitTransition.None else fadeOut(),
      modifier = Modifier.fillMaxSize(),
    ) {
      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= (if (deck != null) 660.dp else 600.dp)
        val controls = @Composable {
          Options(
            embedded = aqua || deck != null || wide && (glass || style != null),
            muted = state.volume == 0f,
            speed = state.speed,
            looping = state.looping,
            fill = fill,
            captions = tracks.enabled,
            onMute = {
              touch()
              viewModel.mute()
            },
            onLoop = {
              touch()
              viewModel.loop(it)
            },
            onFill = {
              touch()
              fill = !fill
            },
            onMenu = { panel = it },
          )
        }
        // Top bar: back, title, rotate.
        Row(
          modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .displayCutoutPadding()
            .padding(horizontal = if (glass) 12.dp else 6.dp, vertical = if (glass) 10.dp else 4.dp)
            .then(if (deck?.classic == true) Modifier.classicDeck(deck, title = true)
              else Modifier.controls(style.takeIf { it == Style.Aero || aqua || it?.console == true }, video = true)).crystal(dark = true),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (style == Style.Aero) AeroOrb(true, R.string.player_back, onBack)
          else if (deck != null) Transport(deck, R.string.player_back, onBack, compact = true, embedded = true) {
            BackArrowGlyph(tint = it)
          } else IconButton(onClick = onBack, modifier = Modifier.label(R.string.player_back)) {
            if (xmb) Symbol(R.drawable.xmb_glyph_circle, Modifier.size(25.dp)) else BackArrowGlyph(tint = Color.White)
          }
          if (xmb && !wide) Symbol(R.drawable.xmb_video, Modifier.size(36.dp))
          if (style == Style.Dots) Box(Modifier.size(8.dp).background(Signal, CircleShape))
          if (style == Style.Metro) Box(Modifier.size(4.dp, 23.dp).background(MaterialTheme.colorScheme.primaryContainer))
          Text(
            text = viewModel.title ?: stringResource(R.string.player_video_title),
            color = Color.White,
            style = when (style) {
              Style.Sense -> com.local.filemanager.ui.home.senseBody
              Style.Ios6 -> MaterialTheme.typography.titleSmall
              Style.Walkman -> MaterialTheme.typography.titleLarge.copy(shadow = com.local.filemanager.ui.home.walkShadow)
              Style.Dots -> MaterialTheme.typography.titleLarge.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif)
              Style.Metro -> MaterialTheme.typography.headlineSmall
              Style.Xmb -> MaterialTheme.typography.titleLarge
              Style.Aqua -> MaterialTheme.typography.titleSmall
              else -> MaterialTheme.typography.titleMedium
            },
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier
              .weight(1f)
              .padding(horizontal = 4.dp),
          )
          if (wide && !state.error) controls()
          if (Build.VERSION.SDK_INT >= 26 && canFloat && activity != null && !state.error && !state.hasEnded) {
            IconButton(onClick = {
              val aspect = (state.videoAspect.coerceIn(.42f, 2.38f) * 1000).roundToInt()
              val params = PictureInPictureParams.Builder().setAspectRatio(Rational(aspect, 1000)).build()
              if (!runCatching { activity.enterPictureInPictureMode(params) }.getOrDefault(false)) {
                Toast.makeText(context, R.string.media_pip_failed, Toast.LENGTH_SHORT).show()
              }
            }) {
              Icon(Icons.Rounded.PictureInPictureAlt, stringResource(R.string.media_pip), tint = Color.White)
            }
          }
          if (!state.error && !state.hasEnded) {
            IconButton(onClick = {
              locked = true
              touch()
              seekHint = null
              dragHint = null
              dragSide = DragSide.None
            }) {
              Icon(Icons.Rounded.Lock, stringResource(R.string.video_lock), tint = Color.White)
            }
          }
          IconButton(
            modifier = Modifier.label(R.string.player_rotate),
            onClick = {
              touch()
              // Force the orientation explicitly so the button also works when
              // the system's auto-rotate setting is off.
              activity?.requestedOrientation = if (landscape) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
              } else {
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
              }
            },
          ) {
            RotateGlyph()
          }
        }

        if (!state.error) {
          val action = when {
            state.hasEnded -> R.string.player_replay
            state.isPlaying -> R.string.player_pause
            else -> R.string.player_play
          }
          val play = {
            touch()
            if (state.hasEnded) viewModel.replay() else viewModel.togglePlayPause()
          }
          val glyph = @Composable {
            val icon = Modifier.size(36.dp)
            when {
              state.isBuffering -> CircularProgressIndicator(modifier = icon, color = Color.White, strokeWidth = 3.dp)
              state.hasEnded -> ReplayGlyph(icon)
              state.isPlaying -> PauseGlyph(icon)
              else -> PlayGlyph(icon)
            }
          }
          val transport: @Composable (Style) -> Unit = { skin ->
            val pre = skin == Style.Palm
            val split = pre || skin == Style.Ios6
            Transport(skin, R.string.video_back, { jump(false) }, enabled = state.seekable, video = true, compact = skin.deck, embedded = pre) {
              Icon(Icons.Rounded.Replay10, null, Modifier.size(26.dp), it)
            }
            if (split) Seam()
            Transport(skin, action, play, main = true, video = true, embedded = pre) { glyph() }
            if (split) Seam()
            Transport(skin, R.string.video_forward, { jump(true) }, enabled = state.seekable, video = true, compact = skin.deck, embedded = pre) {
              Icon(Icons.Rounded.Forward10, null, Modifier.size(26.dp), it)
            }
          }
          if (style != null && !aqua && deck == null) {
            val docked = if (wide) maxHeight >= 340.dp else maxHeight >= 520.dp
            val bottom = if (!docked) 0.dp else if (wide) 60.dp else 122.dp
            Row(
              Modifier.align(if (docked) Alignment.BottomCenter else Alignment.Center).displayCutoutPadding()
                .padding(bottom = bottom).controls(style, video = true).padding(horizontal = 12.dp, vertical = 4.dp),
              horizontalArrangement = Arrangement.spacedBy(14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              transport(style)
            }
          } else if (style == null) {
            val buttons = IconButtonDefaults.filledIconButtonColors(
              containerColor = if (glass) Color.Transparent else Color.Black.copy(alpha = 0.72f),
              contentColor = Color.White,
              disabledContentColor = Color.White.copy(alpha = 0.48f),
            )
            val playShape = if (state.isPlaying) RoundedCornerShape(22.dp) else CircleShape
            Row(
              modifier = Modifier.align(Alignment.Center).displayCutoutPadding().padding(bottom = if (wide) 0.dp else 48.dp),
              horizontalArrangement = Arrangement.spacedBy(20.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              FilledIconButton(
                onClick = { jump(false) },
                enabled = state.seekable,
                modifier = Modifier.size(52.dp).crystal(dark = true),
                colors = buttons,
              ) {
                Icon(Icons.Rounded.Replay10, stringResource(R.string.video_back), Modifier.size(30.dp))
              }
              FilledIconButton(
                onClick = play,
                modifier = Modifier.size(72.dp).crystal(playShape, dark = true).label(action),
                colors = buttons,
                shapes = IconButtonDefaults.shapes(
                  shape = playShape,
                  pressedShape = RoundedCornerShape(16.dp),
                ),
              ) {
                glyph()
              }
              FilledIconButton(
                onClick = { jump(true) },
                enabled = state.seekable,
                modifier = Modifier.size(52.dp).crystal(dark = true),
                colors = buttons,
              ) {
                Icon(Icons.Rounded.Forward10, stringResource(R.string.video_forward), Modifier.size(30.dp))
              }
            }
          }

          val duration = state.durationMs
          val position = scrubFraction?.let { (it * duration).toLong() } ?: state.positionMs
          val progress = if (duration > 0L) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
          val timeline: @Composable RowScope.() -> Unit = {
            Timecode(formatDuration(position), Color.White, Modifier.padding(horizontal = 4.dp))
            Timeline(
              video = true,
              value = scrubFraction ?: progress,
              onValueChange = { value ->
                if (duration > 0L) {
                  scrubFraction = value
                  interaction++
                }
              },
              onValueChangeFinished = {
                val fraction = scrubFraction
                if (fraction != null && duration > 0L) {
                  viewModel.seekTo((fraction * duration).toLong())
                }
                scrubFraction = null
                interaction++
              },
              colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
              ),
              modifier = Modifier.weight(1f).label(R.string.player_seek),
              enabled = state.seekable && duration > 0L,
            )
            Timecode(if (duration > 0L) formatDuration(duration) else "--:--", Color.White, Modifier.padding(horizontal = 4.dp))
          }
          if (deck != null) {
            val sideBySide = maxWidth >= 460.dp
            Column(
              Modifier.align(Alignment.BottomCenter).displayCutoutPadding().padding(6.dp)
                .widthIn(max = 920.dp).fillMaxWidth().controls(deck, video = true).padding(horizontal = 6.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              if (!sideBySide) Row(verticalAlignment = Alignment.CenterVertically, content = timeline)
              Row(verticalAlignment = Alignment.CenterVertically) {
                transport(deck)
                if (sideBySide) {
                  Spacer(Modifier.width(6.dp))
                  timeline()
                }
              }
              if (!wide) controls()
            }
          } else if (aqua) {
            Column(
              Modifier.align(Alignment.BottomCenter).displayCutoutPadding().padding(12.dp)
                .widthIn(max = 510.dp).fillMaxWidth().controls(style, video = true).padding(horizontal = 8.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                transport(Style.Aqua)
              }
              Row(verticalAlignment = Alignment.CenterVertically, content = timeline)
              if (!wide) controls()
            }
          } else Row(
            modifier = Modifier
              .align(Alignment.BottomCenter)
              .fillMaxWidth()
              .displayCutoutPadding()
              .padding(start = 12.dp, end = 12.dp, bottom = if (wide) 8.dp else 64.dp)
              .crystal(dark = true)
              .padding(horizontal = if (glass) 10.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = timeline,
          )
          if (!wide && !aqua && deck == null) {
            Box(Modifier.align(Alignment.BottomCenter).displayCutoutPadding().padding(bottom = 8.dp)) {
              controls()
            }
          }
        }
      }
    }
    if (!state.error) {
      val dismiss = {
        panel = null
        touch()
      }
      when (panel) {
        VideoPanel.Speed -> SpeedPanel(state.speed, viewModel::speed, dismiss)
        VideoPanel.Chapters -> Chapters(tracks.chapters, state.positionMs, viewModel::seekTo, dismiss)
        VideoPanel.Moments -> Moments(viewModel.source, state.positionMs, state.durationMs, null, viewModel::seekTo, dismiss)
        VideoPanel.Tracks -> TrackPanel(
          viewModel.tracks, tracks, captionSize, { captionSize = it; viewModel.memory.size = it }, dismiss,
          server = viewModel.server, remote = viewModel.streaming,
          moments = if (viewModel.local && state.seekable) ({ panel = VideoPanel.Moments }) else null,
          chapters = if (state.seekable && tracks.chapters.isNotEmpty()) ({ panel = VideoPanel.Chapters }) else null,
          browse = { additional ->
            dismiss()
            second = additional
            resume = state.isPlaying
            try {
              picker.launch(arrayOf("*/*"))
            } catch (_: ActivityNotFoundException) {
              resume = false
              Toast.makeText(context, R.string.video_caption_error, Toast.LENGTH_LONG).show()
            }
          },
        )
        null -> Unit
      }
    }
    dragHint?.let { hint ->
      DragHintOverlay(hint = hint, modifier = Modifier.align(Alignment.Center))
    }
  }
}

@Composable
private fun Options(
  embedded: Boolean,
  muted: Boolean,
  speed: Float,
  looping: Boolean,
  fill: Boolean,
  captions: Boolean,
  onMute: () -> Unit,
  onLoop: (Boolean) -> Unit,
  onFill: () -> Unit,
  onMenu: (VideoPanel) -> Unit,
) {
  val locale = LocalConfiguration.current.locales[0]
  val numbers = remember(locale) { NumberFormat.getNumberInstance(locale) }
  val current = "${numbers.format(speed)}×"
  val deck = playerStyle()?.takeIf { it.deck }
  if (deck != null) {
    val pre = deck == Style.Palm
    Row(verticalAlignment = Alignment.CenterVertically) {
      Transport(deck, if (muted) R.string.video_unmute else R.string.video_mute, onMute, compact = true,
        embedded = pre, active = muted) { VolumeGlyph(muted = muted, tint = it) }
      Transport(deck, R.string.video_speed, { onMenu(VideoPanel.Speed) }, compact = true, embedded = pre,
        modifier = Modifier.widthIn(min = 60.dp).semantics { stateDescription = current }) {
        Text(current, color = it, style = MaterialTheme.typography.labelLarge, maxLines = 1)
      }
      Transport(deck, R.string.video_tracks, { onMenu(VideoPanel.Tracks) }, compact = true,
        embedded = pre, active = captions) {
        Icon(if (captions) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff, null, tint = it)
      }
      Transport(deck, R.string.player_repeat, { onLoop(!looping) }, compact = true,
        embedded = pre, active = looping) { RepeatGlyph(tint = it, one = looping) }
      Transport(deck, if (fill) R.string.viewer_fit else R.string.video_fill, onFill, compact = true,
        embedded = pre, active = fill) {
        Icon(if (fill) Icons.Rounded.FitScreen else Icons.Rounded.ZoomOutMap, null, tint = it)
      }
    }
    return
  }

  Row(
    modifier = (if (embedded) Modifier else playerStyle()?.let { Modifier.controls(it, video = true) }
      ?: Modifier.plate()).padding(horizontal = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    IconButton(onClick = onMute, modifier = Modifier.label(if (muted) R.string.video_unmute else R.string.video_mute)) {
      VolumeGlyph(muted = muted)
    }
    TextButton(
      onClick = { onMenu(VideoPanel.Speed) },
      modifier = Modifier.label(R.string.video_speed).semantics { stateDescription = current },
    ) {
      Text(current, color = Color.White, maxLines = 1)
    }
    IconButton(onClick = { onMenu(VideoPanel.Tracks) }) {
      Icon(
        if (captions) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff,
        stringResource(R.string.video_tracks), tint = Color.White,
      )
    }
    IconToggleButton(
      checked = looping,
      onCheckedChange = onLoop,
      modifier = Modifier.label(R.string.player_repeat),
    ) {
      RepeatGlyph(
        modifier = Modifier.background(if (looping) Color.White else Color.Transparent, CircleShape).padding(5.dp).size(24.dp),
        tint = if (looping) Color.Black else Color.White,
        one = looping,
      )
    }
    IconButton(onClick = onFill) {
      Icon(
        if (fill) Icons.Rounded.FitScreen else Icons.Rounded.ZoomOutMap,
        stringResource(if (fill) R.string.viewer_fit else R.string.video_fill),
        tint = Color.White,
      )
    }
  }
}

@Composable
private fun DragHintOverlay(hint: DragHint, modifier: Modifier = Modifier) {
  val isBrightness = hint.kind == DragSide.Brightness
  val label = if (isBrightness) stringResource(R.string.player_brightness) else stringResource(R.string.player_volume)
  Column(
    modifier = modifier
      .plate(RoundedCornerShape(24.dp))
      .padding(horizontal = 20.dp, vertical = 14.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    if (isBrightness) {
      BrightnessGlyph(modifier = Modifier.size(30.dp))
    } else {
      VolumeGlyph(muted = hint.value <= 0.001f, modifier = Modifier.size(30.dp))
    }
    Spacer(Modifier.height(9.dp))
    val style = playerStyle()
    if (style.deck) Box(Modifier.width(132.dp)) { Rail(style, hint.value, Color.White, Color.White) }
    else LinearProgressIndicator(
      progress = { hint.value },
      modifier = Modifier.width(132.dp).height(8.dp),
      color = Color.White,
      trackColor = Color.White.copy(alpha = 0.3f),
    )
    Spacer(Modifier.height(7.dp))
    Text(
      text = "$label  ${(hint.value * 100f).roundToInt()}%",
      color = Color.White,
      style = MaterialTheme.typography.labelLarge,
      maxLines = 1,
    )
  }
}

@Composable
private fun Modifier.plate(shape: RoundedCornerShape = RoundedCornerShape(50)): Modifier =
  if (playerStyle() == Style.Xmb) background(Brush.verticalGradient(listOf(Color(0xC1384555), Color(0xD709111B))), RoundedCornerShape(3.dp))
  else if (playerStyle() == Style.Aqua) controls(Style.Aqua, video = true)
  else if (playerStyle()?.console == true) controls(playerStyle(), video = true)
  else if (LocalGlass.current) crystal(shape, dark = true) else clip(shape).background(Color.Black.copy(alpha = 0.72f))

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

/** Current window brightness, falling back to the system brightness setting. */
private fun readInitialBrightness(activity: Activity?): Float {
  val windowValue = activity?.window?.attributes?.screenBrightness ?: -1f
  if (windowValue >= 0f) return windowValue.coerceIn(0.01f, 1f)
  val system = try {
    Settings.System.getInt(activity?.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
  } catch (_: Exception) {
    128
  }
  return (system / 255f).coerceIn(0.01f, 1f)
}
