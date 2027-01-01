package com.dshrelay.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class Capabilities(
    val models: Boolean,
    val reasoning: Boolean,
    val team: Boolean,
    val teamParallelLimit: Boolean,
)

@Serializable
data class ServerInfo(
    val name: String,
    val protocolVersion: Int,
    val serverVersion: String,
    val pairingEnabled: Boolean,
    val capabilities: Capabilities,
)

@Serializable
data class DeviceInfo(
    val id: String,
    val name: String,
    val platform: String,
    val createdAt: Long,
)

@Serializable
data class PairDevice(
    val name: String,
    val platform: String,
    val appVersion: String? = null,
)

@Serializable
data class PairRequest(
    val code: String,
    val device: PairDevice,
)

@Serializable
data class PairResponse(
    val token: String,
    val device: DeviceInfo,
    val server: ServerInfo,
)

@Serializable
data class MeResponse(
    val device: DeviceInfo,
    val server: ServerInfo,
)

@Serializable
data class ReasoningOption(
    val id: String,
    val label: String,
)

@Serializable
data class ReasoningOptions(
    val supported: Boolean,
    val options: List<ReasoningOption> = emptyList(),
    val defaultOptionId: String? = null,
)

@Serializable
data class ModelOption(
    val id: String,
    val label: String,
    val description: String? = null,
    val reasoning: ReasoningOptions,
)

@Serializable
data class ModelsOptions(
    val supported: Boolean,
    val options: List<ModelOption> = emptyList(),
    val defaultModelId: String? = null,
)

@Serializable
data class ParallelLimitOptions(
    val supported: Boolean,
    val min: Int? = null,
    val max: Int? = null,
    val default: Int? = null,
)

@Serializable
data class TeamOptions(
    val supported: Boolean,
    val defaultEnabled: Boolean = false,
    val parallelLimit: ParallelLimitOptions,
)

@Serializable
data class OptionsResponse(
    val models: ModelsOptions,
    val team: TeamOptions,
)

@Serializable
data class Workspace(
    val id: String,
    val name: String,
)

@Serializable
data class WorkspacesResponse(
    val items: List<Workspace>,
)

@Serializable
data class SessionSummary(
    val id: String,
    val title: String,
    val workspaceId: String? = null,
    val workspaceName: String? = null,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
    val lastMessagePreview: String? = null,
)

@Serializable
data class SessionsPage(
    val items: List<SessionSummary>,
    val nextCursor: String? = null,
)

@Serializable
data class SessionSettings(
    val modelId: String? = null,
    val reasoning: String? = null,
    val teamEnabled: Boolean = false,
    val teamMaxParallel: Int? = null,
)

@Serializable
data class SettingsResponse(
    val sessionId: String,
    val settings: SessionSettings,
)

@Serializable
data class SnapshotResponse(
    val session: SessionSummary,
    val settings: SessionSettings,
    val latestSeq: Long,
    val oldestSeq: Long? = null,
    val hasMoreBefore: Boolean,
    val events: List<SessionEvent>,
)

@Serializable
data class EventsPage(
    val sessionId: String,
    val events: List<SessionEvent>,
    val latestSeq: Long,
    val hasMoreBefore: Boolean,
)

@Serializable
data class MessageRequest(
    val clientMessageId: String,
    val text: String,
)

@Serializable
data class MessageAccepted(
    val accepted: Boolean,
    val sessionId: String,
    val clientMessageId: String,
    val messageId: String,
    val seq: Long,
)

@Serializable
data class CancelResponse(
    val sessionId: String,
    val cancelRequested: Boolean,
)

@Serializable
data class ErrorDetail(
    val code: String,
    val message: String,
    val details: JsonObject? = null,
)

@Serializable
data class ErrorBody(
    val error: ErrorDetail,
)
