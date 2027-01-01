package com.dshrelay.core.data

import com.dshrelay.protocol.CancelResponse
import com.dshrelay.protocol.ErrorBody
import com.dshrelay.protocol.EventsPage
import com.dshrelay.protocol.MeResponse
import com.dshrelay.protocol.MessageAccepted
import com.dshrelay.protocol.MessageRequest
import com.dshrelay.protocol.OptionsResponse
import com.dshrelay.protocol.PairDevice
import com.dshrelay.protocol.PairRequest
import com.dshrelay.protocol.PairResponse
import com.dshrelay.protocol.ProtocolConstants
import com.dshrelay.protocol.RelayJson
import com.dshrelay.protocol.ServerInfo
import com.dshrelay.protocol.SessionsPage
import com.dshrelay.protocol.SettingsPatch
import com.dshrelay.protocol.SettingsResponse
import com.dshrelay.protocol.SnapshotResponse
import com.dshrelay.protocol.WorkspacesResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Error surfaced by the REST layer; [code] follows protocol error.code (or a local fallback). */
internal class RelayApiException(
    val code: String,
    message: String,
    val httpStatus: Int? = null,
    val retryAfterSeconds: Int? = null,
) : Exception(message)

/** REST API surface, isolated behind an interface so repository logic is JVM-testable. */
internal interface RelayApi {
    suspend fun info(): ServerInfo
    suspend fun pair(request: PairRequest): PairResponse
    suspend fun me(): MeResponse
    suspend fun unpair()
    suspend fun options(): OptionsResponse
    suspend fun workspaces(): WorkspacesResponse
    suspend fun sessions(limit: Int = 100, cursor: String? = null): SessionsPage
    suspend fun snapshot(sessionId: String, limit: Int = 100): SnapshotResponse
    suspend fun events(
        sessionId: String,
        beforeSeq: Long? = null,
        afterSeq: Long? = null,
        limit: Int = 100,
    ): EventsPage
    suspend fun sendMessage(sessionId: String, request: MessageRequest): MessageAccepted
    suspend fun cancel(sessionId: String): CancelResponse
    suspend fun getSettings(sessionId: String): SettingsResponse
    suspend fun patchSettings(sessionId: String, patch: SettingsPatch): SettingsResponse
}

/** OkHttp implementation of the protocol v1 REST API over HTTPS. */
internal class HttpRelayApi(
    private val client: OkHttpClient,
    host: String,
    port: Int,
    private val tokenProvider: () -> String?,
    private val json: kotlinx.serialization.json.Json = RelayJson.protocolJson,
) : RelayApi {
    private val base: HttpUrl = HttpUrl.Builder()
        .scheme("https")
        .host(host)
        .port(port)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun info(): ServerInfo =
        parse(execute(request("v1", "info").get().build()))

    override suspend fun pair(request: PairRequest): PairResponse {
        val body = json.encodeToString(request).toRequestBody(jsonMediaType)
        return parse(execute(request("v1", "pair").post(body).build()))
    }

    override suspend fun me(): MeResponse =
        parse(execute(request("v1", "me").authenticated().get().build()))

    override suspend fun unpair() {
        execute(request("v1", "unpair").authenticated().post(emptyBody()).build())
    }

    override suspend fun options(): OptionsResponse =
        parse(execute(request("v1", "options").authenticated().get().build()))

    override suspend fun workspaces(): WorkspacesResponse =
        parse(execute(request("v1", "workspaces").authenticated().get().build()))

    override suspend fun sessions(limit: Int, cursor: String?): SessionsPage {
        val url = url(arrayOf("v1", "sessions"), linkedMapOf("limit" to limit.toString(), "cursor" to cursor))
        return parse(execute(request(url).authenticated().get().build()))
    }

    override suspend fun snapshot(sessionId: String, limit: Int): SnapshotResponse {
        val url = url(arrayOf("v1", "sessions", sessionId, "snapshot"), mapOf("limit" to limit.toString()))
        return parse(execute(request(url).authenticated().get().build()))
    }

    override suspend fun events(
        sessionId: String,
        beforeSeq: Long?,
        afterSeq: Long?,
        limit: Int,
    ): EventsPage {
        val query = linkedMapOf<String, String?>("limit" to limit.toString())
        if (beforeSeq != null) query["beforeSeq"] = beforeSeq.toString()
        if (afterSeq != null) query["afterSeq"] = afterSeq.toString()
        val url = url(arrayOf("v1", "sessions", sessionId, "events"), query)
        return parse(execute(request(url).authenticated().get().build()))
    }

    override suspend fun sendMessage(sessionId: String, request: MessageRequest): MessageAccepted {
        val body = json.encodeToString(request).toRequestBody(jsonMediaType)
        val url = url(arrayOf("v1", "sessions", sessionId, "messages"))
        return parse(execute(request(url).authenticated().post(body).build()))
    }

    override suspend fun cancel(sessionId: String): CancelResponse {
        val url = url(arrayOf("v1", "sessions", sessionId, "cancel"))
        return parse(execute(request(url).authenticated().post(emptyBody()).build()))
    }

    override suspend fun getSettings(sessionId: String): SettingsResponse {
        val url = url(arrayOf("v1", "sessions", sessionId, "settings"))
        return parse(execute(request(url).authenticated().get().build()))
    }

    override suspend fun patchSettings(sessionId: String, patch: SettingsPatch): SettingsResponse {
        val body = json.encodeToString(patch).toRequestBody(jsonMediaType)
        val url = url(arrayOf("v1", "sessions", sessionId, "settings"))
        return parse(execute(request(url).authenticated().patch(body).build()))
    }

    private fun url(pathSegments: Array<out String>, query: Map<String, String?> = emptyMap()): HttpUrl {
        val builder = base.newBuilder()
        for (segment in pathSegments) builder.addPathSegment(segment)
        for ((key, value) in query) {
            if (value != null) builder.addQueryParameter(key, value)
        }
        return builder.build()
    }

    private fun request(vararg pathSegments: String): Request.Builder =
        Request.Builder()
            .url(url(pathSegments))
            .header(ProtocolConstants.HEADER_PROTOCOL, ProtocolConstants.PROTOCOL_VERSION.toString())

    private fun request(url: HttpUrl): Request.Builder =
        Request.Builder()
            .url(url)
            .header(ProtocolConstants.HEADER_PROTOCOL, ProtocolConstants.PROTOCOL_VERSION.toString())

    private fun Request.Builder.authenticated(): Request.Builder {
        val token = tokenProvider()
            ?: throw RelayApiException("unauthorized", "尚未配对或凭据已失效，请重新配对。", 401)
        return header(ProtocolConstants.HEADER_AUTHORIZATION, ProtocolConstants.BEARER_PREFIX + token)
    }

    private fun emptyBody() = ByteArray(0).toRequestBody(null)

    private data class RawResponse(val status: Int, val body: String, val retryAfter: String?)

    private suspend fun execute(request: Request): RawResponse = withContext(Dispatchers.IO) {
        try {
            client.newCall(request).execute().use { response ->
                RawResponse(
                    status = response.code,
                    body = response.body?.string().orEmpty(),
                    retryAfter = response.header("Retry-After"),
                )
            }
        } catch (e: IOException) {
            throw e
        }
    }

    private inline fun <reified T> parse(raw: RawResponse): T {
        if (raw.status !in 200..299) throw errorFrom(raw)
        if (raw.body.isEmpty()) {
            throw RelayApiException("invalid_response", "服务器返回了空响应。", raw.status)
        }
        return try {
            json.decodeFromString<T>(raw.body)
        } catch (_: Exception) {
            throw RelayApiException("invalid_response", "服务器响应格式无效。", raw.status)
        }
    }

    private fun errorFrom(raw: RawResponse): RelayApiException {
        val parsed = runCatching { json.decodeFromString<ErrorBody>(raw.body).error }.getOrNull()
        val rawCode = parsed?.code
        val code = when {
            rawCode == "pairing_expired" -> "pairing_failed"
            rawCode != null && rawCode.isNotBlank() -> rawCode
            else -> fallbackCode(raw.status)
        }
        val message = parsed?.message?.takeIf { it.isNotBlank() }
            ?: defaultMessage(code, raw.status)
        val retryAfter = raw.retryAfter?.trim()?.toIntOrNull()?.takeIf { it >= 0 }
        return RelayApiException(code, message, raw.status, retryAfter)
    }

    private fun fallbackCode(status: Int): String = when (status) {
        400 -> "invalid_request"
        401 -> "unauthorized"
        403 -> "forbidden"
        404 -> "not_found"
        405 -> "method_not_allowed"
        409 -> "conflict"
        413 -> "payload_too_large"
        415 -> "unsupported_media_type"
        426 -> "version_unsupported"
        429 -> "rate_limited"
        in 500..599 -> "internal"
        else -> "http_$status"
    }

    private fun defaultMessage(code: String, status: Int): String = when (code) {
        "unauthorized" -> "登录凭据已失效，请重新配对。"
        "version_unsupported" -> "服务器协议版本不受支持，请升级 App。"
        "rate_limited" -> "请求过于频繁，请稍后再试。"
        "pairing_failed" -> "配对失败，请重新生成配对码后再试。"
        "not_found" -> "资源不存在或已删除。"
        "conflict" -> "当前状态无法执行该操作。"
        "not_supported" -> "服务器不支持该能力。"
        "internal" -> "服务器内部错误，请稍后重试。"
        else -> "请求失败（HTTP $status）。"
    }
}

/** Default timeouts for production REST/WS clients (protocol v1 §2). */
internal object RelayTimeouts {
    const val CONNECT_SECONDS: Long = 10
    const val READ_SECONDS: Long = 15
    const val WRITE_SECONDS: Long = 15
    const val CALL_SECONDS: Long = 30

    fun apply(builder: OkHttpClient.Builder): OkHttpClient.Builder = builder
        .connectTimeout(CONNECT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_SECONDS, TimeUnit.SECONDS)
        .callTimeout(CALL_SECONDS, TimeUnit.SECONDS)
}

/** Builds the PairDevice descriptor we send with POST /v1/pair. */
internal fun pairDevice(deviceName: String): PairDevice = PairDevice(
    name = deviceName,
    platform = ProtocolConstants.CLIENT_PLATFORM,
    appVersion = ProtocolConstants.CLIENT_APP_VERSION,
)
