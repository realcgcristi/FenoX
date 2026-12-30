package com.local.filemanager.ui.editor

import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.SyntaxLanguage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal enum class Ink { Keyword, Literal, String, Comment, Annotation }
internal class Token(val start: Int, val end: Int, val ink: Ink)
internal class SourceLine(val text: String, val closing: String, val tokens: List<Token>)

internal fun ArrayList<SourceLine>.replace(start: Int, end: Int, fresh: List<SourceLine>) {
  if (end - start == fresh.size) {
    fresh.forEachIndexed { index, line -> this[start + index] = line }
  } else {
    subList(start, end).clear()
    addAll(start, fresh)
  }
}

internal class Syntax(private val language: SyntaxLanguage) {
  private val lines = ArrayList<SourceLine>()
  private val known = HashMap<String, Boolean>()
  private val cStyle = language == SyntaxLanguage.C || language == SyntaxLanguage.CPP
  private val hashComments = language in setOf(
    SyntaxLanguage.PYTHON, SyntaxLanguage.COFFEESCRIPT, SyntaxLanguage.PERL, SyntaxLanguage.PHP,
    SyntaxLanguage.RUBY, SyntaxLanguage.SHELL, SyntaxLanguage.DEFAULT,
  )
  private val slashes = !hashComments || language == SyntaxLanguage.PHP || language == SyntaxLanguage.DEFAULT
  private val triple = language in setOf(
    SyntaxLanguage.KOTLIN, SyntaxLanguage.JAVA, SyntaxLanguage.CSHARP, SyntaxLanguage.PYTHON,
    SyntaxLanguage.DART, SyntaxLanguage.COFFEESCRIPT, SyntaxLanguage.SWIFT,
  )

  suspend fun update(patch: Patch): Pair<Int, List<SourceLine>> {
    val context = currentCoroutineContext()
    if (!cStyle) learn(patch.lines)
    val changed = ArrayList<SourceLine>(patch.lines.size)
    var state = lines.getOrNull(patch.first - 1)?.closing.orEmpty()
    fun append(text: String) {
      context.ensureActive()
      val line = scan(text, state)
      state = line.closing
      changed.add(line)
    }
    for (line in patch.lines) append(line)
    var next = patch.next
    while (next < lines.size && state != lines[next - 1].closing) append(lines[next++].text)
    lines.replace(patch.first, next, changed)
    return next to changed
  }

  // ask highlights about new identifiers in batches, never rescan the viewport
  private suspend fun learn(changed: List<String>) {
    val context = currentCoroutineContext()
    if (known.size > 8192) known.entries.removeAll { !it.value }
    val missing = LinkedHashSet<String>()
    for (line in changed) {
      context.ensureActive()
      for (match in word.findAll(line)) {
        val name = match.value
        if (name.length <= 40 && name !in known) missing.add(name)
      }
    }
    for (batch in missing.chunked(128)) {
      context.ensureActive()
      val source = batch.joinToString(" ", " ", " ")
      val keywords = Highlights.Builder().code(source).language(language).build().getCodeStructure().keywords
      for (name in batch) known[name] = false
      for (keyword in keywords) known[source.substring(keyword.start, keyword.end)] = true
    }
  }

  private fun scan(text: String, incoming: String): SourceLine {
    if (text.isEmpty()) return SourceLine(text, incoming, emptyList())
    val tokens = ArrayList<Token>()
    var closing = incoming
    var i = 0
    while (i < text.length) {
      val start = i
      if (closing.isEmpty()) {
        val c = text[i]
        when {
          c.isWhitespace() -> i++
          (c == '#' && hashComments) || (slashes && text.startsWith("//", i)) ||
            (language == SyntaxLanguage.DEFAULT && text.startsWith("--", i)) -> {
            tokens.add(Token(i, text.length, Ink.Comment))
            break
          }
          slashes && text.startsWith("/*", i) -> {
            closing = "*/"
            i += 2
          }
          language == SyntaxLanguage.DEFAULT && text.startsWith("<!--", i) -> {
            closing = "-->"
            i += 4
          }
          c == '"' || c == '\'' || c == '`' -> {
            closing = if (triple && text.getOrNull(i + 1) == c && text.getOrNull(i + 2) == c)
              text.substring(i, i + 3) else c.toString()
            i += closing.length
          }
          c == '@' || c == '#' -> {
            i++
            while (i < text.length && identifier(text[i])) i++
            tokens.add(Token(start, i, Ink.Annotation))
          }
          c.isDigit() -> {
            i++
            while (i < text.length && (identifier(text[i]) || text[i] == '.')) i++
            tokens.add(Token(start, i, Ink.Literal))
          }
          identifier(c) -> {
            i++
            while (i < text.length && identifier(text[i])) i++
            if (i - start <= 40) {
              val name = text.substring(start, i)
              if (cStyle && name in constants) tokens.add(Token(start, i, Ink.Literal))
              else if (known[name] == true || cStyle && (name in types || language == SyntaxLanguage.CPP && name in cpp)) {
                tokens.add(Token(start, i, Ink.Keyword))
              }
            }
          }
          else -> i++
        }
        if (closing.isEmpty()) continue
      }
      val comment = closing == "*/" || closing == "-->"
      var escaped = false
      while (i < text.length) {
        if (text.startsWith(closing, i)) {
          i += closing.length
          closing = ""
          break
        }
        if (!comment && text[i] == '\\') {
          if (++i == text.length) {
            escaped = true
            break
          }
        }
        i++
      }
      tokens.add(Token(start, i, if (comment) Ink.Comment else Ink.String))
      if (closing.length == 1 && closing != "`" && !escaped && !hashComments) closing = ""
    }
    return SourceLine(text, closing, tokens)
  }

  private fun identifier(c: Char) = c == '_' || c.isLetterOrDigit()

  private companion object {
    val word = Regex("[A-Za-z_][A-Za-z_0-9]*")
    val constants = setOf("NULL", "nullptr", "true", "false")
    val types = setOf(
      "auto", "break", "case", "char", "const", "continue", "default", "do", "double", "else", "enum",
      "extern", "float", "for", "goto", "if", "int", "long", "register", "return", "short", "signed",
      "sizeof", "static", "struct", "switch", "typedef", "union", "unsigned", "void", "volatile", "while",
      "_Alignas", "_Alignof", "_Atomic", "_Complex", "_Generic", "_Imaginary", "_Noreturn",
      "_Static_assert", "_Thread_local", "alignas", "alignof", "constexpr", "static_assert", "thread_local",
      "size_t", "ssize_t", "bool", "FILE", "inline", "restrict", "_Bool", "intptr_t", "uintptr_t",
      "int8_t", "int16_t", "int32_t", "int64_t", "uint8_t", "uint16_t", "uint32_t", "uint64_t",
    )
    val cpp = setOf(
      "and", "and_eq", "asm", "bitand", "bitor", "catch", "char8_t", "char16_t", "char32_t", "class",
      "compl", "concept", "consteval", "constinit", "const_cast", "co_await", "co_return", "co_yield",
      "decltype", "delete", "dynamic_cast", "explicit", "export", "final", "friend", "mutable", "namespace",
      "new", "noexcept", "not", "not_eq", "operator", "or", "or_eq", "override", "private", "protected",
      "public", "reinterpret_cast", "requires", "static_cast", "template", "this", "throw", "try", "typeid",
      "typename", "using", "virtual", "wchar_t", "xor", "xor_eq",
    )
  }
}
