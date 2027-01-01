package com.dshrelay.app.util

import com.dshrelay.core.data.ConnectionState
import com.dshrelay.core.data.SessionStatus

enum class BannerTone { LOADING, ERROR }

data class ConnectionBanner(val title: String, val detail: String?, val tone: BannerTone, val canRetry: Boolean)

/** Pure mappings from the repository connection state to header/banner copy. */
object ConnectionUi {
    fun isConnected(connection: ConnectionState): Boolean = connection is ConnectionState.Connected

    fun statusLabel(connection: ConnectionState): String = when (connection) {
        is ConnectionState.Connected -> "已连接 · ${connection.serverName}"
        is ConnectionState.Connecting -> "连接中…"
        is ConnectionState.Reconnecting -> "重连中…"
        is ConnectionState.Error -> "未连接"
        ConnectionState.Unpaired -> "未配对"
    }

    fun shortStatus(connection: ConnectionState): String = when (connection) {
        is ConnectionState.Connected -> "已连接"
        is ConnectionState.Connecting -> "连接中…"
        is ConnectionState.Reconnecting -> "重连中…"
        is ConnectionState.Error -> "未连接"
        ConnectionState.Unpaired -> "未配对"
    }

    fun banner(connection: ConnectionState): ConnectionBanner? = when (connection) {
        is ConnectionState.Connected, ConnectionState.Unpaired -> null
        is ConnectionState.Connecting -> ConnectionBanner("连接中…", null, BannerTone.LOADING, canRetry = false)
        is ConnectionState.Reconnecting -> ConnectionBanner(
            title = "重连中…",
            detail = "连接已断开，正在尝试重新连接。",
            tone = BannerTone.LOADING,
            canRetry = true,
        )
        is ConnectionState.Error -> ConnectionBanner(
            title = "未连接",
            detail = connection.message.ifBlank { "无法连接到远程电脑，请检查网络后重试。" },
            tone = BannerTone.ERROR,
            canRetry = connection.canRetry,
        )
    }
}

object SessionUi {
    fun statusLabel(status: SessionStatus): String? = when (status) {
        SessionStatus.RUNNING -> "运行中"
        SessionStatus.AWAITING_ACTION -> "等待处理"
        SessionStatus.ERROR -> "出错"
        SessionStatus.IDLE, SessionStatus.UNKNOWN -> null
    }

    fun isRunning(status: SessionStatus): Boolean = status == SessionStatus.RUNNING

    /** "workspace · 运行中" style subtitle for the detail top bar. */
    fun detailSubtitle(workspaceName: String?, status: SessionStatus, running: Boolean): String {
        val stateText = when {
            running -> "运行中"
            else -> statusLabel(status)
        }
        return listOfNotNull(workspaceName?.takeIf { it.isNotBlank() }, stateText).joinToString(" · ").ifBlank { "会话" }
    }
}
