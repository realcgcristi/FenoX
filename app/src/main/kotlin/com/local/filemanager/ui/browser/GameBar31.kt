package com.local.filemanager.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.filemanager.R
import com.local.filemanager.data.Style
import com.local.filemanager.ui.home.*
import com.local.filemanager.ui.theme.AquaNight
import com.local.filemanager.ui.theme.LocalConsole

@Composable
internal fun GameBar31(
  selecting: Boolean, searching: Boolean, path: @Composable () -> Unit, folder: String, finder: @Composable RowScope.() -> Unit,
  title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit,
) {
  val sony = LocalConsole.current == Style.Ps4
  val compact = LocalConfiguration.current.screenHeightDp < 445
  val active = selecting || searching
  var collapsed by rememberSaveable { mutableStateOf(false) }
  val palette = MaterialTheme.colorScheme
  val accent = if (sony) Color.White else horizonAccent(AquaNight)
  val ink = if (sony) Color.White else palette.onSurface
  val format = if (sony) orbitType else horizonType
  CompositionLocalProvider(LocalContentColor provides ink) {
    Box(Modifier.fillMaxWidth().background(if (sony) orbitBlue else palette.surface)) {
      if (sony) Ps4Backdrop(Modifier.matchParentSize())
      Column(Modifier.fillMaxWidth().statusBarsPadding()) {
        if (!active && !compact) {
          Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = stringResource(R.string.more_options)) {
            collapsed = !collapsed
          }.heightIn(min = 48.dp).padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (sony) Ps4Icon("folder", Modifier.size(26.dp))
            else SwitchIcon("folder", Modifier.size(27.dp))
            Text(folder, Modifier.weight(1f).semantics { heading() }, color = ink, style = format,
              fontSize = if (sony) 21.sp else 18.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(clock(), color = ink, style = format, fontSize = 14.sp, maxLines = 1)
            Icon(if (collapsed) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp, null, tint = ink)
          }
          Spacer(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(ink.copy(.5f)))
        }
        if (!active && (!collapsed || compact)) path()
        Row(Modifier.fillMaxWidth().background(if (sony) Color.Black.copy(.14f) else Color.Transparent)
          .heightIn(min = 48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
          if (active) {
            navigationIcon()
            val field = if (!searching) Modifier else Modifier.background(palette.surface)
              .border(1.5.dp, accent).heightIn(min = 36.dp).padding(horizontal = 8.dp, vertical = 5.dp)
            Box(Modifier.weight(1f).then(field), contentAlignment = Alignment.CenterStart) { title() }
          } else finder()
          actions()
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(if (active) accent else ink.copy(.19f)))
      }
    }
  }
}
