package com.dshrelay.core.data

import com.dshrelay.protocol.RelayJson
import com.dshrelay.protocol.SessionEvent

/** Persisted event row; [json] is the serialized SessionEvent (raw wire object preserved). */
internal data class StoredEvent(
    val sessionId: String,
    val seq: Long,
    val type: String,
    val json: String,
    val ts: Long,
) {
    fun toEvent(): SessionEvent = RelayJson.protocolJson.decodeFromString(SessionEvent.serializer(), json)

    companion object {
        fun from(sessionId: String, event: SessionEvent): StoredEvent = StoredEvent(
            sessionId = sessionId,
            seq = event.seq,
            type = event.type,
            json = RelayJson.protocolJson.encodeToString(SessionEvent.serializer(), event),
            ts = event.ts,
        )
    }
}

/** Storage abstraction so the repository logic can be unit-tested on the JVM without Room. */
internal interface RelayStore {
    suspend fun loadPairedServer(): PairedServer?
    suspend fun savePairedServer(server: PairedServer)
    suspend fun clearPairedServer()

    suspend fun replaceSessions(sessions: List<Session>)
    suspend fun upsertSession(session: Session)
    suspend fun allSessions(): List<Session>
    suspend fun getSession(id: String): Session?

    suspend fun replaceWorkspaces(items: List<Workspace>)
    suspend fun allWorkspaces(): List<Workspace>

    suspend fun saveSettings(sessionId: String, settings: SessionSettings)
    suspend fun loadSettings(sessionId: String): SessionSettings?

    suspend fun insertEvents(events: List<StoredEvent>)
    suspend fun events(sessionId: String): List<StoredEvent>
    suspend fun replaceEvents(sessionId: String, events: List<StoredEvent>)

    suspend fun clearAll()

    /** Releases local database resources (does not clear persisted data). */
    fun close() {}
}
