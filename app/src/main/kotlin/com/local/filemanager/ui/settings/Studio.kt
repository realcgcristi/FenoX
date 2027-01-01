package com.local.filemanager.ui.settings

import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.R
import com.local.filemanager.alias
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.data.ThemeMode
import com.local.filemanager.data.TransitionMode
import com.local.filemanager.ui.browser.BrowserSheet
import com.local.filemanager.ui.theme.*
import kotlinx.coroutines.*
import org.json.JSONObject

internal data class Trial(val style: Style, val mode: ThemeMode, val sound: Boolean, val motion: Boolean, val scale: Int) {
  fun save(prefs: SettingsStore) {
    prefs.style(style)
    prefs.setThemeMode(mode)
    prefs.sounds(sound)
    prefs.setTransitionMode(if (motion) TransitionMode.Fade else TransitionMode.Instant)
    prefs.typeScale(scale)
  }
  fun encode() = JSONObject().put("fenox", 1).put("style", style.name).put("mode", mode.name)
    .put("sound", sound).put("motion", motion).put("type", scale).toString()
  companion object {
    fun read(text: String): Trial {
      val source = JSONObject(text)
      require(source.getInt("fenox") == 1)
      return Trial(Style.valueOf(source.getString("style")), ThemeMode.valueOf(source.getString("mode")),
        source.getBoolean("sound"), source.getBoolean("motion"), source.getInt("type").also { require(it in 85..130) })
    }
  }
}

internal val LocalTrialActive = staticCompositionLocalOf { false }
internal val LocalTrial = staticCompositionLocalOf<(Trial?) -> Unit> { {} }

@Composable
internal fun LauncherSample(style: Style?, modifier: Modifier) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val icon by produceState<ImageBitmap?>(null, style, resources) {
    value = withContext(Dispatchers.IO) {
      runCatching {
        val info = context.packageManager.getActivityInfo(style.alias(context), PackageManager.MATCH_DISABLED_COMPONENTS)
        androidx.core.content.res.ResourcesCompat.getDrawable(resources, info.icon, null)?.toBitmap(180, 180)?.asImageBitmap()
      }.getOrNull()
    }
  }
  Box(modifier) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } }
}

@Composable
internal fun Studio(prefs: SettingsStore, dismiss: () -> Unit, initial: Trial? = null) {
  val context = LocalContext.current
  val trial = LocalTrial.current
  val scope = rememberCoroutineScope()
  var state by remember { mutableStateOf(initial ?: prefs.trial(prefs.style.value)) }
  var busy by remember { mutableStateOf(false) }
  fun io(uri: Uri?, read: Boolean) {
    if (uri == null) return
    val current = state
    scope.launch {
      busy = true
      try {
        val value = withContext(Dispatchers.IO) {
          if (read) context.contentResolver.openInputStream(uri)!!.bufferedReader().use {
            val chars = CharArray(16385)
            var n = 0
            while (n < chars.size) {
              val count = it.read(chars, n, chars.size - n)
              if (count < 0) break
              n += count
            }
            require(n < chars.size)
            Trial.read(String(chars, 0, n))
          } else {
            context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(current.encode()) }
            null
          }
        }
        if (value != null) state = value
        else Toast.makeText(context, R.string.review_done, Toast.LENGTH_SHORT).show()
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        Toast.makeText(context, R.string.style_file_error, Toast.LENGTH_LONG).show()
      } finally { busy = false }
    }
  }
  val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { io(it, true) }
  val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { io(it, false) }
  BrowserSheet(stringResource(R.string.style_studio), dismiss) {
    val style = state.style
    val original by prefs.original.collectAsStateWithLifecycle()
    val pinned by prefs.icon.collectAsStateWithLifecycle()
    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
      LauncherSample(if (original) null else pinned ?: style, Modifier.size(52.dp))
      Text(style.title, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleLarge)
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Style.entries.forEach { style ->
        ScopeButton(style == state.style, { state = prefs.trial(style) }, { Text(style.title) })
      }
    }
    val choices = themes.filter { style.appearance(it.mode) == it.mode }
    if (choices.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      choices.forEach { choice ->
        ScopeButton(choice.mode == style.appearance(state.mode), { state = state.copy(mode = choice.mode) }, { Text(stringResource(choice.title)) })
      }
    }
    @Composable fun check(label: Int, checked: Boolean, toggle: () -> Unit) {
      Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable(onClick = toggle), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        PreferenceSwitch(checked, null)
      }
    }
    check(R.string.settings_transitions, state.motion) { state = state.copy(motion = !state.motion) }
    check(R.string.interface_sounds, state.sound) { state = state.copy(sound = !state.sound) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
      BorderButton({ state = state.copy(scale = state.scale - 5) }, enabled = state.scale > 85) { Text("A−") }
      Text("${state.scale}%")
      BorderButton({ state = state.copy(scale = state.scale + 5) }, enabled = state.scale < 130) { Text("A+") }
    }
    PearlButton({ dismiss(); trial(state) }, Modifier.fillMaxWidth(), enabled = !busy) { Text(stringResource(R.string.style_preview)) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      BorderButton({ load.launch(arrayOf("application/json","text/plain")) }, Modifier.weight(1f), enabled = !busy) { Text(stringResource(R.string.style_import)) }
      BorderButton({ save.launch("FenoX-${state.style.name}.json") }, Modifier.weight(1f), enabled = !busy) { Text(stringResource(R.string.style_export)) }
    }
  }
}

@Composable
internal fun TrialBar(value: Trial, settings: SettingsStore, finish: () -> Unit) {
  Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    BorderButton(finish) { Text(stringResource(R.string.rename_cancel)) }
    Text(value.style.title, Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.labelLarge)
    PearlButton({ value.save(settings); finish() }) { Text(stringResource(R.string.review_done)) }
  }
}
