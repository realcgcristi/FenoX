package com.local.filemanager.ui.browser

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.*
import com.local.filemanager.ui.theme.*
import java.io.File
import kotlinx.coroutines.*
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalConfiguration
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.local.filemanager.ui.settings.OcrLanguages
import com.local.filemanager.ui.settings.native
import com.local.filemanager.ui.viewer.result32
import java.util.Locale

@Composable
internal fun Packs(close: () -> Unit) {
  val context = LocalContext.current
  val resources = androidx.compose.ui.platform.LocalResources.current
  val locale = LocalConfiguration.current.locales[0]
  val ocr = remember { OcrPacks.get(context) }
  val catalog by ocr.catalog.collectAsState()
  val models = remember { RemoteModelManager.getInstance() }
  var section by remember { mutableIntStateOf(0) }
  var speech by remember { mutableStateOf<SpeechPack?>(null) }
  var installed by remember { mutableStateOf(setOf<String>()) }
  var message by remember { mutableStateOf("") }
  if (section == R.string.ocr_packs) {
    OcrLanguages { section = 0 }
    return
  }
  LaunchedEffect(section, locale) {
    message = ""
    if (section == 0) return@LaunchedEffect
    installed = emptySet()
    try {
      installed = if (section == R.string.transcribe) withContext(Dispatchers.IO) {
        speechPacks.filter { it.installed(context) }.map { it.language }.toSet()
      } else models.getDownloadedModels(TranslateRemoteModel::class.java).result32().map { it.language }.toSet()
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { message = resources.getString(R.string.action_problem) }
  }
  Workshop(if (section == 0) R.string.offline_packs else section, { if (section == 0) close() else section = 0 }) { job ->
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      val model = speech
      speech = null
      if (uri != null) job.run({
        if (model == null) checkNotNull(context.contentResolver.openInputStream(uri)).use { ocr.install(it) }.native(locale)
        else {
          model.install(context, uri) { job.status = "$it%" }
          model.locale.getDisplayName(locale)
        }
      }) { name ->
        message = name + " · " + resources.getString(R.string.ocr_installed)
        if (model != null) installed += model.language
      }
    }
    if (message.isNotBlank()) Detail(message)
    if (section == 0) {
      Option(R.string.ocr_packs, Icons.Rounded.TextFields) { section = R.string.ocr_packs }
      Option(R.string.transcribe, Icons.Rounded.GraphicEq) { section = R.string.transcribe }
      Option(R.string.studio_translate, Icons.Rounded.Translate) { section = R.string.studio_translate }
      Detail("Tesseract · .traineddata")
      Run(R.string.file_import, catalog.packs.isNotEmpty()) { picker.launch(arrayOf("*/*")) }
    } else {
      val audio = section == R.string.transcribe
      val languages = remember(locale, audio) {
        (if (audio) speechPacks.map { it.language } else TranslateLanguage.getAllLanguages().filterNot { it == "en" })
          .associateWith { Locale.forLanguageTag(it).getDisplayName(locale) }
          .toList().sortedBy { it.second }
      }
      var query by remember { mutableStateOf("") }
      Detail(if (audio) "Vosk · .zip" else stringResource(R.string.studio_model))
      ShortField(R.string.search, query) { query = it }
      LazyColumn(Modifier.fillMaxWidth().heightIn(max = 346.dp)) {
        items(languages.filter { it.first.contains(query, true) || it.second.contains(query, true) }, key = { it.first }) { (key, name) ->
          val pack = if (audio) speechPacks.first { it.language == key } else null
          val exists = key in installed
          Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            if (pack != null) Detail(Formatter.formatShortFileSize(context, pack.size))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              BorderButton({
                job.run({
                  if (pack != null) {
                    if (exists) pack.remove(context) else pack.install(context) { job.status = "$it%" }
                  } else {
                    val model = TranslateRemoteModel.Builder(key).build()
                    if (exists) models.deleteDownloadedModel(model).result32()
                    else models.download(model, DownloadConditions.Builder().requireWifi().build()).result32()
                  }
                  key
                }) { installed = if (exists) installed - key else installed + key; message = "" }
              }, Modifier.weight(1f)) { Text(stringResource(if (exists) R.string.ocr_remove else R.string.remote_download)) }
              if (pack != null && !exists) BorderButton({
                speech = pack
                picker.launch(arrayOf("*/*"))
              }, Modifier.weight(1f)) { Text(stringResource(R.string.file_import)) }
            }
          }
        }
      }
    }
  }
}
