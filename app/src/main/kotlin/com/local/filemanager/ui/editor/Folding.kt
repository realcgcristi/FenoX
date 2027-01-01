package com.local.filemanager.ui.editor

import android.graphics.Canvas
import android.graphics.Paint
import android.text.NoCopySpan
import android.text.style.LineHeightSpan
import android.text.style.ReplacementSpan
import dev.snipme.highlights.model.SyntaxLanguage

// only change the layout. save, recovery and undo always see the complete text
internal class FoldSpan : ReplacementSpan(), LineHeightSpan, NoCopySpan {
  override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?) = 0
  override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float,
    top: Int, y: Int, bottom: Int, paint: Paint) = Unit
  override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanstartv: Int, v: Int, fm: Paint.FontMetricsInt) {
    fm.top = 0
    fm.bottom = 0
    fm.ascent = 0
    fm.descent = 0
    fm.leading = 0
  }
}

private data class Bracket(val row: Int, val closer: Char)
private val tag = Regex("""<(/?)([A-Za-z_][\w:.-]*)(?=[\s/>])""")

internal fun folds(source: List<SourceLine>, mode: SyntaxLanguage): Map<Int, Int> {
  val ranges = HashMap<Int, Int>()
  val braces = ArrayDeque<Bracket>()
  val indents = ArrayDeque<Pair<Int, Int>>()
  val tags = ArrayDeque<Pair<String, Int>>()
  fun add(start: Int, end: Int) {
    if (end > start + 1) ranges[start] = maxOf(end, ranges[start] ?: 0)
  }
  for ((row, line) in source.withIndex()) {
    val text = line.text
    if (mode == SyntaxLanguage.PYTHON && text.isNotBlank()) {
      val indent = text.indexOfFirst { !it.isWhitespace() }
      if (text[indent] != '#') {
        while (indents.isNotEmpty() && indent <= indents.last().first) add(indents.removeLast().second, row)
        if (text.substringBefore('#').trimEnd().endsWith(':')) indents.add(indent to row)
      }
    }
    if (mode == SyntaxLanguage.DEFAULT && '<' in text) {
      for (match in tag.findAll(text)) {
        val name = match.groupValues[2]
        if (match.groupValues[1].isEmpty()) {
          val end = text.indexOf('>', match.range.last)
          if (end > 0 && text[end - 1] != '/') tags.add(name to row)
        } else if (tags.lastOrNull()?.first == name) add(tags.removeLast().second, row)
      }
    }
    var token = 0
    var i = 0
    while (i < text.length) {
      val item = line.tokens.getOrNull(token)
      if (item != null && item.start <= i) {
        token++
        if (item.ink == Ink.String || item.ink == Ink.Comment) i = maxOf(i, item.end)
        continue
      }
      when (val c = text[i++]) {
        '{' -> braces.add(Bracket(row, '}'))
        '[' -> braces.add(Bracket(row, ']'))
        '(' -> braces.add(Bracket(row, ')'))
        '}', ']', ')' -> if (braces.lastOrNull()?.closer == c) add(braces.removeLast().row, row)
      }
    }
  }
  for ((_, start) in indents) add(start, source.size)
  return ranges
}
