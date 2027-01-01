package com.dshrelay.core.data

import com.dshrelay.protocol.CancelResponse
import com.dshrelay.protocol.EventsPage
import com.dshrelay.protocol.MeResponse
import com.dshrelay.protocol.MessageAccepted
import com.dshrelay.protocol.MessageRequest
import com.dshrelay.protocol.ModelOption
import com.dshrelay.protocol.ModelsOptions
import com.dshrelay.protocol.OptionsResponse
import com.dshrelay.protocol.ParallelLimitOptions
import com.dshrelay.protocol.PairRequest
import com.dshrelay.protocol.PairResponse
import com.dshrelay.protocol.ReasoningOption
import com.dshrelay.protocol.ReasoningOptions
import com.dshrelay.protocol.ServerInfo
import com.dshrelay.protocol.SessionEvent
import com.dshrelay.protocol.SessionSettings as ProtocolSettings
import com.dshrelay.protocol.SessionSummary
import com.dshrelay.protocol.SessionsPage
import com.dshrelay.protocol.SettingsPatch
import com.dshrelay.protocol.SettingsResponse
import com.dshrelay.protocol.SnapshotResponse
import com.dshrelay.protocol.TeamOptions
import com.dshrelay.protocol.Workspace as ProtocolWorkspace
import com.dshrelay.protocol.WorkspacesResponse
import kotlinx.coroutines.CoroutineScope
import java.io.IOException
import java.util.TreeMap

internal fun sampleServerInfo(
    name: String = "示例工作站",
    serverVersion: String = "0.1.0-dev",
): ServerInfo = ServerInfo(
    name = name,
    protocolVersion = 1,
    serverVersion = serverVersion,
    pairingEnabled = true,
    capabilities = com.dshrelay.protocol.Capabilities(
        models = true, reasoning = true, team = true, teamParallelLimit = false,
    ),
)

internal fun sampleDeviceInfo() = com.dshrelay.protocol.DeviceInfo(
    id = "dev_01", name = "示例手机", platform = "android", createdAt = 1798761600000L,
)

internal fun sampleOptions(): OptionsResponse = OptionsResponse(
    models = ModelsOptions(
        supported = true,
        options = listOf(
            ModelOption(
                id = "model-alpha",
                label = "示例模型 A",
                description = "用于演示的默认模型",
                reasoning = ReasoningOptions(
                    supported = true,
                    options = listOf(ReasoningOption("low", "低"), ReasoningOption("high", "高")),
                    defaultOptionId = "low",
                ),
            ),
            ModelOption(
                id = "model-beta",
                label = "示例模型 B",
                reasoning = ReasoningOptions(supported = false, options = emptyList(), defaultOptionId = null),
            ),
        ),
        defaultModelId = "model-alpha",
    ),
    team = TeamOptions(
        supported = true,
        defaultEnabled = false,
        parallelLimit = ParallelLimitOptions(supported = false, min = null, max = null, default = null),
    ),
)

internal fun sampleSummary(
    id: String = "ses_01",
    title: String = "为 README 补充安装说明",
    status: String = "running",
    updatedAt: Long = 2000L,
    workspaceId: String? = "ws_personal",
    workspaceName: String? = "个人项目",
    preview: String? = "正在核对安装步骤…",
): SessionSummary = SessionSummary(
    id = id,
    title = title,
    workspaceId = workspaceId,
    workspaceName = workspaceName,
    status = status,
    createdAt = 1000L,
    updatedAt = updatedAt,
    lastMessagePreview = preview,
)

internal fun sampleSettings(
    modelId: String? = "model-alpha",
    reasoning: String? = "low",
    teamEnabled: Boolean = false,
    teamMaxParallel: Int? = null,
): ProtocolSettings = ProtocolSettings(modelId, reasoning, teamEnabled, teamMaxParallel)

internal fun messageEvent(
    seq: Long,
    ts: Long,
    messageId: String,
    role: String = "assistant",
    content: String = "",
    status: String = "complete",
    clientMessageId: String? = null,
    turnId: String? = null,
    modelId: String? = null,
): SessionEvent = SessionEvent(
    seq = seq,
    type = "message",
    ts = ts,
    messageId = messageId,
    role = role,
    content = content,
    status = status,
    clientMessageId = clientMessageId,
    turnId = turnId,
    modelId = modelId,
)

internal fun toolEvent(
    seq: Long,
    ts: Long,
    toolId: String,
    status: String = "started",
    name: String = "read_file",
    title: String = "读取 README.md",
    summary: String? = null,
): SessionEvent = SessionEvent(
    seq = seq, type = "tool", ts = ts, toolId = toolId, name = name, title = title, status = status, summary = summary,
)

internal fun turnEvent(seq: Long, ts: Long, turnId: String, status: String, errorCode: String? = null): SessionEvent =
    SessionEvent(seq = seq, type = "turn", ts = ts, turnId = turnId, status = status, errorCode = errorCode)

internal fun sessionEvent(
    seq: Long,
    ts: Long,
    status: String? = null,
    title: String? = null,
    preview: String? = null,
    previewPresent: Boolean = false,
): SessionEvent = SessionEvent(
    seq = seq,
    type = "session",
    ts = ts,
    status = status,
    title = title,
    lastMessagePreview = preview,
    presentFields = buildSet {
        if (status != null) add("status")
        if (title != null) add("title")
        if (previewPresent || preview != null) add("lastMessagePreview")
    },
)

internal fun sampleSnapshot(
    latestSeq: Long = 12,
    oldestSeq: Long? = 8,
    hasMoreBefore: Boolean = true,
    events: List<SessionEvent> = listOf(
        messageEvent(8, 100, "msg_u1", role = "user", content = "请检查 README", clientMessageId = "c-7f3a9b2e-1", turnId = "turn_1"),
        turnEvent(9, 101, "turn_1", "started"),
        toolEvent(10, 102, "tool_1", "started"),
        toolEvent(11, 103, "tool_1", "completed", summary = "读取完成"),
        sessionEvent(12, 104, status = "running", preview = "正在核对安装步骤…"),
    ),
    session: SessionSummary = sampleSummary(),
    settings: ProtocolSettings = sampleSettings(),
): SnapshotResponse = SnapshotResponse(
    session = session,
    settings = settings,
    latestSeq = latestSeq,
    oldestSeq = oldestSeq,
    hasMoreBefore = hasMoreBefore,
    events = events,
)

internal class FakeRelayApi : RelayApi {
    val calls = mutableListOf<String>()
    val pairRequests = mutableListOf<PairRequest>()
    val snapshotRequests = mutableListOf<Pair<String, Int>>()
    val eventsRequests = mutableListOf<EventsRequest>()
    val sessionRequests = mutableListOf<Pair<Int, String?>>()
    val messageRequests = mutableListOf<Pair<String, MessageRequest>>()
    val patchRequests = mutableListOf<Pair<String, SettingsPatch>>()
    var unpairCalls = 0

    data class EventsRequest(val sessionId: String, val beforeSeq: Long?, val afterSeq: Long?, val limit: Int)

    var onInfo: suspend () -> ServerInfo = { sampleServerInfo() }
    var onPair: suspend (PairRequest) -> PairResponse = {
        PairResponse(
            token = "dsr1_" + "A".repeat(43),
            device = sampleDeviceInfo(),
            server = sampleServerInfo(),
        )
    }
    var onMe: suspend () -> MeResponse = { MeResponse(sampleDeviceInfo(), sampleServerInfo()) }
    var onUnpair: suspend () -> Unit = {}
    var onOptions: suspend () -> OptionsResponse = { sampleOptions() }
    var onWorkspaces: suspend () -> WorkspacesResponse = {
        WorkspacesResponse(listOf(ProtocolWorkspace("ws_personal", "个人项目"), ProtocolWorkspace("ws_work", "工作区示例")))
    }
    var onSessions: suspend (Int, String?) -> SessionsPage = { _, _ ->
        SessionsPage(
            items = listOf(
                sampleSummary("ses_01", updatedAt = 2000L),
                sampleSummary("ses_02", updatedAt = 1500L, title = "整理接口错误码表", status = "awaiting_action", preview = null),
            ),
            nextCursor = null,
        )
    }
    var onSnapshot: suspend (String, Int) -> SnapshotResponse = { _, _ -> sampleSnapshot() }
    var onEvents: suspend (String, Long?, Long?, Int) -> EventsPage = { sid, before, _, _ ->
        EventsPage(
            sessionId = sid,
            events = if (before != null && before > 8) {
                listOf(
                    messageEvent(6, 60, "msg_u0", role = "user", content = "旧消息", turnId = "turn_0"),
                    messageEvent(7, 70, "msg_a0", role = "assistant", content = "旧回复"),
                )
            } else {
                emptyList()
            },
            latestSeq = 12,
            hasMoreBefore = before != null && before > 8,
        )
    }
    var onSend: suspend (String, MessageRequest) -> MessageAccepted = { sid, req ->
        MessageAccepted(true, sid, req.clientMessageId, "msg_u2", 13)
    }
    var onCancel: suspend (String) -> CancelResponse = { sid -> CancelResponse(sid, true) }
    var onGetSettings: suspend (String) -> SettingsResponse = { sid ->
        SettingsResponse(sid, ProtocolSettings("model-alpha", "low", false, null))
    }
    var onPatch: suspend (String, SettingsPatch) -> SettingsResponse = { sid, _ ->
        SettingsResponse(sid, ProtocolSettings("model-beta", null, true, null))
    }

    override suspend fun info(): ServerInfo { calls += "info"; return onInfo() }
    override suspend fun pair(request: PairRequest): PairResponse {
        calls += "pair"; pairRequests += request; return onPair(request)
    }
    override suspend fun me(): MeResponse { calls += "me"; return onMe() }
    override suspend fun unpair() { calls += "unpair"; unpairCalls++; onUnpair() }
    override suspend fun options(): OptionsResponse { calls += "options"; return onOptions() }
    override suspend fun workspaces(): WorkspacesResponse { calls += "workspaces"; return onWorkspaces() }
    override suspend fun sessions(limit: Int, cursor: String?): SessionsPage {
        calls += "sessions"; sessionRequests += limit to cursor; return onSessions(limit, cursor)
    }
    override suspend fun snapshot(sessionId: String, limit: Int): SnapshotResponse {
        calls += "snapshot"; snapshotRequests += sessionId to limit; return onSnapshot(sessionId, limit)
    }
    override suspend fun events(sessionId: String, beforeSeq: Long?, afterSeq: Long?, limit: Int): EventsPage {
        calls += "events"; eventsRequests += EventsRequest(sessionId, beforeSeq, afterSeq, limit)
        return onEvents(sessionId, beforeSeq, afterSeq, limit)
    }
    override suspend fun sendMessage(sessionId: String, request: MessageRequest): MessageAccepted {
        calls += "send"; messageRequests += sessionId to request; return onSend(sessionId, request)
    }
    override suspend fun cancel(sessionId: String): CancelResponse { calls += "cancel"; return onCancel(sessionId) }
    override suspend fun getSettings(sessionId: String): SettingsResponse { calls += "settings"; return onGetSettings(sessionId) }
    override suspend fun patchSettings(sessionId: String, patch: SettingsPatch): SettingsResponse {
        calls += "patch"; patchRequests += sessionId to patch; return onPatch(sessionId, patch)
    }
}

internal class InMemoryRelayStore : RelayStore {
    var server: PairedServer? = null
    val sessions = LinkedHashMap<String, Session>()
    var workspaces: List<Workspace> = emptyList()
    val settings = HashMap<String, SessionSettings>()
    val events = HashMap<String, TreeMap<Long, StoredEvent>>()
    var clearAllCount = 0
    var closed = false

    override suspend fun loadPairedServer(): PairedServer? = server
    override suspend fun savePairedServer(server: PairedServer) { this.server = server }
    override suspend fun clearPairedServer() { server = null }
    override suspend fun replaceSessions(sessions: List<Session>) {
        this.sessions.clear(); sessions.forEach { this.sessions[it.id] = it }
    }
    override suspend fun upsertSession(session: Session) { sessions[session.id] = session }
    override suspend fun allSessions(): List<Session> = sessions.values.toList()
    override suspend fun getSession(id: String): Session? = sessions[id]
    override suspend fun replaceWorkspaces(items: List<Workspace>) { workspaces = items }
    override suspend fun allWorkspaces(): List<Workspace> = workspaces
    override suspend fun saveSettings(sessionId: String, settings: SessionSettings) { this.settings[sessionId] = settings }
    override suspend fun loadSettings(sessionId: String): SessionSettings? = settings[sessionId]
    override suspend fun insertEvents(events: List<StoredEvent>) {
        for (e in events) {
            val map = this.events.getOrPut(e.sessionId) { TreeMap() }
            if (!map.containsKey(e.seq)) map[e.seq] = e
        }
    }
    override suspend fun events(sessionId: String): List<StoredEvent> = events[sessionId]?.values?.toList() ?: emptyList()
    override suspend fun replaceEvents(sessionId: String, events: List<StoredEvent>) {
        val map = TreeMap<Long, StoredEvent>()
        events.forEach { map[it.seq] = it }
        this.events[sessionId] = map
    }
    override suspend fun clearAll() {
        clearAllCount++
        server = null
        sessions.clear()
        workspaces = emptyList()
        settings.clear()
        events.clear()
    }
    override fun close() { closed = true }
}

internal class FakeWsEngine : WsEngine {
    inner class Conn(
        val url: String,
        val headers: Map<String, String>,
        val listener: WsListener,
    ) : WsHandle {
        val sent = mutableListOf<String>()
        var closeCode: Int? = null
        var closeReason: String? = null
        var cancelled = false
        var sendResult = true
        override fun send(text: String): Boolean {
            sent += text
            return sendResult
        }
        override fun close(code: Int, reason: String) {
            closeCode = code; closeReason = reason
        }
        override fun cancel() { cancelled = true }
        fun open() = listener.onOpen(this)
        fun serverSend(text: String) = listener.onMessage(text)
        fun serverClose(code: Int, reason: String = "") = listener.onClosed(code, reason)
        fun serverFail(t: Throwable = IOException("boom"), httpStatus: Int? = null) = listener.onFailure(t, httpStatus)
    }

    val connections = mutableListOf<Conn>()
    val current: Conn get() = connections.last()
    override fun connect(url: String, headers: Map<String, String>, listener: WsListener): WsHandle {
        val c = Conn(url, headers, listener)
        connections += c
        return c
    }
}

internal class FakeClients(val api: FakeRelayApi = FakeRelayApi(), val engine: FakeWsEngine = FakeWsEngine()) : RelayClientFactory {
    val apiForCalls = mutableListOf<Triple<String, Int, String>>()
    val wsForCalls = mutableListOf<Triple<String, Int, String>>()
    var closed = false
    override fun apiFor(host: String, port: Int, fingerprint: String, tokenProvider: () -> String?): RelayApi {
        apiForCalls += Triple(host, port, fingerprint); return api
    }
    override fun wsEngineFor(host: String, port: Int, fingerprint: String): WsEngine {
        wsForCalls += Triple(host, port, fingerprint); return engine
    }
    override fun close() { closed = true }
}

internal class Harness(
    scope: CoroutineScope,
    nowFn: () -> Long,
    val clients: FakeClients = FakeClients(),
) {
    val api: FakeRelayApi get() = clients.api
    val engine: FakeWsEngine get() = clients.engine
    val store = InMemoryRelayStore()
    val vault = InMemoryTokenVault()
    val repo = DefaultRelayRepository(
        RelayDependencies(
            scope = scope,
            store = store,
            vault = vault,
            clients = clients,
            wsSettings = WsSettings(
                pingIntervalMs = 60_000_000L,
                pongTimeoutMs = 10_000_000L,
                backoff = BackoffPolicy(jitter = { 0.0 }),
                wsNowMs = nowFn,
                deltaFlushIntervalMs = 40L,
                snapshotLimit = 100,
                olderPageLimit = 100,
            ),
            now = nowFn,
        ),
    )
}

internal const val VALID_PAIR_URI =
    "dshrelay://pair?host=127.0.0.1&port=48765&fp=" +
        "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" +
        "&code=AbCdEf0123456789._~-&v=1&name=%E5%B7%A5%E4%BD%9C%E7%AB%99"

internal fun validUri(
    host: String = "127.0.0.1",
    port: Int = 48765,
    fp: String = "a".repeat(64),
    code: String = "AbCdEf0123456789._~-",
) = "dshrelay://pair?host=$host&port=$port&fp=$fp&code=$code&v=1"
