package com.local.filemanager.ui.viewer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.*
import com.local.filemanager.R
import com.local.filemanager.data.Cue
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.theme.*
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*

internal suspend fun <T> Task<T>.result32(): T = suspendCancellableCoroutine { wait ->
  addOnCompleteListener { response ->
    if (response.isSuccessful) wait.resume(response.result)
    else wait.resumeWithException(response.exception ?: IllegalStateException())
  }
}

@Composable
internal fun Credit() {
  Image(painterResource(R.drawable.translation_badge), "Powered by Google Translate",
    Modifier.padding(8.dp).background(Color.White).padding(6.dp).width(204.dp))
}

@Composable
internal fun TranslationSheet(
  cues: List<Cue>, source: String, close: () -> Unit, done: (List<Cue>) -> Unit,
) {
  val locale = LocalConfiguration.current.locales[0]
  val languages = remember(locale) {
    TranslateLanguage.getAllLanguages().associateWith { Locale.forLanguageTag(it).getDisplayLanguage(locale) }.toList()
      .sortedBy { it.second }.toMap()
  }
  var from by remember { mutableStateOf(source.takeIf { it in languages } ?: "en") }
  var to by remember { mutableStateOf(locale.language.takeIf { it in languages && it != from } ?: if (from != "en") "en" else "es") }
  var picker by remember { mutableIntStateOf(0) }
  val manager = remember { RemoteModelManager.getInstance() }
  var installed by remember { mutableStateOf(emptySet<String>()) }
  LaunchedEffect(Unit) {
    try { installed = manager.getDownloadedModels(TranslateRemoteModel::class.java).result32().map { it.language }.toSet() }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { }
  }
  Workshop(R.string.studio_translate, { if (picker == 0) close() else picker = 0 }) { job ->
    if (picker != 0) {
      var query by remember { mutableStateOf("") }
      EntryField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.search)) })
      LazyColumn(Modifier.heightIn(max = 386.dp)) {
        items(languages.entries.filter { it.key.contains(query, true) || it.value.contains(query, true) }) { (key, name) ->
          Row(Modifier.fillMaxWidth().clickable {
            if (picker == 1) from = key else to = key
            picker = 0
          }.heightIn(min = 48.dp).padding(10.dp)) {
            Text(name, Modifier.weight(1f))
            if (key in installed && key != "en") PearlButton({
              job.run({ manager.deleteDownloadedModel(TranslateRemoteModel.Builder(key).build()).result32(); key }) {
                installed = installed - it
              }
            }) { Text(stringResource(R.string.ocr_remove)) }
          }
        }
      }
    } else {
      Detail(stringResource(R.string.studio_model))
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        BorderButton({ picker = 1 }, Modifier.weight(1f)) { Text(languages.getValue(from)) }
        PearlButton({ val swap = from; from = to; to = swap }) { Text("⇄") }
        BorderButton({ picker = 2 }, Modifier.weight(1f)) { Text(languages.getValue(to)) }
      }
      Credit()
      val missing = listOf(from, to).any { it != "en" && it !in installed }
      Run(if (missing) R.string.remote_download else R.string.studio_translate, from != to) {
        val options = TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build()
        job.run({
          val translator = Translation.getClient(options)
          try {
            translator.downloadModelIfNeeded(DownloadConditions.Builder().requireWifi().build()).result32()
            cues.mapIndexed { index, cue ->
              currentCoroutineContext().ensureActive()
              job.status = (index + 1).toString() + "/" + cues.size
              cue.copy(text = translator.translate(cue.text).result32().replace('\n', ' ').trim().ifBlank { cue.text })
            }
          } finally { translator.close() }
        }, done)
      }
    }
    PearlButton({ if (picker == 0) close() else picker = 0 }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.rename_cancel)) }
  }
}
