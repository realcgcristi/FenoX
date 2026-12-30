package com.local.filemanager.ui.analysis

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.local.filemanager.R
import com.local.filemanager.data.StorageItem
import com.local.filemanager.ui.browser.Filters
import com.local.filemanager.ui.browser.Modified
import com.local.filemanager.ui.browser.SearchChoice
import com.local.filemanager.ui.browser.SearchType
import com.local.filemanager.ui.theme.crystal

internal enum class Size(val label: Int, val minimum: Long) {
  Any(R.string.properties_size, 0),
  Small(R.string.storage_small, 0),
  Medium(R.string.storage_medium, 1_048_576),
  Large(R.string.storage_large, 10_485_760),
  Huge(R.string.storage_huge, 104_857_600),
  Gigabyte(R.string.storage_gigabyte, 1_073_741_824),
}

internal data class Query(val text: String, val type: SearchType, val modified: Modified, val size: Size) {
  private val filters = Filters(type, modified)
  fun accepts(file: StorageItem, now: Long): Boolean {
    if (size == Size.Small && file.bytes >= Size.Medium.minimum) return false
    if (file.bytes < size.minimum || !file.name.contains(text, ignoreCase = true)) return false
    return !filters.active || filters.matches(file.entry(), now)
  }
}

@Composable
internal fun SearchField(value: String, update: (String) -> Unit) {
  val focus = remember { FocusRequester() }
  val manager = LocalFocusManager.current
  val title = stringResource(R.string.storage_search)
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).crystal(RoundedCornerShape(24.dp)),
    verticalAlignment = Alignment.CenterVertically) {
    BasicTextField(
      value = value, onValueChange = update,
      modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = title },
      textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
      cursorBrush = SolidColor(colors.primary),
      singleLine = true,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions = KeyboardActions(onSearch = { manager.clearFocus() }),
      decorationBox = { input ->
        Box(Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
          if (value.isEmpty()) Text(title, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
          input()
        }
      },
    )
    if (value.isNotEmpty()) IconButton(onClick = { update("") }) {
      Icon(Icons.Rounded.Close, stringResource(R.string.clear_search))
    }
  }
  LaunchedEffect(focus) { focus.requestFocus() }
}

@Composable
internal fun Choices(
  query: Query,
  type: (SearchType) -> Unit,
  modified: (Modified) -> Unit,
  size: (Size) -> Unit,
) {
  Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    SearchChoice(SearchType.entries, query.type, { it.label }, R.string.search_all_types, type)
    SearchChoice(Modified.entries, query.modified, { it.label }, R.string.search_any_time, modified)
    SearchChoice(Size.entries, query.size, { it.label }, R.string.storage_any_size, size)
  }
}
