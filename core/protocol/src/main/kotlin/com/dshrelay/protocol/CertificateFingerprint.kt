package com.dshrelay.protocol

import java.security.MessageDigest

/** SHA-256 certificate fingerprint helpers (protocol v1 §3.1). */
object CertificateFingerprint {
    private const val HEX_CHARS = "0123456789abcdef"

    /** Lowercase hex SHA-256 of DER-encoded certificate bytes. */
    fun sha256Hex(der: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(der)
        val out = CharArray(digest.size * 2)
        var i = 0
        for (b in digest) {
            val v = b.toInt() and 0xFF
            out[i++] = HEX_CHARS[v ushr 4]
            out[i++] = HEX_CHARS[v and 0x0F]
        }
        return String(out)
    }

    /** Strictly parses exactly 64 hex characters into 32 bytes; returns null otherwise. */
    fun parseHex(hex: String): ByteArray? {
        if (hex.length != 64) return null
        val out = ByteArray(32)
        var i = 0
        while (i < 64) {
            val hi = hexDigit(hex[i])
            val lo = hexDigit(hex[i + 1])
            if (hi < 0 || lo < 0) return null
            out[i / 2] = ((hi shl 4) or lo).toByte()
            i += 2
        }
        return out
    }

    fun normalizeHex(hex: String): String? {
        parseHex(hex) ?: return null
        return hex.lowercase()
    }

    /** Constant-time comparison of the DER certificate hash against the expected fingerprint hex. */
    fun matches(der: ByteArray, expectedHex: String): Boolean {
        val expected = parseHex(expectedHex) ?: return false
        val actual = MessageDigest.getInstance("SHA-256").digest(der)
        return MessageDigest.isEqual(actual, expected)
    }

    /** Constant-time comparison for equal-length or unequal-length byte arrays. */
    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) {
            // Still compare against itself to avoid a trivial length-only timing signal.
            MessageDigest.isEqual(a, a)
            return false
        }
        return MessageDigest.isEqual(a, b)
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}
