package com.dshrelay.core.data

import com.dshrelay.protocol.CertificateFingerprint
import com.dshrelay.protocol.ProtocolConstants
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSession
import javax.net.ssl.X509TrustManager

/**
 * Trust manager that accepts exactly one leaf certificate: the one whose DER SHA-256 matches the
 * fingerprint pinned from the pairing URI. The system trust store is never consulted and there is
 * no fallback. Comparison is constant-time over the 32-byte digest.
 */
internal class PinnedTrustManager(expectedFingerprintHex: String) : X509TrustManager {
    private val expected: ByteArray = CertificateFingerprint.parseHex(expectedFingerprintHex)
        ?: throw IllegalArgumentException("Invalid pinned fingerprint")

    override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull()
            ?: throw CertificateException("Empty certificate chain")
        checkLeaf(leaf)
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) {
        throw CertificateException("Client certificates are not accepted")
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    fun checkLeaf(certificate: X509Certificate) {
        val actual = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
        if (!CertificateFingerprint.constantTimeEquals(actual, expected)) {
            throw CertificateException("Certificate fingerprint mismatch")
        }
    }
}

/**
 * Hostname verification is intentionally replaced by certificate pinning: the verifier succeeds
 * only when the peer leaf certificate still matches the pinned fingerprint. It never falls back to
 * the platform hostname check (the pinned client also installs [PinnedTrustManager]).
 */
internal class PinHostnameVerifier(expectedFingerprintHex: String) : HostnameVerifier {
    private val trustManager = PinnedTrustManager(expectedFingerprintHex)

    override fun verify(hostname: String?, session: SSLSession?): Boolean {
        return try {
            val peer = session?.peerCertificates?.firstOrNull() as? X509Certificate ?: return false
            trustManager.checkLeaf(peer)
            true
        } catch (_: Exception) {
            false
        }
    }
}

internal object PinnedTls {
    /** Creates an OkHttpClient whose TLS stack trusts only [fingerprintHex]. */
    fun createPinnedClient(
        fingerprintHex: String,
        configure: (OkHttpClient.Builder) -> Unit = {},
    ): OkHttpClient {
        val trustManager = PinnedTrustManager(fingerprintHex)
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(trustManager), SecureRandom())
        val builder = OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier(PinHostnameVerifier(fingerprintHex))
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        RelayTimeouts.apply(builder)
        configure(builder)
        return builder.build()
    }
}

/** WebSocket URL for a paired server; never carries a token in the URL. */
internal fun relayWsUrl(host: String, port: Int): String {
    val formattedHost = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
    return "wss://$formattedHost:$port${ProtocolConstants.WS_PATH}"
}
