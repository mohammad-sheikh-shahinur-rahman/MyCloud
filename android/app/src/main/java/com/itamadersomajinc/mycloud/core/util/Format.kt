package com.itamadersomajinc.mycloud.core.util

import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object Format {

    fun bytes(value: Long): String {
        if (value < 1024) return "$value B"
        val units = arrayOf("KB", "MB", "GB", "TB", "PB")
        var size = value.toDouble()
        var unit = -1
        while (size >= 1024 && unit < units.lastIndex) {
            size /= 1024
            unit++
        }
        return if (size >= 100) String.format(Locale.US, "%.0f %s", size, units[unit])
        else String.format(Locale.US, "%.1f %s", size, units[unit])
    }

    fun speed(bytesPerSecond: Double): String =
        if (bytesPerSecond <= 0) "—" else bytes(bytesPerSecond.toLong()) + "/s"

    fun duration(ms: Long): String {
        if (ms <= 0) return "0:00"
        val totalSeconds = TimeUnit.MILLISECONDS.toSeconds(ms)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        else String.format(Locale.US, "%d:%02d", minutes, seconds)
    }

    fun date(ms: Long): String =
        if (ms <= 0) "—" else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

    fun dateTime(ms: Long): String =
        if (ms <= 0) "—" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

    fun relative(ms: Long, now: Long = System.currentTimeMillis()): String {
        if (ms <= 0) return "—"
        val diff = now - ms
        val minutes = TimeUnit.MILLISECONDS.toMinutes(diff)
        val hours = TimeUnit.MILLISECONDS.toHours(diff)
        val days = TimeUnit.MILLISECONDS.toDays(diff)
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "$minutes min ago"
            hours < 24 -> "$hours h ago"
            days < 7 -> "$days d ago"
            else -> date(ms)
        }
    }

    fun phoneMasked(phone: String): String =
        if (phone.length <= 4) phone else phone.dropLast(4).replace(Regex("[0-9]"), "•") + phone.takeLast(4)
}
