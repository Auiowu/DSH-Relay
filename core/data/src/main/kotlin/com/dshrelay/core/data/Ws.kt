package com.dshrelay.core.data

import com.dshrelay.protocol.ClientFrame
import com.dshrelay.protocol.ClientInfo
import com.dshrelay.protocol.HelloFrame
import com.dshrelay.protocol.PingFrame
import com.dshrelay.protocol.ProtocolConstants
import com.dshrelay.protocol.RelayJson
import com.dshrelay.protocol.ServerFrame
import com.dshrelay.protocol.WsCloseDisposition
import com.dshrelay.protocol.wsCloseDisposition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import kotlin.math.pow
import kotlin.random.Random

/** Thin WebSocket abstraction so the reconnect/heartbeat state machine is JVM-testable. */
internal interface WsHandle {
    fun send(text: String): Boolean
    fun close(code: Int, reason: String)
    fun cancel()
}

internal interface WsListener {
    fun onOpen(handle: WsHandle)
    fun onMessage(text: String)
    fun onClosed(code: Int, reason: String)
    fun onFailure(t: Throwable, httpStatus: Int?)
}

internal interface WsEngine {
    fun connect(url: String, headers: Map<String, String>, listener: WsListener): WsHandle
}

/** OkHttp backed engine; uses the same pinned client (TLS pin + hostname verifier) as REST. */
internal class OkHttpWsEngine(private val client: OkHttpClient) : WsEngine {
    override fun connect(url: String, headers: Map<String, String>, listener: WsListener): WsHandle {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        val handle = RealWsHandle()
        val socket = client.newWebSocket(
            builder.build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    handle.socket = webSocket
                    listener.onOpen(handle)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    listener.onMessage(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    listener.onClosed(code, reason)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    listener.onFailure(t, response?.code)
                }
            },
        )
        handle.socket = socket
        return handle
    }

    private class RealWsHandle : WsHandle {
        lateinit var socket: WebSocket
        override fun send(text: String): Boolean = socket.send(text)
        override fun close(code: Int, reason: String) {
            runCatching { socket.close(code, reason) }
        }

        override fun cancel() {
            runCatching { socket.cancel() }
        }
    }
}

/** Delay policy: exponential from [baseMs] (attempt 1) capped at [maxMs], with additive jitter. */
internal class BackoffPolicy(
    private val baseMs: Long = ProtocolConstants.RECONNECT_BASE_DELAY_MS,
    private val maxMs: Long = ProtocolConstants.RECONNECT_MAX_DELAY_MS,
    private val jitter: () -> Double = { Random.nextDouble() },
) {
    fun delayFor(attempt: Int): Long {
        val n = attempt.coerceAtLeast(1)
        val raw = baseMs.toDouble() * 2.0.pow((n - 1).toDouble())
        val exp = raw.coerceAtMost(maxMs.toDouble()).toLong()
        val j = jitter().coerceIn(0.0, 1.0)
        val withJitter = exp + (exp * 0.25 * j).toLong()
        return withJitter.coerceIn(0L, maxMs)
    }
}

internal data class WsConfig(
    val url: String,
    val headers: Map<String, String>,
    val clientInfo: ClientInfo = ClientInfo(ProtocolConstants.CLIENT_NAME, ProtocolConstants.CLIENT_APP_VERSION),
    val pingIntervalMs: Long = ProtocolConstants.HEARTBEAT_PING_INTERVAL_MS,
    val pongTimeoutMs: Long = ProtocolConstants.HEARTBEAT_PONG_TIMEOUT_MS,
    val backoff: BackoffPolicy = BackoffPolicy(),
    val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
)

/** Callbacks into the repository. They are suspending so frames are handled strictly in order. */
internal interface WsClientListener {
    suspend fun onConnected()
    suspend fun onFrame(frame: ServerFrame)
    suspend fun onReconnecting(attempt: Int, delayMs: Long)
    suspend fun onCredentialsRevoked(reason: String)
    suspend fun onUpgradeRequired(message: String)
    suspend fun onRefreshNeeded()
}

/**
 * WebSocket supervisor: connects wss://host:port/v1/ws (Authorization + protocol headers are
 * supplied by the caller), sends hello as the first frame, keeps an application-level ping/pong
 * heartbeat, dispatches server frames in order, and reconnects with exponential backoff + jitter.
 * Close codes 4401/4403 stop automatic reconnects (credentials cleared by the repository), 4426
 * stops and asks the user to upgrade, 4404 triggers a list refresh before reconnecting, and
 * 1000/1001/1008/1009/1011/4408/4429/network errors reconnect with backoff.
 */
internal class RelayWsClient(
    private val scope: CoroutineScope,
    private val engine: WsEngine,
    private val config: WsConfig,
    private val listener: WsClientListener,
) {
    private sealed interface Signal {
        val generation: Long
        data class Opened(override val generation: Long, val handle: WsHandle) : Signal
        data class Message(override val generation: Long, val text: String) : Signal
        data class Closed(override val generation: Long, val code: Int, val reason: String) : Signal
        data class Failed(override val generation: Long, val error: Throwable, val httpStatus: Int?) : Signal
    }

    private data class ConnectionEnd(
        val kind: Kind,
        val opened: Boolean = false,
        val detail: String = "",
        val refresh: Boolean = false,
    ) {
        enum class Kind { STOPPED, RETRY, REVOKED, UPGRADE }
    }

    private val signals = Channel<Signal>(Channel.UNLIMITED)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    @Volatile
    private var currentGeneration: Long = 0L
    @Volatile
    private var currentHandle: WsHandle? = null
    @Volatile
    private var connectedFlag: Boolean = false
    @Volatile
    private var stopped: Boolean = false
    private var job: Job? = null

    val isConnected: Boolean get() = connectedFlag

    fun start() {
        if (job?.isActive == true || stopped) return
        job = scope.launch { runLoop() }
    }

    /** Requests an immediate retry instead of waiting out the current reconnect backoff. */
    fun requestReconnect() {
        wake.trySend(Unit)
    }

    /** Sends a client frame if a connection is established (hello already sent). */
    fun send(frame: ClientFrame): Boolean {
        if (!connectedFlag) return false
        val handle = currentHandle ?: return false
        return handle.send(RelayJson.protocolJson.encodeToString<ClientFrame>(frame))
    }

    fun stop() {
        stopped = true
        connectedFlag = false
        job?.cancel()
        job = null
        currentHandle?.cancel()
        currentHandle = null
    }

    private suspend fun runLoop() {
        var attempt = 0
        while (currentCoroutineContext().isActive && !stopped) {
            val generation = ++currentGeneration
            val localListener = object : WsListener {
                override fun onOpen(handle: WsHandle) {
                    signals.trySend(Signal.Opened(generation, handle))
                }

                override fun onMessage(text: String) {
                    signals.trySend(Signal.Message(generation, text))
                }

                override fun onClosed(code: Int, reason: String) {
                    signals.trySend(Signal.Closed(generation, code, reason))
                }

                override fun onFailure(t: Throwable, httpStatus: Int?) {
                    signals.trySend(Signal.Failed(generation, t, httpStatus))
                }
            }
            val end: ConnectionEnd = try {
                engine.connect(config.url, config.headers, localListener)
                runConnection(generation)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                ConnectionEnd(ConnectionEnd.Kind.RETRY)
            } finally {
                connectedFlag = false
                currentHandle = null
            }
            when (end.kind) {
                ConnectionEnd.Kind.STOPPED -> return
                ConnectionEnd.Kind.REVOKED -> {
                    listener.onCredentialsRevoked(end.detail.ifBlank { "credentials_revoked" })
                    return
                }
                ConnectionEnd.Kind.UPGRADE -> {
                    listener.onUpgradeRequired(
                        end.detail.ifBlank { "当前 App 的协议版本不受服务器支持，请升级 App。" },
                    )
                    return
                }
                ConnectionEnd.Kind.RETRY -> {
                    if (end.opened) attempt = 0
                    if (end.refresh) listener.onRefreshNeeded()
                    attempt += 1
                    val delayMs = config.backoff.delayFor(attempt)
                    listener.onReconnecting(attempt, delayMs)
                    // Drain any stale wake-up, then wait for the backoff or an explicit kick.
                    wake.tryReceive()
                    withTimeoutOrNull(delayMs) { wake.receive() }
                }
            }
        }
    }

    private suspend fun runConnection(generation: Long): ConnectionEnd {
        var opened = false
        var handle: WsHandle? = null
        var nextPingAt = config.nowMs() + config.pingIntervalMs
        var outstanding: Pair<String, Long>? = null
        var pingCounter = 0L

        while (currentCoroutineContext().isActive) {
            val now = config.nowMs()
            val nextWake = listOfNotNull(nextPingAt, outstanding?.second).minOrNull() ?: nextPingAt
            val wait = (nextWake - now).coerceAtLeast(0L)
            val signal: Signal? = if (wait > 0) {
                withTimeoutOrNull(wait) { signals.receive() }
            } else {
                null
            }
            if (signal == null) {
                val t = config.nowMs()
                val out = outstanding
                if (out != null && t >= out.second) {
                    // No pong within pongTimeout after our ping: connection is dead, reconnect.
                    runCatching { handle?.close(1000, "pong timeout") }
                    runCatching { handle?.cancel() }
                    return ConnectionEnd(ConnectionEnd.Kind.RETRY, opened = opened, detail = "pong_timeout")
                }
                if (t >= nextPingAt) {
                    nextPingAt = t + config.pingIntervalMs
                    if (opened && handle != null) {
                        val id = "p-${++pingCounter}"
                        val sent = handle.send(RelayJson.protocolJson.encodeToString<ClientFrame>(PingFrame(id)))
                        if (!sent) {
                            runCatching { handle.cancel() }
                            return ConnectionEnd(ConnectionEnd.Kind.RETRY, opened = opened, detail = "ping_send_failed")
                        }
                        outstanding = id to (t + config.pongTimeoutMs)
                    }
                }
                continue
            }
            if (signal.generation != generation) continue
            when (signal) {
                is Signal.Opened -> {
                    if (opened) continue
                    opened = true
                    handle = signal.handle
                    currentHandle = signal.handle
                    // hello MUST be the first frame after the upgrade.
                    val sent = signal.handle.send(
                        RelayJson.protocolJson.encodeToString<ClientFrame>(
                            HelloFrame(client = config.clientInfo),
                        ),
                    )
                    if (!sent) {
                        runCatching { signal.handle.cancel() }
                        return ConnectionEnd(ConnectionEnd.Kind.RETRY, opened = true, detail = "hello_send_failed")
                    }
                    connectedFlag = true
                    nextPingAt = config.nowMs() + config.pingIntervalMs
                    listener.onConnected()
                }
                is Signal.Message -> {
                    val frame = try {
                        RelayJson.protocolJson.decodeFromString<ServerFrame>(signal.text)
                    } catch (_: Exception) {
                        null // malformed frame: ignore, connection activity still counts
                    }
                    if (frame != null) {
                        if (frame.type == "pong") {
                            val out = outstanding
                            if (out != null && (frame.id == null || frame.id == out.first)) outstanding = null
                        } else if (frame.type in KNOWN_SERVER_FRAMES) {
                            listener.onFrame(frame)
                        }
                        // unknown frame types are ignored (still count as activity)
                    }
                }
                is Signal.Closed -> {
                    return when (wsCloseDisposition(signal.code)) {
                        WsCloseDisposition.CLEAR_CREDENTIALS -> ConnectionEnd(
                            ConnectionEnd.Kind.REVOKED,
                            opened = opened,
                            detail = "ws_close_${signal.code}",
                        )
                        WsCloseDisposition.UPGRADE_REQUIRED -> ConnectionEnd(
                            ConnectionEnd.Kind.UPGRADE,
                            opened = opened,
                            detail = "服务端不支持当前协议版本，请升级 App。",
                        )
                        WsCloseDisposition.REFRESH_AND_RECONNECT -> ConnectionEnd(
                            ConnectionEnd.Kind.RETRY,
                            opened = opened,
                            detail = "ws_close_${signal.code}",
                            refresh = true,
                        )
                        WsCloseDisposition.RECONNECT -> ConnectionEnd(
                            ConnectionEnd.Kind.RETRY,
                            opened = opened,
                            detail = "ws_close_${signal.code}",
                        )
                    }
                }
                is Signal.Failed -> {
                    return when (signal.httpStatus) {
                        401 -> ConnectionEnd(ConnectionEnd.Kind.REVOKED, opened = opened, detail = "ws_http_401")
                        426 -> ConnectionEnd(
                            ConnectionEnd.Kind.UPGRADE,
                            opened = opened,
                            detail = "服务端不支持当前协议版本，请升级 App。",
                        )
                        404 -> ConnectionEnd(
                            ConnectionEnd.Kind.RETRY,
                            opened = opened,
                            detail = "ws_http_404",
                            refresh = true,
                        )
                        else -> ConnectionEnd(ConnectionEnd.Kind.RETRY, opened = opened, detail = "ws_failure")
                    }
                }
            }
        }
        return ConnectionEnd(ConnectionEnd.Kind.STOPPED, opened = opened)
    }

    private companion object {
        val KNOWN_SERVER_FRAMES = setOf("subscribed", "event", "delta", "resync_required", "error")
    }
}

/** Formats an exception-free short description for logs/UI (never includes tokens). */
internal fun Throwable.safeDescription(): String = when (this) {
    is java.net.SocketTimeoutException -> "连接超时"
    is java.net.UnknownHostException -> "无法解析服务器地址"
    is java.net.ConnectException -> "无法连接到服务器"
    is javax.net.ssl.SSLException -> "安全连接失败"
    is java.io.IOException -> "网络不可用"
    else -> "连接失败"
}
