package com.itamadersomajinc.mycloud.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class FormatTest {

    @Test
    fun bytesUsesBinaryUnits() {
        assertEquals("0 B", Format.bytes(0))
        assertEquals("1023 B", Format.bytes(1023))
        assertEquals("1.0 KB", Format.bytes(1024))
        assertEquals("1.5 MB", Format.bytes(1024L * 1024 + 512 * 1024))
        assertEquals("100 MB", Format.bytes(100L * 1024 * 1024))
    }

    @Test
    fun durationHandlesMinutesAndHours() {
        assertEquals("0:00", Format.duration(0))
        assertEquals("0:05", Format.duration(5_000))
        assertEquals("1:05", Format.duration(65_000))
        assertEquals("1:01:01", Format.duration(TimeUnit.HOURS.toMillis(1) + 61_000))
    }

    @Test
    fun relativeUsesHumanWindows() {
        val now = 1_700_000_000_000L
        assertEquals("just now", Format.relative(now - 10_000, now))
        assertEquals("5 min ago", Format.relative(now - 5 * 60_000, now))
        assertEquals("2 h ago", Format.relative(now - 2 * 3_600_000, now))
        assertEquals("3 d ago", Format.relative(now - 3 * 86_400_000L, now))
    }

    @Test
    fun phoneMaskKeepsLastFourDigits() {
        val masked = Format.phoneMasked("+8801712345678")
        assertTrue(masked.endsWith("5678"))
        assertEquals(masked.length, "+8801712345678".length)
        assertTrue(masked.dropLast(4).none { it.isDigit() })
    }

    @Test
    fun speedRejectsNonPositive() {
        assertEquals("—", Format.speed(0.0))
        assertEquals("1.0 KB/s", Format.speed(1024.0))
    }
}
