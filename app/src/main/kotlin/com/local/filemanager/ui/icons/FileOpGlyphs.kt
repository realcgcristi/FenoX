package com.local.filemanager.ui.icons

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import com.local.filemanager.ui.theme.AquaMark
import com.local.filemanager.ui.theme.LocalAqua
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.LocalDots
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun CopyGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.Rounded.ContentCopy, null, modifier, tint)

@Composable
fun CutGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.Rounded.ContentCut, null, modifier, tint)

@Composable
fun PasteGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.Rounded.ContentPaste, null, modifier, tint)

@Composable
fun RenameGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.Rounded.DriveFileRenameOutline, null, modifier, tint)

@Composable
fun ShareGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.Rounded.Share, null, modifier, tint)

@Composable
fun OpenWithGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier, tint)

@Composable
fun DeleteGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.Rounded.Delete, null, modifier, tint)

@Composable
fun BookmarkGlyph(
  modifier: Modifier = Modifier,
  tint: Color = LocalContentColor.current,
  filled: Boolean = false,
) = Icon(if (filled) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, null, modifier, tint)

@Composable
fun CompressGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.Rounded.FolderZip, null, modifier, tint)

@Composable
fun InfoGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.Rounded.Info, null, modifier, tint)

@Composable
fun SettingsGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.Rounded.Settings, null, modifier, tint)

@Composable
fun CheckGlyph(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
  Icon(Icons.Rounded.Check, null, modifier, tint)

@Composable
fun SelectionCheckGlyph(selected: Boolean, modifier: Modifier = Modifier.size(22.dp)) {
  if (LocalAqua.current) {
    Box(modifier, contentAlignment = Alignment.Center) { AquaMark(selected) }
    return
  }
  Icon(
    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
    contentDescription = null,
    modifier = modifier,
    tint = when {
      !selected -> MaterialTheme.colorScheme.outline
      LocalDots.current -> MaterialTheme.colorScheme.error
      else -> MaterialTheme.colorScheme.primary
    },
  )
}
