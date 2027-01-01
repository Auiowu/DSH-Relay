package com.dshrelay.core.data

import com.dshrelay.protocol.CertificateFingerprint
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.security.cert.CertificateException

class PinnedTlsTest {
    private val held = HeldCertificate.Builder()
        .commonName("localhost")
        .addSubjectAlternativeName("localhost")
        .addSubjectAlternativeName("127.0.0.1")
        .build()
    private val fp = CertificateFingerprint.sha256Hex(held.certificate.encoded)
    private val servers = mutableListOf<MockWebServer>()

    private fun startServer(cert: HeldCertificate): MockWebServer {
        val server = MockWebServer()
        val certs = HandshakeCertificates.Builder().heldCertificate(cert).build()
        server.useHttps(certs.sslSocketFactory(), false)
        server.start()
        servers += server
        return server
    }

    @After fun tearDown() {
        servers.forEach { runCatching { it.shutdown() } }
    }

    private fun hasCertificateCause(t: Throwable?): Boolean {
        var cur = t
        var depth = 0
        while (cur != null && depth < 10) {
            if (cur is CertificateException || cur is javax.net.ssl.SSLPeerUnverifiedException) return true
            cur = cur.cause
            depth++
        }
        return false
    }

    @Test fun pinnedClientAcceptsServerWithMatchingFingerprintAndSendsProtocolHeader() {
        val server = startServer(held)
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"ok\":true}"))
        val client = PinnedTls.createPinnedClient(fp)
        val request = Request.Builder()
            .url(server.url("/v1/info"))
            .header("X-DSH-Relay-Protocol", "1")
            .build()
        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
            assertEquals("{\"ok\":true}", response.body!!.string())
        }
        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("/v1/info", recorded.path)
        assertEquals("1", recorded.getHeader("X-DSH-Relay-Protocol"))
    }

    @Test fun pinnedClientRejectsServerWithDifferentFingerprint() {
        val server = startServer(held)
        val wrong = "0".repeat(64)
        val client = PinnedTls.createPinnedClient(wrong)
        val ex = assertThrows(IOException::class.java) {
            client.newCall(Request.Builder().url(server.url("/v1/info")).build()).execute()
        }
        assertTrue("expected certificate failure, got: " + ex + " cause=" + ex.cause, hasCertificateCause(ex))
        assertEquals(0, server.requestCount)
    }

    @Test fun hostnameVerificationIsReplacedByPinNotPlatformHostname() {
        val cert = HeldCertificate.Builder().commonName("example.invalid").build()
        val certFp = CertificateFingerprint.sha256Hex(cert.certificate.encoded)
        val server = startServer(cert)
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        val pinned = PinnedTls.createPinnedClient(certFp)
        val url = "https://127.0.0.1:" + server.port + "/v1/info"
        pinned.newCall(Request.Builder().url(url).build()).execute().use {
            assertEquals(200, it.code)
        }
        server.takeRequest()

        val testTrust = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val plain = OkHttpClient.Builder()
            .sslSocketFactory(testTrust.sslSocketFactory(), testTrust.trustManager)
            .build()
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        val ex = assertThrows(IOException::class.java) {
            plain.newCall(Request.Builder().url(url).build()).execute()
        }
        assertTrue(ex is javax.net.ssl.SSLPeerUnverifiedException || ex.cause != null)
    }

    @Test fun trustManagerChecksLeafCertificateStrictly() {
        val tm = PinnedTrustManager(fp)
        tm.checkServerTrusted(arrayOf(held.certificate), "RSA")
        val other = HeldCertificate.Builder().commonName("other").build()
        assertThrows(CertificateException::class.java) {
            tm.checkServerTrusted(arrayOf(other.certificate), "RSA")
        }
        assertThrows(CertificateException::class.java) {
            tm.checkServerTrusted(emptyArray(), "RSA")
        }
        assertThrows(CertificateException::class.java) {
            tm.checkClientTrusted(arrayOf(held.certificate), "RSA")
        }
        assertEquals(0, tm.acceptedIssuers.size)
        assertThrows(IllegalArgumentException::class.java) { PinnedTrustManager("not-a-fingerprint") }
    }

    @Test fun fingerprintDerivedFromServerCertificateMatchesClientExpectation() {
        val server = startServer(held)
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
        val actualHex = CertificateFingerprint.sha256Hex(held.certificate.encoded)
        assertEquals(fp, actualHex)
        assertEquals(64, fp.length)
        assertTrue(fp.all { it in "0123456789abcdef" })
        PinnedTls.createPinnedClient(actualHex.uppercase()).newCall(
            Request.Builder().url(server.url("/v1/info")).build(),
        ).execute().use { assertEquals(200, it.code) }
    }

    @Test fun wsUrlBracketsIpv6AndOmitsToken() {
        assertEquals("wss://127.0.0.1:48765/v1/ws", relayWsUrl("127.0.0.1", 48765))
        assertEquals("wss://[::1]:48765/v1/ws", relayWsUrl("::1", 48765))
        assertEquals("wss://[fe80::1]:1/v1/ws", relayWsUrl("fe80::1", 1))
        assertTrue(!relayWsUrl("::1", 1).contains("token"))
    }
}
