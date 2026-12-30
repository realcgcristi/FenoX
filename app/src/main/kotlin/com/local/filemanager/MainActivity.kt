package com.local.filemanager

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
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
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.filemanager.data.AppLanguage
import com.local.filemanager.data.SettingsStore
import com.local.filemanager.data.ThemeMode
import com.local.filemanager.playback.AudioPlayback
import com.local.filemanager.ui.theme.FileManagerTheme
import java.util.Locale

class MainActivity : FenoXActivity() {
  @Composable
  override fun Content(settings: SettingsStore) = MainNavigation(settingsStore = settings)
}

abstract class FenoXActivity : ComponentActivity() {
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
    Locale.setDefault(attachedLanguage.defaultLocale())

    enableEdgeToEdge()
    val settings = SettingsStore.get(this)
    // Connect (or reconnect) to the background audio service so the mini
    // player shows the current session right away.
    AudioPlayback.init(applicationContext)
    setContent {
      val themeMode by settings.themeMode.collectAsStateWithLifecycle()
      val appLanguage by settings.appLanguage.collectAsStateWithLifecycle()
      val darkTheme = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
      }

      // Language is applied in attachBaseContext, so a new choice rebuilds the activity.
      LaunchedEffect(appLanguage) {
        if (appLanguage != attachedLanguage) recreate()
      }

      SideEffect {
        val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme }
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
      }

      val glass by settings.glass.collectAsStateWithLifecycle()
      val opaque by settings.opaque.collectAsStateWithLifecycle()
      FileManagerTheme(darkTheme = darkTheme, glass = glass, opaque = opaque) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          Content(settings)
        }
      }
    }
  }
}

/** Wraps [this] context with the chosen language; [AppLanguage.System] keeps the device language. */
internal fun AppLanguage.localizedContext(base: Context): Context {
  val tag = languageTag ?: return base
  val configuration = Configuration(base.resources.configuration)
  configuration.setLocale(Locale.forLanguageTag(tag))
  return base.createConfigurationContext(configuration)
}

/** Locale for dates and numbers: the chosen language, or the device language for System. */
private fun AppLanguage.defaultLocale(): Locale =
  languageTag?.let(Locale::forLanguageTag) ?: Resources.getSystem().configuration.locales[0]
