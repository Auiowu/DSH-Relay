package com.dshrelay.core.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert

@Entity(tableName = "paired_server")
internal data class PairedServerEntity(
    @PrimaryKey val id: Int = 1,
    val name: String,
    val host: String,
    val port: Int,
    val fingerprint: String,
    val protocolVersion: Int,
    val serverVersion: String,
    val deviceId: String,
    val deviceName: String,
)

@Entity(tableName = "sessions")
internal data class SessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val workspaceId: String?,
    val workspaceName: String?,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
    val lastMessagePreview: String?,
)

@Entity(tableName = "workspaces")
internal data class WorkspaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val position: Int,
)

@Entity(
    tableName = "session_events",
    primaryKeys = ["sessionId", "seq"],
    indices = [Index("sessionId")],
)
internal data class EventEntity(
    val sessionId: String,
    val seq: Long,
    val type: String,
    val json: String,
    val ts: Long,
)

@Entity(tableName = "session_settings")
internal data class SessionSettingsEntity(
    @PrimaryKey val sessionId: String,
    val modelId: String?,
    val reasoning: String?,
    val teamEnabled: Boolean,
    val teamMaxParallel: Int?,
)

@Dao
internal interface PairedServerDao {
    @Query("SELECT * FROM paired_server WHERE id = 1")
    suspend fun load(): PairedServerEntity?

    @Upsert
    suspend fun save(entity: PairedServerEntity)

    @Query("DELETE FROM paired_server")
    suspend fun clear()
}

@Dao
internal interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY updatedAt DESC, id DESC")
    suspend fun all(): List<SessionEntity>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun get(id: String): SessionEntity?

    @Upsert
    suspend fun upsert(entity: SessionEntity)

    @Upsert
    suspend fun upsertAll(entities: List<SessionEntity>)

    @Query("DELETE FROM sessions")
    suspend fun clear()
}

@Dao
internal interface WorkspaceDao {
    @Query("SELECT * FROM workspaces ORDER BY position ASC, id ASC")
    suspend fun all(): List<WorkspaceEntity>

    @Upsert
    suspend fun upsertAll(entities: List<WorkspaceEntity>)

    @Query("DELETE FROM workspaces")
    suspend fun clear()
}

@Dao
internal interface EventDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(entities: List<EventEntity>)

    @Query("SELECT * FROM session_events WHERE sessionId = :sessionId ORDER BY seq ASC")
    suspend fun forSession(sessionId: String): List<EventEntity>

    @Query("DELETE FROM session_events WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: String)

    @Query("DELETE FROM session_events")
    suspend fun clear()
}

@Dao
internal interface SettingsDao {
    @Query("SELECT * FROM session_settings WHERE sessionId = :sessionId")
    suspend fun get(sessionId: String): SessionSettingsEntity?

    @Upsert
    suspend fun upsert(entity: SessionSettingsEntity)

    @Query("DELETE FROM session_settings")
    suspend fun clear()
}

@Database(
    entities = [
        PairedServerEntity::class,
        SessionEntity::class,
        WorkspaceEntity::class,
        EventEntity::class,
        SessionSettingsEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
internal abstract class RelayDatabase : RoomDatabase() {
    abstract fun pairedServerDao(): PairedServerDao
    abstract fun sessionDao(): SessionDao
    abstract fun workspaceDao(): WorkspaceDao
    abstract fun eventDao(): EventDao
    abstract fun settingsDao(): SettingsDao
}

/** Room backed [RelayStore] (WAL, app-private database file). */
internal class RoomRelayStore(private val db: RelayDatabase) : RelayStore {
    override suspend fun loadPairedServer(): PairedServer? = db.pairedServerDao().load()?.toModel()

    override suspend fun savePairedServer(server: PairedServer) {
        db.pairedServerDao().save(server.toEntity())
    }

    override suspend fun clearPairedServer() {
        db.pairedServerDao().clear()
    }

    override suspend fun replaceSessions(sessions: List<Session>) {
        val dao = db.sessionDao()
        dao.clear()
        dao.upsertAll(sessions.map { it.toEntity() })
    }

    override suspend fun upsertSession(session: Session) {
        db.sessionDao().upsert(session.toEntity())
    }

    override suspend fun allSessions(): List<Session> = db.sessionDao().all().map { it.toModel() }

    override suspend fun getSession(id: String): Session? = db.sessionDao().get(id)?.toModel()

    override suspend fun replaceWorkspaces(items: List<Workspace>) {
        val dao = db.workspaceDao()
        dao.clear()
        dao.upsertAll(items.mapIndexed { index, w -> WorkspaceEntity(w.id, w.name, index) })
    }

    override suspend fun allWorkspaces(): List<Workspace> = db.workspaceDao().all().map { Workspace(it.id, it.name) }

    override suspend fun saveSettings(sessionId: String, settings: SessionSettings) {
        db.settingsDao().upsert(
            SessionSettingsEntity(
                sessionId = sessionId,
                modelId = settings.modelId,
                reasoning = settings.reasoning,
                teamEnabled = settings.teamEnabled,
                teamMaxParallel = settings.teamMaxParallel,
            ),
        )
    }

    override suspend fun loadSettings(sessionId: String): SessionSettings? =
        db.settingsDao().get(sessionId)?.let {
            SessionSettings(it.modelId, it.reasoning, it.teamEnabled, it.teamMaxParallel)
        }

    override suspend fun insertEvents(events: List<StoredEvent>) {
        if (events.isEmpty()) return
        db.eventDao().insertAll(events.map { EventEntity(it.sessionId, it.seq, it.type, it.json, it.ts) })
    }

    override suspend fun events(sessionId: String): List<StoredEvent> =
        db.eventDao().forSession(sessionId).map { StoredEvent(it.sessionId, it.seq, it.type, it.json, it.ts) }

    @Transaction
    override suspend fun replaceEvents(sessionId: String, events: List<StoredEvent>) {
        db.eventDao().deleteForSession(sessionId)
        db.eventDao().insertAll(events.map { EventEntity(it.sessionId, it.seq, it.type, it.json, it.ts) })
    }

    override suspend fun clearAll() {
        db.pairedServerDao().clear()
        db.sessionDao().clear()
        db.workspaceDao().clear()
        db.eventDao().clear()
        db.settingsDao().clear()
    }

    override fun close() {
        db.close()
    }
}

private fun PairedServer.toEntity() = PairedServerEntity(
    id = 1,
    name = name,
    host = host,
    port = port,
    fingerprint = fingerprint,
    protocolVersion = protocolVersion,
    serverVersion = serverVersion,
    deviceId = deviceId,
    deviceName = deviceName,
)

private fun PairedServerEntity.toModel() = PairedServer(
    name = name,
    host = host,
    port = port,
    fingerprint = fingerprint,
    protocolVersion = protocolVersion,
    serverVersion = serverVersion,
    deviceId = deviceId,
    deviceName = deviceName,
)

private fun Session.toEntity() = SessionEntity(
    id = id,
    title = title,
    workspaceId = workspaceId,
    workspaceName = workspaceName,
    status = status.name,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastMessagePreview = lastMessagePreview,
)

private fun SessionEntity.toModel() = Session(
    id = id,
    title = title,
    workspaceId = workspaceId,
    workspaceName = workspaceName,
    status = runCatching { SessionStatus.valueOf(status) }.getOrDefault(SessionStatus.UNKNOWN),
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastMessagePreview = lastMessagePreview,
)

/** Opens the app-private Room database with WAL journaling enabled. */
internal fun openRelayDatabase(context: Context): RelayDatabase =
    Room.databaseBuilder(context.applicationContext, RelayDatabase::class.java, "dsh_relay.db")
        .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
        .build()
