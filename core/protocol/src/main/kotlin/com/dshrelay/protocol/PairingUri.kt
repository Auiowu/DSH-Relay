package com.dshrelay.protocol

import java.io.ByteArrayOutputStream
import java.net.Inet6Address
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Locale

/** Parsed and validated pairing URI (protocol v1 §3.2). Never contains log-safe code data. */
data class PairingUriData(
    val host: String,
    val port: Int,
    val fingerprintLower: String,
    val code: String,
    val protocolVersion: Int,
    val name: String? = null,
)

/**
 * Strict parser/validator for dshrelay://pair? URIs.
 *
 * All failures are returned as [Result.failure] and never throw. Error messages describe the
 * offending field category only and never echo the pairing code or other sensitive values.
 */
object PairingUri {
    private const val SCHEME = "dshrelay"
    private const val HOST = "pair"
    private val FP_REGEX = Regex("^[0-9a-fA-F]{64}$")
    private val CODE_REGEX = Regex("^[A-Za-z0-9._~-]{16,128}$")

    fun parse(uri: String): Result<PairingUriData> = runCatching { parseOrThrow(uri) }

    /**
     * Validates manually entered fields (host/port/fingerprint/code/name). Fields are trimmed;
     * a blank name is treated as absent. The protocol version is fixed to 1.
     */
    fun fromFields(
        host: String,
        port: Int,
        fingerprint: String,
        code: String,
        name: String? = null,
    ): Result<PairingUriData> = runCatching {
        val h = host.trim()
        if (!isValidHost(h)) throw invalid("host")
        if (port !in 1..65535) throw invalid("port")
        val fp = fingerprint.trim()
        if (!FP_REGEX.matches(fp)) throw invalid("fingerprint")
        val c = code.trim()
        if (!CODE_REGEX.matches(c)) throw invalid("code")
        val n = name?.trim()?.takeIf { it.isNotEmpty() }
        if (n != null) validateName(n)
        PairingUriData(
            host = h,
            port = port,
            fingerprintLower = fp.lowercase(Locale.ROOT),
            code = c,
            protocolVersion = ProtocolConstants.PROTOCOL_VERSION,
            name = n,
        )
    }

    /** Validates a host: strict dotted-decimal IPv4 or an IPv6 literal without brackets/zone id. */
    fun isValidHost(host: String): Boolean = isStrictIpv4(host) || isIpv6Literal(host)

    private fun parseOrThrow(uri: String): PairingUriData {
        if (uri.isEmpty() || uri.length > 8192) throw invalid("length")
        if (uri.any { it <= ' ' || it == '\u007F' }) throw invalid("whitespace")
        if (uri.contains('#')) throw invalid("fragment")
        val schemeEnd = uri.indexOf("://")
        if (schemeEnd <= 0) throw invalid("scheme")
        if (!uri.substring(0, schemeEnd).equals(SCHEME, ignoreCase = true)) throw invalid("scheme")
        val rest = uri.substring(schemeEnd + 3)
        val queryStart = rest.indexOf('?')
        if (queryStart < 0) throw invalid("query")
        val authority = rest.substring(0, queryStart)
        if (!authority.equals(HOST, ignoreCase = true)) throw invalid("authority")
        val query = rest.substring(queryStart + 1)
        if (query.isEmpty()) throw invalid("query")

        val params = HashMap<String, String>()
        for (part in query.split('&')) {
            if (part.isEmpty()) throw invalid("parameter")
            val eq = part.indexOf('=')
            if (eq <= 0) throw invalid("parameter")
            val key = percentDecode(part.substring(0, eq))
            if (key.isEmpty()) throw invalid("parameter")
            val value = percentDecode(part.substring(eq + 1))
            if (params.containsKey(key)) throw invalid("duplicate parameter")
            params[key] = value
        }

        val host = params["host"] ?: throw invalid("host")
        if (!isValidHost(host)) throw invalid("host")
        val portStr = params["port"] ?: throw invalid("port")
        val port = parsePort(portStr) ?: throw invalid("port")
        val fp = params["fp"] ?: throw invalid("fingerprint")
        if (!FP_REGEX.matches(fp)) throw invalid("fingerprint")
        val code = params["code"] ?: throw invalid("code")
        if (!CODE_REGEX.matches(code)) throw invalid("code")
        val v = params["v"] ?: throw invalid("version")
        if (v != ProtocolConstants.PROTOCOL_VERSION.toString()) throw invalid("version")
        val name = params["name"]?.also { validateName(it) }

        return PairingUriData(
            host = host,
            port = port,
            fingerprintLower = fp.lowercase(Locale.ROOT),
            code = code,
            protocolVersion = ProtocolConstants.PROTOCOL_VERSION,
            name = name,
        )
    }

    private fun validateName(name: String) {
        val cps = name.codePointCount(0, name.length)
        if (cps !in 1..64) throw invalid("name")
    }

    private fun parsePort(raw: String): Int? {
        if (raw.isEmpty() || !raw.all { it in '0'..'9' }) return null
        val norm = raw.trimStart('0')
        if (norm.isEmpty() || norm.length > 5) return null
        val p = norm.toInt()
        return if (p in 1..65535) p else null
    }

    private fun isStrictIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { p ->
            p.isNotEmpty() && p.length <= 3 && p.all { it in '0'..'9' } &&
                (p.length == 1 || p[0] != '0') && p.toInt() in 0..255
        }
    }

    private fun isIpv6Literal(host: String): Boolean {
        if (host.length < 2 || !host.contains(':')) return false
        if (host.any { it !in "0123456789abcdefABCDEF:." }) return false
        return try {
            // Contains ':' so InetAddress parses it as an IPv6 literal (no DNS lookup).
            InetAddress.getByName(host) is Inet6Address ||
                (host.contains(':') && InetAddress.getByName(host) != null)
        } catch (_: Exception) {
            false
        }
    }

    private fun percentDecode(raw: String): String {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '%') {
                if (i + 2 >= raw.length) throw invalid("percent-encoding")
                val hi = hexDigit(raw[i + 1])
                val lo = hexDigit(raw[i + 2])
                if (hi < 0 || lo < 0) throw invalid("percent-encoding")
                out.write((hi shl 4) or lo)
                i += 3
            } else {
                val s = if (Character.isHighSurrogate(c) && i + 1 < raw.length &&
                    Character.isLowSurrogate(raw[i + 1])
                ) {
                    raw.substring(i, i + 2)
                } else {
                    c.toString()
                }
                out.write(s.toByteArray(Charsets.UTF_8))
                i += s.length
            }
        }
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(out.toByteArray())).toString()
        } catch (_: Exception) {
            throw invalid("encoding")
        }
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    private fun invalid(reason: String): IllegalArgumentException =
        IllegalArgumentException("Invalid pairing URI: $reason")
}
