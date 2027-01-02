package com.local.filemanager

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.local.filemanager.ui.settings.LocalTrial
import com.local.filemanager.ui.settings.Trial
import com.local.filemanager.ui.settings.TrialBar
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.local.filemanager.data.AppLanguage
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.Style
import com.local.filemanager.ui.theme.appearance
import com.local.filemanager.ui.theme.dim
import com.local.filemanager.data.ThemeMode
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.ui.theme.FileManagerTheme
import com.local.filemanager.ui.theme.BackSurface
import com.local.filemanager.ui.theme.FoldLayout
import com.local.filemanager.ui.theme.InterfaceSounds
import com.local.filemanager.ui.home.IpodFrame
import com.local.filemanager.data.TransitionMode
import java.util.Locale

class FolderWindow : MainActivity()

open class MainActivity : FenoXActivity() {
  internal val shortcut = mutableStateOf<Intent?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    lifecycleScope.launch(Dispatchers.IO) {
      com.local.filemanager.data.RenameLog.recover(com.local.filemanager.data.FileRepository(applicationContext))
    }
    com.local.filemanager.ui.browser.watch(this)
    if (savedInstanceState == null && intent.action == "$packageName.shortcut") shortcut.value = intent
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    if (intent.action == "$packageName.shortcut") shortcut.value = intent
  }

  override fun onStop() {
    super.onStop()
    lifecycleScope.launch(Dispatchers.IO) { runCatching { refreshWidgets(applicationContext) } }
  }

  @Composable
  override fun Content(settings: SettingsStore) = MainNavigation(settingsStore = settings)
}

abstract class FenoXActivity : ComponentActivity() {
  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
      com.local.filemanager.data.ThumbnailLoader.clear()
  }

  @Composable
  protected abstract fun Content(settings: SettingsStore)

  /** Language this activity instance was attached with; a new choice recreates the activity. */
  private var attachedLanguage = AppLanguage.System

  override fun attachBaseContext(newBase: Context) {
    attachedLanguage = SettingsStore.readAppLanguage(newBase)
    super.attachBaseContext(attachedLanguage.localizedContext(newBase))
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (Build.VERSION.SDK_INT < 33) Locale.setDefault(resources.configuration.locales[0])

    enableEdgeToEdge()
    val settings = SettingsStore.get(this)
    // Connect (or reconnect) to the background audio service so the mini
    // player shows the current session right away.
    AudioPlayback.init(applicationContext)
    setContent {
      var trial by androidx.compose.runtime.remember { mutableStateOf<Trial?>(null) }
      val baseMode by settings.themeMode.collectAsStateWithLifecycle()
      val stored by settings.style.collectAsStateWithLifecycle()
      val style = trial?.style ?: stored
      val themeMode = style.appearance(trial?.mode ?: baseMode)
      val appLanguage by settings.appLanguage.collectAsStateWithLifecycle()
      val darkTheme = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark, ThemeMode.Amoled -> true
      }

      // Language is applied in attachBaseContext, so a new choice rebuilds the activity.
      if (Build.VERSION.SDK_INT < 33) LaunchedEffect(appLanguage) {
        if (appLanguage != attachedLanguage) recreate()
      }

      val systemDark = isSystemInDarkTheme()
      val navigation = WindowInsets.navigationBars
      val density = LocalDensity.current
      val buttons = navigation.getBottom(density).takeIf { it > with(density) { 32.dp.toPx() } } ?: 0
      SideEffect {
        val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme || style == Style.Xmb || style == Style.Vita || style.dim }
        val status = when {
          style.custom -> SystemBarStyle.dark(Color.TRANSPARENT)
          style == Style.Beos || style == Style.Newton || style == Style.Win98 || style == Style.Switch || style == Style.Win11 || style == Style.Platinum -> bars
          style == Style.Palm || style.classic -> SystemBarStyle.dark(Color.TRANSPARENT)
          else -> bars
        }
        val dark = if (buttons > 0) systemDark else darkTheme || style == Style.Xmb || style == Style.Vita || style.dim || style == Style.S60 || style == Style.Mobile65 ||
          style == Style.Luna || style == Style.Ios6 || style == Style.Unity || style == Style.Blades
        val nav = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
          else SystemBarStyle.light(Color.TRANSPARENT, 0x80141414.toInt())
        enableEdgeToEdge(statusBarStyle = status, navigationBarStyle = nav)
        if (Build.VERSION.SDK_INT >= 26)
          androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = !dark
      }

      val wave by settings.wave.collectAsStateWithLifecycle()
      val opaque by settings.opaque.collectAsStateWithLifecycle()
      val accent by settings.accent.collectAsStateWithLifecycle()
      val tint by settings.tint.collectAsStateWithLifecycle()
      val transparency by settings.transparency.collectAsStateWithLifecycle()
      FileManagerTheme(
        darkTheme = darkTheme, glass = style == Style.Glass, dots = style == Style.Dots,
        metro = style == Style.Metro, accent = accent,
        xmb = style == Style.Xmb, wave = wave, aqua = style == Style.Aqua, console = style.takeIf { it.console },
        aero = style == Style.Aero, tint = tint, transparency = transparency,
        opaque = opaque, amoled = themeMode == ThemeMode.Amoled,
      ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          val motion by settings.transitionMode.collectAsStateWithLifecycle()
          val enabled by settings.sounds.collectAsStateWithLifecycle()
          val type by settings.typeScale.collectAsStateWithLifecycle()
          val base = LocalDensity.current
          val scaled = Density(base.density, base.fontScale * (trial?.scale ?: type) / 100f)
          CompositionLocalProvider(LocalTrial provides { trial = it }, LocalDensity provides scaled,
            com.local.filemanager.ui.settings.LocalTrialActive provides (trial != null)) {
            InterfaceSounds(style, trial?.sound ?: enabled) {
              IpodFrame(style == Style.Ipod) {
                Column(Modifier.fillMaxSize().drawWithContent {
                  drawContent()
                  if (buttons > 0 && style != Style.Ipod) {
                    val tint = if (systemDark) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color(0xffe6e9ed)
                    drawRect(tint, Offset(0f, size.height - buttons), Size(size.width, buttons.toFloat()))
                  }
                }) {
                  Box(Modifier.weight(1f)) {
                    BackSurface(trial?.motion ?: (motion != TransitionMode.Instant)) {
                      com.local.filemanager.ui.theme.Arrival { FoldLayout { Content(settings) } }
                    }
                  }
                  trial?.let { TrialBar(it, settings) { trial = null } }
                }
              }
            }
          }
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    SettingsStore.get(this).syncLanguage()
  }
}

/** Wraps [this] context with the chosen language; [AppLanguage.System] keeps the device language. */
internal fun AppLanguage.localizedContext(base: Context): Context {
  if (Build.VERSION.SDK_INT >= 33) return base
  val selected = locale ?: return base
  val configuration = Configuration(base.resources.configuration)
  configuration.setLocale(selected)
  return base.createConfigurationContext(configuration)
}
