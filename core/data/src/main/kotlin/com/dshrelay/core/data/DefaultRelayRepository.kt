package com.dshrelay.core.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import com.dshrelay.protocol.ClientInfo
import com.dshrelay.protocol.ErrorDetail
import com.dshrelay.protocol.MessageRequest
import com.dshrelay.protocol.OptionsResponse
import com.dshrelay.protocol.PairRequest
import com.dshrelay.protocol.PairResponse
import com.dshrelay.protocol.PairingUri
import com.dshrelay.protocol.ProtocolConstants
import com.dshrelay.protocol.ServerFrame
import com.dshrelay.protocol.ServerInfo
import com.dshrelay.protocol.SettingsPatch
import com.dshrelay.protocol.SessionSummary
import com.dshrelay.protocol.SnapshotResponse
import com.dshrelay.protocol.SubscribeFrame
import com.dshrelay.protocol.UnsubscribeFrame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import java.security.cert.CertificateException

/**
 * Production [RelayRepository]: pinned HTTPS/WSS transport, Android Keystore token storage, Room
 * persistence and a pure event projection per observed session.
 *
 * The class has a public Context constructor for the UI and an internal dependency-injected
 * constructor used by JVM unit tests (fake API, WebSocket engine, store and vault).
 */
class DefaultRelayRepository internal constructor(
    private val deps: RelayDependencies,
) : RelayRepository {
    constructor(context: Context) : this(productionDependencies(context.applicationContext))

    private val mutex = Mutex()
    private val job = SupervisorJob(deps.scope.coroutineContext[Job])
    private val scope = CoroutineScope(deps.scope.coroutineContext + job)

    private val store: RelayStore = deps.store
    private val vault: TokenVault = deps.vault
    private val clients: RelayClientFactory = deps.clients
    private val wsSettings: WsSettings = deps.wsSettings

    private val _connection = MutableStateFlow<ConnectionState>(ConnectionState.Unpaired)
    private val _server = MutableStateFlow<PairedServer?>(null)
    private val _sessions = MutableStateFlow<List<Session>>(emptyList())
    private val _workspaces = MutableStateFlow<List<Workspace>>(emptyList())
    private val _options = MutableStateFlow(RelayOptions())

    override val connection: StateFlow<ConnectionState> = _connection.asStateFlow()
    override val server: StateFlow<PairedServer?> = _server.asStateFlow()
    override val sessions: StateFlow<List<Session>> = _sessions.asStateFlow()
    override val workspaces: StateFlow<List<Workspace>> = _workspaces.asStateFlow()
    override val options: StateFlow<RelayOptions> = _options.asStateFlow()

    private class SessionRuntime(val projection: SessionProjection) {
        val detail = MutableStateFlow(projection.toDetail(false))
        val snapshotGate = Mutex()
        var subscribers: Int = 0
        var everAcquired: Boolean = false
        var blocked: Boolean = false
        var deltaFlushJob: Job? = null
        var pendingSnapshot: Boolean = false
        var snapshotJob: Job? = null
    }

    @Volatile
    private var token: String? = null
    @Volatile
    private var currentServer: PairedServer? = null
    @Volatile
    private var currentApi: RelayApi? = null
    @Volatile
    private var currentWsEngine: WsEngine? = null
    @Volatile
    private var currentWs: RelayWsClient? = null
    @Volatile
    private var wsGeneration: Long = 0L
    @Volatile
    private var closed: Boolean = false
    @Volatile
    private var hadDisconnect: Boolean = false
    private val observed = ConcurrentHashMap<String, SessionRuntime>()

    init {
        deps.networkMonitor?.start { currentWs?.requestReconnect() }
    }

    // ------------------------------------------------------------------ restore / pair / reconnect

    override suspend fun restoreAndConnect(): Boolean {
        if (closed) return false
        val paired = runCatching { store.loadPairedServer() }.getOrNull()
        val savedToken = runCatching { vault.read() }.getOrNull()
        if (paired == null || savedToken.isNullOrBlank()) {
            if (paired != null) runCatching { store.clearPairedServer() }
            token = null
            currentServer = null
            _server.value = null
            _sessions.value = emptyList()
            _workspaces.value = emptyList()
            _options.value = RelayOptions()
            setConnection(ConnectionState.Unpaired)
            return false
        }
        stopWs()
        mutex.withLock {
            token = savedToken
            currentServer = paired
            currentApi = clients.apiFor(paired.host, paired.port, paired.fingerprint) { token }
            currentWsEngine = clients.wsEngineFor(paired.host, paired.port, paired.fingerprint)
            _server.value = paired
            _sessions.value = runCatching { store.allSessions() }.getOrDefault(emptyList()).sortedWith(SESSION_ORDER)
            _workspaces.value = runCatching { store.allWorkspaces() }.getOrDefault(emptyList())
        }
        setConnection(ConnectionState.Connecting(paired.name))
        startWs()
        scope.launch { refresh() }
        return true
    }

    override suspend fun pair(pairingUri: String, deviceName: String): PairOutcome {
        if (closed) return PairOutcome.Failure("internal", "连接已关闭。")
        val data = PairingUri.parse(pairingUri).getOrElse {
            return PairOutcome.Failure("invalid_request", "配对链接无效，请重新复制完整的 dshrelay:// 配对链接。")
        }
        val name = normalizeDeviceName(deviceName)
        val pairApi = clients.apiFor(data.host, data.port, data.fingerprintLower) { null }
        val response: PairResponse = try {
            pairApi.pair(PairRequest(code = data.code, device = pairDevice(name)))
        } catch (e: RelayApiException) {
            return mapPairApiFailure(e)
        } catch (e: IOException) {
            return pairIoFailure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return PairOutcome.Failure("internal", "配对失败，请稍后重试。")
        }
        if (response.server.protocolVersion != ProtocolConstants.PROTOCOL_VERSION) {
            return PairOutcome.Failure("version_unsupported", "服务器协议版本不受支持，请升级 App。")
        }
        if (!TOKEN_REGEX.matches(response.token)) {
            return PairOutcome.Failure("protocol", "服务器返回了无效的配对响应。")
        }
        if (response.device.id.isBlank()) {
            return PairOutcome.Failure("protocol", "服务器返回了无效的配对响应。")
        }
        val server = PairedServer(
            name = response.server.name.ifBlank { "DSH Relay" },
            host = data.host,
            port = data.port,
            fingerprint = data.fingerprintLower,
            protocolVersion = response.server.protocolVersion,
            serverVersion = response.server.serverVersion,
            deviceId = response.device.id,
            deviceName = response.device.name.ifBlank { name },
        )
        try {
            vault.store(response.token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return PairOutcome.Failure("storage", "无法安全保存设备凭据，请重试。")
        }
        try {
            stopWs()
            mutex.withLock {
                store.clearAll()
                store.savePairedServer(server)
                token = response.token
                currentServer = server
                currentApi = clients.apiFor(server.host, server.port, server.fingerprint) { token }
                currentWsEngine = clients.wsEngineFor(server.host, server.port, server.fingerprint)
                _server.value = server
                _sessions.value = emptyList()
                _workspaces.value = emptyList()
                _options.value = RelayOptions()
                observed.clear()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching { vault.clear() }
            return PairOutcome.Failure("storage", "无法保存配对信息，请重试。")
        }
        setConnection(ConnectionState.Connecting(server.name))
        refresh()
        if (closed) return PairOutcome.Failure("internal", "连接已关闭。")
        startWs()
        return PairOutcome.Success(server)
    }

    override suspend fun reconnect() {
        if (closed) return
        val srv = currentServer
        if (srv == null || token == null) {
            setConnection(ConnectionState.Unpaired)
            return
        }
        val wsConnected = currentWs?.isConnected == true
        if (wsConnected) {
            currentWs?.requestReconnect()
            refresh()
        } else {
            stopWs()
            setConnection(ConnectionState.Connecting(srv.name))
            startWs()
            refresh()
        }
    }

    // ------------------------------------------------------------------ refresh

    override suspend fun refresh() {
        val api = currentApi
        val srv = currentServer
        val tok = token
        if (api == null || srv == null || tok == null) return
        try {
            val options = api.options()
            val workspaces = api.workspaces()
            val allSessions = LinkedHashMap<String, SessionSummary>()
            var cursor: String? = null
            var pages = 0
            do {
                val page = api.sessions(limit = SESSIONS_PAGE_LIMIT, cursor = cursor)
                for (item in page.items) {
                    if (!allSessions.containsKey(item.id)) allSessions[item.id] = item
                }
                cursor = page.nextCursor
                pages += 1
            } while (cursor != null && pages < wsSettings.maxSessionPages)

            val mappedSessions = allSessions.values.map { it.toAppSession() }
                .sortedWith(SESSION_ORDER)
            val mappedWorkspaces = workspaces.items.map { Workspace(it.id, it.name) }
            val mappedOptions = options.toRelayOptions()

            mutex.withLock {
                if (currentServer != srv || token != tok) return
                store.replaceWorkspaces(mappedWorkspaces)
                store.replaceSessions(mappedSessions)
                _workspaces.value = mappedWorkspaces
                _sessions.value = mappedSessions
                _options.value = mappedOptions
                val byId = mappedSessions.associateBy { it.id }
                for (rt in observed.values) {
                    byId[rt.projection.sessionId]?.let { rt.projection.updateSummary(it) }
                    publish(rt)
                }
            }
        } catch (e: RelayApiException) {
            handleRefreshApiFailure(e)
        } catch (e: IOException) {
            onTransientFailure(e.safeDescription())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onTransientFailure("刷新失败，请稍后重试。")
        }
    }

    private suspend fun refreshOptionsOnly() {
        val api = currentApi ?: return
        val srv = currentServer
        try {
            val options = api.options()
            mutex.withLock {
                if (currentServer != srv) return
                _options.value = options.toRelayOptions()
            }
        } catch (e: RelayApiException) {
            handleRefreshApiFailure(e)
        } catch (_: Exception) {
            // best effort
        }
    }

    private fun onTransientFailure(message: String) {
        if (_connection.value !is ConnectionState.Connected) {
            setConnection(ConnectionState.Error(message, canRetry = true))
        }
    }

    private suspend fun handleRefreshApiFailure(e: RelayApiException) {
        when (e.code) {
            "unauthorized" -> handleCredentialsRevoked("unauthorized")
            "version_unsupported" -> setUpgradeRequired(e.message)
            else -> onTransientFailure(e.message?.takeIf { it.isNotBlank() } ?: "刷新失败，请稍后重试。")
        }
    }

    // ------------------------------------------------------------------ observe / snapshot

    override fun observeSession(sessionId: String): Flow<SessionDetail> = flow {
        val rt = acquireSession(sessionId)
        try {
            emitAll(
                combine(rt.detail, connection) { d, c ->
                    val connected = c is ConnectionState.Connected
                    if (d.connected == connected) d else d.copy(connected = connected)
                },
            )
        } finally {
            releaseSession(sessionId, rt)
        }
    }

    private suspend fun acquireSession(sessionId: String): SessionRuntime {
        var first = false
        var needSnapshot = false
        var resubscribeSeq: Long? = null
        val rt: SessionRuntime
        mutex.withLock {
            rt = observed.getOrPut(sessionId) {
                SessionRuntime(
                    SessionProjection(
                        sessionId = sessionId,
                        initialSession = store.getSession(sessionId),
                        initialSettings = store.loadSettings(sessionId) ?: SessionSettings(),
                    ),
                )
            }
            rt.subscribers += 1
            if (!rt.everAcquired) {
                rt.everAcquired = true
                first = true
                needSnapshot = true
            } else if (rt.subscribers == 1) {
                if (!rt.projection.initialized) {
                    needSnapshot = true
                } else if (!rt.blocked) {
                    resubscribeSeq = rt.projection.lastAppliedSeq
                }
            }
            publish(rt)
        }
        if (needSnapshot) {
            scheduleSnapshot(sessionId)
        } else if (resubscribeSeq != null && currentWs?.isConnected == true) {
            currentWs?.send(SubscribeFrame(sessionId, resubscribeSeq))
        }
        if (first) {
            // flow starts with the initial (cached/loading) detail; snapshot runs in background
            publish(rt)
        }
        return rt
    }

    private suspend fun releaseSession(sessionId: String, rt: SessionRuntime) {
        mutex.withLock {
            if (observed[sessionId] !== rt) return
            rt.subscribers = (rt.subscribers - 1).coerceAtLeast(0)
            if (rt.subscribers == 0) {
                rt.deltaFlushJob?.cancel()
                rt.deltaFlushJob = null
                rt.projection.clearStreaming()
                publish(rt)
                if (currentWs?.isConnected == true) {
                    currentWs?.send(UnsubscribeFrame(sessionId))
                }
            }
        }
    }

    private fun scheduleSnapshot(sessionId: String) {
        val rt = observed[sessionId] ?: return
        synchronized(rt) {
            rt.pendingSnapshot = true
            if (rt.snapshotJob?.isActive == true) return
            rt.snapshotJob = scope.launch {
                while (currentCoroutineContext().isActive) {
                    val run = synchronized(rt) {
                        if (!rt.pendingSnapshot || closed) {
                            rt.snapshotJob = null
                            false
                        } else {
                            rt.pendingSnapshot = false
                            true
                        }
                    }
                    if (!run) break
                    performSnapshot(sessionId)
                }
            }
        }
    }

    private suspend fun performSnapshot(sessionId: String) {
        val rt = observed[sessionId] ?: return
        val api = currentApi ?: return
        val srv = currentServer
        val tok = token
        if (srv == null || tok == null) return
        rt.snapshotMutexLock()
        try {
            val snapshot: SnapshotResponse = api.snapshot(sessionId, limit = wsSettings.snapshotLimit)
            var ok = false
            mutex.withLock {
                if (currentServer != srv || token != tok) return@withLock
                if (observed[sessionId] !== rt) return@withLock
                rt.projection.applySnapshot(snapshot)
                rt.blocked = false
                val storedEvents = snapshot.events.map { StoredEvent.from(sessionId, it) }
                runCatching { store.replaceEvents(sessionId, storedEvents) }
                val session = snapshot.session.toAppSession()
                runCatching { store.upsertSession(session) }
                runCatching { store.saveSettings(sessionId, snapshot.settings.toAppSettings()) }
                upsertSessionFlow(session)
                publish(rt)
                ok = true
            }
            if (ok && rt.subscribers > 0 && currentWs?.isConnected == true) {
                currentWs?.send(SubscribeFrame(sessionId, snapshot.latestSeq))
            }
        } catch (e: RelayApiException) {
            handleSnapshotApiFailure(rt, e)
        } catch (e: IOException) {
            handleSnapshotError(rt, "无法加载会话，请检查网络后重试。")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSnapshotError(rt, "加载会话失败，请稍后重试。")
        } finally {
            rt.snapshotMutexUnlock()
        }
    }

    private suspend fun handleSnapshotApiFailure(rt: SessionRuntime, e: RelayApiException) {
        if (e.code == "unauthorized") {
            handleCredentialsRevoked("unauthorized")
            return
        }
        if (e.code == "version_unsupported") {
            setUpgradeRequired(e.message)
            return
        }
        if (e.code == "not_found") {
            mutex.withLock {
                if (observed[rt.projection.sessionId] === rt) {
                    rt.blocked = true
                    rt.projection.setLoadError("会话不存在或已删除。")
                    publish(rt)
                }
            }
            return
        }
        handleSnapshotError(rt, e.message?.takeIf { it.isNotBlank() } ?: "加载会话失败，请稍后重试。")
    }

    private suspend fun handleSnapshotError(rt: SessionRuntime, message: String) {
        mutex.withLock {
            if (observed[rt.projection.sessionId] === rt) {
                rt.projection.setLoadError(message)
                publish(rt)
            }
        }
    }

    /** Serializes snapshot work for a runtime without holding the repository mutex over network I/O. */
    private suspend fun SessionRuntime.snapshotMutexLock() {
        if (!snapshotGate.tryLock()) snapshotGate.lock()
    }

    private fun SessionRuntime.snapshotMutexUnlock() {
        snapshotGate.unlock()
    }

    // ------------------------------------------------------------------ history

    override suspend fun loadOlder(sessionId: String): Boolean {
        val rt = observed[sessionId] ?: return false
        val api = currentApi ?: return false
        val oldest = rt.projection.oldestAppliedSeq
        val canLoad = rt.projection.initialized && rt.projection.hasMoreBefore && oldest > 1L
        if (!canLoad) return false
        return try {
            val page = api.events(sessionId, beforeSeq = oldest, limit = wsSettings.olderPageLimit)
            mutex.withLock {
                if (observed[sessionId] !== rt) return false
                val newRecords = page.events.map { StoredEvent.from(sessionId, it) }
                store.insertEvents(newRecords)
                val stored = store.events(sessionId)
                val allEvents = stored.mapNotNull { runCatching { it.toEvent() }.getOrNull() }.sortedBy { it.seq }
                rt.projection.rebuildFromHistory(allEvents, newHasMoreBefore = page.hasMoreBefore)
                publish(rt)
            }
            page.hasMoreBefore
        } catch (e: RelayApiException) {
            if (e.code == "unauthorized") {
                handleCredentialsRevoked("unauthorized")
            } else if (e.code == "version_unsupported") {
                setUpgradeRequired(e.message)
            }
            false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    // ------------------------------------------------------------------ send / cancel

    override suspend fun sendMessage(sessionId: String, text: String): SendOutcome {
        if (closed) return SendOutcome.Failure("internal", "连接已关闭。")
        if (text.isBlank()) return SendOutcome.Failure("invalid_request", "消息不能为空。")
        if (text.codePointCount(0, text.length) > ProtocolConstants.MAX_TEXT_CODE_POINTS) {
            return SendOutcome.Failure("invalid_request", "消息过长（最多 16384 个字符）。")
        }
        val api = currentApi
        if (api == null || token == null || currentServer == null) {
            return SendOutcome.Failure("offline", "尚未连接服务器，请先配对并连接。")
        }
        val rt = ensureRuntime(sessionId)
        val id = mutex.withLock {
            val candidate = rt.projection.failedDraftFor(text) ?: newClientMessageId()
            rt.projection.optimisticSend(candidate, text, deps.now())
            publish(rt)
            candidate
        }
        return try {
            val accepted = api.sendMessage(sessionId, MessageRequest(clientMessageId = id, text = text))
            if (!accepted.accepted || accepted.clientMessageId != id) {
                mutex.withLock {
                    if (observed[sessionId] === rt) {
                        rt.projection.markSendFailed(id, "服务器返回了无效的发送响应。")
                        publish(rt)
                    }
                }
                return SendOutcome.Failure("invalid_response", "服务器返回了无效的发送响应。")
            }
            mutex.withLock {
                if (observed[sessionId] === rt) {
                    rt.projection.markAccepted(id, accepted.messageId, accepted.seq)
                    publish(rt)
                }
            }
            SendOutcome.Success(id, accepted.messageId)
        } catch (e: RelayApiException) {
            val failure = handleActionApiFailure(e)
            mutex.withLock {
                if (observed[sessionId] === rt) {
                    rt.projection.markSendFailed(id, failure.message)
                    publish(rt)
                }
            }
            SendOutcome.Failure(failure.code, failure.message)
        } catch (e: IOException) {
            // The request may still have reached the server: if the WS event already confirmed it,
            // treat the send as successful. Otherwise keep the optimistic message as a retryable draft.
            val confirmed = mutex.withLock {
                val mid = rt.projection.finalMessageIdForClientId(id)
                if (mid == null && observed[sessionId] === rt) {
                    rt.projection.markSendFailed(id, "网络不可用或超时，请重试。")
                    publish(rt)
                }
                mid
            }
            if (confirmed != null) SendOutcome.Success(id, confirmed)
            else SendOutcome.Failure("offline", "网络不可用或超时，请重试。")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mutex.withLock {
                if (observed[sessionId] === rt) {
                    rt.projection.markSendFailed(id, "发送失败，请重试。")
                    publish(rt)
                }
            }
            SendOutcome.Failure("internal", "发送失败，请重试。")
        }
    }

    override suspend fun cancelTurn(sessionId: String): ActionResult {
        val api = currentApi
        if (api == null || token == null) return ActionResult.Failure("offline", "尚未连接服务器，请先配对并连接。")
        return try {
            api.cancel(sessionId)
            ActionResult.Success
        } catch (e: RelayApiException) {
            handleActionApiFailure(e)
        } catch (e: IOException) {
            ActionResult.Failure("offline", "网络不可用或超时，请重试。")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ActionResult.Failure("internal", "取消失败，请重试。")
        }
    }

    // ------------------------------------------------------------------ settings

    override suspend fun selectModel(sessionId: String, modelId: String, reasoning: String?): ActionResult {
        var patch = SettingsPatch().withModelId(modelId)
        if (reasoning != null) patch = patch.withReasoning(reasoning)
        return patchSettings(sessionId, patch)
    }

    override suspend fun selectReasoning(sessionId: String, reasoning: String): ActionResult =
        patchSettings(sessionId, SettingsPatch().withReasoning(reasoning))

    override suspend fun setTeamEnabled(sessionId: String, enabled: Boolean): ActionResult =
        patchSettings(sessionId, SettingsPatch().withTeamEnabled(enabled))

    override suspend fun setTeamMaxParallel(sessionId: String, limit: Int): ActionResult =
        patchSettings(sessionId, SettingsPatch().withTeamMaxParallel(limit))

    private suspend fun patchSettings(sessionId: String, patch: SettingsPatch): ActionResult {
        val api = currentApi
        if (api == null || token == null) return ActionResult.Failure("offline", "尚未连接服务器，请先配对并连接。")
        return try {
            val response = api.patchSettings(sessionId, patch)
            val newSettings = response.settings.toAppSettings()
            mutex.withLock {
                runCatching { store.saveSettings(sessionId, newSettings) }
                val rt = observed[sessionId]
                if (rt != null) {
                    rt.projection.updateSettingsFromServer(newSettings)
                    publish(rt)
                }
            }
            ActionResult.Success
        } catch (e: RelayApiException) {
            if (e.code == "not_supported") {
                // Capabilities may have changed on the desktop; refresh options for the UI.
                scope.launch { refreshOptionsOnly() }
            }
            handleActionApiFailure(e)
        } catch (e: IOException) {
            ActionResult.Failure("offline", "网络不可用或超时，请重试。")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ActionResult.Failure("internal", "保存设置失败，请重试。")
        }
    }

    // ------------------------------------------------------------------ revoke / close

    override suspend fun revokeAndForget() {
        val api = currentApi
        val srv = currentServer
        val tok = token
        if (api != null && srv != null && tok != null) {
            try {
                withTimeoutOrNull(UNPAIR_TIMEOUT_MS) { api.unpair() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Best effort: local forgetting proceeds regardless.
            }
        }
        invalidateWs()
        mutex.withLock {
            token = null
            currentServer = null
            currentApi = null
            currentWsEngine = null
            runCatching { vault.clear() }
            runCatching { store.clearAll() }
            _server.value = null
            _sessions.value = emptyList()
            _workspaces.value = emptyList()
            _options.value = RelayOptions()
            discardObserved("已断开配对。")
        }
        setConnection(ConnectionState.Unpaired)
    }

    override fun close() {
        if (closed) return
        closed = true
        invalidateWs()
        deps.networkMonitor?.stop()
        job.cancel()
        for (rt in observed.values) {
            rt.deltaFlushJob?.cancel()
            rt.snapshotJob?.cancel()
        }
        observed.clear()
        runCatching { clients.close() }
        runCatching { store.close() }
        token = null
    }

    // ------------------------------------------------------------------ WebSocket plumbing

    private fun startWs() {
        val srv = currentServer ?: return
        val tok = token ?: return
        val engine = currentWsEngine ?: return
        if (closed) return
        val generation = ++wsGeneration
        val headers = linkedMapOf(
            ProtocolConstants.HEADER_PROTOCOL to ProtocolConstants.PROTOCOL_VERSION.toString(),
            ProtocolConstants.HEADER_AUTHORIZATION to ProtocolConstants.BEARER_PREFIX + tok,
        )
        val config = WsConfig(
            url = relayWsUrl(srv.host, srv.port),
            headers = headers,
            clientInfo = ClientInfo(
                name = srv.deviceName.ifBlank { ProtocolConstants.CLIENT_NAME },
                version = ProtocolConstants.CLIENT_APP_VERSION,
            ),
            pingIntervalMs = wsSettings.pingIntervalMs,
            pongTimeoutMs = wsSettings.pongTimeoutMs,
            backoff = wsSettings.backoff,
            nowMs = wsSettings.wsNowMs,
        )
        val client = RelayWsClient(scope, engine, config, RepositoryWsListener(generation))
        currentWs = client
        client.start()
    }

    private fun stopWs() {
        wsGeneration += 1
        val old = currentWs
        currentWs = null
        old?.stop()
    }

    private fun invalidateWs() {
        stopWs()
    }

    private inner class RepositoryWsListener(private val generation: Long) : WsClientListener {
        private fun isCurrent(): Boolean = generation == wsGeneration && !closed

        override suspend fun onConnected() {
            if (!isCurrent()) return
            val srv = currentServer ?: return
            setConnection(ConnectionState.Connected(srv.name, srv.serverVersion))
            val knownIds = _sessions.value.mapTo(HashSet()) { it.id }
            val toSubscribe = mutex.withLock {
                val list = ArrayList<Pair<String, Long>>()
                for (rt in observed.values) {
                    if (rt.subscribers <= 0 || !rt.projection.initialized) continue
                    if (rt.blocked) continue
                    if (knownIds.isNotEmpty() && rt.projection.sessionId !in knownIds) {
                        rt.blocked = true
                        rt.projection.setLoadError("会话不存在或已删除。")
                        publish(rt)
                        continue
                    }
                    list.add(rt.projection.sessionId to rt.projection.lastAppliedSeq)
                }
                list
            }
            for ((sessionId, seq) in toSubscribe) {
                currentWs?.send(SubscribeFrame(sessionId, seq))
            }
            if (hadDisconnect) {
                hadDisconnect = false
                scope.launch { refresh() }
            }
        }

        override suspend fun onFrame(frame: ServerFrame) {
            if (!isCurrent()) return
            when (frame.type) {
                "event" -> handleEventFrame(frame)
                "delta" -> handleDeltaFrame(frame)
                "resync_required" -> handleResyncRequired(frame)
                "error" -> handleWsErrorFrame(frame)
                else -> Unit // subscribed/unknown: no direct action
            }
        }

        override suspend fun onReconnecting(attempt: Int, delayMs: Long) {
            if (!isCurrent()) return
            hadDisconnect = true
            val name = currentServer?.name ?: ""
            setConnection(ConnectionState.Reconnecting(name, attempt))
        }

        override suspend fun onCredentialsRevoked(reason: String) {
            if (!isCurrent()) return
            handleCredentialsRevoked(reason)
        }

        override suspend fun onUpgradeRequired(message: String) {
            if (!isCurrent()) return
            setUpgradeRequired(message)
        }

        override suspend fun onRefreshNeeded() {
            if (!isCurrent()) return
            scope.launch { refresh() }
        }
    }

    private suspend fun handleEventFrame(frame: ServerFrame) {
        val sessionId = frame.sessionId ?: return
        val event = frame.event ?: return
        val rt = observed[sessionId] ?: return
        var needResync = false
        mutex.withLock {
            if (observed[sessionId] !== rt) return
            if (!rt.projection.initialized) return
            when (val outcome = rt.projection.applyEvent(event)) {
                ApplyOutcome.Applied -> {
                    runCatching { store.insertEvents(listOf(StoredEvent.from(sessionId, event))) }
                    rt.projection.session?.let { s ->
                        runCatching { store.upsertSession(s) }
                        upsertSessionFlow(s)
                    }
                    publish(rt)
                }
                ApplyOutcome.Duplicate -> Unit
                is ApplyOutcome.Gap -> {
                    rt.projection.clearStreaming()
                    publish(rt)
                    needResync = true
                }
            }
        }
        if (needResync) scheduleSnapshot(sessionId)
    }

    private suspend fun handleDeltaFrame(frame: ServerFrame) {
        val sessionId = frame.sessionId ?: return
        val rt = observed[sessionId] ?: return
        if (!rt.projection.initialized) return
        mutex.withLock {
            if (observed[sessionId] !== rt) return
            rt.projection.applyDelta(frame.turnId, frame.messageId, frame.delta, deps.now())
            if (rt.deltaFlushJob?.isActive != true) {
                rt.deltaFlushJob = scope.launch {
                    delay(wsSettings.deltaFlushIntervalMs)
                    mutex.withLock {
                        if (observed[sessionId] === rt) publish(rt)
                        rt.deltaFlushJob = null
                    }
                }
            }
        }
    }

    private suspend fun handleResyncRequired(frame: ServerFrame) {
        val sessionId = frame.sessionId ?: return
        val rt = observed[sessionId] ?: return
        mutex.withLock {
            if (observed[sessionId] !== rt) return
            rt.projection.clearStreaming()
            publish(rt)
        }
        scheduleSnapshot(sessionId)
    }

    private suspend fun handleWsErrorFrame(frame: ServerFrame) {
        val error: ErrorDetail = frame.error ?: return
        val sessionId = frame.sessionId ?: return
        val rt = observed[sessionId] ?: return
        if (error.code == "not_found") {
            mutex.withLock {
                if (observed[sessionId] === rt) {
                    rt.blocked = true
                    rt.projection.setLoadError(error.message.ifBlank { "会话不存在或已删除。" })
                    publish(rt)
                }
            }
            scope.launch { refresh() }
        }
    }

    // ------------------------------------------------------------------ credentials / errors

    private suspend fun handleCredentialsRevoked(reason: String) {
        if (closed) return
        // May be invoked from the WebSocket supervisor coroutine itself: stopWs cancels that job,
        // so the cleanup below must run in a NonCancellable context to actually clear secrets.
        invalidateWs()
        withContext(NonCancellable) {
            mutex.withLock {
                token = null
                currentServer = null
                currentApi = null
                currentWsEngine = null
                runCatching { vault.clear() }
                runCatching { store.clearAll() }
                _server.value = null
                _sessions.value = emptyList()
                _workspaces.value = emptyList()
                _options.value = RelayOptions()
                discardObserved("配对已失效，请重新配对。")
            }
            setConnection(ConnectionState.Unpaired)
        }
    }

    private fun setUpgradeRequired(message: String?) {
        invalidateWs()
        setConnection(
            ConnectionState.Error(
                message = message?.takeIf { it.isNotBlank() }
                    ?: "服务器协议版本不受支持，请升级 App。",
                canRetry = false,
            ),
        )
    }

    private suspend fun handleActionApiFailure(e: RelayApiException): ActionResult.Failure {
        val message = e.message?.takeIf { it.isNotBlank() } ?: defaultActionMessage(e.code)
        return when (e.code) {
            "unauthorized" -> {
                handleCredentialsRevoked("unauthorized")
                ActionResult.Failure("unauthorized", message)
            }
            "version_unsupported" -> {
                setUpgradeRequired(message)
                ActionResult.Failure("version_unsupported", message)
            }
            else -> ActionResult.Failure(e.code, message)
        }
    }

    private fun defaultActionMessage(code: String): String = when (code) {
        "unauthorized" -> "登录凭据已失效，请重新配对。"
        "version_unsupported" -> "服务器协议版本不受支持，请升级 App。"
        "rate_limited" -> "请求过于频繁，请稍后再试。"
        "not_supported" -> "服务器不支持该能力。"
        "conflict" -> "当前状态无法执行该操作。"
        "not_found" -> "会话不存在或已删除。"
        "invalid_request" -> "请求参数无效。"
        else -> "请求失败，请稍后重试。"
    }

    private fun discardObserved(errorMessage: String) {
        for (rt in observed.values) {
            rt.deltaFlushJob?.cancel()
            rt.pendingSnapshot = false
            rt.snapshotJob?.cancel()
            rt.detail.value = rt.projection.toDetail(false).copy(loading = false, error = errorMessage)
        }
        observed.clear()
    }

    // ------------------------------------------------------------------ small helpers

    private fun setConnection(state: ConnectionState) {
        _connection.value = state
        val connected = state is ConnectionState.Connected
        for (rt in observed.values) {
            rt.detail.value = rt.projection.toDetail(connected)
        }
    }

    private fun publish(rt: SessionRuntime) {
        rt.detail.value = rt.projection.toDetail(_connection.value is ConnectionState.Connected)
    }

    private fun upsertSessionFlow(session: Session) {
        _sessions.value = (_sessions.value.filterNot { it.id == session.id } + session).sortedWith(SESSION_ORDER)
    }

    private suspend fun ensureRuntime(sessionId: String): SessionRuntime = mutex.withLock {
        observed.getOrPut(sessionId) {
            SessionRuntime(
                SessionProjection(
                    sessionId = sessionId,
                    initialSession = store.getSession(sessionId),
                    initialSettings = store.loadSettings(sessionId) ?: SessionSettings(),
                ),
            )
        }.also { publish(it) }
    }

    private fun normalizeDeviceName(raw: String): String {
        val cleaned = raw.replace(Regex("[\\u0000-\\u001F\\u007F]"), " ").trim().ifEmpty { "Android" }
        val cps = cleaned.codePointCount(0, cleaned.length)
        return if (cps <= 64) cleaned else cleaned.substring(0, cleaned.offsetByCodePoints(0, 64)).trim()
    }

    private fun newClientMessageId(): String = UUID.randomUUID().toString().replace("-", "")

    private fun mapPairApiFailure(e: RelayApiException): PairOutcome.Failure {
        val code = if (e.code == "pairing_expired") "pairing_failed" else e.code
        val message = when (code) {
            "pairing_failed" -> "配对失败，请重新生成配对码后再试。"
            "rate_limited" -> "配对尝试过于频繁，请稍后再试。"
            "version_unsupported" -> "服务器协议版本不受支持，请升级 App。"
            "invalid_request" -> "配对请求无效，请重新生成配对链接。"
            else -> e.message?.takeIf { it.isNotBlank() } ?: "配对失败，请稍后重试。"
        }
        return PairOutcome.Failure(code, message)
    }

    private fun pairIoFailure(e: IOException): PairOutcome.Failure {
        if (hasCertificateFailure(e)) {
            return PairOutcome.Failure(
                "fingerprint_mismatch",
                "服务器证书指纹与配对链接不匹配，已中止连接。请确认配对链接来自同一台电脑后重新配对。",
            )
        }
        if (e is SSLException) {
            return PairOutcome.Failure("tls_error", "无法建立安全连接，请确认配对链接来自同一台电脑。")
        }
        return PairOutcome.Failure("network", "无法连接到电脑，请确认手机与电脑在同一局域网且配对链接最新。")
    }

    private fun hasCertificateFailure(e: Throwable?): Boolean {
        var cur: Throwable? = e
        var depth = 0
        while (cur != null && depth < 12) {
            if (cur is CertificateException || cur is SSLPeerUnverifiedException) return true
            cur = cur.cause
            depth++
        }
        return false
    }

    private fun OptionsResponse.toRelayOptions(): RelayOptions = RelayOptions(
        modelsSupported = models.supported,
        models = models.options.map { m ->
            ModelChoice(
                id = m.id,
                label = m.label,
                description = m.description,
                reasoning = ReasoningChoice(
                    supported = m.reasoning.supported,
                    options = m.reasoning.options.map { Choice(it.id, it.label) },
                    defaultOptionId = m.reasoning.defaultOptionId,
                ),
            )
        },
        defaultModelId = models.defaultModelId,
        teamSupported = team.supported,
        teamDefaultEnabled = team.defaultEnabled,
        teamParallelSupported = team.parallelLimit.supported,
        teamParallelMin = team.parallelLimit.min,
        teamParallelMax = team.parallelLimit.max,
        teamParallelDefault = team.parallelLimit.default,
    )

    private companion object {
        val TOKEN_REGEX = Regex("^dsr1_[A-Za-z0-9_-]{43}$")
        const val SESSIONS_PAGE_LIMIT = 100
        const val UNPAIR_TIMEOUT_MS = 3_000L
    }
}

private val SESSION_ORDER: Comparator<Session> =
    compareByDescending<Session> { it.updatedAt }.thenByDescending { it.id }

// ---------------------------------------------------------------------- dependency wiring

/** Tunables and injected environment for the repository. */
internal data class WsSettings(
    val pingIntervalMs: Long = ProtocolConstants.HEARTBEAT_PING_INTERVAL_MS,
    val pongTimeoutMs: Long = ProtocolConstants.HEARTBEAT_PONG_TIMEOUT_MS,
    val backoff: BackoffPolicy = BackoffPolicy(),
    val wsNowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    val deltaFlushIntervalMs: Long = 40L,
    val snapshotLimit: Int = 100,
    val olderPageLimit: Int = 100,
    val maxSessionPages: Int = 10,
)

/** Creates per-server API/WS clients pinned to the pairing fingerprint. */
internal interface RelayClientFactory {
    fun apiFor(host: String, port: Int, fingerprint: String, tokenProvider: () -> String?): RelayApi
    fun wsEngineFor(host: String, port: Int, fingerprint: String): WsEngine
    fun close()
}

internal data class RelayDependencies(
    val scope: CoroutineScope,
    val store: RelayStore,
    val vault: TokenVault,
    val clients: RelayClientFactory,
    val wsSettings: WsSettings = WsSettings(),
    val now: () -> Long = { System.currentTimeMillis() },
    val networkMonitor: NetworkMonitor? = null,
)

/** Production client factory: one pinned OkHttpClient per (host, port, fingerprint). */
internal class PinnedRelayClients : RelayClientFactory {
    private data class Entry(val rest: OkHttpClient, val ws: OkHttpClient)
    private val entries = HashMap<String, Entry>()

    @Synchronized
    private fun entry(host: String, port: Int, fingerprint: String): Entry {
        val key = "$host|$port|$fingerprint"
        return entries.getOrPut(key) {
            val rest = PinnedTls.createPinnedClient(fingerprint) { builder ->
                RelayTimeouts.apply(builder)
            }
            val ws = rest.newBuilder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .callTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(0, TimeUnit.MILLISECONDS)
                .build()
            Entry(rest, ws)
        }
    }

    override fun apiFor(host: String, port: Int, fingerprint: String, tokenProvider: () -> String?): RelayApi {
        val e = entry(host, port, fingerprint)
        return HttpRelayApi(e.rest, host, port, tokenProvider)
    }

    override fun wsEngineFor(host: String, port: Int, fingerprint: String): WsEngine {
        val e = entry(host, port, fingerprint)
        return OkHttpWsEngine(e.ws)
    }

    @Synchronized
    override fun close() {
        for (e in entries.values) {
            runCatching { e.rest.dispatcher.executorService.shutdown() }
            runCatching { e.rest.connectionPool.evictAll() }
            runCatching { e.ws.dispatcher.executorService.shutdown() }
            runCatching { e.ws.connectionPool.evictAll() }
        }
        entries.clear()
    }
}

/** Watches for network availability so the WS supervisor can skip the remaining backoff. */
internal class NetworkMonitor(context: Context) {
    private val appContext = context.applicationContext
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start(onAvailable: () -> Unit) {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        try {
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    onAvailable()
                }
            }
            cm.registerDefaultNetworkCallback(cb)
            callback = cb
        } catch (_: Exception) {
            // Missing permission or unsupported environment: backoff reconnect still works.
        }
    }

    fun stop() {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val cb = callback
        callback = null
        if (cm != null && cb != null) {
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
    }
}

private fun productionDependencies(context: Context): RelayDependencies {
    val appContext = context.applicationContext
    val db = openRelayDatabase(appContext)
    return RelayDependencies(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        store = RoomRelayStore(db),
        vault = KeystoreTokenVault(appContext),
        clients = PinnedRelayClients(),
        wsSettings = WsSettings(wsNowMs = { SystemClock.elapsedRealtime() }),
        now = { System.currentTimeMillis() },
        networkMonitor = NetworkMonitor(appContext),
    )
}
