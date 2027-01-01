package com.local.filemanager.data

import android.content.Context
import java.io.DataInputStream
import kotlin.math.roundToInt
import kotlin.math.sqrt
import org.tukaani.xz.XZInputStream

internal class Vocabulary(context: Context) {
  private val vectors = HashMap<String, ByteArray>(48_000)
  init {
    DataInputStream(XZInputStream(context.assets.open("words.bin.xz")).buffered(65536)).use { input ->
      val count = input.readInt()
      require(count in 1..50_000)
      val words = List(count) { input.readUTF() }
      for (token in words) {
        vectors[token] = ByteArray(width).also(input::readFully)
      }
    }
  }

  fun average(words: Sequence<String>): ByteArray {
    val total = IntArray(width)
    for (vector in words.distinct().take(128).mapNotNull(vectors::get)) {
      for (i in total.indices) total[i] += vector[i].toInt()
    }
    val norm = sqrt(total.sumOf { it.toDouble() * it })
    if (norm == 0.0) return ByteArray(width)
    return ByteArray(width) { (total[it] * 220 / norm).roundToInt().coerceIn(-127, 127).toByte() }
  }

  companion object {
    const val width = 50
    fun similarity(first: ByteArray, second: ByteArray): Float {
      var dot = 0
      var a = 0
      var b = 0
      for (i in first.indices) {
        dot += first[i] * second[i]
        a += first[i] * first[i]
        b += second[i] * second[i]
      }
      return if (a == 0 || b == 0) 0f else dot / sqrt(a.toFloat() * b)
    }
  }
}
