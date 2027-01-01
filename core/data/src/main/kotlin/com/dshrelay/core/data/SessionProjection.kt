package com.dshrelay.core.data

import com.dshrelay.protocol.SessionEvent
import com.dshrelay.protocol.SessionSettings as ProtocolSessionSettings
import com.dshrelay.protocol.SessionSummary
import com.dshrelay.protocol.SnapshotResponse

/** Outcome of feeding one persistent event to the projection. */
internal sealed interface ApplyOutcome {
    data object Applied : ApplyOutcome
    data object Duplicate : ApplyOutcome
    data class Gap(val expectedSeq: Long, val receivedSeq: Long) : ApplyOutcome
}

private val TERMINAL_TURN_STATUSES: Set<String> = setOf("cancelled", "completed", "failed")

internal fun mapSessionStatus(raw: String?): SessionStatus = when (raw) {
    "idle" -> SessionStatus.IDLE
    "running" -> SessionStatus.RUNNING
    "awaiting_action" -> SessionStatus.AWAITING_ACTION
    "error" -> SessionStatus.ERROR
    else -> SessionStatus.UNKNOWN
}

internal fun mapMessageStatus(raw: String?): MessageStatus = when (raw) {
    "failed" -> MessageStatus.FAILED
    "cancelled" -> MessageStatus.CANCELLED
    else -> MessageStatus.COMPLETE
}

internal fun SessionSummary.toAppSession(): Session = Session(
    id = id,
    title = title,
    workspaceId = workspaceId,
    workspaceName = workspaceName,
    status = mapSessionStatus(status),
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastMessagePreview = lastMessagePreview,
)

internal fun ProtocolSessionSettings.toAppSettings(): SessionSettings = SessionSettings(
    modelId = modelId,
    reasoning = reasoning,
    teamEnabled = teamEnabled,
    teamMaxParallel = teamMaxParallel,
)

/**
 * Pure in-memory projection of one session's persistent event stream plus transient streaming
 * buffers and optimistic pending messages (protocol v1 §6). It performs no I/O and is unit-tested
 * directly; the repository persists events and publishes [toDetail] snapshots.
 *
 * Rules:
 * - only seq == lastAppliedSeq + 1 is consumed; seq <= last is a duplicate; seq > last+1 is a gap
 *   that must trigger a snapshot resync;
 * - unknown event types and unknown enum values never crash; unknown types still advance seq;
 * - delta frames never change seq; a final assistant message always wins over streamed text;
 * - a snapshot resets state, re-applies its contiguous events, and clears transient stream buffers.
 */
internal class SessionProjection(
    val sessionId: String,
    initialSession: Session? = null,
    initialSettings: SessionSettings = SessionSettings(),
) {
    private data class MessageEntry(
        val messageId: String,
        var role: String,
        var content: String,
        var status: String,
        var ts: Long,
        var streaming: Boolean,
        var modelId: String?,
        var clientMessageId: String?,
        var turnId: String?,
    )

    private data class ToolEntry(
        val toolId: String,
        var name: String,
        var title: String,
        var status: ToolStatus,
        var summary: String?,
        var ts: Long,
    )

    private data class TurnEntry(val turnId: String, val status: String, val errorCode: String?, val ts: Long)

    private data class PendingEntry(
        val clientMessageId: String,
        val text: String,
        val ts: Long,
        var messageId: String?,
        var acceptedSeq: Long?,
        var failed: Boolean,
        var error: String?,
    )

    private data class AcceptedRef(val messageId: String, val seq: Long)

    private sealed interface OrderRef {
        data class Message(val messageId: String) : OrderRef
        data class Tool(val toolId: String) : OrderRef
        data class Pending(val clientMessageId: String) : OrderRef
    }

    var session: Session? = initialSession
        private set
    var settings: SessionSettings = initialSettings
        private set
    var lastAppliedSeq: Long = 0L
        private set
    var oldestAppliedSeq: Long = 0L
        private set
    var hasMoreBefore: Boolean = false
        private set
    var initialized: Boolean = false
        private set
    var loading: Boolean = true
        private set
    var loadError: String? = null
        private set
    var sendError: String? = null
        private set

    private val order = ArrayList<OrderRef>()
    private val messages = LinkedHashMap<String, MessageEntry>()
    private val tools = LinkedHashMap<String, ToolEntry>()
    private val turns = LinkedHashMap<String, TurnEntry>()
    private val pending = LinkedHashMap<String, PendingEntry>()
    private val accepted = HashMap<String, AcceptedRef>()
    private val acceptedByMessage = HashMap<String, String>()

    // ---------------------------------------------------------------- lifecycle

    /** Applies a snapshot atomically, discarding previous events and transient stream buffers. */
    fun applySnapshot(snapshot: SnapshotResponse) {
        val preservedPending = pending.values.toList()
        val preservedAccepted = HashMap(accepted)
        val preservedAcceptedByMessage = HashMap(acceptedByMessage)

        order.clear()
        messages.clear()
        tools.clear()
        turns.clear()
        pending.clear()
        accepted.clear()
        acceptedByMessage.clear()

        session = snapshot.session.toAppSession()
        settings = snapshot.settings.toAppSettings()
        hasMoreBefore = snapshot.hasMoreBefore
        loading = false
        loadError = null
        sendError = null

        val sorted = snapshot.events.sortedBy { it.seq }
        val firstSeq = sorted.firstOrNull()?.seq
        lastAppliedSeq = if (firstSeq != null) firstSeq - 1 else snapshot.latestSeq
        oldestAppliedSeq = firstSeq ?: 0L

        // Keep optimistic messages that the snapshot does not already account for.
        preservedPending.forEach { p ->
            val ref = preservedAccepted[p.clientMessageId]
            if (ref != null && ref.seq <= snapshot.latestSeq) return@forEach
            val mid = p.messageId ?: ref?.messageId
            if (mid != null && sorted.any { it.type == "message" && it.messageId == mid }) return@forEach
            pending[p.clientMessageId] = p
        }
        accepted.putAll(preservedAccepted)
        acceptedByMessage.putAll(preservedAcceptedByMessage)

        for (event in sorted) {
            if (event.seq <= lastAppliedSeq) continue
            if (event.seq != lastAppliedSeq + 1) break // defensive: never guess a hole
            applyConsumedEvent(event)
            lastAppliedSeq = event.seq
        }
        // The snapshot's latestSeq is authoritative for subscriptions even if its tail was malformed.
        lastAppliedSeq = snapshot.latestSeq
        pending.values.forEach { order.add(OrderRef.Pending(it.clientMessageId)) }
        initialized = true
    }

    /**
     * Rebuilds the displayed projection from the complete local event history (used after
     * loadOlder prepends pages). Session summary/settings are kept as-is because they already
     * reflect the newest known state; older session summary events must not regress them.
     */
    fun rebuildFromHistory(allEvents: List<SessionEvent>, newHasMoreBefore: Boolean) {
        val savedStreams = messages.values.filter { it.streaming }.map {
            it.copy()
        }
        val carriedOrder = order.filter { ref ->
            when (ref) {
                is OrderRef.Pending -> pending.containsKey(ref.clientMessageId)
                is OrderRef.Message -> messages[ref.messageId]?.streaming == true
                else -> false
            }
        }.toList()
        val currentLast = lastAppliedSeq
        val currentSession = session
        val currentSettings = settings
        val currentOldest = oldestAppliedSeq
        val currentLoadError = loadError
        val currentSendError = sendError

        order.clear()
        messages.clear()
        tools.clear()
        turns.clear()

        val sorted = allEvents.sortedBy { it.seq }
        oldestAppliedSeq = sorted.firstOrNull()?.seq ?: currentOldest
        hasMoreBefore = newHasMoreBefore
        sorted.forEach { event ->
            if (event.type == "session") return@forEach
            applyConsumedEvent(event)
        }
        for (ref in carriedOrder) {
            when (ref) {
                is OrderRef.Pending -> if (pending.containsKey(ref.clientMessageId)) order.add(ref)
                is OrderRef.Message -> {
                    val s = savedStreams.firstOrNull { it.messageId == ref.messageId }
                    if (s != null && !messages.containsKey(s.messageId) && !isTurnTerminal(s.turnId)) {
                        messages[s.messageId] = s
                        order.add(OrderRef.Message(s.messageId))
                    }
                }
                else -> Unit
            }
        }
        savedStreams.forEach { s ->
            if (!messages.containsKey(s.messageId) && !isTurnTerminal(s.turnId)) {
                messages[s.messageId] = s
                order.add(OrderRef.Message(s.messageId))
            }
        }
        pending.values.forEach { p ->
            if (!order.contains(OrderRef.Pending(p.clientMessageId))) order.add(OrderRef.Pending(p.clientMessageId))
        }
        lastAppliedSeq = currentLast
        session = currentSession
        settings = currentSettings
        loadError = currentLoadError
        sendError = currentSendError
    }

    /** Removes transient streaming placeholders (unsubscribe / desync); final messages remain. */
    fun clearStreaming() {
        val iterator = order.iterator()
        while (iterator.hasNext()) {
            val ref = iterator.next()
            if (ref is OrderRef.Message) {
                val m = messages[ref.messageId]
                if (m != null && m.streaming) {
                    messages.remove(ref.messageId)
                    iterator.remove()
                }
            }
        }
        messages.values.removeIf { it.streaming }
    }

    fun setLoadError(message: String?) {
        loadError = message
        loading = false
    }

    fun setUpdating() {
        loading = true
    }

    /** Updates the session summary from a refreshed list/snapshot header unless it is older. */
    fun updateSummary(incoming: Session?) {
        if (incoming == null) return
        val cur = session
        if (cur == null || incoming.updatedAt >= cur.updatedAt) session = incoming
    }

    fun updateSettingsFromServer(newSettings: SessionSettings) {
        settings = newSettings
    }

    // ---------------------------------------------------------------- persistent events

    fun applyEvent(event: SessionEvent): ApplyOutcome {
        if (event.seq <= lastAppliedSeq) return ApplyOutcome.Duplicate
        if (event.seq != lastAppliedSeq + 1) {
            return ApplyOutcome.Gap(expectedSeq = lastAppliedSeq + 1, receivedSeq = event.seq)
        }
        if (oldestAppliedSeq == 0L) oldestAppliedSeq = event.seq
        applyConsumedEvent(event)
        lastAppliedSeq = event.seq
        return ApplyOutcome.Applied
    }

    private fun applyConsumedEvent(event: SessionEvent) {
        when (event.type) {
            "message" -> applyMessage(event)
            "tool" -> applyTool(event)
            "turn" -> applyTurn(event)
            "session" -> applySessionSummary(event)
            else -> Unit // unknown type: consume seq, keep raw data, no UI projection
        }
    }

    private fun applyMessage(event: SessionEvent) {
        val messageId = event.messageId ?: return
        val role = event.role
        if (role != "user" && role != "assistant" && role != "system") return // unknown role: ignore UI
        val content = event.content ?: ""
        val status = event.status ?: "complete"
        val explicitClientId = event.clientMessageId
        val pendingKey = explicitClientId ?: acceptedByMessage[messageId]

        var replacedPending = false
        if (role == "user" && pendingKey != null && pending.containsKey(pendingKey)) {
            pending.remove(pendingKey)
            accepted.remove(pendingKey)
            acceptedByMessage.remove(messageId)
            val idx = order.indexOf(OrderRef.Pending(pendingKey))
            if (idx >= 0) order[idx] = OrderRef.Message(messageId) else order.add(OrderRef.Message(messageId))
            replacedPending = true
        } else if (role == "user" && explicitClientId != null && accepted.containsKey(explicitClientId)) {
            accepted.remove(explicitClientId)
            acceptedByMessage.remove(messageId)
        }

        val existing = messages[messageId]
        if (existing != null) {
            existing.role = role
            existing.content = content
            existing.status = status
            existing.ts = event.ts
            existing.streaming = false
            existing.modelId = event.modelId
            existing.clientMessageId = explicitClientId
            existing.turnId = event.turnId ?: existing.turnId
        } else {
            messages[messageId] = MessageEntry(
                messageId = messageId,
                role = role,
                content = content,
                status = status,
                ts = event.ts,
                streaming = false,
                modelId = event.modelId,
                clientMessageId = explicitClientId,
                turnId = event.turnId,
            )
            if (!replacedPending && !order.contains(OrderRef.Message(messageId))) {
                order.add(OrderRef.Message(messageId))
            }
        }
        if (explicitClientId != null) {
            // A final user message resolves any accepted/pending correlation for this text.
            accepted.remove(explicitClientId)
        }
        if (sendError != null && replacedPending) sendError = null
    }

    private fun applyTool(event: SessionEvent) {
        val toolId = event.toolId ?: return
        val status = when (event.status) {
            "started" -> ToolStatus.STARTED
            "completed" -> ToolStatus.COMPLETED
            "failed" -> ToolStatus.FAILED
            else -> return // unknown status: ignore UI projection, seq already consumed
        }
        val existing = tools[toolId]
        if (existing == null) {
            tools[toolId] = ToolEntry(
                toolId = toolId,
                name = event.name ?: "",
                title = event.title ?: "",
                status = status,
                summary = event.summary,
                ts = event.ts,
            )
            order.add(OrderRef.Tool(toolId))
        } else {
            // Ignore regressions/duplicates after a terminal state was recorded.
            if (existing.status != ToolStatus.STARTED && status == ToolStatus.STARTED) return
            existing.name = event.name ?: existing.name
            existing.title = event.title ?: existing.title
            existing.status = status
            if (status != ToolStatus.STARTED) {
                existing.summary = event.summary ?: existing.summary
            } else if (event.summary != null) {
                existing.summary = event.summary
            }
            existing.ts = event.ts
        }
    }

    private fun applyTurn(event: SessionEvent) {
        val turnId = event.turnId
        val status = event.status ?: ""
        if (turnId == null) {
            // Defensive: without a turnId we cannot attribute streaming to a specific turn, so a
            // terminal turn event clears every still-active placeholder in this session only.
            if (status in TERMINAL_TURN_STATUSES) clearStreamingForTurn(null)
            return
        }
        turns[turnId] = TurnEntry(turnId, status, event.errorCode, event.ts)
        if (status in TERMINAL_TURN_STATUSES) clearStreamingForTurn(turnId)
    }

    private fun applySessionSummary(event: SessionEvent) {
        val cur = session ?: return
        val hasStatus = event.status != null || "status" in event.presentFields
        val hasTitle = event.title != null || "title" in event.presentFields
        val hasPreview = "lastMessagePreview" in event.presentFields || event.lastMessagePreview != null
        val nextStatus = if (hasStatus) mapSessionStatus(event.status) else cur.status
        session = cur.copy(
            title = if (hasTitle) (event.title ?: cur.title) else cur.title,
            status = nextStatus,
            lastMessagePreview = if (hasPreview) event.lastMessagePreview else cur.lastMessagePreview,
            updatedAt = maxOf(cur.updatedAt, event.ts),
        )
        // An idle/error session has no active turn: cancel-style servers may omit a final assistant
        // message, so drop any transient stream placeholder left behind. Final messages (streaming
        // == false) and awaiting_action (turn still alive) are unaffected.
        if (hasStatus && (nextStatus == SessionStatus.IDLE || nextStatus == SessionStatus.ERROR)) {
            clearStreaming()
            // A terminal session summary also ends any turn still marked started in this projection
            // (e.g. a snapshot captured mid-turn): do not let it keep the stop bar/"running" alive.
            turns.values.removeIf { it.status == "started" }
        }
    }

    private fun isTurnTerminal(turnId: String?): Boolean =
        turnId != null && turns[turnId]?.status in TERMINAL_TURN_STATUSES

    /**
     * Removes transient streaming placeholders belonging to a finished turn. Final persistent
     * assistant messages (streaming == false) are never touched, so a later terminal message event
     * for the same turn is still appended normally.
     */
    private fun clearStreamingForTurn(turnId: String?) {
        val iterator = order.iterator()
        while (iterator.hasNext()) {
            val ref = iterator.next()
            if (ref is OrderRef.Message) {
                val m = messages[ref.messageId] ?: continue
                val belongs = turnId == null || m.turnId == null || m.turnId == turnId
                if (m.streaming && belongs) {
                    messages.remove(ref.messageId)
                    iterator.remove()
                }
            }
        }
        messages.values.removeIf { m ->
            m.streaming && (turnId == null || m.turnId == null || m.turnId == turnId)
        }
    }

    // ---------------------------------------------------------------- transient frames

    /**
     * Appends a streaming delta. Deltas never touch lastAppliedSeq, are ignored for messages that
     * already have a final persistent message, and are merged per (turnId, messageId).
     */
    fun applyDelta(turnId: String?, messageId: String?, delta: String?, now: Long) {
        if (messageId.isNullOrEmpty() || delta.isNullOrEmpty()) return
        // A late delta for an already finished turn must not revive a cleared placeholder.
        if (turnId != null && turns[turnId]?.status in TERMINAL_TURN_STATUSES) return
        val existing = messages[messageId]
        if (existing != null) {
            if (!existing.streaming) return // final message already applied: ignore late delta
            if (turnId != null && existing.turnId != null && existing.turnId != turnId) return
            existing.content += delta
            return
        }
        messages[messageId] = MessageEntry(
            messageId = messageId,
            role = "assistant",
            content = delta,
            status = "complete",
            ts = now,
            streaming = true,
            modelId = null,
            clientMessageId = null,
            turnId = turnId,
        )
        order.add(OrderRef.Message(messageId))
    }

    // ---------------------------------------------------------------- optimistic sending

    fun optimisticSend(clientMessageId: String, text: String, now: Long) {
        if (pending.containsKey(clientMessageId)) return
        pending[clientMessageId] = PendingEntry(
            clientMessageId = clientMessageId,
            text = text,
            ts = now,
            messageId = null,
            acceptedSeq = null,
            failed = false,
            error = null,
        )
        order.add(OrderRef.Pending(clientMessageId))
        sendError = null
    }

    /** Returns the clientMessageId of a failed draft with identical text, if any (for idempotent retry). */
    fun failedDraftFor(text: String): String? =
        pending.values.firstOrNull { it.failed && it.messageId == null && it.text == text }?.clientMessageId

    fun markAccepted(clientMessageId: String, messageId: String, seq: Long) {
        accepted[clientMessageId] = AcceptedRef(messageId, seq)
        acceptedByMessage[messageId] = clientMessageId
        val p = pending[clientMessageId]
        if (p != null) {
            p.messageId = messageId
            p.acceptedSeq = seq
            p.failed = false
            p.error = null
        }
        sendError = null
    }

    fun markSendFailed(clientMessageId: String, message: String) {
        val p = pending[clientMessageId]
        if (p != null) {
            p.failed = true
            p.error = message
        }
        sendError = message
    }

    /** Returns the persistent messageId if the final user message for this clientMessageId was applied. */
    fun finalMessageIdForClientId(clientMessageId: String): String? =
        messages.values.firstOrNull { it.role == "user" && it.clientMessageId == clientMessageId }?.messageId

    // ---------------------------------------------------------------- read model

    private fun isRunning(): Boolean =
        session?.status == SessionStatus.RUNNING || turns.values.any { it.status == "started" }

    private fun pendingAction(): String? =
        if (session?.status == SessionStatus.AWAITING_ACTION) "awaiting_action" else null

    fun toDetail(connected: Boolean): SessionDetail {
        val items = ArrayList<TimelineItem>(order.size)
        for (ref in order) {
            when (ref) {
                is OrderRef.Message -> {
                    val m = messages[ref.messageId] ?: continue
                    when (m.role) {
                        "user" -> items.add(
                            TimelineItem.UserMessage(
                                id = m.messageId,
                                content = m.content,
                                timestamp = m.ts,
                                pending = false,
                            ),
                        )
                        "assistant" -> items.add(
                            TimelineItem.AssistantMessage(
                                id = m.messageId,
                                content = m.content,
                                timestamp = m.ts,
                                status = mapMessageStatus(m.status),
                                streaming = m.streaming,
                                modelId = m.modelId,
                            ),
                        )
                        "system" -> items.add(
                            TimelineItem.Notice(id = m.messageId, text = m.content, timestamp = m.ts),
                        )
                        else -> Unit
                    }
                }
                is OrderRef.Tool -> {
                    val t = tools[ref.toolId] ?: continue
                    items.add(
                        TimelineItem.ToolActivity(
                            id = t.toolId,
                            name = t.name,
                            title = t.title,
                            status = t.status,
                            summary = t.summary,
                            timestamp = t.ts,
                        ),
                    )
                }
                is OrderRef.Pending -> {
                    val p = pending[ref.clientMessageId] ?: continue
                    items.add(
                        TimelineItem.UserMessage(
                            id = p.clientMessageId,
                            content = p.text,
                            timestamp = p.ts,
                            pending = true,
                        ),
                    )
                }
            }
        }
        val failedPendingError = pending.values.lastOrNull { it.failed }?.error
        return SessionDetail(
            sessionId = sessionId,
            session = session,
            items = items,
            settings = settings,
            latestSeq = lastAppliedSeq,
            hasMoreBefore = hasMoreBefore,
            loading = loading,
            error = loadError ?: sendError ?: failedPendingError,
            running = isRunning(),
            pendingAction = pendingAction(),
            connected = connected,
        )
    }
}
