package com.dshrelay.protocol

/** Wire constants shared by the REST and WebSocket clients. */
object ProtocolConstants {
    const val PROTOCOL_VERSION: Int = 1
    const val HEADER_PROTOCOL: String = "X-DSH-Relay-Protocol"
    const val HEADER_AUTHORIZATION: String = "Authorization"
    const val BEARER_PREFIX: String = "Bearer "
    const val CONTENT_TYPE_JSON: String = "application/json; charset=utf-8"
    const val DEFAULT_PORT: Int = 48765
    const val WS_PATH: String = "/v1/ws"
    const val CLIENT_MESSAGE_ID_REGEX: String = "^[A-Za-z0-9._-]{8,64}$"
    const val MAX_TEXT_CODE_POINTS: Int = 16384
    const val MAX_REST_BODY_BYTES: Int = 128 * 1024
    const val MAX_WS_FRAME_BYTES: Int = 2 * 1024 * 1024
    const val MAX_SUBSCRIPTIONS_PER_CONNECTION: Int = 16
    const val HEARTBEAT_PING_INTERVAL_MS: Long = 20_000L
    const val HEARTBEAT_PONG_TIMEOUT_MS: Long = 10_000L
    const val RECONNECT_BASE_DELAY_MS: Long = 1_000L
    const val RECONNECT_MAX_DELAY_MS: Long = 30_000L
    const val CLIENT_APP_VERSION: String = "0.1.0"
    const val CLIENT_PLATFORM: String = "android"
    const val CLIENT_NAME: String = "DSH Relay Android"
}

/** Error codes defined by protocol v1 (unknown codes must be tolerated by clients). */
object DshErrorCodes {
    const val INVALID_REQUEST = "invalid_request"
    const val UNAUTHORIZED = "unauthorized"
    const val FORBIDDEN = "forbidden"
    const val NOT_FOUND = "not_found"
    const val METHOD_NOT_ALLOWED = "method_not_allowed"
    const val UNSUPPORTED_MEDIA_TYPE = "unsupported_media_type"
    const val VERSION_UNSUPPORTED = "version_unsupported"
    const val PAIRING_FAILED = "pairing_failed"
    const val PAIRING_EXPIRED = "pairing_expired"
    const val RATE_LIMITED = "rate_limited"
    const val CONFLICT = "conflict"
    const val NOT_SUPPORTED = "not_supported"
    const val PAYLOAD_TOO_LARGE = "payload_too_large"
    const val INTERNAL = "internal"
}

object WsCloseCodes {
    const val NORMAL = 1000
    const val GOING_AWAY = 1001
    const val PROTOCOL_ERROR = 1008
    const val MESSAGE_TOO_BIG = 1009
    const val INTERNAL_ERROR = 1011
    const val UNAUTHORIZED = 4401
    const val DEVICE_REVOKED = 4403
    const val SESSION_NOT_FOUND = 4404
    const val HEARTBEAT_TIMEOUT = 4408
    const val VERSION_UNSUPPORTED = 4426
    const val RATE_LIMITED = 4429
}

/** How the client should react to a WebSocket close code (protocol v1 §7.3). */
enum class WsCloseDisposition {
    RECONNECT,
    CLEAR_CREDENTIALS,
    UPGRADE_REQUIRED,
    REFRESH_AND_RECONNECT,
}

fun wsCloseDisposition(code: Int): WsCloseDisposition = when (code) {
    WsCloseCodes.UNAUTHORIZED, WsCloseCodes.DEVICE_REVOKED -> WsCloseDisposition.CLEAR_CREDENTIALS
    WsCloseCodes.VERSION_UNSUPPORTED -> WsCloseDisposition.UPGRADE_REQUIRED
    WsCloseCodes.SESSION_NOT_FOUND -> WsCloseDisposition.REFRESH_AND_RECONNECT
    else -> WsCloseDisposition.RECONNECT
}
