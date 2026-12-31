package com.local.filemanager.ui.editor

import android.graphics.text.LineBreaker
import android.os.Build
import android.text.Spanned
import android.view.ViewOutlineProvider
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import com.local.filemanager.ui.theme.Spinner as CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.local.filemanager.R
import com.local.filemanager.ui.theme.panel
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
internal fun Markdown(input: Draft, modifier: Modifier) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val parser = remember(context) {
    Markwon.builder(context)
      .usePlugin(TablePlugin.create(context))
      .usePlugin(StrikethroughPlugin.create())
      .usePlugin(object : AbstractMarkwonPlugin() {
        override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
          builder.linkResolver { _, _ -> }
        }
      })
      .build()
  }
  val lock = remember(parser) { Mutex() }
  var rendered by remember(input) { mutableStateOf<Spanned?>(null) }
  var failed by remember(input) { mutableStateOf(false) }
  LaunchedEffect(input, input.revision, parser) {
    if (rendered != null || failed) delay(200)
    val source = input.visible()
    rendered = withContext(Dispatchers.Default) {
      lock.withLock {
        try {
          parser.toMarkdown(source)
        } catch (_: StackOverflowError) {
          null
        } catch (_: RuntimeException) {
          null
        }
      }
    }
    failed = rendered == null
  }
  Box(
    modifier.background(colors.surfaceContainerLow.panel()).padding(horizontal = 16.dp, vertical = 10.dp),
    contentAlignment = Alignment.Center,
  ) {
    val page = rendered
    when {
      failed -> Text(stringResource(R.string.viewer_failed))
      page == null -> CircularProgressIndicator()
      else -> AndroidView(
        modifier = Modifier.fillMaxSize().clipToBounds(),
        factory = { ctx ->
          ScrollView(ctx).apply {
            outlineProvider = ViewOutlineProvider.BOUNDS
            clipToOutline = true
            addView(TextView(ctx).apply {
              textSize = 16f
              setLineSpacing(0f, 1.18f)
              if (Build.VERSION.SDK_INT >= 29) breakStrategy = LineBreaker.BREAK_STRATEGY_SIMPLE
              linksClickable = false
            })
          }
        },
        update = { scroll ->
          val view = scroll.getChildAt(0) as TextView
          view.setTextColor(colors.onSurface.toArgb())
          view.setLinkTextColor(colors.primary.toArgb())
          if (view.tag !== page) {
            view.tag = page
            parser.setParsedMarkdown(view, page)
            view.movementMethod = null
          }
        },
      )
    }
  }
}
