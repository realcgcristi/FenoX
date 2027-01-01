package com.local.filemanager.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.ui.browser.Bindings
import com.local.filemanager.ui.browser.Command
import com.local.filemanager.ui.home.*
import com.local.filemanager.ui.theme.appearance
import com.local.filemanager.ui.theme.classicBar

private val phoneText = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 18.sp,
  lineHeight = 23.sp, color = Color.White)
private val emboss = Shadow(Color.Black.copy(.65f), Offset(0f, 1.5f), 1.5f)
private val touchBand = Brush.verticalGradient(0f to Color(0xff476481), .08f to Color(0xff334d68),
  .93f to Color(0xff22374b), 1f to Color(0xff121c25))
private val manilaDown = Brush.verticalGradient(listOf(Color(0xff75b402), Color(0xff487200)))
private val touchDown = Brush.verticalGradient(listOf(Color(0xff24608e), Color(0xff14436d)))
private val holoDown = SolidColor(holoBlue.copy(.44f))

@Composable
private fun Modifier.press(style: Style, open: () -> Unit): Modifier {
  val source = remember { MutableInteractionSource() }
  val down by source.collectIsPressedAsState()
  val focused by source.collectIsFocusedAsState()
  val face = if (down || focused) background(when (style) {
    Style.Sense -> manilaDown
    Style.TouchWiz -> touchDown
    else -> holoDown
  }) else this
  return face.clickable(source, null, role = Role.Button, onClick = open)
}

@Composable
internal fun PhoneHeading(style: Style, title: String, back: () -> Unit) {
  val sense = style == Style.Sense
  val touch = style == Style.TouchWiz
  val up = stringResource(R.string.navigate_up)
  val band = if (sense) Modifier.senseShade() else Modifier.classicBar(style, true, true)
  Column(Modifier.fillMaxWidth().background(Color.Black).statusBarsPadding()) {
    Row(Modifier.fillMaxWidth().then(band), verticalAlignment = Alignment.CenterVertically) {
      Row(Modifier.height(48.dp).width(if (sense) 48.dp else 56.dp).press(style, back)
        .semantics { contentDescription = up },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        val arrow = Icons.AutoMirrored.Filled.KeyboardArrowLeft
        if (sense) Silver(arrow, null, true, Modifier.size(33.dp)) else {
          Icon(arrow, null, Modifier.size(18.dp), tint = Color.White)
          Image(painterResource(if (touch) R.drawable.touch30_settings else R.drawable.holo30_ic_launcher_settings),
            null, Modifier.size(if (touch) 38.dp else 32.dp))
        }
      }
      Text(title, Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 5.dp).semantics { heading() },
        style = when {
          sense -> senseHeading.copy(textAlign = TextAlign.Center)
          touch -> phoneText.copy(fontWeight = FontWeight.Bold, shadow = emboss)
          else -> phoneText.copy(fontSize = 19.sp)
        }, color = Color.White)
      Spacer(Modifier.width(if (sense) 48.dp else 12.dp))
    }
    if (style == Style.Holo) Spacer(Modifier.fillMaxWidth().height(2.dp).background(Color(0xff353535)))
  }
}

@Composable
internal fun PhonePreferences(style: Style, sections: List<Pair<Int, List<Preference>>>) {
  val context = LocalContext.current
  val prefs = SettingsStore.get(context)
  val language by prefs.appLanguage.collectAsStateWithLifecycle()
  val mode by prefs.themeMode.collectAsStateWithLifecycle()
  val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
  val sense = style == Style.Sense
  val touch = style == Style.TouchWiz
  val body = when {
    sense -> Modifier.senseFloor().padding(horizontal = 19.dp)
    touch -> Modifier.background(Color(0xff101b26))
    else -> Modifier.background(Brush.verticalGradient(listOf(Color.Black, Color(0xff262626)))).padding(horizontal = 16.dp)
  }
  Column(Modifier.fillMaxWidth().then(body)) {
    for ((section, items) in sections) {
      if (!sense) {
        val title = stringResource(if (section == R.string.settings_language) R.string.settings_languages_and_input else section)
        if (touch) Text(title, Modifier.fillMaxWidth().background(touchBand).padding(horizontal = 12.dp, vertical = 5.dp)
          .semantics { heading() }, style = phoneText.copy(fontSize = 14.sp, lineHeight = 18.sp,
            fontWeight = FontWeight.Bold, color = Color(0xffb3dffe), shadow = emboss))
        else {
          Text(title.uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]), Modifier.padding(top = 12.dp, bottom = 3.dp).semantics { heading() },
            style = phoneText.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
            color = Color(0xffbababa))
          Spacer(Modifier.fillMaxWidth().height(2.dp).background(Color(0xff565656)))
        }
      }
      for ((index, item) in items.withIndex()) {
        val detail = when (item.title) {
          R.string.interface_style -> style.title
          R.string.settings_appearance -> stringResource(themes.first { it.mode == style.appearance(mode) }.title)
          R.string.settings_language -> language.label()
          R.string.settings_about -> stringResource(R.string.settings_version, version)
          R.string.ocr_packs -> if (sense) stringResource(R.string.ocr_search) else null
          R.string.home_actions -> if (sense) remember(context) { Bindings(context) }.label(Command.Actions) else null
          else -> null
        }
        if (sense) {
          Row(Modifier.fillMaxWidth().senseRule().press(style, item.open).heightIn(min = 66.dp)
            .padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(17.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Silver(glyph(item), null, true, Modifier.size(36.dp))
            Column(Modifier.weight(1f)) {
              Text(stringResource(item.title), style = senseBody, color = Color.White)
              if (detail != null) Text(detail, style = senseCaption, color = Color(0xffccccce))
            }
          }
        } else {
          if (index > 0) Spacer(Modifier.fillMaxWidth().height(1.dp)
            .background(if (touch) Color(0xff2e4050) else Color(0xff383838)))
          Row(Modifier.fillMaxWidth().press(style, item.open).heightIn(min = if (touch) 56.dp else 49.dp)
            .padding(horizontal = if (touch) 14.dp else 0.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(if (touch) 14.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val art = if (touch) when (item.title) {
              R.string.settings_appearance -> R.drawable.touch30_pictures
              R.string.interface_style -> R.drawable.touch30_drive
              R.string.setup_title -> R.drawable.touch30_storage
              else -> touchArt(item.icon)
            } else when (item.title) {
              R.string.home_actions -> R.drawable.holo30_ic_menu_search_holo_dark
              R.string.setup_title -> R.drawable.holo30_ic_settings_sync
              R.string.toolbar -> R.drawable.holo30_ic_menu_view_list
              else -> null
            }
            val icon = Modifier.size(if (touch) 31.dp else 25.dp)
            if (art != null) Image(painterResource(art), null, icon)
            else Icon(glyph(item), null, icon, tint = Color.White)
            Column(Modifier.weight(1f)) {
              Text(stringResource(item.title), style = if (touch) phoneText.copy(shadow = emboss) else phoneText)
              if (detail != null) Text(detail, style = phoneText.copy(fontSize = 14.sp, lineHeight = 18.sp),
                color = if (touch) Color(0xffa4cfe6) else Color(0xffbbbbbb))
            }
          }
        }
      }
    }
  }
}

private fun glyph(item: Preference) = when (item.title) {
  R.string.interface_style -> Icons.Filled.PhoneAndroid
  R.string.settings_appearance -> Icons.Filled.BrightnessMedium
  R.string.home_actions -> Icons.Filled.Search
  R.string.toolbar -> Icons.Filled.ViewColumn
  R.string.shortcuts -> Icons.Filled.Keyboard
  R.string.settings_language -> Manila.globe
  R.string.ocr_packs -> Icons.Filled.TextFields
  R.string.setup_title -> Icons.Filled.Sync
  R.string.whats_new -> Icons.Filled.AccessTime
  else -> senseArt(item.icon)
}
