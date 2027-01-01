package com.local.filemanager.ui.viewer

import android.util.Xml
import java.io.FilterInputStream
import java.io.InputStream
import java.math.BigInteger
import org.xmlpull.v1.XmlPullParser

internal fun InputStream.mediaXml(checkpoint: () -> Unit, visit: XmlPullParser.(Int) -> Unit) {
  val parser = Xml.newPullParser()
  parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
  parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
  val limited = object : FilterInputStream(this) {
    var bytes = 0
    fun count(n: Int) {
      checkpoint()
      bytes += n
      require(bytes <= 16 * 1024 * 1024)
    }
    override fun read(): Int = super.read().also { if (it >= 0) count(1) }
    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count(it) }
  }
  parser.setInput(limited, null)
  while (true) {
    val event = parser.nextToken()
    if (event == XmlPullParser.END_DOCUMENT) break
    require(event != XmlPullParser.DOCDECL && parser.depth <= 64)
    if (event == XmlPullParser.START_TAG || event == XmlPullParser.END_TAG) parser.visit(event)
  }
}

private fun String.c4(): String {
  require(length == 90 && startsWith("c4"))
  val alphabet = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
  val base = BigInteger.valueOf(58L)
  var number = BigInteger.ZERO
  for (i in 2 until length) {
    val digit = alphabet.indexOf(this[i])
    require(digit >= 0)
    number = number.multiply(base).add(BigInteger.valueOf(digit.toLong()))
  }
  require(number.bitLength() <= 512)
  return number.toString(16).padStart(128, '0')
}

internal fun InputStream.manifest(checkpoint: () -> Unit, accept: (String, Map<String, String>) -> Unit) {
  var hashes = false
  var path: String? = null
  var record = false
  val codes = mutableMapOf<String, String>()
  mediaXml(checkpoint) { event ->
    if (event == XmlPullParser.START_TAG) {
      when {
        depth == 1 -> require(name == "hashlist")
        depth == 2 && name == "hashes" -> hashes = true
        depth == 3 && hashes && name == "hash" -> {
          record = true
          path = null
          codes.clear()
        }
        depth == 4 && record && name == "path" -> {
          require(path == null)
          path = nextText().also { require(it.length in 1..8192) }
        }
        depth == 4 && record && name in setOf("md5", "sha1", "sha256", "c4") -> {
          val algorithm = when (name) { "md5" -> "MD5"; "sha1" -> "SHA-1"; "c4" -> "SHA-512"; else -> "SHA-256" }
          val length = when (name) { "md5" -> 32; "sha1" -> 40; "c4" -> 128; else -> 64 }
          val failed = attribute("action") == "failed"
          val value = nextText().trim()
          val hash = if (algorithm == "SHA-512") value.c4() else value.lowercase()
          require(hash.length == length && hash.all { it in "0123456789abcdef" })
          require(codes.put(algorithm, if (failed) "" else hash) == null)
        }
      }
    } else {
      if (depth == 2 && name == "hashes") hashes = false
      if (depth == 3 && record && name == "hash") {
        record = false
        accept(checkNotNull(path), codes.toMap())
      }
    }
  }
}
