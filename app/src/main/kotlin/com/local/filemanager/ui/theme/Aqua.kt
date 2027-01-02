package com.local.filemanager.ui.theme

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.local.filemanager.ui.home.WindowDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.local.filemanager.R
import com.local.filemanager.data.Style
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal val LocalAqua = staticCompositionLocalOf { false }

internal val AquaType = Typography(
  titleLarge = flex(19, 24, 610, 99f, 0f),
  titleMedium = flex(16, 21, 590, 99f, 0f),
  titleSmall = flex(14, 19, 600, 99f, 0f),
  bodyLarge = flex(15, 21, 450, 98f, 0f),
  bodyMedium = flex(14, 19, 425, 98f, 0f),
  bodySmall = flex(12, 16, 450, 99f, 0f),
  labelLarge = flex(14, 18, 535, 99f, 0f),
  labelMedium = flex(13, 17, 510, 99f, 0f),
  labelSmall = flex(12, 16, 570, 99f, 0f),
)

@Composable
internal fun aquaColors(dark: Boolean, black: Boolean) = remember(dark, black) {
  fun tone(light: Long, night: Long) = Color(if (dark) night else light)
  val paper = if (black) Color.Black else tone(0xFFFFFFFF, 0xFF202124)
  val pane = if (black) Color(0xFF111316) else tone(0xFFEDEDED, 0xFF303236)
  val ink = tone(0xFF191B20, 0xFFF9F9FA)
  val muted = tone(0xFF505762, 0xFFC7CAD0)
  val fill = tone(0xFFCDDEF6, 0xFF2D5077)
  val blue = tone(0xFF1357AB, 0xFF91C4FF)
  val base = if (dark) darkColorScheme() else lightColorScheme()
  base.copy(primary = blue, onPrimary = paper, primaryContainer = fill, onPrimaryContainer = ink,
    secondary = blue, onSecondary = paper, secondaryContainer = fill, onSecondaryContainer = ink,
    tertiary = blue, onTertiary = paper, tertiaryContainer = fill, onTertiaryContainer = ink,
    surface = paper, background = paper, surfaceVariant = pane, surfaceTint = Color.Transparent,
    onSurface = ink, onBackground = ink, onSurfaceVariant = muted, surfaceContainer = pane,
    surfaceContainerLowest = paper, surfaceContainerLow = tone(0xFFF3F6FB, 0xFF292C30),
    surfaceContainerHigh = tone(0xFFDFE5EC, 0xFF3B3E42), surfaceContainerHighest = tone(0xFFD3DCE6, 0xFF434950),
    surfaceBright = paper, surfaceDim = pane, outline = tone(0xFF85878C, 0xFF92969D),
    outlineVariant = tone(0xFFBEC1C5, 0xFF54575C), inverseOnSurface = paper, inverseSurface = ink,
    inversePrimary = fill, error = tone(0xFFAA2418, 0xFFFFA899), onError = paper)
}

internal val AquaNight: Boolean
  @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface.luminance() < .4f

@Composable
internal fun Modifier.alloy(title: Boolean = false): Modifier {
  val console = LocalConsole.current
  if (console != null) return consoleBar(console, title)
  val dark = AquaNight
  return drawWithCache {
    val top = if (dark) 0xFF626368 else 0xFFE9E9E9
    val mid = if (dark) 0xFF48494D else 0xFFCECECE
    val low = if (dark) 0xFF313235 else 0xFFA8A9AA
    val metal = Brush.verticalGradient(listOf(Color(if (title) top else mid), Color(if (title) mid else low)))
    onDrawBehind {
      drawRect(metal)
      if (title) drawLine(Color.White.copy(.65f), Offset.Zero, Offset(size.width, 0f), 2f)
      else {
        drawLine(Color.White.copy(.44f), Offset(0f, size.height - 2f), Offset(size.width, size.height - 2f))
        drawLine(Color.Black.copy(.6f), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 2f)
      }
    }
  }
}

@Composable
internal fun AquaTitle(title: String, modifier: Modifier = Modifier) {
  if (LocalConsole.current == Style.Ipod) return Column(modifier) { com.local.filemanager.ui.home.IpodTitle(title) }
  AquaTitle(modifier) { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
internal fun AquaTitle(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  val console = LocalConsole.current
  if (console != null) {
    ConsoleTitle(console, modifier, content)
    return
  }
  val night = AquaNight
  Box(modifier.fillMaxWidth().alloy(true).heightIn(min = 32.dp).padding(horizontal = 10.dp)) {
    Canvas(Modifier.size(54.dp, 16.dp).align(Alignment.CenterStart)) {
      val r = size.height * .39f
      for ((i, tint) in listOf(0xFFF42D23, 0xFFF7A800, 0xFF6AC421).withIndex()) {
        val center = Offset(r + 1.dp.toPx() + i * (size.width - 2 * r - 2.dp.toPx()) / 2, size.height / 2)
        drawCircle(Color.White.copy(.6f), r, center.copy(y = center.y + 1.dp.toPx()))
        drawCircle(Brush.verticalGradient(0f to Color.Black.copy(.9f), .22f to Color(tint),
          .6f to Color(tint), 1f to lerp(Color(tint), Color.White, .68f)), r, center)
        drawCircle(Color.Black.copy(.46f), r, center, style = Stroke(.75.dp.toPx()))
        drawOval(Color.White.copy(.84f), Offset(center.x - r * .52f, center.y - r * .8f),
          androidx.compose.ui.geometry.Size(r * 1.04f, r * .54f))
      }
    }
    Box(Modifier.align(Alignment.Center).padding(horizontal = 57.dp, vertical = 4.dp).semantics { heading() }) {
      val style = MaterialTheme.typography.titleSmall.copy(shadow = Shadow(
        if (night) Color.Black else Color.White, Offset(0f, 1.6f), .5f))
      CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        ProvideTextStyle(style, content)
      }
    }
  }
}

@Composable
internal fun AquaBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
  CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
    Row(modifier.fillMaxWidth().alloy().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, content = content)
  }
}

private val aquaShape = RoundedCornerShape(5.dp)
private val pearl = Brush.verticalGradient(0f to Color.White, .49f to Color(0xFFF0F0F0),
  .52f to Color(0xFFDFDFDF), 1f to Color(0xFFFEFEFE))
private val graphite = Brush.verticalGradient(listOf(Color(0xFF6B6D70), Color(0xFF424346)))
private val inset = Brush.verticalGradient(listOf(Color(0xFF585A5E), Color(0xFF88898C)))
internal val aquaBlue = Brush.verticalGradient(0f to Color(0xFF70AEF9), .46f to Color(0xFF2A81EA),
  .5f to Color(0xFF0062D1), 1f to Color(0xFF9DD9FF))

@Composable
internal fun Modifier.bezel(pressed: Boolean = false, active: Boolean = false): Modifier {
  val console = LocalConsole.current
  if (console != null) return consoleKey(console, pressed, active)
  val night = AquaNight
  val brush = when {
    pressed -> inset
    active -> aquaBlue
    night -> graphite
    else -> pearl
  }
  return border(1.dp, Color.Black.copy(.42f), aquaShape).background(brush, aquaShape)
}

@Composable
internal fun AquaButton(
  click: () -> Unit, modifier: Modifier, enabled: Boolean, primary: Boolean = true,
  content: @Composable RowScope.() -> Unit,
) {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val ink = when {
    !enabled -> MaterialTheme.colorScheme.onSurface.copy(.45f)
    LocalConsole.current == Style.Newton && (down || primary) -> MaterialTheme.colorScheme.surface
    down || primary || LocalConsole.current == Style.Ios6 -> Color.White
    else -> MaterialTheme.colorScheme.onSurface
  }
  Box(modifier.heightIn(min = 48.dp).clickable(source, null, enabled, role = Role.Button, onClick = click),
    contentAlignment = Alignment.Center) {
    Row(Modifier.bezel(pressed = down, active = enabled && primary).heightIn(min = 32.dp).padding(horizontal = 12.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically) {
      CompositionLocalProvider(LocalContentColor provides ink) {
        val label = MaterialTheme.typography.labelLarge
        ProvideTextStyle(if (primary && enabled && LocalConsole.current != Style.Newton) label.copy(shadow = Shadow(Color.Black.copy(.58f), Offset(0f, 1f), 1f)) else label) {
          content()
        }
      }
    }
  }
}

@Composable
internal fun AquaTool(
  @StringRes label: Int, click: () -> Unit, enabled: Boolean = true,
  selected: Boolean = false, content: @Composable () -> Unit,
) {
  val title = stringResource(label)
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  Box(Modifier.size(48.dp).semantics { contentDescription = title; if (selected) this.selected = true }
    .clickable(source, null, enabled, role = Role.Button, onClick = click), contentAlignment = Alignment.Center) {
    val console = LocalConsole.current
    if (console != null) ConsoleTool(console, label, down, selected, enabled, content)
    else Box(Modifier.size(42.dp, 31.dp).bezel(down || selected), contentAlignment = Alignment.Center) {
      val ink = if (down || selected) Color.White else MaterialTheme.colorScheme.onSurface
      CompositionLocalProvider(LocalContentColor provides if (enabled) ink else ink.copy(.42f), content = content)
    }
  }
}

@Composable
internal fun AquaHeader(
  title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {},
) {
  val edge = if (LocalConsole.current != null) MaterialTheme.colorScheme.surfaceContainer else if (AquaNight) Color(0xFF626368) else Color(0xFFE9E9E9)
  Column(Modifier.background(edge).statusBarsPadding()) {
    val palm = LocalConsole.current == Style.Palm
    if (palm) PalmHeading(title, back) else AquaTitle(title)
    AquaBar {
      Spacer(Modifier.width(4.dp))
      if (!palm) AquaTool(R.string.navigate_up, back) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null) }
      Row(Modifier.weight(1f).padding(horizontal = 4.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = actions)
    }
  }
}

@Composable
internal fun AquaWindow(
  dismiss: () -> Unit,
  title: @Composable () -> Unit,
  actions: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier,
  properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
  content: @Composable ColumnScope.() -> Unit,
) {
  val studio = LocalConsole.current
  if (studio != null && studio.custom) return StudioWindow(studio, dismiss, title, actions, modifier, properties, content)
  if (LocalConsole.current == Style.Beos) return BeWindow(dismiss, title, actions, modifier, properties, content)
  if (LocalConsole.current == Style.Mobile65) return Mobile65Window(dismiss, title, actions, modifier, properties, content)
  if (LocalConsole.current == Style.S60) return S60Window(dismiss, title, actions, modifier, properties, content)
  Dialog(onDismissRequest = dismiss, properties = properties) {
    DialogBars()
    val scheme = MaterialTheme.colorScheme
    val newton = LocalConsole.current == Style.Newton
    val animate = LocalMotion.current
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) { if (animate) progress.animateTo(1f, tween(175)) }
    Surface(
      modifier = Modifier.widthIn(max = 530.dp).fillMaxWidth().padding(if (LocalConsole.current == Style.Ipod) 4.dp else 14.dp).graphicsLayer {
        alpha = .3f + .7f * progress.value
        translationY = -18.dp.toPx() * (1f - progress.value)
        scaleX = .975f + progress.value * .025f
        scaleY = scaleX
      }.then(modifier),
      color = scheme.surfaceVariant, contentColor = scheme.onSurface, shape = RoundedCornerShape(LocalConsole.current?.radius() ?: 8.dp),
      border = if (newton) BorderStroke(2.dp, scheme.onSurface) else BorderStroke(1.dp, Color.Black.copy(.48f)),
      shadowElevation = if (newton) 0.dp else 18.dp,
    ) {
      Column {
        AquaTitle(content = title)
        HorizontalDivider(color = Color.Black.copy(.37f))
        Column(Modifier.weight(1f, false).fillMaxWidth(), content = content)
        if (actions != null) {
          HorizontalDivider(color = scheme.outlineVariant)
          FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(2.dp)) { actions() }
        }
      }
    }
  }
}

@Composable
internal fun AquaSheet(title: String, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  AquaWindow(dismiss, { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) }, {
    AquaButton(dismiss, Modifier, true) { Text(stringResource(R.string.properties_close)) }
  }) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
      .verticalScroll(rememberScrollState()).padding(horizontal = if (LocalConsole.current?.custom == true || LocalConsole.current == Style.Ipod || LocalConsole.current == Style.Win11 || LocalConsole.current == Style.Next || LocalConsole.current == Style.Newton) 10.dp else 0.dp, vertical = 4.dp), content = content)
  }
}

@Composable
internal fun WindowPrompt(
  onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit,
  modifier: Modifier = Modifier.popup(AlertDialogDefaults.shape), dismissButton: (@Composable () -> Unit)? = null,
  title: (@Composable () -> Unit)? = null, text: (@Composable () -> Unit)? = null,
  shape: Shape = AlertDialogDefaults.shape,
  containerColor: Color = AlertDialogDefaults.containerColor.panel(),
  titleContentColor: Color = AlertDialogDefaults.titleContentColor,
  textContentColor: Color = AlertDialogDefaults.textContentColor,
  properties: DialogProperties? = null,
) {
  if (!LocalAqua.current) {
    AlertDialog(onDismissRequest, confirmButton, modifier, dismissButton, title = title, text = text,
      shape = shape, containerColor = containerColor, titleContentColor = titleContentColor,
      textContentColor = textContentColor, properties = properties ?: DialogProperties())
    return
  }
  AquaWindow(onDismissRequest, { if (title != null) title() else Text(stringResource(R.string.app_name)) },
    { dismissButton?.invoke(); confirmButton() }, modifier,
    properties ?: DialogProperties(usePlatformDefaultWidth = false)) {
    if (text != null) {
      Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        ProvideTextStyle(MaterialTheme.typography.bodyMedium, content = text)
      }
    }
  }
}

@Composable
internal fun PearlButton(
  onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
  shape: Shape = ButtonDefaults.textShape, contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
  content: @Composable RowScope.() -> Unit,
) {
  if (LocalAqua.current) AquaButton(onClick, modifier, enabled, primary = false, content = content)
  else TextButton(onClick, modifier, enabled, shape = shape, contentPadding = contentPadding, content = content)
}

@Composable
internal fun BorderButton(
  onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
  contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit,
) {
  if (LocalAqua.current) AquaButton(onClick, modifier, enabled, primary = false, content = content)
  else if (LocalAero.current || LocalMetro.current) ActionButton(onClick, modifier, enabled, content)
  else if (LocalGlass.current) Button(onClick, modifier.crystal(), enabled, contentPadding = contentPadding,
    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.primary), content = content)
  else OutlinedButton(onClick, modifier, enabled, contentPadding = contentPadding, content = content)
}

@Composable
internal fun ToolButton(
  onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
  colors: IconButtonColors = IconButtonDefaults.iconButtonColors(), content: @Composable () -> Unit,
) {
  if (!LocalAqua.current) {
    IconButton(onClick, modifier, enabled, colors = colors, content = content)
    return
  }
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  Box(modifier.size(48.dp).clickable(source, null, enabled, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center) {
    Box(Modifier.size(40.dp, 31.dp).bezel(down), contentAlignment = Alignment.Center) {
      val ink = if (down) Color.White else MaterialTheme.colorScheme.onSurface
      CompositionLocalProvider(LocalContentColor provides if (enabled) ink else ink.copy(.42f), content = content)
    }
  }
}

@Composable
internal fun MenuEntry(
  text: @Composable () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier,
  leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null, enabled: Boolean = true,
) {
  if (!LocalAqua.current) {
    DropdownMenuItem(text, onClick, modifier, leadingIcon, trailingIcon, enabled)
    return
  }
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val hover by source.collectIsHoveredAsState()
  val focused by source.collectIsFocusedAsState()
  val active = enabled && (pressed || hover || focused)
  val palm = LocalConsole.current == Style.Palm
  val ink = if (active || palm) Color.White else MaterialTheme.colorScheme.onSurface
  Row(modifier.fillMaxWidth().heightIn(min = 48.dp).then(if (palm) Modifier.palmLine() else Modifier).then(if (active) Modifier.background(LocalConsole.current?.active() ?: selection) else Modifier)
    .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
    .padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    CompositionLocalProvider(LocalContentColor provides if (enabled) ink else ink.copy(.47f)) {
      if (leadingIcon != null) Box(Modifier.size(23.dp), contentAlignment = Alignment.Center) { leadingIcon() }
      Box(Modifier.weight(1f)) { ProvideTextStyle(MaterialTheme.typography.bodyMedium, content = text) }
      trailingIcon?.invoke()
    }
  }
}

internal val selection = Brush.verticalGradient(listOf(Color(0xFF437FCE), Color(0xFF2259B4)))

@Composable
internal fun AquaMenu(expanded: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  if (LocalConsole.current == Style.Beos) return BeMenu(expanded, dismiss, content)
  if (LocalConsole.current == Style.Mobile65) return Mobile65Menu(expanded, dismiss, content)
  if (LocalConsole.current == Style.S60) return S60Menu(expanded, dismiss, content)
  val colors = MaterialTheme.colorScheme
  if (LocalConsole.current == Style.Ipod) {
    if (expanded) Dialog(dismiss) {
      Surface(Modifier.widthIn(max = 330.dp).fillMaxWidth().padding(6.dp),
        border = BorderStroke(1.dp, colors.outline.copy(.67f))) {
        Column(Modifier.verticalScroll(rememberScrollState()), content = content)
      }
    }
    return
  }
  val palm = LocalConsole.current == Style.Palm
  val newton = LocalConsole.current == Style.Newton
  DropdownMenu(expanded, dismiss, modifier = Modifier.widthIn(min = 184.dp, max = 330.dp),
    shape = RoundedCornerShape(LocalConsole.current?.radius() ?: 6.dp), containerColor = if (palm) Color(0xf1353739) else colors.surface.copy(.985f),
    tonalElevation = 0.dp, shadowElevation = if (newton) 0.dp else 12.dp,
    border = if (newton) BorderStroke(2.dp, colors.onSurface) else BorderStroke(1.dp, colors.outline.copy(.67f))) {
    if (palm) CompositionLocalProvider(LocalContentColor provides Color.White) {
      Column(Modifier.background(palmPanel), content = content)
    }
    else content()
  }
}

@Composable
internal fun AquaCheck(
  checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  if (!LocalAqua.current) {
    Checkbox(checked, onCheckedChange, modifier, enabled)
    return
  }
  val touch = if (onCheckedChange == null) Modifier else Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
    .toggleable(checked, enabled, Role.Checkbox, onValueChange = onCheckedChange)
  Box(modifier.then(touch).alpha(if (enabled) 1f else .45f), contentAlignment = Alignment.Center) {
    AquaMark(checked)
  }
}

@Composable
internal fun AquaMark(checked: Boolean, partial: Boolean = false) {
  if (LocalConsole.current == Style.Beos) return BeMark(checked, partial)
  if (LocalConsole.current == Style.Newton) return NewtonMark(checked, partial)
  Box(Modifier.size(20.dp).bezel(active = checked || partial), contentAlignment = Alignment.Center) {
    if (partial) Spacer(Modifier.size(12.dp, 3.dp).background(Color.White, CircleShape))
    else if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Color.White)
  }
}

@Composable
internal fun AquaRadio(
  selected: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier,
  colors: RadioButtonColors = RadioButtonDefaults.colors(),
) {
  if (!LocalAqua.current) {
    RadioButton(selected, onClick, modifier, colors = colors)
    return
  }
  val touch = if (onClick == null) Modifier else Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
    .selectable(selected, role = Role.RadioButton, onClick = onClick)
  if (LocalConsole.current == Style.Newton) {
    Box(modifier.then(touch), contentAlignment = Alignment.Center) {
      val ink = MaterialTheme.colorScheme.onSurface
      Box(Modifier.size(18.dp).border(1.5.dp, ink, CircleShape), contentAlignment = Alignment.Center) {
        if (selected) Spacer(Modifier.size(10.dp).background(ink, CircleShape))
      }
    }
    return
  }
  if (LocalConsole.current == Style.Next) {
    Box(modifier.then(touch), contentAlignment = Alignment.Center) {
      Box(Modifier.size(20.dp).background(Color.LightGray).stepEdge(true), contentAlignment = Alignment.Center) {
        if (selected) Spacer(Modifier.size(10.dp).background(Color.Black, CircleShape))
      }
    }
    return
  }
  val brush = if (selected) LocalConsole.current?.active() ?: aquaBlue else if (AquaNight) graphite else pearl
  Box(modifier.then(touch), contentAlignment = Alignment.Center) {
    Box(Modifier.size(20.dp).border(1.dp, Color.Black.copy(.48f), CircleShape).background(brush, CircleShape),
      contentAlignment = Alignment.Center) {
      if (selected) Spacer(Modifier.size(8.dp).background(Color.White, CircleShape))
    }
  }
}

@Composable
internal fun PalmSwitch(checked: Boolean) {
  val travel by animateDpAsState(if (checked) 27.dp else 0.dp,
    if (LocalMotion.current) tween(150) else androidx.compose.animation.core.snap(), label = "switch")
  val track = if (checked) Style.Palm.active() else palmBar
  Box(Modifier.size(57.dp, 30.dp).background(track, CircleShape)
    .border(1.dp, Color.Black.copy(.5f), CircleShape).padding(2.dp)) {
    Box(Modifier.offset { IntOffset(travel.roundToPx(), 0) }.size(26.dp).background(pearl, CircleShape)
      .border(1.dp, Color.Black.copy(.36f), CircleShape), contentAlignment = Alignment.Center) {
      Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(3) { Spacer(Modifier.size(1.dp, 10.dp).background(Color.Black.copy(.28f))) }
      }
    }
  }
}

@Composable
internal fun PreferenceSwitch(
  checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?,
  colors: SwitchColors = if (LocalGlass.current) SwitchDefaults.colors(
    checkedTrackColor = Color(0xFF34C759), checkedThumbColor = Color.White,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.Transparent,
  ) else SwitchDefaults.colors(),
) {
  val style = LocalConsole.current
  if (style == Style.Palm || style in listOf(Style.Ipod, Style.Switch, Style.Unity, Style.Ios6, Style.Sense, Style.Walkman, Style.TouchWiz, Style.Win11, Style.Holo, Style.Xbox, Style.Ps2)) {
    val tap = if (onCheckedChange == null) Modifier else Modifier.heightIn(min = 48.dp)
      .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
    Box(tap, contentAlignment = Alignment.Center) {
      if (style == Style.Palm) PalmSwitch(checked) else ClassicSwitch(checkNotNull(style), checked)
    }
  } else if (LocalAqua.current) AquaCheck(checked, onCheckedChange)
  else Switch(checked, onCheckedChange, colors = colors)
}

@Composable
internal fun ScopeButton(
  selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
  modifier: Modifier = Modifier, enabled: Boolean = true,
  leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
  shape: Shape = FilterChipDefaults.shape, colors: SelectableChipColors = FilterChipDefaults.filterChipColors(),
  border: BorderStroke? = FilterChipDefaults.filterChipBorder(enabled, selected),
) {
  val glass = LocalGlass.current
  if (!LocalAqua.current && !glass) {
    FilterChip(selected, onClick, label, modifier, enabled, leadingIcon, trailingIcon,
      shape = shape, colors = colors, border = border)
    return
  }
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  Box(modifier.heightIn(min = 48.dp).semantics { this.selected = selected }
    .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
    .alpha(if (enabled) 1f else .46f), contentAlignment = Alignment.Center) {
    val surface = if (glass) Modifier.crystal(CircleShape, selected || down)
      else Modifier.bezel(pressed = selected || down)
    Row(surface.heightIn(min = if (glass) 36.dp else 32.dp).padding(horizontal = if (glass) 14.dp else 10.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
      val ink = when {
        !down && !selected -> MaterialTheme.colorScheme.onSurface
        glass -> MaterialTheme.colorScheme.onPrimary
        else -> Color.White
      }
      CompositionLocalProvider(LocalContentColor provides ink) {
        if (leadingIcon != null) Box(Modifier.size(17.dp)) { leadingIcon() }
        ProvideTextStyle(if (glass) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium, label)
        if (trailingIcon != null) Box(Modifier.size(18.dp)) { trailingIcon() }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AquaSlider(
  value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
  valueRange: ClosedFloatingPointRange<Float> = 0f..1f, onValueChangeFinished: (() -> Unit)? = null,
  colors: SliderColors = SliderDefaults.colors(), interactionSource: MutableInteractionSource? = null,
) {
  val source = interactionSource ?: remember { MutableInteractionSource() }
  if (!LocalAqua.current) {
    Slider(value, onValueChange, modifier, enabled, valueRange, onValueChangeFinished = onValueChangeFinished,
      colors = colors, interactionSource = source)
    return
  }
  val next = LocalConsole.current == Style.Next
  val state = key(valueRange) { rememberSliderState(value, 0, valueRange) }
  state.value = value
  Slider(
    state = state, onValueChange = onValueChange, onValueChangeFinished = onValueChangeFinished,
    modifier = modifier.alpha(if (enabled) 1f else .45f), enabled = enabled, interactionSource = source,
    thumb = {
      if (next) Box(Modifier.size(21.dp, 23.dp).background(Color.LightGray).stepEdge(), contentAlignment = Alignment.Center) {
        Spacer(Modifier.size(5.dp).background(Color.Black, CircleShape))
      } else Spacer(Modifier.size(20.dp).border(1.dp, Color.Black.copy(.6f), CircleShape).background(pearl, CircleShape))
    },
    track = {
      val filled = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start).coerceAtLeast(.0001f)).coerceIn(0f, 1f)
      val track = if (next) Modifier.height(15.dp).background(Color.Gray).stepEdge(true)
        else Modifier.height(8.dp).clip(CircleShape).background(inset).border(1.dp, Color.Black.copy(.45f), CircleShape)
      Box(Modifier.fillMaxWidth().then(track)) {
        Spacer(Modifier.fillMaxWidth(filled).fillMaxHeight().background(LocalConsole.current?.active() ?: aquaBlue))
      }
    },
  )
}

@Composable
internal fun Spinner(
  modifier: Modifier = Modifier, color: Color = ProgressIndicatorDefaults.circularColor,
  strokeWidth: Dp = ProgressIndicatorDefaults.CircularStrokeWidth,
) {
  if (!LocalAqua.current) {
    CircularProgressIndicator(modifier, color, strokeWidth)
    return
  }
  val console = LocalConsole.current
  if (console?.classic == true) return ClassicSpinner(console, modifier, phase())
  val shade = LocalContentColor.current
  val phase = phase()
  Canvas(modifier.size(26.dp).progressSemantics()) {
    val r = size.minDimension / 2
    for (i in 0..11) {
      val intensity = ((12 + i - (phase() * 12).toInt()) % 12 + 1) / 12f
      rotate(30f * i) {
        drawLine(shade.copy(alpha = intensity), center - Offset(0f, r * .46f),
          center - Offset(0f, r * .9f), r * .16f, StrokeCap.Round)
      }
    }
  }
}

@Composable
private fun phase(): () -> Float {
  if (!LocalMotion.current) return { 0f }
  val animation = rememberInfiniteTransition(label = "activity")
  val value = animation.animateFloat(0f, 1f, infiniteRepeatable(tween(840, easing = LinearEasing)), label = "phase")
  return { value.value }
}

@Composable
internal fun Meter(
  modifier: Modifier = Modifier, color: Color = ProgressIndicatorDefaults.linearColor,
  trackColor: Color = ProgressIndicatorDefaults.linearTrackColor,
  strokeCap: StrokeCap = ProgressIndicatorDefaults.LinearStrokeCap,
) {
  if (!LocalAqua.current) {
    LinearProgressIndicator(modifier, color, trackColor, strokeCap)
    return
  }
  val stripes = phase()
  val frame = if (LocalConsole.current == Style.Next) Modifier.background(Color.DarkGray).stepEdge(true)
    else Modifier.clip(CircleShape).background(LocalConsole.current?.active() ?: aquaBlue)
      .border(1.dp, Color.Black.copy(.36f), CircleShape)
  Canvas(modifier.fillMaxWidth().height(11.dp).then(frame).progressSemantics()) {
    val gap = 16.dp.toPx()
    var x = (stripes() - 1f) * gap
    while (x <= size.width + size.height) {
      drawLine(Color.White.copy(.28f), Offset(x, 0f), Offset(x - size.height, size.height), gap / 2)
      x += gap
    }
  }
}

@Composable
internal fun Meter(
  progress: () -> Float, modifier: Modifier = Modifier, color: Color = ProgressIndicatorDefaults.linearColor,
  trackColor: Color = ProgressIndicatorDefaults.linearTrackColor,
  strokeCap: StrokeCap = ProgressIndicatorDefaults.LinearStrokeCap,
  gapSize: Dp = ProgressIndicatorDefaults.LinearIndicatorTrackGapSize,
  drawStopIndicator: (androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit)? = null,
) {
  if (!LocalAqua.current) {
    if (drawStopIndicator != null) LinearProgressIndicator(progress, modifier, color, trackColor, strokeCap, gapSize, drawStopIndicator)
    else LinearProgressIndicator(progress, modifier, color, trackColor, strokeCap, gapSize)
    return
  }
  val value = progress().coerceIn(0f, 1f)
  val frame = if (LocalConsole.current == Style.Next) Modifier.background(Color.Gray).stepEdge(true)
    else Modifier.clip(CircleShape).background(inset).border(1.dp, Color.Black.copy(.36f), CircleShape)
  Box(modifier.fillMaxWidth().height(11.dp).then(frame).progressSemantics(value)) {
    Spacer(Modifier.fillMaxHeight().fillMaxWidth(value).background(LocalConsole.current?.active() ?: aquaBlue))
  }
}

@Composable
private fun FieldFrame(
  source: MutableInteractionSource, invalid: Boolean, label: (@Composable () -> Unit)?,
  leading: (@Composable () -> Unit)?, trailing: (@Composable () -> Unit)?,
  suffix: (@Composable () -> Unit)?, supporting: (@Composable () -> Unit)?,
  input: @Composable () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val focused by source.collectIsFocusedAsState()
  val glass = LocalGlass.current
  val line = when {
    invalid -> scheme.error
    focused -> scheme.primary
    glass -> Color.Transparent
    else -> scheme.outline
  }
  val shape = RoundedCornerShape(when {
    glass -> 14.dp
    LocalMetro.current -> 0.dp
    LocalAero.current -> 2.dp
    else -> LocalConsole.current?.radius()?.coerceAtMost(14.dp) ?: 4.dp
  })
  val fill = if (glass) scheme.surfaceContainerHighest.copy(.66f) else scheme.surface
  val caption = if (invalid) scheme.error else scheme.onSurfaceVariant
  Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
    if (label != null) CompositionLocalProvider(LocalContentColor provides caption) {
      ProvideTextStyle(MaterialTheme.typography.labelMedium, label)
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).background(fill, shape)
      .border(if (focused && !glass) 2.dp else 1.dp, line, shape).padding(horizontal = 12.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
      leading?.invoke()
      Box(Modifier.weight(1f)) { input() }
      suffix?.invoke()
      trailing?.invoke()
    }
    if (supporting != null) CompositionLocalProvider(LocalContentColor provides caption) {
      ProvideTextStyle(MaterialTheme.typography.bodySmall, supporting)
    }
  }
}

@Composable
internal fun EntryField(
  value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
  enabled: Boolean = true, textStyle: TextStyle = LocalTextStyle.current,
  label: (@Composable () -> Unit)? = null, leadingIcon: (@Composable () -> Unit)? = null,
  trailingIcon: (@Composable () -> Unit)? = null, suffix: (@Composable () -> Unit)? = null,
  supportingText: (@Composable () -> Unit)? = null, isError: Boolean = false,
  visualTransformation: VisualTransformation = VisualTransformation.None,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default,
  singleLine: Boolean = false, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE, minLines: Int = 1,
  shape: Shape = OutlinedTextFieldDefaults.shape,
) {
  if (!LocalAqua.current && !LocalGlass.current && !LocalMetro.current && !LocalAero.current && !LocalXmb.current) {
    OutlinedTextField(value, onValueChange, modifier, enabled, textStyle = textStyle,
      label = label, leadingIcon = leadingIcon, trailingIcon = trailingIcon, suffix = suffix,
      supportingText = supportingText, isError = isError, visualTransformation = visualTransformation,
      keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, singleLine = singleLine,
      maxLines = maxLines, minLines = minLines, shape = shape)
    return
  }
  val source = remember { MutableInteractionSource() }
  val colors = MaterialTheme.colorScheme
  BasicTextField(value, onValueChange, modifier.alpha(if (enabled) 1f else .5f), enabled,
    textStyle = textStyle.copy(color = colors.onSurface), keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions, singleLine = singleLine, minLines = minLines, maxLines = maxLines,
    visualTransformation = visualTransformation, cursorBrush = SolidColor(colors.primary), interactionSource = source,
    decorationBox = { FieldFrame(source, isError, label, leadingIcon, trailingIcon, suffix, supportingText, it) })
}

@Composable
internal fun EntryField(
  value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, modifier: Modifier = Modifier,
  enabled: Boolean = true, textStyle: TextStyle = LocalTextStyle.current, label: @Composable () -> Unit,
  isError: Boolean, keyboardOptions: KeyboardOptions, keyboardActions: KeyboardActions,
  singleLine: Boolean, colors: TextFieldColors,
) {
  if (!LocalAqua.current && !LocalGlass.current && !LocalMetro.current && !LocalAero.current && !LocalXmb.current) {
    OutlinedTextField(value, onValueChange, modifier, enabled, textStyle = textStyle, label = label,
      isError = isError, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
      singleLine = singleLine, colors = colors)
    return
  }
  val source = remember { MutableInteractionSource() }
  val scheme = MaterialTheme.colorScheme
  BasicTextField(value, onValueChange, modifier.alpha(if (enabled) 1f else .5f), enabled,
    textStyle = textStyle.copy(color = scheme.onSurface), keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions, singleLine = singleLine, interactionSource = source,
    cursorBrush = SolidColor(scheme.primary),
    decorationBox = { FieldFrame(source, isError, label, null, null, null, null, it) })
}

@Composable
internal fun PreferenceLine(
  shapes: ListItemShapes, modifier: Modifier = Modifier, enabled: Boolean = true,
  leadingContent: (@Composable () -> Unit)? = null, trailingContent: (@Composable () -> Unit)? = null,
  supportingContent: (@Composable () -> Unit)? = null, colors: ListItemColors,
  onClick: (() -> Unit)? = null, selected: Boolean? = null,
  checked: Boolean? = null, onCheckedChange: ((Boolean) -> Unit)? = null,
  onLongClick: (() -> Unit)? = null, onLongClickLabel: String? = null,
  content: @Composable () -> Unit,
) {
  if (!LocalAqua.current) {
    when {
      checked != null && onCheckedChange != null ->
        SegmentedListItem(checked, onCheckedChange, shapes, modifier, enabled, leadingContent, trailingContent,
          supportingContent = supportingContent, colors = colors, content = content)
      selected != null && onClick != null ->
        SegmentedListItem(selected, onClick, shapes, modifier, enabled, leadingContent, trailingContent,
          supportingContent = supportingContent, colors = colors, content = content)
      onClick != null ->
        SegmentedListItem(onClick, shapes, modifier, enabled, leadingContent, trailingContent,
          supportingContent = supportingContent, onLongClick = onLongClick, onLongClickLabel = onLongClickLabel,
          colors = colors, content = content)
      else -> SegmentedListItem(shapes, modifier, enabled, leadingContent, trailingContent,
        supportingContent = supportingContent, colors = colors, content = content)
    }
    return
  }
  val scheme = MaterialTheme.colorScheme
  val active = selected == true
  val interaction = when {
    checked != null && onCheckedChange != null -> Modifier.toggleable(checked, enabled, Role.Checkbox, onValueChange = onCheckedChange)
    selected != null && onClick != null -> Modifier.selectable(selected, enabled, Role.RadioButton, onClick = onClick)
    onClick != null -> Modifier.combinedClickable(enabled = enabled, onLongClick = onLongClick,
      onLongClickLabel = onLongClickLabel, onClick = onClick)
    else -> Modifier
  }
  val fill = if (active) Modifier.background(LocalConsole.current?.active() ?: selection) else Modifier.background(scheme.surface)
  Row(modifier.fillMaxWidth().then(fill).then(interaction).heightIn(min = 50.dp)
    .alpha(if (enabled) 1f else .5f).padding(horizontal = 12.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    CompositionLocalProvider(LocalContentColor provides if (active) Color.White else scheme.onSurface) {
      leadingContent?.invoke()
      Column(Modifier.weight(1f)) {
        ProvideTextStyle(MaterialTheme.typography.bodyLarge, content)
        if (supportingContent != null) {
          CompositionLocalProvider(LocalContentColor provides if (active) Color.White else scheme.onSurfaceVariant) {
            ProvideTextStyle(MaterialTheme.typography.bodySmall, supportingContent)
          }
        }
      }
      trailingContent?.invoke()
    }
  }
}

@Composable
internal fun Notice(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
  if (LocalAqua.current) Box(modifier) { com.local.filemanager.ui.browser.FinderFeedback(hostState, true) }
  else SnackbarHost(hostState, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerPanel(
  title: String, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
  if (LocalAqua.current) {
    AquaWindow(onDismissRequest, { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }, {
      AquaButton(onDismissRequest, Modifier, true) { Text(stringResource(R.string.review_done)) }
    }, content = content)
  } else if (LocalAero.current) AeroDialog(title, onDismissRequest, scrollable = false, content = content)
  else WindowSheet(onDismissRequest, partial = true, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WindowSheet(
  dismiss: () -> Unit, partial: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
  if (LocalXmb.current) {
    SidePanel(dismiss, false, content)
    return
  }
  val colors = MaterialTheme.colorScheme
  val shape = if (LocalMetro.current) RectangleShape else RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
  val states = if (partial) SheetValue.entries.toSet() else setOf(SheetValue.Hidden, SheetValue.Expanded)
  ModalBottomSheet(
    onDismissRequest = dismiss, modifier = Modifier.popup(shape), shape = shape,
    sheetState = rememberBottomSheetState(SheetValue.Hidden, states),
    containerColor = if (LocalMetro.current) colors.surfaceContainerHigh else colors.surfaceContainerLow.panel(),
    contentColor = colors.onSurface, content = content,
  )
}

@Composable
internal fun TonalTool(
  onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit,
) {
  if (LocalAqua.current) ToolButton(onClick, modifier, enabled, content = content)
  else FilledTonalIconButton(onClick, modifier, enabled, content = content)
}

@Composable
internal fun TonalAction(
  onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
  colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(), content: @Composable RowScope.() -> Unit,
) {
  if (LocalAqua.current) AquaButton(onClick, modifier, enabled, content = content)
  else FilledTonalButton(onClick, modifier, enabled, colors = colors, content = content)
}
