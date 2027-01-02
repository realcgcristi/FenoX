package com.local.filemanager.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.WindowSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.ui.theme.AeroDialog
import com.local.filemanager.ui.theme.AquaSheet
import com.local.filemanager.ui.theme.LocalAqua
import com.local.filemanager.ui.theme.LocalAero
import com.local.filemanager.ui.theme.LocalMetro
import com.local.filemanager.ui.theme.LocalXmb
import com.local.filemanager.ui.theme.Options
import com.local.filemanager.ui.theme.crystal

internal val sheetClose: Boolean
  @Composable get() = LocalAqua.current || com.local.filemanager.ui.theme.LocalGlass.current

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserSheet(title: String, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  if (com.local.filemanager.ui.theme.LocalGlass.current) {
    GlassSheet(title, dismiss, content = content)
    return
  }
  if (LocalAqua.current) {
    AquaSheet(title, dismiss, content)
    return
  }
  if (LocalXmb.current) {
    Options(dismiss) {
      Text(title, Modifier.padding(14.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
        maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
      content()
    }
    return
  }
  if (LocalAero.current) {
    AeroDialog(title, dismiss, content = content)
    return
  }
  WindowSheet(dismiss) {
    Column(
      Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Text(
        title, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp).semantics { heading() },
        style = if (LocalMetro.current) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
      )
      content()
    }
  }
}

@Composable
internal fun SheetAction(
  text: @Composable () -> Unit,
  leadingIcon: @Composable () -> Unit,
  onClick: () -> Unit,
) {
  if (LocalAqua.current) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(4.dp))
      .finderSurface(false, false, pressed)
      .clickable(source, null, role = Role.Button, onClick = onClick)
      .padding(horizontal = 10.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
      CompositionLocalProvider(LocalContentColor provides if (pressed) Color.White else MaterialTheme.colorScheme.onSurface) {
        leadingIcon()
        ProvideTextStyle(MaterialTheme.typography.bodyMedium, content = text)
      }
    }
    return
  }
  val shape = RoundedCornerShape(if (LocalMetro.current || LocalXmb.current) 0.dp else 18.dp)
  val surface = if (LocalAero.current) Modifier.aeroPress(onClick).padding(horizontal = 8.dp, vertical = 7.dp)
    else Modifier.clip(shape).crystal(shape).clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 10.dp)
  Row(
    Modifier.fillMaxWidth().heightIn(min = if (LocalAero.current) 48.dp else 52.dp).then(surface),
    horizontalArrangement = Arrangement.spacedBy(18.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    leadingIcon()
    text()
  }
}
