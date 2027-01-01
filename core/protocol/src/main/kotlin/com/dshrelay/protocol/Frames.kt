@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.dshrelay.protocol

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ClientInfo(
    val name: String? = null,
    val version: String? = null,
)

/** Frames sent by the client. Serialized with the JSON discriminator "type". */
@Serializable
sealed interface ClientFrame

@Serializable
@SerialName("hello")
data class HelloFrame(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION,
    val client: ClientInfo? = null,
) : ClientFrame

@Serializable
@SerialName("subscribe")
data class SubscribeFrame(
    val sessionId: String,
    val afterSeq: Long? = null,
) : ClientFrame

@Serializable
@SerialName("unsubscribe")
data class UnsubscribeFrame(
    val sessionId: String,
) : ClientFrame

@Serializable
@SerialName("ping")
data class PingFrame(
    val id: String? = null,
) : ClientFrame

/**
 * A frame received from the server. The model is tolerant: unknown frame types and unknown fields
 * parse without error and are ignored by the data layer. Missing fields for a given type are left
 * null and validated by the consumer.
 */
@Serializable
data class ServerFrame(
    val type: String,
    val sessionId: String? = null,
    val afterSeq: Long? = null,
    val latestSeq: Long? = null,
    val event: SessionEvent? = null,
    val turnId: String? = null,
    val messageId: String? = null,
    val delta: String? = null,
    val reason: String? = null,
    val id: String? = null,
    val serverTime: Long? = null,
    val error: ErrorDetail? = null,
    val requestType: String? = null,
)
