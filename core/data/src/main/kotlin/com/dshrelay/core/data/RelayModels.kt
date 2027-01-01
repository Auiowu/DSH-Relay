package com.dshrelay.core.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

sealed interface ConnectionState {
    data object Unpaired : ConnectionState
    data class Connecting(val serverName: String? = null) : ConnectionState
    data class Connected(val serverName: String, val serverVersion: String) : ConnectionState
    data class Reconnecting(val serverName: String, val attempt: Int) : ConnectionState
    data class Error(val message: String, val canRetry: Boolean = true) : ConnectionState
}

data class PairedServer(
    val name: String,
    val host: String,
    val port: Int,
    val fingerprint: String,
    val protocolVersion: Int,
    val serverVersion: String,
    val deviceId: String,
    val deviceName: String,
)

data class Session(
    val id: String,
    val title: String,
    val workspaceId: String?,
    val workspaceName: String?,
    val status: SessionStatus,
    val createdAt: Long,
    val updatedAt: Long,
    val lastMessagePreview: String? = null,
)

data class Workspace(val id: String, val name: String)

enum class SessionStatus { IDLE, RUNNING, AWAITING_ACTION, ERROR, UNKNOWN }

data class SessionSettings(
    val modelId: String? = null,
    val reasoning: String? = null,
    val teamEnabled: Boolean = false,
    val teamMaxParallel: Int? = null,
)

data class RelayOptions(
    val modelsSupported: Boolean = false,
    val models: List<ModelChoice> = emptyList(),
    val defaultModelId: String? = null,
    val teamSupported: Boolean = false,
    val teamDefaultEnabled: Boolean = false,
    val teamParallelSupported: Boolean = false,
    val teamParallelMin: Int? = null,
    val teamParallelMax: Int? = null,
    val teamParallelDefault: Int? = null,
)

data class ModelChoice(
    val id: String,
    val label: String,
    val description: String? = null,
    val reasoning: ReasoningChoice,
)

data class ReasoningChoice(
    val supported: Boolean,
    val options: List<Choice>,
    val defaultOptionId: String?,
)

data class Choice(val id: String, val label: String)

sealed interface TimelineItem {
    val id: String
    val timestamp: Long

    data class UserMessage(
        override val id: String,
        val content: String,
        override val timestamp: Long,
        val pending: Boolean = false,
    ) : TimelineItem

    data class AssistantMessage(
        override val id: String,
        val content: String,
        override val timestamp: Long,
        val status: MessageStatus = MessageStatus.COMPLETE,
        val streaming: Boolean = false,
        val modelId: String? = null,
    ) : TimelineItem

    data class ToolActivity(
        override val id: String,
        val name: String,
        val title: String,
        val status: ToolStatus,
        val summary: String? = null,
        override val timestamp: Long,
    ) : TimelineItem

    data class Notice(
        override val id: String,
        val text: String,
        override val timestamp: Long,
    ) : TimelineItem
}

enum class MessageStatus { COMPLETE, FAILED, CANCELLED }
enum class ToolStatus { STARTED, COMPLETED, FAILED }

data class SessionDetail(
    val sessionId: String,
    val session: Session? = null,
    val items: List<TimelineItem> = emptyList(),
    val settings: SessionSettings = SessionSettings(),
    val latestSeq: Long = 0,
    val hasMoreBefore: Boolean = false,
    val loading: Boolean = true,
    val error: String? = null,
    val running: Boolean = false,
    val pendingAction: String? = null,
    val connected: Boolean = false,
)

sealed interface PairOutcome {
    data class Success(val server: PairedServer) : PairOutcome
    data class Failure(val code: String, val message: String) : PairOutcome
}

sealed interface SendOutcome {
    data class Success(val clientMessageId: String, val messageId: String? = null) : SendOutcome
    data class Failure(val code: String, val message: String) : SendOutcome
}

sealed interface ActionResult {
    data object Success : ActionResult
    data class Failure(val code: String, val message: String) : ActionResult
}

interface RelayRepository {
    val connection: StateFlow<ConnectionState>
    val server: StateFlow<PairedServer?>
    val sessions: StateFlow<List<Session>>
    val workspaces: StateFlow<List<Workspace>>
    val options: StateFlow<RelayOptions>

    /** Reads the saved pairing and starts connecting; returns false when unpaired; never throws. */
    suspend fun restoreAndConnect(): Boolean

    /** Parses the pairing URI, pins the certificate, calls POST /v1/pair, stores the token and connects. */
    suspend fun pair(pairingUri: String, deviceName: String): PairOutcome

    /** Manual retry/refresh; never throws. */
    suspend fun reconnect()

    /** Refreshes sessions/workspaces/options using authenticated REST. */
    suspend fun refresh()

    fun observeSession(sessionId: String): Flow<SessionDetail>

    /** Loads an older page of history; returns whether more history exists before it. */
    suspend fun loadOlder(sessionId: String): Boolean

    suspend fun sendMessage(sessionId: String, text: String): SendOutcome
    suspend fun cancelTurn(sessionId: String): ActionResult

    suspend fun selectModel(sessionId: String, modelId: String, reasoning: String?): ActionResult
    suspend fun selectReasoning(sessionId: String, reasoning: String): ActionResult
    suspend fun setTeamEnabled(sessionId: String, enabled: Boolean): ActionResult
    suspend fun setTeamMaxParallel(sessionId: String, limit: Int): ActionResult

    /** Best-effort unpair then clears all local credentials, pairing metadata and caches. */
    suspend fun revokeAndForget()

    fun close()
}
