package com.local.filemanager.ui.theme

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.ui.icons.AeroIcon

internal val LocalAero = staticCompositionLocalOf { false }
internal val LocalTint = compositionLocalOf { 0 }
internal val LocalWindowAlpha = compositionLocalOf { 1f }
internal val glassColors = listOf(
  0xFF529BD2, 0xFF169C99, 0xFF76A341, 0xFFDC851F, 0xFFD04B39, 0xFFDD6398, 0xFF9463C9,
).map { Color(it) }

private val shellFont = FontFamily(Font(R.font.selawk), Font(R.font.selawksb, FontWeight.SemiBold))
private fun shell(size: Int, line: Int, bold: Boolean = false) = TextStyle(
  fontFamily = shellFont, fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp,
  fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
)

internal val AeroType = Typography(
  fontFamily = shellFont,
  displayLarge = shell(36, 44), displayMedium = shell(32, 38), displaySmall = shell(28, 34),
  headlineLarge = shell(24, 31), headlineMedium = shell(22, 29), headlineSmall = shell(20, 26),
  titleLarge = shell(19, 25), titleMedium = shell(16, 22), titleSmall = shell(15, 20, true),
  bodyLarge = shell(16, 22), bodyMedium = shell(15, 20), bodySmall = shell(13, 18),
  labelLarge = shell(15, 20), labelMedium = shell(14, 19), labelSmall = shell(12, 16),
)

private val edge = RoundedCornerShape(3.dp)
internal val AeroShapes = Shapes(edge, edge, edge, RoundedCornerShape(5.dp), RoundedCornerShape(6.dp))

@Composable
internal fun aeroColors(night: Boolean, black: Boolean) = remember(night, black) {
  fun tone(day: Long, dark: Long) = Color(if (night) dark else day)
  val paper = if (black) Color.Black else tone(0xFFFFFFFF, 0xFF171E27)
  val panel = if (black) Color(0xFF0C1015) else tone(0xFFF1F6FB, 0xFF222E3B)
  val ink = tone(0xFF101820, 0xFFF0F6FF)
  val muted = tone(0xFF495F73, 0xFFB4C7DD)
  val blue = tone(0xFF00559A, 0xFF9CD7FF)
  val fill = tone(0xFFD9EDFF, 0xFF184D72)
  val base = if (night) darkColorScheme() else lightColorScheme()
  base.copy(
    primary = blue, onPrimary = paper, primaryContainer = fill, onPrimaryContainer = ink,
    secondary = blue, onSecondary = paper, secondaryContainer = fill, onSecondaryContainer = ink,
    tertiary = tone(0xFF14721C, 0xFF9FDD81), onTertiary = paper,
    tertiaryContainer = tone(0xFFDBF5D7, 0xFF1C4928), onTertiaryContainer = ink,
    background = paper, onBackground = ink, surface = paper, onSurface = ink, surfaceTint = Color.Transparent,
    onSurfaceVariant = muted, surfaceVariant = panel, surfaceContainerLowest = paper, surfaceContainerLow = paper,
    surfaceContainer = panel, surfaceContainerHigh = tone(0xFFEAF2FB, 0xFF263747),
    surfaceContainerHighest = tone(0xFFDFEBF8, 0xFF344A60), surfaceDim = panel, surfaceBright = paper,
    inverseSurface = ink, inverseOnSurface = paper, inversePrimary = fill,
    outline = tone(0xFF72869A, 0xFF94AAC0), outlineVariant = tone(0xFFBECDDC, 0xFF41566C),
    error = tone(0xFFAB251A, 0xFFFFADA5), onError = paper,
  )
}

@Composable
private fun night() = MaterialTheme.colorScheme.surface.luminance() < .45f

private class Glint {
  var point by mutableStateOf(Offset(.5f, .5f))
  var strength by mutableFloatStateOf(0f)
}

private fun Modifier.track(light: Glint) = pointerInput(light) {
  try {
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.pressed } ?: event.changes.firstOrNull() ?: continue
        val p = change.position
        light.strength = when {
          event.type == PointerEventType.Exit || p.x < 0f || p.x >= size.width || p.y < 0f || p.y >= size.height -> 0f
          change.pressed -> 1f
          change.type == PointerType.Mouse || change.type == PointerType.Stylus -> .6f
          else -> 0f
        }
        if (light.strength > 0f) light.point = Offset(p.x / size.width, p.y / size.height)
      }
    }
  } finally {
    light.strength = 0f
  }
}

private fun DrawScope.reflect(brush: Brush, dx: Float, dy: Float = 0f, alpha: Float = 1f) {
  translate(dx, dy) { drawRect(brush, topLeft = Offset(-dx, -dy), size = size, alpha = alpha) }
}

@Composable
internal fun aeroMotion() =
  LocalMotion.current && rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f

@Composable
internal fun AeroFrame(modifier: Modifier = Modifier, opacity: Float = 1f, content: @Composable RowScope.() -> Unit) {
  val motion = aeroMotion()
  val light = remember { Glint() }
  val opening = remember { Animatable(if (motion) 0f else 1f) }
  LaunchedEffect(motion) {
    if (motion) opening.animateTo(1f, tween(610, 30, CubicBezierEasing(.24f, .08f, .36f, 1f)))
    else opening.snapTo(1f)
  }
  val intensity = animateFloatAsState(light.strength, tween(if (light.strength > 0f) 68 else 255))
  val color by animateColorAsState(glassColors.getOrElse(LocalTint.current) { glassColors.first() },
    tween(if (motion) 240 else 0))
  val dark = night()
  val sky = if (dark) lerp(color, Color(0xFF091728), .64f) else lerp(color, Color.White, .38f)
  val pearl = Color.White.copy(if (dark) .12f else .38f)
  val frame = modifier.fillMaxWidth().then(if (motion) Modifier.track(light) else Modifier).drawWithCache {
    val w = size.width
    val h = size.height
    val gradient = Brush.verticalGradient(
      0f to lerp(sky, Color.White, if (dark) .06f else .35f),
      .44f to sky, 1f to lerp(sky, Color.Black, .18f),
    )
    val streaks = Brush.linearGradient(
      0f to pearl, .15f to Color.Transparent, .16f to pearl, .235f to Color.Transparent,
      .26f to pearl, .265f to Color.Transparent, .58f to Color.Transparent,
      .81f to pearl, .815f to Color.Transparent, .86f to pearl, 1f to Color.Transparent,
      start = Offset.Zero, end = Offset(w * .92f, h * 1.55f),
    )
    val shine = Brush.radialGradient(listOf(if (dark) pearl.copy(.045f) else pearl, Color.Transparent),
      Offset(.9f * w, h * 1.12f), w * .46f)
    val radius = (w * .25f).coerceIn(64.dp.toPx(), 150.dp.toPx())
    val origin = Offset(w * .5f, h * .5f)
    val angle = Offset(radius, radius * .32f)
    val glint = if (dark) Color(0xFF85C8FF) else Color.White
    val beam = Brush.linearGradient(
      0f to Color.Transparent, .28f to Color(0x12003164), .4f to glint.copy(.39f),
      .49f to glint.copy(.74f), .5f to Color(0x332D6684), .54f to Color.Transparent,
      .61f to glint.copy(.4f), .62f to Color.Transparent, 1f to Color.Transparent,
      start = origin - angle, end = origin + angle,
    )
    val halo = Brush.radialGradient(listOf(glint.copy(.63f), Color.Transparent), origin, radius * 1.45f)
    val direction = if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
    onDrawBehind {
      val progress = if (motion) opening.value else 1f
      val power = if (motion) intensity.value else 0f
      val x = (light.point.x - .5f) * w
      val y = (light.point.y - .5f) * h
      val drift = (progress - 1f) * direction * radius * .36f - power * x * .14f
      drawRect(gradient, alpha = opacity)
      reflect(streaks, drift)
      reflect(shine, -.45f * drift)
      if (progress < 1f) {
        val sweep = (progress - .5f) * (w + 2.4f * radius) * direction
        reflect(beam, sweep, alpha = (1f - power) * if (dark) .19f else .73f)
      }
      if (power > 0f) {
        reflect(halo, x, y, power * if (dark) .08f else .55f)
        reflect(beam, x, y, power * if (dark) .11f else .6f)
      }
      drawLine(pearl, Offset(0f, h - 2f), Offset(w, h - 2f))
      drawLine(Color(0x88405B77), Offset(0f, h - .5f), Offset(w, h - .5f))
    }
  }
  Row(frame.statusBarsPadding().padding(horizontal = 4.dp).heightIn(min = 54.dp),
    verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
internal fun AeroAddress(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
  val dark = night()
  Row(
    modifier.border(1.dp, Color.White.copy(if (dark) .35f else .72f), edge).padding(1.dp)
      .border(1.dp, if (dark) Color(0xFF0A1421) else Color(0xFF536E87), RoundedCornerShape(2.dp))
      .background(MaterialTheme.colorScheme.surface.copy(.91f), RoundedCornerShape(2.dp))
      .padding(horizontal = 3.dp).heightIn(min = 40.dp),
    verticalAlignment = Alignment.CenterVertically, content = content,
  )
}

@Composable
internal fun AeroHeading(title: String, back: () -> Unit, icon: String = "Settings",
  actions: @Composable RowScope.() -> Unit = {}) {
  AeroFrame {
    AeroOrb(true, R.string.navigate_up, back)
    AeroAddress(Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 5.dp)) {
      AeroIcon(icon, Modifier.padding(horizontal = 6.dp).size(22.dp))
      Text(title, Modifier.weight(1f).padding(vertical = 5.dp), maxLines = 2,
        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
    }
    actions()
  }
}

@Composable
internal fun AeroStrip(modifier: Modifier = Modifier, min: androidx.compose.ui.unit.Dp = 48.dp, content: @Composable RowScope.() -> Unit) {
  val fill = if (night()) Brush.verticalGradient(
    0f to Color(0xFF364D65), .47f to Color(0xFF2D4257), .5f to Color(0xFF213447), 1f to Color(0xFF283D52),
  ) else Brush.verticalGradient(
    0f to Color(0xFFFBFDFF), .47f to Color(0xFFEFF5FC), .5f to Color(0xFFE3EDFA), 1f to Color(0xFFEDF4FC),
  )
  val line = MaterialTheme.colorScheme.outlineVariant
  Row(modifier.fillMaxWidth().heightIn(min = min).background(fill).drawWithCache {
    onDrawBehind {
      drawLine(line, Offset(0f, size.height - .5f), Offset(size.width, size.height - .5f))
    }
  }, verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
internal fun Modifier.aeroPane(): Modifier {
  val colors = MaterialTheme.colorScheme
  return background(Brush.verticalGradient(listOf(colors.surfaceContainerHigh, colors.surfaceContainer)),
    alpha = LocalWindowAlpha.current)
    .drawWithCache {
      onDrawBehind {
        drawLine(colors.outlineVariant, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
        drawLine(colors.surface, Offset(0f, 2f), Offset(size.width, 2f))
      }
    }
}

@Composable
internal fun Modifier.aeroItem(selected: Boolean = false, source: MutableInteractionSource? = null): Modifier {
  val down = source?.collectIsPressedAsState()?.value == true
  val over = source?.collectIsHoveredAsState()?.value == true
  val focus = source?.collectIsFocusedAsState()?.value == true
  val dark = night()
  val amount by animateFloatAsState(
    when {
      down -> 1f
      focus || selected -> .83f
      over -> .50f
      else -> 0f
    },
    tween(if (!LocalMotion.current) 0 else if (down) 35 else 158),
  )
  return drawWithCache {
    val top = if (dark) Color(0xFF305673) else Color(0xFFF0F9FF)
    val bottom = if (dark) Color(0xFF0A426C) else Color(0xFFBDE2FD)
    val fill = Brush.verticalGradient(listOf(top, bottom))
    val line = if (focus || dark) Color(0xFF3198E4) else Color(0xFF63B8EB)
    val a = CornerRadius(3.dp.toPx())
    onDrawBehind {
      if (amount > 0f) {
        drawRoundRect(fill, cornerRadius = a, alpha = amount)
        drawRoundRect(line, Offset(.5f, .5f), Size(size.width - 1f, size.height - 1f), a, Stroke(if (focus) 3f else 1.5f), amount)
        drawRoundRect(Color.White, Offset(2f, 2f), Size(size.width - 4f, size.height - 4f), a, Stroke(1f), amount * .65f)
      }
    }
  }
}

@Composable
internal fun AeroCommand(@StringRes label: Int, click: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val name = stringResource(label)
  Box(
    Modifier.defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)
      .semantics(mergeDescendants = true) { contentDescription = name }
      .clickable(source, null, enabled = enabled, role = Role.Button, onClick = click)
      .padding(vertical = 3.dp).aeroItem(source = source).padding(horizontal = 4.dp)
      .graphicsLayer { alpha = if (enabled) 1f else .45f },
    contentAlignment = Alignment.Center,
  ) { content() }
}

@Composable
internal fun AeroOrb(back: Boolean, @StringRes label: Int, click: (() -> Unit)?) {
  val name = stringResource(label)
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  val hovered by source.collectIsHoveredAsState()
  val active = click != null
  val glow by animateFloatAsState(
    if (pressed || focused || hovered) 1f else 0f,
    tween(if (!LocalMotion.current) 0 else if (pressed) 28 else 230),
  )
  val left = (LocalLayoutDirection.current == LayoutDirection.Ltr) == back
  Box(
    Modifier.size(48.dp).semantics { contentDescription = name }
      .clickable(source, null, enabled = active, role = Role.Button) { click?.invoke() },
    contentAlignment = Alignment.Center,
  ) {
    Spacer(Modifier.size(37.dp).drawWithCache {
      val r = size.minDimension / 2
      val rim = Brush.verticalGradient(listOf(Color(0xFF35465D), Color(0xFFACD0E8), Color(0xFFFAFFFF)))
      val main = if (active) Brush.verticalGradient(
        0f to Color(0xFF8DD9FF), .46f to Color(0xFF397DE6), .49f to Color(0xFF1646A1),
        .71f to Color(0xFF0E69CC), 1f to Color(0xFF6DF7FF),
      ) else Brush.verticalGradient(
        0f to Color(0xFFD8E9FC), .47f to Color(0xFF9CAFC6), .50f to Color(0xFF6B819F), 1f to Color(0xFFCAE5F4),
      )
      val reflection = Brush.verticalGradient(listOf(Color.White.copy(.66f), Color.Transparent), endY = r)
      val path = Path().apply {
        moveTo(r * .39f, r)
        lineTo(r, r * .42f)
        lineTo(r, r * .80f)
        lineTo(r * 1.55f, r * .80f)
        lineTo(r * 1.55f, r * 1.20f)
        lineTo(r, r * 1.20f)
        lineTo(r, r * 1.58f)
        close()
      }
      onDrawBehind {
        drawCircle(rim)
        drawCircle(if (active) Color(0xFF0C426D) else Color(0xFF697E93), r * .93f)
        drawCircle(main, r * .87f)
        drawCircle(Color(0xFF1FE2FF), r * .87f, alpha = .48f * glow)
        drawOval(reflection, Offset(.35f * r, .18f * r), Size(1.30f * r, .82f * r))
        scale(if (left) 1f else -1f, 1f) {
          drawPath(path, Color(0x6640546F), style = Stroke(r * .095f))
          drawPath(path, Color.White, alpha = if (active) 1f else .64f)
        }
      }
    })
  }
}

@Composable
internal fun AeroButton(click: () -> Unit, modifier: Modifier, enabled: Boolean, content: @Composable RowScope.() -> Unit) {
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val focus by source.collectIsFocusedAsState()
  val dark = night()
  val colors = MaterialTheme.colorScheme
  val brush = when {
    pressed -> Brush.verticalGradient(listOf(colors.secondaryContainer, colors.surfaceContainerHigh))
    dark -> Brush.verticalGradient(0f to Color(0xFF4F647C), .49f to Color(0xFF3B4D63),
      .5f to Color(0xFF27374A), 1f to Color(0xFF31465D))
    else -> Brush.verticalGradient(0f to Color.White, .49f to Color(0xFFF2F2F2),
      .5f to Color(0xFFE4E4E4), 1f to Color(0xFFCECECE))
  }
  Button(
    click, modifier.heightIn(min = 48.dp).background(brush, edge), enabled, shape = edge, interactionSource = source,
    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = colors.onSurface),
    border = BorderStroke(1.dp, if (focus || pressed) colors.primary else colors.outline),
    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp), content = content,
  )
}

@Composable
internal fun AeroMenu(expanded: Boolean, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  val colors = MaterialTheme.colorScheme
  DropdownMenu(
    expanded, close, modifier = Modifier.heightIn(max = 480.dp), shape = RectangleShape,
    containerColor = (if (night()) colors.surfaceContainer else Color(0xFFF6F6F6)).copy(LocalWindowAlpha.current),
    border = BorderStroke(1.dp, colors.outline), shadowElevation = 5.dp, content = content,
  )
}
