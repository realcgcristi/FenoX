package com.local.filemanager.ui.viewer

import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.local.filemanager.R
import com.local.filemanager.data.FileEntry
import com.local.filemanager.data.FileRepository
import com.local.filemanager.ui.browser.*
import com.local.filemanager.ui.theme.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.File

@Composable
private fun Secret(label: Int, value: String, change: (String) -> Unit) {
  EntryField(value, change, Modifier.fillMaxWidth(), singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    visualTransformation = PasswordVisualTransformation(), label = { Text(stringResource(label)) })
}

@Composable
internal fun AskPassword(title: String, wrong: Boolean, close: () -> Unit, enter: (String) -> Unit) {
  var key by remember { mutableStateOf("") }
  WindowPrompt(close, title = { Text(title) }, text = {
    Column {
      Secret(R.string.remote_pass, key) { key = it }
      if (wrong) Detail(stringResource(R.string.archive_wrong))
    }
  }, confirmButton = {
    ActionButton({ enter(key) }, enabled = key.isNotEmpty()) { Text(stringResource(android.R.string.ok)) }
  }, dismissButton = { PearlButton(close) { Text(stringResource(R.string.rename_cancel)) } })
}

private fun Context.scratchPdf(): MemoryUsageSetting =
  MemoryUsageSetting.setupMixed(8L * 1024 * 1024, 192L * 1024 * 1024).setTempDir(cacheDir)

internal fun Context.forReading(source: File, password: String?): ParcelFileDescriptor {
  if (password == null || Build.VERSION.SDK_INT >= 35)
    return ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
  PDFBoxResourceLoader.init(this)
  val temp = File.createTempFile("reader-", ".pdf", cacheDir)
  try {
    val result = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
    try {
      temp.outputStream().use { output ->
        check(temp.delete())
        PDDocument.load(source, password, scratchPdf()).use { pdf ->
          pdf.isAllSecurityToBeRemoved = true
          pdf.save(output)
        }
      }
      return result
    } catch (e: Exception) {
      result.close()
      if (e is com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) throw SecurityException()
      throw e
    }
  } finally { temp.delete() }
}

internal suspend fun FileRepository.rewritePdf(
  item: FileEntry, password: String? = null, changes: (PDDocument) -> Unit,
): File {
  val before = mediaInput(item)
  val source = File(item.path)
  PDFBoxResourceLoader.init(context)
  return mediaCopy(checkNotNull(source.parentFile), item.name, before::matches) { target ->
    val count = PDDocument.load(source, context.scratchPdf()).use { document ->
      require(!document.isEncrypted && document.signatureDictionaries.isEmpty() && document.numberOfPages > 0)
      changes(document)
      if (password != null) {
        val policy = StandardProtectionPolicy(password, password, AccessPermission())
        policy.encryptionKeyLength = 256
        document.protect(policy)
      }
      document.save(target)
      document.numberOfPages
    }
    PDDocument.load(target, password.orEmpty(), context.scratchPdf()).use { verified ->
      check(verified.numberOfPages == count && verified.isEncrypted == (password != null))
    }
  }
}

@Composable
internal fun ProtectPdf(item: FileEntry, close: () -> Unit) {
  val context = LocalContext.current.applicationContext
  var password by remember { mutableStateOf("") }
  var confirm by remember { mutableStateOf("") }
  var saved by remember { mutableStateOf<File?>(null) }
  Workshop(R.string.studio_lock, close) { work ->
    val result = saved
    if (result != null) Detail(stringResource(R.string.editor_saved, result.name))
    else {
      Detail(item.name)
      Detail(stringResource(R.string.pdf_original))
      Secret(R.string.remote_pass, password) { password = it }
      Secret(R.string.archive_confirm, confirm) { confirm = it }
      if (confirm.isNotEmpty() && password != confirm) Detail(stringResource(R.string.archive_mismatch))
      Run(R.string.editor_copy, password.isNotBlank() && password == confirm && password.toByteArray().size <= 127) {
        val key = password
        work.run({ FileRepository(context).rewritePdf(item, key) {} }) {
          saved = it
          password = ""
          confirm = ""
        }
      }
    }
    PearlButton(close, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_done)) }
  }
}
