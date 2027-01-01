package com.dshrelay.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingUriTest {
    private val fp = "a".repeat(64)
    private val code = "AbCdEf0123456789._~-"

    private fun uri(
        host: String = "127.0.0.1",
        port: String = "48765",
        fp: String = this.fp,
        code: String = this.code,
        params: String = "v=1",
        extra: String = "",
    ) = "dshrelay://pair?host=$host&port=$port&fp=$fp&code=$code&$params$extra"

    @Test fun validIpv4() {
        val r = PairingUri.parse(uri()).getOrThrow()
        assertEquals("127.0.0.1", r.host)
        assertEquals(48765, r.port)
        assertEquals(fp, r.fingerprintLower)
        assertEquals(code, r.code)
        assertEquals(1, r.protocolVersion)
        assertEquals(null, r.name)
    }

    @Test fun validIpv6WithoutBrackets() {
        val r = PairingUri.parse(uri(host = "fe80::1")).getOrThrow()
        assertEquals("fe80::1", r.host)
        assertEquals("::1", PairingUri.parse(uri(host = "::1")).getOrThrow().host)
        assertEquals("2001:db8::8a2e:370:7334", PairingUri.parse(uri(host = "2001:db8::8a2e:370:7334")).getOrThrow().host)
    }

    @Test fun fingerprintUppercaseNormalizedToLowercase() {
        val upper = fp.uppercase()
        val r = PairingUri.parse(uri(fp = upper)).getOrThrow()
        assertEquals(fp, r.fingerprintLower)
    }

    @Test fun nameIsPercentDecodedAndUnknownParamsIgnored() {
        val r = PairingUri.parse(uri(params = "v=1&name=%E5%B7%A5%E4%BD%9C%E7%AB%99%20%F0%9F%92%BB&future=xyz")).getOrThrow()
        assertEquals("工作站 💻", r.name)
        // unknown parameter ignored, parameter order irrelevant
        val r2 = PairingUri.parse("dshrelay://pair?v=1&foo=bar&code=$code&fp=$fp&port=443&host=192.168.1.20").getOrThrow()
        assertEquals("192.168.1.20", r2.host)
        assertEquals(443, r2.port)
    }

    @Test fun schemeAndAuthorityAreCaseInsensitive() {
        val r = PairingUri.parse("DSHRELAY://PAIR?host=127.0.0.1&port=1&fp=$fp&code=$code&v=1").getOrThrow()
        assertEquals(1, r.port)
    }

    @Test fun plusIsNotSpace() {
        val r = PairingUri.parse(uri(params = "v=1&name=a+b")).getOrThrow()
        assertEquals("a+b", r.name)
    }

    @Test fun invalidHosts() {
        listOf("example.com", "[::1]", "::1%25eth0", "fe80::1%eth0", "256.1.1.1", "1.2.3", "1.2.3.4.5", "01.2.3.4", "1.2.3.4 ", "2001:db8:::1", "").forEach { h ->
            assertTrue("host should be invalid: $h", PairingUri.parse(uri(host = h)).isFailure)
        }
    }

    @Test fun invalidPorts() {
        listOf("0", "65536", "abc", "-1", "12.5", "", "99999999999999999999").forEach { p ->
            assertTrue("port should be invalid: $p", PairingUri.parse(uri(port = p)).isFailure)
        }
        assertEquals(65535, PairingUri.parse(uri(port = "65535")).getOrThrow().port)
        assertEquals(1, PairingUri.parse(uri(port = "1")).getOrThrow().port)
    }

    @Test fun invalidFingerprints() {
        listOf(
            fp.dropLast(1), fp + "a", fp.replaceFirst("a", "g"),
            fp.chunked(2).joinToString(":"), "0x" + fp.drop(2), " " + fp.drop(1),
            "", "a".repeat(128),
        ).forEach { bad ->
            assertTrue("fp should be invalid: $bad", PairingUri.parse(uri(fp = bad)).isFailure)
        }
    }

    @Test fun invalidCodes() {
        listOf(
            "short", "a".repeat(15), "a".repeat(129), "bad code with space", "bad/char", "中文".repeat(10),
        ).forEach { bad ->
            val res = PairingUri.parse(uri(code = java.net.URLEncoder.encode(bad, "UTF-8").replace("+", "%20")))
            assertTrue("code should be invalid: $bad", res.isFailure)
        }
    }

    @Test fun codeIsNotEchoedInError() {
        val secret = "SECRET_CODE_12345_BAD!"
        val res = PairingUri.parse(uri(code = "SECRET_CODE_12345_BAD!"))
        assertTrue(res.isFailure)
        val msg = res.exceptionOrNull()!!.message.orEmpty()
        assertFalse(msg.contains("SECRET_CODE"))
        assertFalse(msg.contains("BAD"))
    }

    @Test fun duplicateParametersAreInvalidIncludingUnknown() {
        assertTrue(PairingUri.parse(uri(extra = "&host=127.0.0.1")).isFailure)
        assertTrue(PairingUri.parse(uri(extra = "&v=1")).isFailure)
        assertTrue(PairingUri.parse("dshrelay://pair?host=127.0.0.1&port=48765&fp=$fp&code=$code&v=1&x=1&x=2").isFailure)
    }

    @Test fun missingOrMalformedQuery() {
        listOf(
            "", "dshrelay://pair", "dshrelay://pair?", "dshrelay://pair?host=127.0.0.1",
            "dshrelay://pair/?host=127.0.0.1&port=1&fp=$fp&code=$code&v=1",
            "dshrelay://pair?host=127.0.0.1&port=1&fp=$fp&code=$code&v=1#frag",
            "dshrelay://pair?host=127.0.0.1&port=1&fp=$fp&code=$code&v=1&",
            "dshrelay://pair?host=127.0.0.1&port=1&fp=%ZZ&code=$code&v=1",
            "dshrelay://user@pair?host=127.0.0.1&port=1&fp=$fp&code=$code&v=1",
            "http://pair?host=127.0.0.1&port=1&fp=$fp&code=$code&v=1",
            "dshrelay://pair?host=127.0.0.1&port=1&fp=$fp&code=$code&v=2",
            "dshrelay://pair?host=127.0.0.1&port=1&fp=$fp&code=$code&v=01",
            " dshrelay://pair?host=127.0.0.1&port=1&fp=$fp&code=$code&v=1",
        ).forEach { bad ->
            assertTrue("should be invalid: $bad", PairingUri.parse(bad).isFailure)
        }
    }

    @Test fun nameBounds() {
        assertTrue(PairingUri.parse(uri(extra = "&name=")).isFailure)
        assertTrue(PairingUri.parse(uri(extra = "&name=" + "x".repeat(65))).isFailure)
        assertEquals("x".repeat(64), PairingUri.parse(uri(extra = "&name=" + "x".repeat(64))).getOrThrow().name)
    }

    @Test fun malformedPercentEncodingInNameIsInvalid() {
        assertTrue(PairingUri.parse(uri(extra = "&name=%E4%B8")).isFailure)
        assertTrue(PairingUri.parse(uri(extra = "&name=%GG")).isFailure)
    }

    @Test fun manualFieldsValidation() {
        val ok = PairingUri.fromFields(" 127.0.0.1 ", 48765, fp.uppercase(), " $code ", " 工作站 ").getOrThrow()
        assertEquals("127.0.0.1", ok.host)
        assertEquals(fp, ok.fingerprintLower)
        assertEquals("工作站", ok.name)
        assertEquals(1, ok.protocolVersion)
        assertEquals(null, PairingUri.fromFields("::1", 1, fp, code, "   ").getOrThrow().name)
        assertTrue(PairingUri.fromFields("example.com", 1, fp, code).isFailure)
        assertTrue(PairingUri.fromFields("127.0.0.1", 0, fp, code).isFailure)
        assertTrue(PairingUri.fromFields("127.0.0.1", 65536, fp, code).isFailure)
        assertTrue(PairingUri.fromFields("127.0.0.1", 1, fp.drop(1), code).isFailure)
        assertTrue(PairingUri.fromFields("127.0.0.1", 1, fp, "short").isFailure)
        assertTrue(PairingUri.fromFields("127.0.0.1", 1, fp, code, "x".repeat(65)).isFailure)
    }
}
