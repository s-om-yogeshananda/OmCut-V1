package com.omcut.app.utils

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** mm:ss.t formatting for the timeline. */
fun formatTime(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val totalSeconds = safe / 1000
    return String.format(Locale.US, "%02d:%02d.%d", totalSeconds / 60, totalSeconds % 60, (safe % 1000) / 100)
}

fun f1(v: Float): String = String.format(Locale.US, "%.1f", v)

fun f2(v: Float): String = String.format(Locale.US, "%.2f", v)

fun percent(v: Float): String = "${(v * 100f).toInt()}%"

/** File-name friendly timestamp, e.g. 20261129_153012. */
fun timestamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
