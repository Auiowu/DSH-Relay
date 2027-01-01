package com.dshrelay.core.data

import com.dshrelay.protocol.CertificateFingerprint
import com.dshrelay.protocol.MessageAccepted
import com.dshrelay.protocol.MessageRequest
import com.dshrelay.protocol.OptionsResponse
import com.dshrelay.protocol.PairDevice
import com.dshrelay.protocol.PairRequest
import com.dshrelay.protocol.PairResponse
import com.dshrelay.protocol.ServerInfo
import com.dshrelay.protocol.SettingsPatch
import com.dshrelay.protocol.SettingsResponse
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class HttpRelayApiTest {
    private val held = HeldCertificate.Builder()
        .commonName("localhost")
        .addSubjectAlternativeName("localhost")
        .addSubjectAlternativeName("127.0.0.1")
        .build()
    private val fp = CertificateFingerprint.sha256Hex(held.certificate.encoded)
    private lateinit var server: MockWebServer
    private lateinit var api: HttpRelayApi
    private var token: String? = "dsr1_testtoken"

    private val infoJson = "{\"name\":\"示例工作站\",\"protocolVersion\":1,\"serverVersion\":\"0.1.0-dev\",\"pairingEnabled\":true,\"capabilities\":{\"models\":true,\"reasoning\":true,\"team\":true,\"teamParallelLimit\":false},\"future\":42}"
    private val pairResponseJson = "{\"token\":\"dsr1_" + "A".repeat(43) + "\",\"device\":{\"id\":\"dev_01\",\"name\":\"示例手机\",\"platform\":\"android\",\"createdAt\":1798761600000},\"server\":" + infoJson.replace(",\"future\":42", "") + "}"
    private val optionsJson = "{\"models\":{\"supported\":true,\"options\":[{\"id\":\"model-alpha\",\"label\":\"示例模型 A\",\"description\":\"用于演示的默认模型\",\"reasoning\":{\"supported\":true,\"options\":[{\"id\":\"low\",\"label\":\"低\"},{\"id\":\"medium\",\"label\":\"中\"}],\"defaultOptionId\":\"medium\"}},{\"id\":\"model-beta\",\"label\":\"示例模型 B\",\"reasoning\":{\"supported\":false,\"options\":[],\"defaultOptionId\":null}}],\"defaultModelId\":\"model-alpha\"},\"team\":{\"supported\":true,\"defaultEnabled\":false,\"parallelLimit\":{\"supported\":false,\"min\":null,\"max\":null,\"default\":null}}}"
    private val settingsResponseJson = "{\"sessionId\":\"ses_01\",\"settings\":{\"modelId\":\"model-beta\",\"reasoning\":null,\"teamEnabled\":true,\"teamMaxParallel\":null}}"

    @Before fun setUp() {
        server = MockWebServer()
        val certs = HandshakeCertificates.Builder().heldCertificate(held).build()
        server.useHttps(certs.sslSocketFactory(), false)
        server.start()
        val client = PinnedTls.createPinnedClient(fp)
        api = HttpRelayApi(client, "127.0.0.1", server.port, { token })
    }

    @After fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun enqueue(code: Int, body: String = "", headers: Map<String, String> = emptyMap()) {
        val r = MockResponse().setResponseCode(code)
        if (body.isNotEmpty()) r.setBody(body)
        if (body.isNotEmpty()) r.setHeader("Content-Type", "application/json; charset=utf-8")
        headers.forEach { (k, v) -> r.setHeader(k, v) }
        server.enqueue(r)
    }

    private fun bodyOf(req: RecordedRequest): JsonObject = Json.parseToJsonElement(req.body.readUtf8()).jsonObject

    private suspend fun expectApiError(block: suspend () -> Unit): RelayApiException {
        try {
            block()
        } catch (e: RelayApiException) {
            return e
        }
        fail("expected RelayApiException")
        throw AssertionError()
    }

    @Test fun infoUsesProtocolHeaderWithoutAuthorizationAndIgnoresUnknownFields() = runBlocking {
        enqueue(200, infoJson)
        val info: ServerInfo = api.info()
        assertEquals("示例工作站", info.name)
        assertEquals(1, info.protocolVersion)
        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/v1/info", req.path)
        assertEquals("1", req.getHeader("X-DSH-Relay-Protocol"))
        assertNull(req.getHeader("Authorization"))
    }

    @Test fun authenticatedRequestsCarryBearerTokenAndProtocolHeader() = runBlocking {
        enqueue(200, optionsJson)
        val options: OptionsResponse = api.options()
        assertTrue(options.models.supported)
        assertEquals(2, options.models.options.size)
        val req = server.takeRequest()
        assertEquals("/v1/options", req.path)
        assertEquals("1", req.getHeader("X-DSH-Relay-Protocol"))
        assertEquals("Bearer dsr1_testtoken", req.getHeader("Authorization"))
        assertFalse(req.path!!.contains("dsr1_testtoken"))
    }

    @Test fun missingTokenFailsLocallyWithoutNetworkRequest() = runBlocking {
        token = null
        val ex = expectApiError { api.options() }
        assertEquals("unauthorized", ex.code)
        assertEquals(401, ex.httpStatus)
        assertEquals(0, server.requestCount)
    }

    @Test fun pairSendsJsonBodyWithoutAuthorization() = runBlocking {
        enqueue(200, pairResponseJson)
        val noAuthApi = HttpRelayApi(PinnedTls.createPinnedClient(fp), "127.0.0.1", server.port, { null })
        val res: PairResponse = noAuthApi.pair(
            PairRequest("paircode_AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", PairDevice("Pixel", "android", "0.1.0")),
        )
        assertTrue(res.token.startsWith("dsr1_"))
        assertEquals("示例工作站", res.server.name)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/v1/pair", req.path)
        assertEquals("1", req.getHeader("X-DSH-Relay-Protocol"))
        assertNull(req.getHeader("Authorization"))
        assertTrue(req.getHeader("Content-Type")!!.startsWith("application/json"))
        val body = bodyOf(req)
        assertEquals("paircode_AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", body["code"]!!.jsonPrimitive.content)
        assertEquals("Pixel", body["device"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("android", body["device"]!!.jsonObject["platform"]!!.jsonPrimitive.content)
        assertEquals("0.1.0", body["device"]!!.jsonObject["appVersion"]!!.jsonPrimitive.content)
    }

    @Test fun pairFailureMapsToRelayApiException() = runBlocking {
        enqueue(403, "{\"error\":{\"code\":\"pairing_failed\",\"message\":\"配对失败，请重新生成配对码后再试。\"}}")
        val noAuthApi = HttpRelayApi(PinnedTls.createPinnedClient(fp), "127.0.0.1", server.port, { null })
        val ex = expectApiError {
            noAuthApi.pair(PairRequest("paircode_AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", PairDevice("Pixel", "android")))
        }
        assertEquals("pairing_failed", ex.code)
        assertEquals(403, ex.httpStatus)
        assertEquals("配对失败，请重新生成配对码后再试。", ex.message)
    }

    @Test fun errorBodyCodesAndHttpFallbacksAreMapped() = runBlocking {
        enqueue(403, "{\"error\":{\"code\":\"pairing_expired\",\"message\":\"gone\"}}")
        assertEquals("pairing_failed", expectApiError { api.options() }.code)

        enqueue(401)
        val unauthorized = expectApiError { api.options() }
        assertEquals("unauthorized", unauthorized.code)
        assertEquals(401, unauthorized.httpStatus)
        assertTrue(unauthorized.message!!.isNotBlank())

        enqueue(426, "{\"error\":{\"code\":\"version_unsupported\",\"message\":\"协议版本缺失或不受支持，本服务仅支持版本 1。\",\"details\":{\"supported\":[1]}}}")
        val version = expectApiError { api.options() }
        assertEquals("version_unsupported", version.code)
        assertEquals(426, version.httpStatus)

        enqueue(409, "{\"error\":{\"code\":\"conflict\",\"message\":\"当前状态不接受新消息。\"}}")
        val conflict = expectApiError { api.options() }
        assertEquals("conflict", conflict.code)
        assertEquals("当前状态不接受新消息。", conflict.message)

        enqueue(429, "{\"error\":{\"code\":\"rate_limited\",\"message\":\"too many\"}}", headers = mapOf("Retry-After" to "7"))
        val limited = expectApiError { api.options() }
        assertEquals("rate_limited", limited.code)
        assertEquals(7, limited.retryAfterSeconds)

        enqueue(500)
        val internal = expectApiError { api.options() }
        assertEquals("internal", internal.code)
        assertEquals(500, internal.httpStatus)

        enqueue(404, "{\"error\":{\"code\":\"not_found\",\"message\":\"missing\"}}")
        assertEquals("not_found", expectApiError { api.options() }.code)

        enqueue(400, "{\"error\":{\"code\":\"future_code\",\"message\":\"new code\"}}")
        val future = expectApiError { api.options() }
        assertEquals("future_code", future.code)
        assertEquals("new code", future.message)

        enqueue(502, "bad gateway")
        val gateway = expectApiError { api.options() }
        assertEquals("internal", gateway.code)
        assertEquals(502, gateway.httpStatus)

        enqueue(400, "{\"error\":{\"code\":\"invalid_request\",\"message\":\"bad\"}}")
        assertEquals("invalid_request", expectApiError { api.options() }.code)
    }

    @Test fun successWithInvalidOrEmptyBodyIsMapped() = runBlocking {
        enqueue(200, "not json")
        assertEquals("invalid_response", expectApiError { api.options() }.code)
        enqueue(200)
        assertEquals("invalid_response", expectApiError { api.options() }.code)
    }

    @Test fun sessionsAndEventsQueryParametersAndPathEncoding() = runBlocking {
        enqueue(200, "{\"items\":[],\"nextCursor\":null}")
        api.sessions(limit = 50, cursor = "cur sor")
        var req = server.takeRequest()
        assertEquals("/v1/sessions?limit=50&cursor=cur%20sor", req.path)
        assertEquals("Bearer dsr1_testtoken", req.getHeader("Authorization"))

        enqueue(200, "{\"session\":{\"id\":\"a/b c\",\"title\":\"t\",\"workspaceId\":null,\"workspaceName\":null,\"status\":\"idle\",\"createdAt\":1,\"updatedAt\":2},\"settings\":{\"modelId\":null,\"reasoning\":null,\"teamEnabled\":false,\"teamMaxParallel\":null},\"latestSeq\":0,\"oldestSeq\":null,\"hasMoreBefore\":false,\"events\":[]}")
        api.snapshot("a/b c", limit = 100)
        req = server.takeRequest()
        assertTrue("path was " + req.path, req.path!!.startsWith("/v1/sessions/a%2Fb%20c/snapshot?limit=100"))

        enqueue(200, "{\"sessionId\":\"ses_01\",\"events\":[],\"latestSeq\":12,\"hasMoreBefore\":false}")
        api.events("ses_01", beforeSeq = 8, limit = 50)
        req = server.takeRequest()
        assertEquals("/v1/sessions/ses_01/events?limit=50&beforeSeq=8", req.path)

        enqueue(200, "{\"sessionId\":\"ses_01\",\"events\":[],\"latestSeq\":12,\"hasMoreBefore\":false}")
        api.events("ses_01", afterSeq = 12, limit = 50)
        req = server.takeRequest()
        assertEquals("/v1/sessions/ses_01/events?limit=50&afterSeq=12", req.path)

        enqueue(200, "{\"sessionId\":\"ses_01\",\"events\":[],\"latestSeq\":12,\"hasMoreBefore\":false}")
        api.events("ses_01", limit = 50)
        req = server.takeRequest()
        assertEquals("/v1/sessions/ses_01/events?limit=50", req.path)
    }

    @Test fun sendMessagePostsJsonAndMapsAcceptedAndConflict() = runBlocking {
        enqueue(202, "{\"accepted\":true,\"sessionId\":\"ses_01\",\"clientMessageId\":\"c-2d0e8f5a-77\",\"messageId\":\"msg_u2\",\"seq\":13}")
        val accepted: MessageAccepted = api.sendMessage("ses_01", MessageRequest("c-2d0e8f5a-77", "顺便确认 Node.js 版本要求。"))
        assertTrue(accepted.accepted)
        assertEquals("msg_u2", accepted.messageId)
        assertEquals(13L, accepted.seq)
        var req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/v1/sessions/ses_01/messages", req.path)
        assertEquals("Bearer dsr1_testtoken", req.getHeader("Authorization"))
        assertEquals("1", req.getHeader("X-DSH-Relay-Protocol"))
        assertTrue(req.getHeader("Content-Type")!!.startsWith("application/json"))
        val rawBody = req.body.clone().readUtf8()
        val body = Json.parseToJsonElement(rawBody).jsonObject
        assertEquals("c-2d0e8f5a-77", body["clientMessageId"]!!.jsonPrimitive.content)
        assertEquals("顺便确认 Node.js 版本要求。", body["text"]!!.jsonPrimitive.content)
        assertTrue(rawBody.contains("顺便确认"))

        enqueue(409, "{\"error\":{\"code\":\"conflict\",\"message\":\"相同键但文本不同。\"}}")
        val ex = expectApiError { api.sendMessage("ses_01", MessageRequest("c-2d0e8f5a-77", "different")) }
        assertEquals("conflict", ex.code)
        assertEquals("相同键但文本不同。", ex.message)
    }

    @Test fun cancelAndSettingsAndUnpair() = runBlocking {
        enqueue(200, "{\"sessionId\":\"ses_01\",\"cancelRequested\":true}")
        api.cancel("ses_01")
        var req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/v1/sessions/ses_01/cancel", req.path)
        assertEquals("Bearer dsr1_testtoken", req.getHeader("Authorization"))

        enqueue(200, settingsResponseJson)
        val patch = SettingsPatch().withModelId("model-beta").withReasoning(null)
        val patched: SettingsResponse = api.patchSettings("ses_01", patch)
        assertEquals("model-beta", patched.settings.modelId)
        assertNull(patched.settings.reasoning)
        req = server.takeRequest()
        assertEquals("PATCH", req.method)
        assertEquals("/v1/sessions/ses_01/settings", req.path)
        assertTrue(req.getHeader("Content-Type")!!.startsWith("application/json"))
        val body = bodyOf(req)
        assertEquals(setOf("modelId", "reasoning"), body.keys)
        assertEquals("model-beta", body["modelId"]!!.jsonPrimitive.content)
        assertEquals("null", body["reasoning"].toString())
        assertFalse(body.containsKey("teamEnabled"))

        enqueue(200, settingsResponseJson)
        api.getSettings("ses_01")
        req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/v1/sessions/ses_01/settings", req.path)

        enqueue(204)
        api.unpair()
        req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/v1/unpair", req.path)
        assertEquals("Bearer dsr1_testtoken", req.getHeader("Authorization"))
    }
}
