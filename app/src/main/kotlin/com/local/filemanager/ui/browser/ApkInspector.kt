package com.local.filemanager.ui.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.ui.icons.Thumbnail
import com.local.filemanager.ui.theme.ToolButton
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlinx.coroutines.*

private data class Certificates(val current: Set<String>, val history: Set<String>) {
  fun compare(other: Certificates) = when {
    current.isEmpty() || other.current.isEmpty() -> R.string.unknown
    current == other.current -> R.string.apk_same
    current.size == 1 && other.current.size == 1 &&
      (current.first() in other.history || other.current.first() in history) -> R.string.apk_rotation
    else -> R.string.apk_distinct
  }
}

@Suppress("DEPRECATION")
private fun PackageInfo.certificates(): Certificates {
  val digest = MessageDigest.getInstance("SHA-256")
  fun Array<out Signature>?.prints() = orEmpty().mapTo(sortedSetOf()) { digest.digest(it.toByteArray()).toHexString() }
  if (Build.VERSION.SDK_INT < 28) return Certificates(signatures.prints(), emptySet())
  val signing = signingInfo ?: return Certificates(emptySet(), emptySet())
  return Certificates(signing.apkContentsSigners.prints(), signing.signingCertificateHistory.prints())
}

private fun PackageInfo.version(): String {
  val code = PackageInfoCompat.getLongVersionCode(this).toString()
  val label = versionName?.clean().orEmpty()
  return if (label.isBlank() || label == code) code else "$label ($code)"
}

private fun String.clean() = take(160).filterNot {
  it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069'
}

private class ArchiveInfo(
  val entry: FileEntry, val name: String, val packageName: String, val version: String, val installed: String?,
  val min: Int, val target: Int, val abis: Set<String>, val signing: Certificates, val local: Certificates?,
  val permissions: List<String>, val added: List<String>,
)

@Suppress("DEPRECATION")
private suspend fun PackageManager.inspect(path: String): ArchiveInfo {
  val file = File(path)
  require(file.isFile)
  val entry = FileEntry(file.name, path, false, file.length(), file.lastModified())
  val signing = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
  val flags = PackageManager.GET_PERMISSIONS or signing
  val apk = getPackageArchiveInfo(path, flags) ?: requireNotNull(getPackageArchiveInfo(path, PackageManager.GET_PERMISSIONS))
  val app = requireNotNull(apk.applicationInfo)
  app.sourceDir = path
  app.publicSourceDir = path
  val name = runCatching { app.loadLabel(this).toString().clean() }.getOrNull()?.takeIf { it.isNotBlank() } ?: file.name
  val installed = try {
    getPackageInfo(apk.packageName, flags)
  } catch (_: PackageManager.NameNotFoundException) {
    null
  } catch (_: SecurityException) {
    null
  }
  val permissions = apk.requestedPermissions.orEmpty().distinct().sorted()
  val added = if (installed == null) emptyList() else permissions - installed.requestedPermissions.orEmpty().toSet()
  val abis = sortedSetOf<String>()
  val library = Regex("""lib/([a-zA-Z0-9._-]{1,48})/[^/]+\.so""")
  val task = currentCoroutineContext()
  ZipFile(file).use { zip ->
    for (record in zip.entries()) {
      task.ensureActive()
      if (record.name.startsWith("lib/")) library.matchEntire(record.name)?.let { abis.add(it.groupValues[1]) }
    }
  }
  require(file.length() == entry.sizeBytes && file.lastModified() == entry.lastModified)
  return ArchiveInfo(entry, name, apk.packageName, apk.version(), installed?.version(), app.minSdkVersion,
    app.targetSdkVersion, abis, apk.certificates(), installed?.certificates(), permissions, added)
}

@Composable
private fun Fingerprints(prints: Set<String>, label: String) {
  val context = LocalContext.current
  val copy = stringResource(R.string.action_copy)
  for (hash in prints) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      SelectionContainer(Modifier.weight(1f)) {
        Text(hash, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace,
          textDirection = TextDirection.Ltr))
      }
      ToolButton(onClick = {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return@ToolButton
        clipboard.setPrimaryClip(ClipData.newPlainText(label, hash))
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.verify_copied, Toast.LENGTH_SHORT).show()
      }) { Icon(Icons.Rounded.ContentCopy, "$copy · $label") }
    }
  }
}

@Composable
private fun Permissions(title: Int, permissions: List<String>, initial: Boolean) {
  var visible by rememberSaveable(permissions) { mutableStateOf(initial) }
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth().clickable(enabled = permissions.isNotEmpty(), role = Role.Button) { visible = !visible }
    .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
    Text(permissions.size.toString(), color = colors.onSurfaceVariant)
    if (permissions.isNotEmpty()) Icon(if (visible) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
  }
  if (visible) SelectionContainer {
    Text(permissions.joinToString("\n"), Modifier.padding(bottom = 12.dp),
      style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr))
  }
}

@Composable
private fun ApkDetails(info: ArchiveInfo) {
  val colors = MaterialTheme.colorScheme
  val title = MaterialTheme.typography.titleSmall
  val body = MaterialTheme.typography.bodyMedium
  val known = stringResource(R.string.unknown)
  val local = stringResource(R.string.ocr_installed)
  val cert = stringResource(R.string.apk_signers)
  val compared = info.local?.let(info.signing::compare)
  Column(Modifier.fillMaxWidth().padding(horizontal = 13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
      Thumbnail(info.entry, Modifier.size(52.dp))
      Column(Modifier.weight(1f)) {
        Text(info.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
          maxLines = 2, overflow = TextOverflow.Ellipsis)
        SelectionContainer { Text(info.packageName, style = body.copy(textDirection = TextDirection.Ltr)) }
      }
    }
    SelectionContainer {
      Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("APK · " + stringResource(R.string.settings_version, info.version), style = body)
        Text(if (info.installed == null) stringResource(R.string.apk_missing) else "$local · " +
          stringResource(R.string.settings_version, info.installed), style = body, color = colors.onSurfaceVariant)
        Text("minSdk ${info.min}  ·  targetSdk ${info.target}  ·  Android API ${Build.VERSION.SDK_INT}",
          style = body.copy(textDirection = TextDirection.Ltr), color = if (info.min > Build.VERSION.SDK_INT) colors.error else colors.onSurface)
        Text("ABI · " + if (info.abis.isEmpty()) stringResource(R.string.apk_no_native) else info.abis.joinToString(),
          style = body, color = if (info.abis.isNotEmpty() && info.abis.none { it in Build.SUPPORTED_ABIS }) colors.error else colors.onSurface)
      }
    }
    HorizontalDivider()
    Text("$cert · SHA-256", Modifier.semantics { heading() }, style = title)
    if (compared != null) Text(stringResource(compared), style = body,
      color = if (compared == R.string.apk_distinct) colors.error else colors.onSurfaceVariant)
    if (info.signing.current.isEmpty()) Text(known, style = body)
    Fingerprints(info.signing.current, "APK · SHA-256")
    if (info.local != null && info.local.current.isNotEmpty() && compared != R.string.apk_same) {
      Text(local, style = title)
      Fingerprints(info.local.current, "$local · SHA-256")
    }
    HorizontalDivider()
    if (info.added.isNotEmpty()) Permissions(R.string.apk_added, info.added, true)
    Permissions(R.string.apk_permissions, info.permissions, info.added.isEmpty() && info.permissions.size < 9)
  }
}

@Composable
internal fun ApkInspector(path: String, close: () -> Unit) {
  val context = LocalContext.current
  val result by produceState<Result<ArchiveInfo>?>(null, path, context) {
    value = null
    value = withContext(Dispatchers.IO) {
      try {
        Result.success(context.packageManager.inspect(path))
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }
    }
  }
  BrowserSheet(stringResource(R.string.apk_inspector), close) {
    val loaded = result
    when {
      loaded == null -> Detail(stringResource(R.string.loading))
      loaded.isFailure -> Detail(stringResource(R.string.apk_error))
      else -> ApkDetails(loaded.getOrThrow())
    }
  }
}
