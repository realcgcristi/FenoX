package com.local.filemanager.ui.settings

import android.content.res.Resources
import android.icu.util.ULocale
import com.local.filemanager.ui.theme.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import com.local.filemanager.ui.icons.Icon
import com.local.filemanager.ui.theme.ToolButton as IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.AquaRadio as RadioButton
import com.local.filemanager.ui.theme.PreferenceLine as SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.LocaleManagerCompat
import com.local.filemanager.R
import com.local.filemanager.data.AppLanguage
import com.local.filemanager.ui.theme.FileManagerTheme
import com.local.filemanager.ui.theme.LocalGlass
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import java.text.Collator
import java.text.Normalizer
import java.util.Locale
import org.xmlpull.v1.XmlPullParser

private data class Choice(
  val language: AppLanguage,
  val title: String,
  val subtitle: String?,
  val flag: String,
  val search: String,
)

private fun Locale.title(display: Locale): String {
  val name = if (language in listOf("en", "es", "fr", "pt", "sr", "zh")) {
    getDisplayName(display)
  } else getDisplayLanguage(display)
  return name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(display) else it.toString() }
}

@Composable
internal fun AppLanguage.label(): String = locale?.title(locale) ?: stringResource(R.string.language_system)

private val accents = Regex("[\u0300-\u036f]")
internal fun String.folded() = Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFD)
  .replace(accents, "").replace('ł', 'l').replace('ø', 'o').replace('_', '-')

private fun Resources.languages(display: Locale): List<Choice> {
  val choices = mutableListOf<Choice>()
  getXml(R.xml.locales_config).use { xml ->
    while (xml.next() != XmlPullParser.END_DOCUMENT) {
      if (xml.eventType != XmlPullParser.START_TAG || xml.name != "locale") continue
      val tag = xml.getAttributeValue("http://schemas.android.com/apk/res/android", "name")
      val locale = Locale.forLanguageTag(tag)
      val native = locale.title(locale)
      val label = locale.title(display)
      val english = locale.getDisplayName(Locale.ENGLISH)
      val flag = locale.country.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
      val terms = "$native $label $english $tag " +
        "${locale.getDisplayCountry(locale)} ${locale.getDisplayCountry(display)} ${locale.language}-${locale.country}"
      choices.add(Choice(AppLanguage(locale), native, label.takeUnless { it == native }, flag, terms.folded()))
    }
  }
  val order = Collator.getInstance(display)
  return choices.sortedWith { a, b -> order.compare(a.subtitle ?: a.title, b.subtitle ?: b.title) }
}

private fun List<Choice>.match(language: AppLanguage): AppLanguage {
  val locale = language.locale ?: return AppLanguage.System
  if (any { it.language == language }) return language
  val expanded = ULocale.addLikelySubtags(ULocale.forLocale(locale))
  val variants = filter { row ->
    val candidate = row.language.locale ?: return@filter false
    candidate.language == locale.language && (candidate.script.isEmpty() || candidate.script == expanded.script)
  }
  return (variants.find { it.language.locale?.country == expanded.country } ?: variants.firstOrNull())?.language ?: language
}

@Composable
internal fun LanguageSearch(query: String, change: (String) -> Unit) {
  val focus = LocalFocusManager.current
  if (com.local.filemanager.ui.theme.LocalAqua.current) {
    com.local.filemanager.ui.theme.EntryField(
      query, change, Modifier.fillMaxWidth().padding(vertical = 9.dp), singleLine = true,
      label = { Text(stringResource(R.string.search)) },
      leadingIcon = { Icon(Icons.Rounded.Search, null) },
      trailingIcon = if (query.isEmpty()) null else {
        { IconButton(onClick = { change("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.clear_search)) } }
      },
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
    return
  }
  val field = MaterialTheme.colorScheme.surfaceContainerHigh.panel()
  TextField(
    value = query,
    onValueChange = change,
    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).crystal(CircleShape),
    singleLine = true,
    shape = CircleShape,
    placeholder = { Text(stringResource(R.string.search)) },
    leadingIcon = { Icon(Icons.Rounded.Search, null) },
    trailingIcon = if (query.isEmpty()) null else {
      { IconButton(onClick = { change("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.clear_search)) } }
    },
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    colors = TextFieldDefaults.colors(
      focusedContainerColor = field, unfocusedContainerColor = field,
      focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
    ),
  )
}

@Composable
fun LanguageSettingsScreen(
  appLanguage: AppLanguage,
  onSelectLanguage: (AppLanguage) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val resources = LocalResources.current
  val display = resources.configuration.locales[0]
  val context = LocalContext.current
  val device = remember(context, display) { LocaleManagerCompat.getSystemLocales(context)[0] ?: display }
  val languages = remember(display) { resources.languages(display) }
  val current = remember(languages, appLanguage) { languages.match(appLanguage) }
  val automatic = stringResource(R.string.language_system)
  val system = Choice(AppLanguage.System, automatic, device.title(device), "", "$automatic System default".folded())
  var query by rememberSaveable { mutableStateOf("") }
  val rows = remember(languages, system, current, query) {
    val all = listOf(system) + languages
    if (query.isBlank()) all.sortedBy { it.language != AppLanguage.System && it.language != current }
    else {
      val words = query.trim().folded().split(' ')
      all.filter { row -> words.all { it in row.search } }
    }
  }
  val focus = LocalFocusManager.current
  val state = rememberLazyListState()
  LaunchedEffect(query, appLanguage) { state.scrollToItem(0) }
  BackHandler(enabled = query.isNotEmpty()) { query = ""; focus.clearFocus() }
  SettingsPage(R.string.settings_language, onBack, modifier, scrollable = false) {
    LanguageSearch(query) { query = it }
    if (rows.isEmpty()) {
      Text(
        stringResource(R.string.no_search_results, query),
        Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge,
      )
    }
    val colors = settingsColors()
    val scheme = MaterialTheme.colorScheme
    val glass = LocalGlass.current
    val radio = settingRadio()
    val flagSize = with(LocalDensity.current) { 24.dp.toSp() }
    LazyColumn(
      modifier = Modifier.selectableGroup().imePadding(),
      contentPadding = PaddingValues(bottom = 24.dp),
      state = state,
      verticalArrangement = Arrangement.spacedBy(if (glass) 5.dp else ListItemDefaults.SegmentedGap),
    ) {
      itemsIndexed(rows, key = { _, row -> row.language.locale?.toLanguageTag().orEmpty() }) { index, row ->
        val chosen = current == row.language
        val ink = if (glass && chosen) scheme.onPrimary else Color.Unspecified
        SegmentedListItem(
          modifier = Modifier.crystal(rowShape, selected = chosen).semantics {
            role = Role.RadioButton
            selected = chosen
          },
          selected = chosen,
          onClick = {
            focus.clearFocus()
            query = ""
            onSelectLanguage(row.language)
          },
          shapes = settingShapes(index, rows.size),
          colors = colors,
          leadingContent = {
            Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
              if (row.flag.isEmpty()) Icon(Icons.Rounded.Language, null, tint = if (glass && chosen) ink else scheme.onSurfaceVariant)
              else Text(row.flag, Modifier.clearAndSetSemantics {}, fontSize = flagSize, maxLines = 1)
            }
          },
          supportingContent = row.subtitle?.let { { Text(it, color = ink) } },
          trailingContent = { RadioButton(chosen, onClick = null, colors = radio) },
        ) { Text(row.title, color = ink) }
      }
    }
  }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
fun LanguageSettingsPreview() {
  FileManagerTheme(darkTheme = true) {
    LanguageSettingsScreen(AppLanguage.System, {}, {})
  }
}
