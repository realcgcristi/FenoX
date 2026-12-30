package com.local.filemanager.ui.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import com.local.filemanager.ui.theme.ActionButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.ui.theme.popup
import com.local.filemanager.ui.theme.actionColors
import com.local.filemanager.ui.theme.panel
import androidx.compose.material3.AlertDialogDefaults
import com.local.filemanager.ui.theme.crystal
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONTokener

private const val releases = "https://github.com/realcgcristi/FenoX/releases"
private const val endpoint = "https://api.github.com/repos/realcgcristi/FenoX/releases"
private val numeric = Regex("""[vV]?[0-9]+(\.[0-9]+)*""")

private class Version(val name: String) : Comparable<Version> {
  init {
    require(numeric.matches(name))
  }

  private val parts = name.trimStart('v', 'V').split('.').map { it.toLong() }

  override fun compareTo(other: Version): Int {
    for (i in 0 until maxOf(parts.size, other.parts.size)) {
      val order = (parts.getOrNull(i) ?: 0L).compareTo(other.parts.getOrNull(i) ?: 0L)
      if (order != 0) return order
    }
    return 0
  }
}

private data class Status(@StringRes val message: Int, val version: String? = null, val retry: Boolean = false)

private suspend fun check(client: OkHttpClient, installed: String): Status = withContext(Dispatchers.IO) {
  val current = Version(installed)
  var latest: Version? = null
  var unrecognized = false
  var page = 1
  do {
    ensureActive()
    val request = Request.Builder()
      .url("$endpoint?per_page=100&page=$page")
      .header("Accept", "application/vnd.github+json")
      .header("X-GitHub-Api-Version", "2026-03-10")
      .build()
    val count = client.newCall(request).execute().use { response ->
      if (response.code != 200) {
        val limited = response.code == 429 || response.code == 403 && (
          response.header("X-RateLimit-Remaining") == "0" || response.header("Retry-After") != null ||
            response.peekBody(2048L).string().contains("rate limit", ignoreCase = true)
        )
        return@withContext when {
          limited -> Status(R.string.updates_limited)
          response.code == 404 || response.code == 401 || response.code == 403 -> Status(R.string.updates_missing)
          else -> Status(R.string.updates_service, retry = true)
        }
      }
      val parser = JSONTokener(response.body.string())
      val items = parser.nextValue() as JSONArray
      require(parser.nextClean() == '\u0000')
      require(items.length() <= 100)
      for (i in 0 until items.length()) {
        val item = items.getJSONObject(i)
        val draft = item.get("draft") as Boolean
        val preview = item.get("prerelease") as Boolean
        if (draft || preview) continue
        val tag = item.getString("tag_name")
        if (!numeric.matches(tag)) {
          unrecognized = true
          continue
        }
        val release = Version(tag)
        latest = maxOf(latest ?: release, release)
      }
      items.length()
    }
    page++
  } while (count == 100)
  val stable = latest
  when {
    stable != null && stable > current -> Status(R.string.updates_new, stable.name)
    unrecognized -> Status(R.string.updates_invalid)
    stable == null -> Status(R.string.updates_empty)
    else -> Status(R.string.updates_current, installed)
  }
}

@Composable
fun Updates(versionName: String) {
  var open by remember { mutableStateOf(false) }
  FilledTonalButton(
    onClick = { open = true },
    shapes = ButtonDefaults.shapes(),
    colors = actionColors(tonal = true),
    modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 52.dp).crystal(),
  ) {
    Icon(Icons.Rounded.SystemUpdate, null)
    Text(stringResource(R.string.check_updates), Modifier.padding(start = 8.dp))
  }
  if (!open) return

  val context = LocalContext.current
  var attempt by remember { mutableStateOf(0) }
  var status by remember { mutableStateOf<Status?>(null) }
  val client = remember {
    OkHttpClient.Builder()
      .followRedirects(false)
      .followSslRedirects(false)
      .retryOnConnectionFailure(false)
      .callTimeout(15, TimeUnit.SECONDS)
      .build()
  }
  DisposableEffect(client) {
    onDispose { client.dispatcher.cancelAll() }
  }

  LaunchedEffect(attempt, versionName) {
    status = try {
      check(client, versionName)
    } catch (error: CancellationException) {
      throw error
    } catch (_: IOException) {
      Status(R.string.updates_unavailable, retry = true)
    } catch (_: Exception) {
      Status(R.string.updates_invalid, retry = true)
    }
  }

  val result = status
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = { open = false },
    title = { Text(stringResource(R.string.check_updates)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (result == null) {
          Text(stringResource(R.string.updates_checking))
          LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        } else {
          val message = if (result.version == null) stringResource(result.message)
          else stringResource(result.message, result.version)
          Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
          if (result.retry) {
            TextButton(modifier = Modifier.crystal(), onClick = {
              status = null
              attempt++
            }) { Text(stringResource(R.string.updates_retry)) }
          }
        }
      }
    },
    confirmButton = {
      if (result != null) {
        ActionButton(onClick = {
          try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(releases)).addCategory(Intent.CATEGORY_BROWSABLE))
            open = false
          } catch (_: Exception) {
            Toast.makeText(context, R.string.updates_browser_error, Toast.LENGTH_SHORT).show()
          }
        }) {
          Icon(Icons.AutoMirrored.Rounded.OpenInNew, null)
          Text(stringResource(R.string.updates_browse), Modifier.padding(start = 8.dp))
        }
      }
    },
    dismissButton = {
      TextButton(modifier = Modifier.crystal(), onClick = { open = false }) {
        Text(stringResource(if (result == null) R.string.delete_cancel else R.string.properties_close))
      }
    },
  )
}
