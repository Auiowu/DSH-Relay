package com.dshrelay.app

import com.dshrelay.app.ui.theme.DeviceNameStore
import com.dshrelay.app.ui.theme.InMemoryDeviceNameStore
import com.dshrelay.app.ui.theme.InMemoryThemePreferenceStore
import com.dshrelay.core.data.ActionResult
import com.dshrelay.core.data.Choice
import com.dshrelay.core.data.ConnectionState
import com.dshrelay.core.data.MessageStatus
import com.dshrelay.core.data.ModelChoice
import com.dshrelay.core.data.PairOutcome
import com.dshrelay.core.data.PairedServer
import com.dshrelay.core.data.ReasoningChoice
import com.dshrelay.core.data.RelayOptions
import com.dshrelay.core.data.RelayRepository
import com.dshrelay.core.data.SendOutcome
import com.dshrelay.core.data.Session
import com.dshrelay.core.data.SessionDetail
import com.dshrelay.core.data.SessionSettings
import com.dshrelay.core.data.SessionStatus
import com.dshrelay.core.data.TimelineItem
import com.dshrelay.core.data.Workspace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

fun testServer(name: String = "我的电脑"): PairedServer = PairedServer(
    name = name,
    host = "192.168.1.10",
    port = 48765,
    fingerprint = "AA:BB",
    protocolVersion = 1,
    serverVersion = "0.1.0",
    deviceId = "device-1",
    deviceName = "Pixel 8",
)

fun testOptions(
    modelsSupported: Boolean = true,
    teamSupported: Boolean = true,
    teamParallelSupported: Boolean = true,
): RelayOptions {
    val flash = ModelChoice(
        id = "flash",
        label = "DeepSeek V4.1 Flash",
        reasoning = ReasoningChoice(
            supported = true,
            options = listOf(
                Choice("fast", "快速"),
                Choice("balanced", "均衡"),
                Choice("deep", "深度"),
                Choice("max", "Max"),
            ),
            defaultOptionId = "balanced",
        ),
    )
    val pro = ModelChoice(
        id = "pro",
        label = "DeepSeek V4.1",
        reasoning = ReasoningChoice(supported = false, options = emptyList(), defaultOptionId = null),
    )
    return RelayOptions(
        modelsSupported = modelsSupported,
        models = if (modelsSupported) listOf(flash, pro) else emptyList(),
        defaultModelId = if (modelsSupported) "flash" else null,
        teamSupported = teamSupported,
        teamDefaultEnabled = false,
        teamParallelSupported = teamSupported && teamParallelSupported,
        teamParallelMin = if (teamSupported) 1 else null,
        teamParallelMax = if (teamSupported) 8 else null,
        teamParallelDefault = if (teamSupported) 4 else null,
    )
}

fun testSession(
    id: String = "s1",
    title: String = "整理 DSH Relay 文档",
    updatedAt: Long = 1_000L,
    status: SessionStatus = SessionStatus.RUNNING,
    preview: String? = "我先核对现有文档",
    workspaceId: String? = "w1",
    workspaceName: String? = "dsh-plugin-relay",
): Session = Session(
    id = id,
    title = title,
    workspaceId = workspaceId,
    workspaceName = workspaceName,
    status = status,
    createdAt = 0L,
    updatedAt = updatedAt,
    lastMessagePreview = preview,
)

fun testDetail(
    sessionId: String = "s1",
    items: List<TimelineItem> = emptyList(),
    settings: SessionSettings = SessionSettings(),
    loading: Boolean = false,
    running: Boolean = false,
): SessionDetail = SessionDetail(
    sessionId = sessionId,
    session = testSession(id = sessionId),
    items = items,
    settings = settings,
    loading = loading,
    running = running,
    connected = true,
)

fun assistant(
    id: String = "a1",
    content: String = "",
    streaming: Boolean = false,
    status: MessageStatus = MessageStatus.COMPLETE,
    timestamp: Long = 1_000L,
): TimelineItem.AssistantMessage = TimelineItem.AssistantMessage(
    id = id,
    content = content,
    timestamp = timestamp,
    status = status,
    streaming = streaming,
)

fun user(id: String = "u1", content: String = "你好", timestamp: Long = 900L): TimelineItem.UserMessage =
    TimelineItem.UserMessage(id = id, content = content, timestamp = timestamp)

class FakeRelayRepository : RelayRepository {
    override val connection = MutableStateFlow<ConnectionState>(ConnectionState.Unpaired)
    override val server = MutableStateFlow<PairedServer?>(null)
    override val sessions = MutableStateFlow<List<Session>>(emptyList())
    override val workspaces = MutableStateFlow<List<Workspace>>(emptyList())
    override val options = MutableStateFlow(RelayOptions())

    var restoreCalls = 0
    var pairCalls = ArrayList<Pair<String, String>>()
    var pairOutcome: PairOutcome = PairOutcome.Failure("test", "")
    var pairGate: CompletableDeferred<Unit>? = null
    var pairFailure: Exception? = null
    var refreshCalls = 0
    var refreshGate: CompletableDeferred<Unit>? = null
    var refreshFailure: Exception? = null
    var reconnectCalls = 0
    var revokeCalls = 0
    var revokeFailure: Exception? = null
    var observeCalls = 0
    var observeFailure: Exception? = null
    var loadOlderCalls = 0
    var loadOlderResult = false
    var loadOlderFailure: Exception? = null
    var sentMessages = ArrayList<Pair<String, String>>()
    var sendOutcome: SendOutcome = SendOutcome.Success("client-1", "m1")
    var sendGate: CompletableDeferred<Unit>? = null
    var cancelCalls = 0
    var cancelResult: ActionResult = ActionResult.Success
    var modelCalls = ArrayList<Triple<String, String, String?>>()
    var selectModelResult: ActionResult = ActionResult.Success
    var selectModelGate: CompletableDeferred<Unit>? = null
    var reasoningCalls = ArrayList<Pair<String, String>>()
    var selectReasoningResult: ActionResult = ActionResult.Success
    var teamEnabledCalls = ArrayList<Pair<String, Boolean>>()
    var teamEnabledResult: ActionResult = ActionResult.Success
    var teamParallelCalls = ArrayList<Pair<String, Int>>()
    var teamParallelResult: ActionResult = ActionResult.Success

    private val details = HashMap<String, MutableStateFlow<SessionDetail>>()

    fun detail(sessionId: String): MutableStateFlow<SessionDetail> =
        details.getOrPut(sessionId) { MutableStateFlow(SessionDetail(sessionId = sessionId, loading = true)) }

    override suspend fun restoreAndConnect(): Boolean {
        restoreCalls++
        return false
    }

    override suspend fun pair(pairingUri: String, deviceName: String): PairOutcome {
        pairCalls.add(pairingUri to deviceName)
        pairGate?.await()
        pairFailure?.let { throw it }
        return pairOutcome
    }

    override suspend fun reconnect() {
        reconnectCalls++
    }

    override suspend fun refresh() {
        refreshCalls++
        refreshGate?.await()
        refreshFailure?.let { throw it }
    }

    override fun observeSession(sessionId: String): Flow<SessionDetail> {
        observeCalls++
        observeFailure?.let { error -> return flow { throw error } }
        return detail(sessionId)
    }

    override suspend fun loadOlder(sessionId: String): Boolean {
        loadOlderCalls++
        loadOlderFailure?.let { throw it }
        return loadOlderResult
    }

    override suspend fun sendMessage(sessionId: String, text: String): SendOutcome {
        sentMessages.add(sessionId to text)
        sendGate?.await()
        return sendOutcome
    }

    override suspend fun cancelTurn(sessionId: String): ActionResult {
        cancelCalls++
        return cancelResult
    }

    override suspend fun selectModel(sessionId: String, modelId: String, reasoning: String?): ActionResult {
        modelCalls.add(Triple(sessionId, modelId, reasoning))
        selectModelGate?.await()
        return selectModelResult
    }

    override suspend fun selectReasoning(sessionId: String, reasoning: String): ActionResult {
        reasoningCalls.add(sessionId to reasoning)
        return selectReasoningResult
    }

    override suspend fun setTeamEnabled(sessionId: String, enabled: Boolean): ActionResult {
        teamEnabledCalls.add(sessionId to enabled)
        return teamEnabledResult
    }

    override suspend fun setTeamMaxParallel(sessionId: String, limit: Int): ActionResult {
        teamParallelCalls.add(sessionId to limit)
        return teamParallelResult
    }

    override suspend fun revokeAndForget() {
        revokeCalls++
        revokeFailure?.let { throw it }
        server.value = null
        connection.value = ConnectionState.Unpaired
    }

    override fun close() = Unit
}

/** Helper for screens that only need a named store. */
fun testDeviceStore(initial: String? = null): DeviceNameStore = InMemoryDeviceNameStore(initial)

fun testThemeStore() = InMemoryThemePreferenceStore()
