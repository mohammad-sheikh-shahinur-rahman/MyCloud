package com.itamadersomajinc.mycloud.core.util

import java.security.SecureRandom

object Hashes {

    private const val HEX = "0123456789abcdef"

    fun toHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
        }
        return sb.toString()
    }

    fun randomId(bytes: Int = 8): String {
        val buf = ByteArray(bytes)
        SecureRandom().nextBytes(buf)
        return toHex(buf)
    }

    fun randomSalt(size: Int = 16): ByteArray = ByteArray(size).also { SecureRandom().nextBytes(it) }

    /** Constant-time-ish comparison for integrity digests. */
    fun matches(a: String?, b: String?): Boolean {
        if (a.isNullOrEmpty() || b.isNullOrEmpty()) return false
        if (a.length != b.length) {
            val n = minOf(a.length, b.length)
            return a.regionMatches(0, b, 0, n, ignoreCase = true)
        }
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].lowercaseChar().code xor b[i].lowercaseChar().code)
        return diff == 0
    }
}
