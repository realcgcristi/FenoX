package com.local.filemanager.ui.viewer

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive

// djvu 3, appendix 3. each state holds the interval, threshold and two next states.
private val probability by lazy {
  """
  800000005491 800000000304 800000000403 6bbd10a50501 6bbd10a50602 5d451f280703 5d451f280804 51b92bd30905
  51b92bd30a06 481336e30b07 481336e30c08 3fd5408c0d09 3fd5408c0e0a 38b148fd0f0b 38b148fd100c 3275505d110d
  3275505d120e 2cfd56d0130f 2cfd56d01410 28255c711511 28255c711612 23ab615b1713 23ab615b1814 1f8765a51915
  1f8765a51a16 1bbb69621b17 1bbb69621c18 18456ca21d19 18456ca21e1a 15236f741f1b 15236f74201c 125371e6211d
  125371e6221e 0fcf7404231f 0fcf74042420 0d9575d62521 0d9575d62622 0b9d77682723 0b9d77682824 09e378c22925
  09e378c22a26 086179ea2b27 086179ea2c28 07117ae72d29 07117ae72e2a 05f17bbe2f2b 05f17bbe302c 04f97c75312d
  04f97c75322e 04257d0f332f 04257d0f3430 03717d913531 03717d913632 02d97dfe3733 02d97dfe3834 02597e5a3935
  02597e5a3a36 01ed7ea63b37 01ed7ea63c38 01937ee63d39 01937ee63e3a 01497f1a3f3b 01497f1a403c 010b7f45413d
  010b7f45423e 00d57f6b433f 00d57f6b4440 00a57f8d4541 00a57f8d4642 007b7faa4743 007b7faa4844 00577fc34945
  00577fc34a46 003b7fd74b47 003b7fd74c48 00237fe74d49 00237fe74e4a 00137ff24f4b 00137ff2504c 00077ffa514d
  00077ffa524e 00017fff514f 00017fff5250 569500000955 24ee000056e2 800000000506 0d30000058b0 481a0000598f
  048100005a8a 357900005b8d 017a00005c70 24ef00005d87 007b00005e68 197800005f85 002800006064 10ca00006181
  000d00005262 0b5d0000637f 003400004c48 078a0000657d 00a000004666 050f0000677b 01170000423c 035800006979
  01ea00006a6e 023400006b77 01440000426c 017300006d75 023400003c36 00f500006f73 035300003830 00a100004571
  05c500007286 011a0000413b 03cf00007484 01aa00003d37 028500007682 028600003933 01ab00007880 03d30000352f
  011a00007a7e 05c500003129 00ba00007c3e 08ad00002b25 007a00004842 0ccc0000271f 01eb00003c36 130200002119
  02e600003832 1b8100001d83 045e0000342e 24ef00001711 069000003028 28650000170f 09de00002a88 398700008907
  0dc800002620 2c990000158b 10ca00008cac 3b5f00000f09 0b5d00008eaa 569500000955 078a000090a8 800000008df8
  050f000092a6 24ee000093f7 0358000094a4 0d30000095c5 0234000096a2 04810000975f 0173000098a0 017a000099ad
  00f500009a9e 007b00009ba5 00a10000469c 002800009da1 011a0000423c 000d0000519f 01aa00003e38 003400004b47
  028600003a34 00a0000045a3 03d300003630 01170000413b 05c50000322a 01ea0000a7ab 08ad00002c26 0144000041a9
  0ccc00002820 023400003b35 13020000221a 03530000372f 1b8100001eae 05c50000afc1 24ef00001812 03cf0000b1bf
  2b740000b2de 02850000b3bd 201d0000b4da 01ab0000b5bb 17150000b6d8 011a0000b7b9 0fb70000b8d6 00ba0000453d
  0a670000bad4 01eb00003b35 06e70000bcd2 02e600003731 04960000bed0 045e0000332d 030d0000c0ce 069000002f27
  02060000c2cc 09de000029c3 01550000c4ca 0dc80000251f 00e10000c6c8 2b740000c7f3 009400004840 201d0000c9ef
  018800003e38 17150000cbed 025200003a34 0fb70000cdeb 038300003630 0a670000cfe9 05470000322c 06e70000d1e7
  07e200002e26 04960000d3e5 0bc000002822 030d0000d5e3 11780000241c 02060000d7e1 19da00001e16 01550000d9df
  24ef00001a10 00e10000dbdd 320e000014dc 00940000473f 432a00000e08 018800003d37 447d00000ee0 025200003933
  5ece00000802 03830000352f 80000000e457 05470000312b 481a0000e6f6 07e200002d25 35790000e8f4 0bc000002721
  24ef0000eaee 11780000231b 197800008aec 19da00001d15 286500001810 24ef0000190f 39870000f008 320e000013f1
  2c99000016f2 432a00000d07 3b5f0000100a 447d00000df5 569500000a02 5ece00000701 80000000f453 80000000f9fa
  569500000a02 481a0000598f 481a0000e6f6
  """.trim().split(Regex("\\s+")).map {
    intArrayOf(it.take(4).toInt(16), it.substring(4, 8).toInt(16), it.substring(8, 10).toInt(16),
      it.takeLast(2).toInt(16))
  }
}

private class Bzz(private val bytes: ByteArray, private val job: Job) {
  private val state = IntArray(300)
  private var pos = 0
  private var start = 0
  private var value = next(16)

  private fun next(count: Int): Int {
    var word = 0
    repeat(count) {
      val i = pos / 8
      require(i < bytes.size + 24)
      val n = if (i < bytes.size) bytes[i].toInt() else 255
      word = (word shl 1) or ((n shr (7 - (pos and 7))) and 1)
      pos++
    }
    return word
  }

  private fun bit(context: Int = -1): Int {
    val index = if (context < 0) 0 else state[context]
    val row = probability[index]
    val common = index and 1
    val split = if (context < 0) 32768 + start / 2 else {
      val next = start + row[0]
      if (next <= value && next < 32768) {
        start = next
        return common
      }
      minOf(next, 24576 + (next + start) / 4)
    }
    val uncommon = value < split
    if (context >= 0) {
      if (uncommon) state[context] = row[3]
      else if (start >= row[1]) state[context] = row[2]
    }
    if (uncommon) {
      value += 65536 - split
      start += 65536 - split
    } else start = split
    val width = if (uncommon) Integer.numberOfLeadingZeros(start xor 65535) - 16 else 1
    start = (start shl width) and 65535
    value = ((value shl width) and 65535) or next(width)
    return if (uncommon) 1 - common else common
  }

  private fun nextRank(old: Int): Int {
    val slot = minOf(old, 2)
    if (bit(slot) != 0) return 0
    if (bit(3 + slot) != 0) return 1
    for (width in 1..7) {
      val base = 4 + (1 shl width)
      if (bit(base) == 0) continue
      var path = 1
      repeat(width) { path = path * 2 + bit(base + path) }
      return path
    }
    return 256
  }

  private fun block(size: Int): ByteArray {
    val shift = if (bit() == 0) 0 else 1 + bit()
    val order = IntArray(256) { it }
    val frequency = IntArray(4)
    val counts = IntArray(256)
    val links = IntArray(size)
    var weight = 4
    var rank = 3
    var marker = -1
    for (i in links.indices) {
      if (i % 2048 == 0) job.ensureActive()
      rank = nextRank(rank)
      if (rank == 256) {
        require(marker == -1)
        marker = i
        continue
      }
      val symbol = order[rank]
      links[i] = (symbol shl 24) or counts[symbol]++
      weight += weight ushr shift
      if (weight > 0x10000000) {
        weight = weight ushr 24
        for (k in frequency.indices) frequency[k] = frequency[k] ushr 24
      }
      val score = weight + frequency.getOrElse(rank) { 0 }
      var insert = minOf(rank, frequency.lastIndex)
      while (insert > 0 && score >= frequency[insert - 1]) insert--
      order.copyInto(order, insert + 1, insert, rank)
      frequency.copyInto(frequency, insert + 1, insert, minOf(rank, frequency.lastIndex))
      order[insert] = symbol
      frequency[insert] = score
    }
    require(marker in 1 until size)
    var offset = 1
    for (i in counts.indices) {
      val amount = counts[i]
      counts[i] = offset
      offset += amount
    }
    var cursor = 0
    val out = ByteArray(size - 1)
    for (i in out.indices.reversed()) {
      val link = links[cursor]
      val key = link ushr 24
      out[i] = key.toByte()
      cursor = counts[key] + (link and 0xffffff)
    }
    require(cursor == marker)
    return out
  }

  fun decode(): ByteArray {
    val output = ByteArrayOutputStream()
    while (true) {
      var size = 0
      repeat(24) { size = size * 2 + bit() }
      if (size == 0) return output.toByteArray()
      bound(size in 2..4194304 && output.size() + size <= 8388608)
      output.write(block(size))
    }
  }
}

private fun RandomAccessFile.tag() = String(ByteArray(4).also { readFully(it) }, Charsets.US_ASCII)

internal fun File.djvu(job: Job): List<DocumentPage> = RandomAccessFile(this, "r").use { input ->
  require(input.tag() == "AT&T")
  val pages = mutableListOf<DocumentPage>()
  var total = 0
  var chunks = 0
  fun scan(end: Long, depth: Int, lines: MutableList<Paragraph>?) {
    bound(depth <= 4 && end <= input.length())
    while (input.filePointer + 8 <= end) {
      job.ensureActive()
      bound(++chunks < 100000 && pages.size < 4096)
      val tag = input.tag()
      val size = input.readInt()
      val limit = input.filePointer + size
      require(size >= 0 && limit <= end)
      when (tag) {
        "FORM" -> when (input.tag()) {
          "DJVM" -> scan(limit, depth + 1, null)
          "DJVU" -> {
            val page = mutableListOf<Paragraph>()
            scan(limit, depth + 1, page)
            pages.add(DocumentPage(page))
          }
        }
        "TXTa", "TXTz" -> if (lines != null) {
          bound(size in 3..4194304)
          val bytes = ByteArray(size).also { input.readFully(it) }
          val payload = if (tag == "TXTa") bytes else Bzz(bytes, job).decode()
          val length = (0..2).fold(0) { n, i -> n * 256 + (payload[i].toInt() and 255) }
          bound(length <= payload.size - 3 && length <= 8388608 - total)
          total += length
          val text = payload.decodeToString(3, length + 3, true)
          text.replace(Regex("[\\u0000\\u000b\\u000c\\u001d-\\u001f]"), "\n").lineSequence().forEach {
            if (it.isNotBlank()) {
              bound(lines.size < 16384)
              lines.add(Paragraph(it.trim()))
            }
          }
        }
      }
      input.seek(limit + (size and 1))
    }
  }
  scan(input.length(), 0, null)
  check(pages.any { it.text.isNotEmpty() })
  pages
}
