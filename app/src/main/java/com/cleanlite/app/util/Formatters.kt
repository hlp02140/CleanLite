package com.cleanlite.app.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    private const val KB = 1024.0
    private const val MB = KB * 1024.0
    private const val GB = MB * 1024.0

    private val fullDateFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    }

    private val compactDateFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        return when {
            bytes >= GB -> String.format(Locale.US, "%.2f GB", bytes / GB)
            bytes >= MB -> String.format(Locale.US, "%.1f MB", bytes / MB)
            bytes >= KB -> String.format(Locale.US, "%.1f KB", bytes / KB)
            else -> "$bytes B"
        }
    }

    fun formatDateTime(timestampMs: Long): String {
        if (timestampMs <= 0L) return "未知时间"
        return fullDateFormat.get()!!.format(Date(timestampMs))
    }

    fun formatShortDate(timestampMs: Long): String {
        if (timestampMs <= 0L) return ""
        return fullDateFormat.get()!!.format(Date(timestampMs))
    }

    fun formatCompactDate(timestampMs: Long): String {
        if (timestampMs <= 0L) return ""
        return compactDateFormat.get()!!.format(Date(timestampMs))
    }

    fun formatTimeNode(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs <= 0L) return "尚未扫描"
        val exact = fullDateFormat.get()!!.format(Date(timestampMs))
        val deltaMs = nowMs - timestampMs
        if (deltaMs < 0L) return exact
        val relative = when {
            deltaMs < 60_000L -> "刚刚"
            deltaMs < 3_600_000L -> "${deltaMs / 60_000L}分钟前"
            deltaMs < 86_400_000L -> "${deltaMs / 3_600_000L}小时前"
            deltaMs < 7 * 86_400_000L -> "${deltaMs / 86_400_000L}天前"
            else -> null
        }
        return if (relative != null) "$exact（$relative）" else exact
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalSec = durationMs / 1000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}
