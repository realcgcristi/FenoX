package com.local.filemanager.ui.browser

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.local.filemanager.ui.theme.WindowPrompt as AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import com.local.filemanager.ui.theme.AquaCheck as Checkbox
import androidx.compose.material3.MaterialTheme
import com.local.filemanager.ui.theme.EntryField as OutlinedTextField
import androidx.compose.material3.Text
import com.local.filemanager.ui.theme.PearlButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.local.filemanager.R
import com.local.filemanager.ui.theme.ActionButton
import com.local.filemanager.ui.theme.crystal
import com.local.filemanager.ui.theme.panel
import com.local.filemanager.ui.theme.popup

@Composable
internal fun ZipDialog(
  name: String,
  creating: Boolean = false,
  wrong: Boolean = false,
  portable: Boolean = false,
  dismiss: () -> Unit,
  submit: (CharArray?) -> Unit,
) {
  var protect by remember { mutableStateOf(!creating || portable) }
  var password by remember { mutableStateOf("") }
  var confirm by remember { mutableStateOf("") }
  val mismatch = confirm.isNotEmpty() && password != confirm
  val ready = !protect || password.isNotEmpty() && (!creating || confirm == password) && (!portable || password.length >= 12)
  fun accept() {
    if (!ready) return
    val secret = if (protect) password.toCharArray() else null
    password = ""
    confirm = ""
    submit(secret)
  }
  AlertDialog(
    modifier = Modifier.popup(AlertDialogDefaults.shape),
    properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    containerColor = AlertDialogDefaults.containerColor.panel(),
    onDismissRequest = dismiss,
    title = { Text(if (portable) stringResource(R.string.archive_portable) else if (creating) stringResource(R.string.action_compress) else name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (creating) {
          Text(name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
          if (!portable) Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).crystal().toggleable(protect, role = Role.Checkbox) {
              protect = it
              if (!protect) {
                password = ""
                confirm = ""
              }
            },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Checkbox(protect, onCheckedChange = null)
            Text(stringResource(R.string.archive_protect), style = MaterialTheme.typography.titleMedium)
          }
          if (protect && !portable) Text(stringResource(R.string.archive_aes), style = MaterialTheme.typography.bodyMedium)
        }
        if (protect) {
          val incorrect = wrong && password.isEmpty()
          OutlinedTextField(
            password, { password = it }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.remote_pass) + if (portable) " ≥ 12" else "") },
            singleLine = true, isError = incorrect, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (creating) ImeAction.Next else ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { accept() }),
          )
          if (creating) OutlinedTextField(
            confirm, { confirm = it }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.archive_confirm)) },
            singleLine = true, isError = mismatch, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { accept() }),
          )
          if (incorrect || mismatch) Text(
            stringResource(if (incorrect) R.string.archive_wrong else R.string.archive_mismatch),
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
    },
    confirmButton = {
      ActionButton(onClick = ::accept, enabled = ready) {
        Text(stringResource(if (creating) R.string.action_compress else R.string.rename_confirm))
      }
    },
    dismissButton = {
      TextButton(modifier = Modifier.crystal(), onClick = dismiss) { Text(stringResource(R.string.rename_cancel)) }
    },
  )
}
