package com.local.filemanager.ui.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.InputFilter
import android.text.InputType
import android.text.NoCopySpan
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.text.style.UpdateAppearance
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.OverScroller
import android.widget.Toast
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextRange
import androidx.core.widget.addTextChangedListener
import com.local.filemanager.R
import dev.snipme.highlights.model.SyntaxLanguage
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Tint(private val kind: Ink, private val color: Int) : CharacterStyle(), UpdateAppearance, NoCopySpan {
  override fun updateDrawState(paint: TextPaint) {
    paint.color = color
    when (kind) {
      Ink.Keyword, Ink.Annotation, Ink.Literal -> paint.isFakeBoldText = true
      Ink.Comment -> paint.textSkewX = -0.18f
      else -> Unit
    }
  }
}

// the editor uses the platform edittext style to disable system undo
@android.annotation.SuppressLint("AppCompatCustomView")
internal class CodeField(
  context: Context, private val draft: Draft, private val preview: Boolean, private val lineBase: Long? = 0L,
) :
  EditText(ContextThemeWrapper(context, R.style.CodeInputTheme)) {
  private val content get() = requireNotNull(editableText)
  private val scope = MainScope()
  private var worker: Job? = null
  private var changes: Channel<Patch>? = null
  private var observer: ((IntRange) -> Unit)? = null
  private var folding: Job? = null
  private var ranges = emptyMap<Int, Int>()
  private val hidden = mutableMapOf<Int, FoldSpan>()
  private var target: Int? = null
  private var spacing = 0f
  var collapsed by mutableStateOf(false)
    private set
  var foldable by mutableStateOf(false)
    private set
  private var language: SyntaxLanguage? = null
  private val lines = ArrayList<SourceLine>()
  private val attached = LinkedHashMap<Token, Tint>()
  private var revision = -1
  private var from = 0
  private var stop = 0
  private var dense = false
  private var anchorX = 0
  private var anchorY = 0
  private var scheme: ColorScheme? = null
  private var colorful = true
  private var inks = emptyMap<Ink, Int>()
  private var wrap: Boolean? = null
  private var match: TextRange? = null
  private var result: BackgroundColorSpan? = null
  private var ready = false
  private var repage = false
  private val margin = (14 * resources.displayMetrics.density).roundToInt()
  private var ruler: Paint? = null
  private val numbers = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    typeface = Typeface.MONOSPACE
    textAlign = Paint.Align.RIGHT
    textSize = sp(12f)
  }
  private val motion = OverScroller(context)
  private val gesture = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
    override fun onDown(event: MotionEvent): Boolean {
      motion.forceFinished(true)
      return true
    }

    override fun onFling(start: MotionEvent?, end: MotionEvent, vx: Float, vy: Float): Boolean {
      val heightLimit = (layout?.height ?: 0) - height
      if (hasSelection() || heightLimit <= 0 || abs(vy) < abs(vx)) return false
      motion.fling(scrollX, scrollY, 0, -vy.toInt(), scrollX, scrollX, 0, heightLimit)
      postInvalidateOnAnimation()
      return true
    }
  }).apply { setIsLongpressEnabled(false) }

  init {
    background = null
    isSaveEnabled = false
    gravity = Gravity.TOP or Gravity.START
    textAlignment = TEXT_ALIGNMENT_TEXT_START
    textDirection = TEXT_DIRECTION_FIRST_STRONG_LTR
    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
    typeface = Typeface.MONOSPACE
    textSize = 14f
    includeFontPadding = false
    spacing = (sp(22f) - paint.fontSpacing).coerceAtLeast(0f)
    setLineSpacing(spacing, 1f)
    isVerticalScrollBarEnabled = true
    if (preview) {
      keyListener = null
      showSoftInputOnFocus = false
      isCursorVisible = false
      setTextIsSelectable(true)
    }
    gutter()
    setText(draft.visible(), BufferType.EDITABLE)
    setSelection(draft.caret - draft.head)
    if (selectionEnd > 0) reveal(selectionEnd)
    filters = arrayOf(InputFilter { source, start, end, dest, first, last ->
      if (!ready) return@InputFilter null
      val normalized = if (TextUtils.indexOf(source, '\r', start, end) < 0) null
      else TextUtils.substring(source, start, end).replace("\r\n", "\n").replace('\r', '\n')
      if (draft.length - (last - first) + (normalized?.length ?: end - start) > limit) {
        Toast.makeText(context, R.string.editor_limit, Toast.LENGTH_SHORT).show()
        dest.subSequence(first, last)
      } else normalized
    })
    if (!preview) addTextChangedListener(
      beforeTextChanged = { _, start, before, _ ->
        if (collapsed && hidden.values.any { content.getSpanStart(it) <= start + before && content.getSpanEnd(it) >= start }) {
          expand()
        }
      },
      onTextChanged = { s, start, before, count ->
        if (ready && s != null) changed(s, start, before, count)
      },
      afterTextChanged = {
        if (repage) {
          repage = false
          reload()
        }
      },
    )
    ready = true
  }

  private fun sp(size: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, resources.displayMetrics)

  private val rail get() = if (language != null && !preview) margin * 2 else 0

  private fun gutter() {
    val base = lineBase ?: return setPadding(margin, 0, 0, 0)
    val width = numbers.measureText("0") * (base + draft.count).toString().length
    setPadding(width.roundToInt() + 2 * margin + rail, 0, 0, 0)
  }

  fun configure(
    mode: SyntaxLanguage?, colors: ColorScheme, syntax: Boolean, wrapLines: Boolean, hit: TextRange?, busy: Boolean, aqua: Boolean,
  ) {
    if ((ruler != null) != aqua) {
      ruler = if (aqua) Paint() else null
      invalidate()
    }
    if (isEnabled == busy) isEnabled = !busy
    if (scheme !== colors || colorful != syntax) {
      scheme = colors
      colorful = syntax
      val dark = colors.surface.luminance() < 0.5f
      val primary = colors.onSurface.toArgb()
      val muted = colors.onSurfaceVariant.toArgb()
      fun ink(day: Long, night: Long, mono: Int = primary) =
        if (!syntax) mono else if (dark) night.toInt() else day.toInt()
      inks = mapOf(
        Ink.Keyword to ink(0xFF5530A5, 0xFFCAB4FF),
        Ink.Literal to ink(0xFF963C06, 0xFFFFB784, muted),
        Ink.Annotation to ink(0xFF075DA6, 0xFF98D3FF),
        Ink.String to ink(0xFF01644D, 0xFF76DAB8, muted),
        Ink.Comment to muted,
      )
      setTextColor(primary)
      highlightColor = colors.primary.copy(alpha = 0.24f).toArgb()
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) textCursorDrawable?.mutate()?.setTint(primary)
      clear()
      refresh()
    }
    if (wrap != wrapLines) {
      wrap = wrapLines
      setHorizontallyScrolling(!wrapLines)
      if (wrapLines) scrollTo(0, scrollY)
      post { refresh() }
    }
    if (language != mode) {
      expand()
      language = mode
      gutter()
      textDirection = if (mode == null) TEXT_DIRECTION_FIRST_STRONG_LTR else TEXT_DIRECTION_LTR
      parse()
    }
    if (match != hit) {
      match = hit
      result?.let { content.removeSpan(it) }
      if (hit != null && hit.end <= draft.length) {
        expand()
        if (hit.start !in draft.head until draft.tail) jump(hit.start)
        val first = hit.start - draft.head
        val end = minOf(hit.end, draft.tail) - draft.head
        val span = BackgroundColorSpan(highlightColor)
        result = span
        content.setSpan(span, first, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        reveal(first)
      }
    }
  }

  fun release() {
    changes?.cancel()
    scope.cancel()
  }

  fun observe(listener: ((IntRange) -> Unit)?) {
    observer = listener
    viewport()
  }

  private fun viewport() {
    val notify = observer ?: return
    val current = layout ?: return
    fun row(y: Int) = draft.line(draft.head + current.getLineStart(current.getLineForVertical(y)))
    notify(row(scrollY)..row(scrollY + height))
  }

  private fun sections(mode: SyntaxLanguage, version: Int) {
    if (preview || version != draft.revision) return
    folding?.cancel()
    folding = scope.launch {
      delay(150)
      val source = lines.toList()
      val next = withContext(Dispatchers.Default) { folds(source, mode) }
      if (draft.revision != version) return@launch
      ranges = next
      foldable = next.isNotEmpty()
      invalidate()
    }
  }

  private fun expand() {
    if (hidden.isEmpty()) return
    for (span in hidden.values) content.removeSpan(span)
    hidden.clear()
    collapsed = false
    setLineSpacing(spacing, 1f)
    invalidate()
  }

  private fun toggle(row: Int) {
    val before = hidden.remove(row)
    if (before != null) {
      content.removeSpan(before)
    } else {
      val end = ranges[row] ?: return
      val first = draft.first
      if (first + row + 1 >= draft.count) return
      val start = draft.start(first + row + 1) - draft.head
      val stop = if (first + end >= draft.count) length() else minOf(length(), draft.start(first + end) - draft.head)
      if (start !in 0 until stop) return
      if (selectionEnd in start until stop || selectionStart in start until stop) setSelection((start - 1).coerceAtLeast(0))
      val span = FoldSpan()
      content.setSpan(span, start, stop, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
      hidden[row] = span
    }
    collapsed = hidden.isNotEmpty()
    setLineSpacing(if (collapsed) 0f else spacing, 1f)
    invalidate()
  }

  fun fold() {
    if (collapsed) return expand()
    if (revision != draft.revision) return
    var skip = -1
    for ((row, stop) in ranges.toSortedMap()) {
      if (row < skip) continue
      toggle(row)
      skip = stop
      if (hidden.size >= 96) break
    }
  }

  private fun parse() {
    expand()
    ranges = emptyMap()
    foldable = false
    folding?.cancel()
    changes?.cancel()
    changes = null
    worker?.cancel()
    clear()
    lines.clear()
    revision = -1
    val mode = language ?: return
    val queue = Channel<Patch>(32)
    changes = queue
    val source = draft.visible()
    val version = draft.revision
    worker = scope.launch(Dispatchers.Default) {
      val parser = Syntax(mode)
      suspend fun apply(patch: Patch) {
        val (next, updated) = parser.update(patch)
        withContext(Dispatchers.Main.immediate) {
          if (changes !== queue) return@withContext
          lines.replace(patch.first, next, updated)
          revision = patch.revision
          refresh()
          sections(mode, revision)
        }
      }
      apply(Patch(0, 0, source.split('\n'), version))
      for (patch in queue) apply(patch)
    }
  }

  private fun clear() {
    attached.values.forEach { content.removeSpan(it) }
    attached.clear()
  }

  // android moves existing spans with the edit. only touch rows that changed or left the viewport
  private fun refresh(force: Boolean = true) {
    val layout = layout ?: return
    if (revision != draft.revision || lines.isEmpty() || height == 0 || draft.tail - draft.head != length()) return
    val base = draft.first
    val first = draft.line(draft.head + layout.getLineStart(layout.getLineForVertical(scrollY))) - base
    val last = draft.line(draft.head + layout.getLineStart(layout.getLineForVertical(scrollY + height))) - base
    val near = !dense || abs(anchorX - scrollX) < width / 2 && abs(anchorY - scrollY) < height / 2
    if (!force && near && (from == 0 || first >= from + 8) && (stop == lines.size || last < stop - 8)) return
    from = (first - 24).coerceAtLeast(0)
    stop = minOf(last + 25, lines.size)
    anchorX = scrollX
    anchorY = scrollY
    dense = lines.subList(from, stop).sumOf { it.tokens.size } > 768
    val low = if (dense) layout.getLineStart(layout.getLineForVertical((scrollY - height).coerceAtLeast(0))) else 0
    val high = if (dense) layout.getLineEnd(layout.getLineForVertical(scrollY + 2 * height)) else length()
    val wanted = LinkedHashMap<Token, Int>()
    for (i in from until stop) {
      val line = lines[i]
      if (line.tokens.isEmpty()) continue
      val offset = (draft.start(base + i) - draft.head).coerceAtLeast(0)
      if (offset >= high || offset + line.text.length <= low) continue
      var left = low - offset
      var right = high - offset
      if (dense && wrap == false && line.tokens.size > 64) {
        val row = layout.getLineForOffset(maxOf(low, offset))
        left = layout.getOffsetForHorizontal(row, (scrollX - width).coerceAtLeast(0).toFloat()) - offset
        right = layout.getOffsetForHorizontal(row, (scrollX + width * 2).toFloat()) + 1 - offset
      }
      val index = if (left <= 0) 0 else line.tokens.binarySearchBy(left) { it.end }.let {
        if (it < 0) -it - 1 else it + 1
      }
      for (j in index until line.tokens.size) {
        val token = line.tokens[j]
        if (token.start >= right) break
        wanted[token] = offset
      }
    }
    val iterator = attached.entries.iterator()
    while (iterator.hasNext()) {
      val entry = iterator.next()
      if (entry.key !in wanted) {
        content.removeSpan(entry.value)
        iterator.remove()
      }
    }
    for ((token, offset) in wanted) {
      if (token in attached) continue
      val span = Tint(token.ink, inks.getValue(token.ink))
      content.setSpan(span, offset + token.start, offset + token.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
      attached[token] = span
    }
  }

  private fun changed(s: CharSequence, start: Int, before: Int, count: Int) {
    val size = draft.count
    ranges = emptyMap()
    foldable = false
    val patch = draft.change(draft.head + start, before, TextUtils.substring(s, start, start + count))
    if (patch == null) {
      ready = false
      repage = true
      return
    }
    draft.select(draft.head + selectionEnd)
    if (draft.count != size) {
      expand()
      gutter()
    }
    viewport()
    if (changes?.trySend(patch)?.isFailure == true) parse()
  }

  override fun onSelectionChanged(start: Int, end: Int) {
    super.onSelectionChanged(start, end)
    if (ready && end >= 0) {
      draft.select(draft.head + end)
      if (collapsed && hidden.values.any { end in content.getSpanStart(it) until content.getSpanEnd(it) }) expand()
      invalidate()
    }
  }

  fun replace(at: Int, count: Int, value: String) {
    expand()
    val text = content
    BaseInputConnection.removeComposingSpans(text)
    if (at < draft.head || at + count > draft.tail || value.length > 128 * 1024) {
      draft.change(at, count, value)
      draft.locate(at + value.length)
      reload()
      return
    }
    val offset = at - draft.head
    text.replace(offset, offset + count, value)
    if (!ready || text !== content) return
    setSelection(offset + value.length)
    if (isFocused) context.getSystemService(InputMethodManager::class.java)?.restartInput(this)
    reveal(selectionEnd)
  }

  fun replay(redo: Boolean) {
    if (!preview && isEnabled) draft.replay(redo, ::replace)
  }

  override fun onTextContextMenuItem(id: Int): Boolean {
    if (id == android.R.id.undo || id == android.R.id.redo) {
      replay(id == android.R.id.redo)
      return true
    }
    return super.onTextContextMenuItem(if (id == android.R.id.paste) android.R.id.pasteAsPlainText else id)
  }

  override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
    if (event.isCtrlPressed && (keyCode == KeyEvent.KEYCODE_Z || keyCode == KeyEvent.KEYCODE_Y)) {
      replay(keyCode == KeyEvent.KEYCODE_Y || event.isShiftPressed)
      return true
    }
    return super.onKeyShortcut(keyCode, event)
  }

  fun jump(offset: Int) {
    expand()
    if (offset !in draft.head until draft.tail) {
      draft.locate(offset)
      reload()
    } else {
      setSelection(offset - draft.head)
      reveal(selectionEnd)
    }
  }

  fun turn(delta: Int) {
    draft.turn(delta)
    reload()
  }

  private fun reload() {
    expand()
    ready = false
    motion.forceFinished(true)
    clear()
    result = null
    gutter()
    setText(draft.visible(), BufferType.EDITABLE)
    setSelection(draft.caret - draft.head)
    scrollTo(0, 0)
    ready = true
    parse()
    if (isFocused) context.getSystemService(InputMethodManager::class.java)?.restartInput(this)
    reveal(selectionEnd)
  }

  private fun reveal(offset: Int) {
    motion.forceFinished(true)
    post {
      if (offset in 0..length()) bringPointIntoView(offset)
    }
  }

  override fun onTouchEvent(event: MotionEvent): Boolean {
    if (rail > 0 && isEnabled && event.actionMasked == MotionEvent.ACTION_DOWN && event.x < paddingLeft &&
      event.x >= paddingLeft - rail) {
      val text = layout ?: return super.onTouchEvent(event)
      val row = text.getLineForVertical(scrollY + event.y.toInt())
      val index = draft.line(draft.head + text.getLineStart(row)) - draft.first
      target = index.takeIf { it in ranges || it in hidden }
    }
    target?.let { row ->
      when (event.actionMasked) {
        MotionEvent.ACTION_CANCEL -> target = null
        MotionEvent.ACTION_UP -> {
          target = null
          toggle(row)
        }
      }
      return true
    }
    gesture.onTouchEvent(event)
    return super.onTouchEvent(event)
  }

  override fun computeScroll() {
    if (motion.computeScrollOffset()) {
      scrollTo(motion.currX, motion.currY)
      postInvalidateOnAnimation()
    } else super.computeScroll()
  }

  override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
    super.onScrollChanged(x, y, oldX, oldY)
    if (ready && y != oldY) viewport()
    if (ready && (y != oldY || dense && x != oldX)) refresh(false)
  }

  override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
    super.onSizeChanged(w, h, oldW, oldH)
    if (ready && isFocused && h < oldH && selectionEnd >= 0) reveal(selectionEnd)
    if (ready) post { refresh(); viewport() }
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val base = lineBase ?: return
    val layout = layout ?: return
    val colors = scheme ?: return
    val x = (scrollX + paddingLeft - margin - rail).toFloat()
    val edge = x + rail + margin * .5f
    val strip = ruler
    if (strip != null) {
      val top = scrollY.toFloat()
      strip.color = colors.surfaceVariant.toArgb()
      canvas.drawRect(scrollX.toFloat(), top, edge, top + height, strip)
      strip.color = colors.outlineVariant.toArgb()
      canvas.drawLine(edge, top, edge, top + height, strip)
    }
    val first = layout.getLineForVertical(scrollY)
    val last = layout.getLineForVertical(scrollY + height)
    for (row in first..last) {
      if (collapsed && layout.getLineTop(row) == layout.getLineBottom(row)) continue
      val offset = draft.head + layout.getLineStart(row)
      val line = draft.line(offset)
      if (offset != draft.head && draft.start(line) != offset) continue
      val active = !preview && line == draft.row
      if (active && strip != null) {
        strip.color = colors.primaryContainer.toArgb()
        canvas.drawRect(scrollX.toFloat(), layout.getLineTop(row).toFloat(), edge, layout.getLineBottom(row).toFloat(), strip)
      }
      numbers.isFakeBoldText = active
      numbers.color = (if (active) colors.onSurface else colors.onSurfaceVariant).toArgb()
      val baseline = layout.getLineBaseline(row).toFloat()
      canvas.drawText((base + line + 1).toString(), x, baseline, numbers)
      val local = line - draft.first
      if (rail > 0 && (local in ranges || local in hidden)) {
        numbers.color = colors.primary.toArgb()
        canvas.drawText(if (local in hidden) "▶" else "▼", x + rail * .82f, baseline, numbers)
      }
    }
  }
}
