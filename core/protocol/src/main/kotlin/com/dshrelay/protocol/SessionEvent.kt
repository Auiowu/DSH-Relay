package com.dshrelay.protocol

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * A persisted session event.
 *
 * The model is deliberately tolerant: [type], [role] and [status] are raw strings so that future
 * event types and enum values never crash the client. Events with an unknown [type] are still
 * consumed (their seq advances lastAppliedSeq) and their original JSON is preserved in [raw].
 *
 * Fields used by the known event types:
 * - message: messageId, role, content, status, clientMessageId?, turnId?, modelId?
 * - tool: toolId, name, title, status, turnId?, summary?
 * - turn: turnId, status, errorCode?
 * - session: status?, title?, lastMessagePreview? (explicit null clears the preview)
 */
@Serializable(with = SessionEventSerializer::class)
data class SessionEvent(
    val seq: Long,
    val type: String,
    val ts: Long,
    // message
    val messageId: String? = null,
    val role: String? = null,
    val content: String? = null,
    val status: String? = null,
    val clientMessageId: String? = null,
    val turnId: String? = null,
    val modelId: String? = null,
    // tool
    val toolId: String? = null,
    val name: String? = null,
    val title: String? = null,
    val summary: String? = null,
    // turn
    val errorCode: String? = null,
    // session
    val lastMessagePreview: String? = null,
    /** Names of JSON keys that were present in the wire object (needed for explicit-null semantics). */
    val presentFields: Set<String> = emptySet(),
    /** Original wire object, kept so unknown fields/data survive a decode/encode round-trip. */
    val raw: JsonObject? = null,
) {
    val isKnownType: Boolean get() = type in KNOWN_TYPES

    companion object {
        val KNOWN_TYPES: Set<String> = setOf("message", "tool", "turn", "session")
    }
}

object SessionEventSerializer : KSerializer<SessionEvent> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("SessionEvent") {
        element("seq", PrimitiveSerialDescriptor("seq", PrimitiveKind.LONG))
        element("type", PrimitiveSerialDescriptor("type", PrimitiveKind.STRING))
        element("ts", PrimitiveSerialDescriptor("ts", PrimitiveKind.LONG))
    }

    override fun serialize(encoder: Encoder, value: SessionEvent) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: throw SerializationException("SessionEvent can only be serialized as JSON")
        val out = LinkedHashMap<String, JsonElement>()
        value.raw?.forEach { (k, v) -> out[k] = v }
        out["seq"] = JsonPrimitive(value.seq)
        out["type"] = JsonPrimitive(value.type)
        out["ts"] = JsonPrimitive(value.ts)

        fun put(key: String, v: String?) {
            if (v != null) out[key] = JsonPrimitive(v)
        }
        put("messageId", value.messageId)
        put("role", value.role)
        put("content", value.content)
        put("status", value.status)
        put("clientMessageId", value.clientMessageId)
        put("turnId", value.turnId)
        put("modelId", value.modelId)
        put("toolId", value.toolId)
        put("name", value.name)
        put("title", value.title)
        put("summary", value.summary)
        put("errorCode", value.errorCode)
        if (value.lastMessagePreview != null) {
            out["lastMessagePreview"] = JsonPrimitive(value.lastMessagePreview)
        } else if ("lastMessagePreview" in value.presentFields) {
            out["lastMessagePreview"] = JsonNull
        }
        jsonEncoder.encodeJsonElement(JsonObject(out))
    }

    override fun deserialize(decoder: Decoder): SessionEvent {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw SerializationException("SessionEvent can only be deserialized from JSON")
        val element = jsonDecoder.decodeJsonElement()
        val obj = element as? JsonObject
            ?: throw SerializationException("SessionEvent must be a JSON object")

        fun requiredLong(key: String): Long {
            val p = obj[key] as? JsonPrimitive
                ?: throw SerializationException("SessionEvent.$key is required")
            if (p.isString) throw SerializationException("SessionEvent.$key must be an integer")
            return p.longOrNull ?: throw SerializationException("SessionEvent.$key must be an integer")
        }

        fun requiredString(key: String): String {
            val p = obj[key] as? JsonPrimitive
                ?: throw SerializationException("SessionEvent.$key is required")
            if (!p.isString) throw SerializationException("SessionEvent.$key must be a string")
            return p.content
        }

        fun stringOrNull(key: String): String? {
            val p = obj[key] as? JsonPrimitive ?: return null
            return if (p.isString) p.content else null
        }

        return SessionEvent(
            seq = requiredLong("seq"),
            type = requiredString("type"),
            ts = requiredLong("ts"),
            messageId = stringOrNull("messageId"),
            role = stringOrNull("role"),
            content = stringOrNull("content"),
            status = stringOrNull("status"),
            clientMessageId = stringOrNull("clientMessageId"),
            turnId = stringOrNull("turnId"),
            modelId = stringOrNull("modelId"),
            toolId = stringOrNull("toolId"),
            name = stringOrNull("name"),
            title = stringOrNull("title"),
            summary = stringOrNull("summary"),
            errorCode = stringOrNull("errorCode"),
            lastMessagePreview = stringOrNull("lastMessagePreview"),
            presentFields = obj.keys.toSet(),
            raw = obj,
        )
    }
}
