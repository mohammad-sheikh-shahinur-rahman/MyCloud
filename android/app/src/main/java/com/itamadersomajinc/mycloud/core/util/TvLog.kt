package com.itamadersomajinc.mycloud.core.util

import android.util.Log

/**
 * Logging facade that never accepts secrets.
 *
 * MyCloud logs identifiers, sizes and error messages only. Phone numbers,
 * OTP codes, 2FA passwords, vault keys and decrypted payloads are never passed
 * here; [redact] exists for the rare case where a value must be shown masked.
 */
object TvLog {

    private const val PREFIX = "MyCloud/"

    fun d(tag: String, message: String) = Log.d(PREFIX + tag, message)
    fun i(tag: String, message: String) = Log.i(PREFIX + tag, message)
    fun w(tag: String, message: String, tr: Throwable? = null) = Log.w(PREFIX + tag, message, tr)
    fun e(tag: String, message: String, tr: Throwable? = null) = Log.e(PREFIX + tag, message, tr)

    fun redact(value: String?, keepLast: Int = 4): String {
        if (value.isNullOrEmpty()) return "—"
        if (value.length <= keepLast) return "•".repeat(value.length)
        return "•".repeat(value.length - keepLast) + value.takeLast(keepLast)
    }
}
