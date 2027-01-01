package com.local.filemanager.transfer

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow

internal data class CopyLimits(val rate: Int, val workers: Int) {
  init { require(rate >= 0 && workers in 1..4) }

  companion object {
    fun defaults(context: Context): CopyLimits {
      val prefs = context.getSharedPreferences("copy", Context.MODE_PRIVATE)
      val fallback = if (prefs.getBoolean("parallel", false)) 2 else 1
      return CopyLimits(prefs.getInt("limit", 0).coerceAtLeast(0), prefs.getInt("workers", fallback).coerceIn(1, 4))
    }
  }
}

internal class Speed(options: CopyLimits) {
  val limit = MutableStateFlow(options.rate)
  val workers = MutableStateFlow(options.workers)
  private var previous = 0
  private var deadline = 0L

  fun pace(count: Int, cancelled: () -> Boolean) {
    val rate = limit.value
    if (rate <= 0 || count <= 0) return
    val target = synchronized(this) {
      val now = SystemClock.elapsedRealtimeNanos()
      if (previous != rate) deadline = now
      previous = rate
      deadline = maxOf(now - 5_000_000L, deadline) + count * 1_000_000_000L / rate
      deadline
    }
    while (rate == limit.value && !cancelled()) {
      val wait = (target - SystemClock.elapsedRealtimeNanos()) / 1_000_000L
      if (wait <= 0L) break
      Thread.sleep(minOf(wait, 80L))
    }
  }
}
