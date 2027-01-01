package com.dshrelay.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CertificateFingerprintTest {
    @Test fun sha256KnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            CertificateFingerprint.sha256Hex("abc".toByteArray()),
        )
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            CertificateFingerprint.sha256Hex(ByteArray(0)),
        )
    }

    @Test fun parseHexStrict() {
        val bytes = CertificateFingerprint.parseHex("a".repeat(64))
        assertNotNull(bytes)
        assertEquals(32, bytes!!.size)
        assertEquals(0xAA.toByte(), bytes[0])
        assertNull(CertificateFingerprint.parseHex("a".repeat(63)))
        assertNull(CertificateFingerprint.parseHex("a".repeat(65)))
        assertNull(CertificateFingerprint.parseHex("a".repeat(62) + "zz"))
        assertNull(CertificateFingerprint.parseHex("a".repeat(32) + ":" + "a".repeat(31)))
        assertNull(CertificateFingerprint.parseHex("0x" + "a".repeat(62)))
    }

    @Test fun matchesIsCaseInsensitiveAndConstantTimeCompare() {
        val der = "hello certificate der".toByteArray()
        val hex = CertificateFingerprint.sha256Hex(der)
        assertTrue(CertificateFingerprint.matches(der, hex))
        assertTrue(CertificateFingerprint.matches(der, hex.uppercase()))
        assertFalse(CertificateFingerprint.matches(der + "x".toByteArray(), hex))
        assertFalse(CertificateFingerprint.matches(der, "zz"))
        assertTrue(CertificateFingerprint.constantTimeEquals(byteArrayOf(1, 2, 3), byteArrayOf(1, 2, 3)))
        assertFalse(CertificateFingerprint.constantTimeEquals(byteArrayOf(1, 2, 3), byteArrayOf(1, 2, 4)))
        assertFalse(CertificateFingerprint.constantTimeEquals(byteArrayOf(1, 2), byteArrayOf(1, 2, 3)))
        assertArrayEquals(
            CertificateFingerprint.parseHex(hex),
            CertificateFingerprint.parseHex(CertificateFingerprint.normalizeHex(hex.uppercase())!!),
        )
    }
}
