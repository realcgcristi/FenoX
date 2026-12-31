package com.local.filemanager.ui.theme

import androidx.annotation.StringRes
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.local.filemanager.Home
import com.local.filemanager.R

internal val LocalMetro = staticCompositionLocalOf { false }
internal val MetroBlue = Color(0xFF0050EF)
internal val accents = listOf(
  R.string.markup_blue to MetroBlue,
  R.string.metro_teal to Color(0xFF007878),
  R.string.markup_green to Color(0xFF397900),
  R.string.metro_orange to Color(0xFFC44C00),
  R.string.markup_red to Color(0xFFD80000),
  R.string.markup_pink to Color(0xFFC00065),
  R.string.metro_purple to Color(0xFF6A00FF),
)

private val face = FontFamily(
  Font(R.font.selawkl, FontWeight.Light),
  Font(R.font.selawk, FontWeight.Normal),
  Font(R.font.selawksb, FontWeight.SemiBold),
)

private fun font(size: Int, line: Int, weight: Int = 400) = TextStyle(
  fontFamily = face, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight),
  letterSpacing = if (size >= 32) (-1.1).sp else 0.sp,
)

internal val MetroType = Typography(
  fontFamily = face,
  displayLarge = font(58, 68, 300),
  displayMedium = font(48, 56, 300),
  displaySmall = font(38, 46, 300),
  headlineLarge = font(34, 41, 300),
  headlineMedium = font(30, 36, 300),
  headlineSmall = font(24, 30, 300),
  titleLarge = font(22, 28, 300),
  titleMedium = font(18, 24),
  titleSmall = font(16, 20),
  bodyLarge = font(17, 23),
  bodyMedium = font(15, 20),
  bodySmall = font(13, 18),
  labelLarge = font(15, 20, 600),
  labelMedium = font(14, 18),
  labelSmall = font(12, 16),
)

private val square = androidx.compose.foundation.shape.RoundedCornerShape(0.dp)
internal val MetroShapes = Shapes(square, square, square, square, square)

@Composable
internal fun metroColors(night: Boolean, black: Boolean, index: Int) =
  remember(night, black, index) {
    val accent = accents.getOrNull(index)?.second ?: MetroBlue
    val paper = if (night) Color.Black else Color.White
    val ink = if (night) Color.White else Color.Black
    val muted = if (night) Color(0xFFAAAAAA) else Color(0xFF595959)
    val bar = if (night) Color(0xFF1F1F1F) else Color(0xFFDDDDDD)
    val fill = if (night) Color(0xFF383838) else Color(0xFFE2E2E2)
    val tile = if (night) lerp(accent, Color.White, .42f) else accent
    val highlight = lerp(paper, accent, if (night) .32f else .14f)
    val base = if (night) darkColorScheme() else lightColorScheme()
    base.copy(
      primary = tile, onPrimary = paper, primaryContainer = accent, onPrimaryContainer = Color.White,
      secondary = tile, onSecondary = paper, secondaryContainer = highlight, onSecondaryContainer = ink,
      tertiary = tile, onTertiary = paper, tertiaryContainer = highlight, onTertiaryContainer = ink,
      background = paper, onBackground = ink, surface = paper, onSurface = ink, surfaceTint = Color.Transparent,
      surfaceVariant = fill, onSurfaceVariant = muted, surfaceContainerLowest = paper, surfaceContainerLow = paper,
      surfaceContainer = if (black) paper else lerp(paper, ink, .055f), surfaceContainerHigh = bar,
      surfaceContainerHighest = fill, surfaceDim = bar, surfaceBright = fill, inverseSurface = ink,
      inverseOnSurface = paper, inversePrimary = tile, outline = ink, outlineVariant = muted,
      error = if (night) Color(0xFFFF867D) else Color(0xFFBB1010), onError = paper,
    )
  }

@Composable
internal fun Modifier.tilt(onClick: () -> Unit): Modifier {
  if (!LocalMotion.current) return clickable(role = Role.Button, onClick = onClick)
  val interaction = remember { MutableInteractionSource() }
  var point by remember { mutableStateOf(Offset.Zero) }
  var down by remember { mutableStateOf(false) }
  LaunchedEffect(interaction) {
    interaction.interactions.collect { event ->
      when (event) {
        is PressInteraction.Press -> { point = event.pressPosition; down = true }
        is PressInteraction.Cancel, is PressInteraction.Release -> down = false
      }
    }
  }
  val amount by animateFloatAsState(if (down) 1f else 0f, tween(if (down) 34 else 300), label = "tilt")
  return graphicsLayer {
    val x = (point.x / size.width - .5f).coerceIn(-.5f, .5f)
    val y = (point.y / size.height - .5f).coerceIn(-.5f, .5f)
    cameraDistance = 11 * density
    rotationX = -y * amount * 20f
    rotationY = x * amount * 20f
    scaleX = 1f - .1f * amount
    scaleY = scaleX
  }.clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
}

private val LocalReturning = compositionLocalOf { false }

@Composable
internal fun turnstile(depth: Int): NavEntryDecorator<NavKey> {
  val last = remember { intArrayOf(depth) }
  val back by rememberUpdatedState(remember(depth) { depth < last[0] })
  SideEffect { last[0] = depth }
  return remember {
    NavEntryDecorator { entry ->
      CompositionLocalProvider(LocalReturning provides back) {
        val page = LocalMetro.current && entry.contentKey != Home.toString()
        val frame = if (page) Modifier.turn() else Modifier
        Box(frame.fillMaxSize(), propagateMinConstraints = true) { entry.Content() }
      }
    }
  }
}

@Composable
internal fun Modifier.turn(row: Int = 0): Modifier {
  if (!LocalMotion.current) return this
  val back = LocalReturning.current
  val transition = LocalNavAnimatedContentScope.current.transition
  val wait = row.coerceAtMost(3) * 55
  val degrees by transition.animateFloat(
    transitionSpec = {
      if (targetState == EnterExitState.Visible) tween(500, 230 + wait, CubicBezierEasing(.22f, .46f, .24f, 1f))
      else tween(333, wait, CubicBezierEasing(.51f, .04f, .87f, .46f))
    }, label = "turnstile",
  ) {
    when (it) {
      EnterExitState.PreEnter -> if (back) 50f else -80f
      EnterExitState.Visible -> 0f
      EnterExitState.PostExit -> if (back) -80f else 50f
    }
  }
  val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
  return graphicsLayer {
    rotationY = if (rtl) -degrees else degrees
    transformOrigin = TransformOrigin(if (rtl) 1.052f else -.052f, .5f)
    // android projects each camera unit as 72 points.
    cameraDistance = (size.width * 3f / 72f).coerceAtLeast(8f)
  }
}

@Composable
internal fun Traveling(modifier: Modifier) {
  val color = MaterialTheme.colorScheme.primary
  val motion = LocalMotion.current
  val clock = if (motion) rememberInfiniteTransition(label = "progress").animateFloat(
    0f, 1f, infiniteRepeatable(tween(2650, easing = LinearEasing)), label = "dots",
  ) else null
  Canvas(modifier.width(240.dp).height(5.dp).progressSemantics()) {
    for (i in 0..4) {
      val step = if (clock == null) .5f else (clock.value - i * .041f) * 1.36f
      if (step < 0f || step > 1f) continue
      val t = (step - .5f) * 2f
      val center = size.width * (.5f + .3f * t * t * t + .2f * t)
      val pos = if (motion) center else center + (i - 2) * 12.dp.toPx()
      val left = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) pos else size.width - pos
      drawCircle(color, 2.dp.toPx(), Offset(left, size.height / 2))
    }
  }
}

private val LocalLabels = compositionLocalOf { false }

@Composable
internal fun MetroBar(
  modifier: Modifier = Modifier,
  menuOpen: Boolean = false,
  onMore: (() -> Unit)? = null,
  content: @Composable RowScope.() -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }
  BackHandler(expanded) { expanded = false }
  Box(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).navigationBarsPadding()) {
    CompositionLocalProvider(LocalLabels provides (expanded || menuOpen)) {
      Row(
        Modifier.align(Alignment.TopCenter).padding(horizontal = 46.dp).widthIn(max = 332.dp)
          .fillMaxWidth().heightIn(min = 54.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top,
        content = content,
      )
    }
    Box(
      Modifier.align(Alignment.TopEnd).size(48.dp)
        .combinedClickable(role = Role.Button, onClick = onMore ?: { expanded = !expanded },
          onLongClick = if (onMore == null) null else ({ expanded = !expanded })),
      contentAlignment = Alignment.TopCenter,
    ) {
      Icon(Icons.Filled.MoreHoriz, stringResource(R.string.more_options), Modifier.size(28.dp))
    }
  }
}

@Composable
internal fun MetroButton(
  @StringRes label: Int,
  onClick: () -> Unit,
  enabled: Boolean = true,
  icon: @Composable () -> Unit,
) {
  val title = stringResource(label)
  val color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .4f)
  Column(
    Modifier.widthIn(min = 48.dp, max = 68.dp).heightIn(min = 54.dp)
      .semantics(mergeDescendants = true) { contentDescription = title }
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 9.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    CompositionLocalProvider(LocalContentColor provides color) {
      Box(Modifier.size(36.dp).border(2.5.dp, color, CircleShape), contentAlignment = Alignment.Center) {
        icon()
      }
      if (LocalLabels.current) Text(title, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
    }
  }
}
