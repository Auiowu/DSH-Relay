package com.dshrelay.app.util

data class FriendlyError(val title: String, val detail: String)

/** Maps repository pair error codes to calm, honest Chinese copy without leaking stack traces. */
object PairingErrors {
    fun friendly(code: String, message: String): FriendlyError {
        val key = code.lowercase()
        fun has(vararg needles: String): Boolean = needles.any { it in key }
        return when {
            has("uri", "parse", "format", "scheme", "malformed", "invalid_link", "invalid_request") -> FriendlyError(
                title = "配对链接格式不正确",
                detail = "请确认复制的是以 dshrelay:// 开头的完整配对链接，然后重试。",
            )
            has("finger", "pin", "cert", "tls", "ssl") -> FriendlyError(
                title = "证书指纹不匹配",
                detail = "电脑端证书与配对链接不一致，已停止连接。请在电脑上重新生成配对链接后再试。",
            )
            has("version", "unsupported", "compat", "protocol_mismatch") -> FriendlyError(
                title = "版本不支持",
                detail = "手机端与电脑端的 Relay 协议版本不一致。请升级电脑端 DSH 或本应用后重试。",
            )
            has("timeout", "network", "unreach", "connect", "offline", "socket", "host", "dns", "io_error", "ioexception") -> FriendlyError(
                title = "无法连接到电脑",
                detail = "请确认手机与电脑在同一局域网，电脑已开机且 DSH 正在运行，然后重试。",
            )
            has("code", "expire", "used", "auth", "credential", "token", "denied", "unauthor", "pair") -> FriendlyError(
                title = "配对失败",
                detail = "配对码无效、已过期或已被使用。请在电脑上重新生成配对链接后再试。",
            )
            else -> FriendlyError(
                title = "配对失败",
                detail = message.ifBlank { "请稍后重试；如果仍然失败，请在电脑上重新生成配对链接。" },
            )
        }
    }
}

object ActionErrors {
    fun send(code: String, message: String): String {
        val key = code.lowercase()
        return when {
            "offline" in key || "network" in key || "timeout" in key || "unreach" in key || "connect" in key ->
                "当前未连接，消息没有发出，草稿已保留。检查连接后重试。"
            "auth" in key || "token" in key || "unauthor" in key || "401" in key || "403" in key ->
                "配对已失效，消息没有发出，草稿已保留。请重新配对后再试。"
            else -> "消息没有发出，草稿已保留。" + (message.takeIf { it.isNotBlank() }?.let { "（$it）" } ?: "请检查连接后重试。")
        }
    }

    fun action(actionLabel: String, code: String, message: String): String {
        val key = code.lowercase()
        return when {
            "offline" in key || "network" in key || "timeout" in key || "unreach" in key ->
                "${actionLabel}失败：当前连接不可用，请检查网络后重试。"
            "auth" in key || "token" in key || "unauthor" in key ->
                "${actionLabel}失败：配对已失效，请重新配对。"
            message.isNotBlank() -> "${actionLabel}失败：$message"
            else -> "${actionLabel}失败，请稍后重试。"
        }
    }
}
