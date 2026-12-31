package com.venomcoeg.dsignal.core

import java.util.Locale
import kotlin.math.roundToInt

/** Human readable instantaneous throughput, e.g. "1.24 MB/s". */
fun formatSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return "0 B/s"
    if (bytesPerSecond < 1024L) return "$bytesPerSecond B/s"
    val kb = bytesPerSecond / 1024.0
    return if (kb < 1024.0) {
        String.format(Locale.US, "%.1f KB/s", kb)
    } else {
        String.format(Locale.US, "%.2f MB/s", kb / 1024.0)
    }
}

/** Compact throughput used by the status bar speed icon: "42K", "1.2M", "850K". */
fun formatSpeedCompact(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return "0K"
    if (bytesPerSecond < 1024L) return "${bytesPerSecond}B"
    val kb = bytesPerSecond / 1024.0
    if (kb < 1024.0) {
        return if (kb < 10.0) String.format(Locale.US, "%.1fK", kb) else "${kb.roundToInt()}K"
    }
    val mb = kb / 1024.0
    if (mb < 1024.0) {
        return if (mb < 10.0) String.format(Locale.US, "%.1fM", mb) else "${mb.roundToInt()}M"
    }
    return String.format(Locale.US, "%.1fG", mb / 1024.0)
}

/** Megabits per second, e.g. "42.15 Mbps". */
fun formatMbps(bytesPerSecond: Long): String =
    String.format(Locale.US, "%.2f Mbps", bytesPerSecond * 8.0 / 1_000_000.0)

/** Kilobytes per second, e.g. "412 KB/s". */
fun formatKbps(bytesPerSecond: Long): String =
    if (bytesPerSecond <= 0L) "0 B/s"
    else String.format(Locale.US, "%.0f KB/s", bytesPerSecond / 1024.0)

/** Cumulative data volume, e.g. "1.42 GB". */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

/** Session uptime, e.g. "5m 32s". */
fun formatDuration(millis: Long): String {
    val totalSeconds = (millis.coerceAtLeast(0L)) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return when {
        hours > 0L -> "${hours}h ${minutes}m"
        minutes > 0L -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}

/** Frequency with automatic precision, e.g. "1842.5 MHz". */
fun formatFrequency(mhz: Double): String =
    if (mhz % 1.0 == 0.0) String.format(Locale.US, "%.0f MHz", mhz)
    else String.format(Locale.US, "%.1f MHz", mhz)
