package com.dshrelay.app.util

/**
 * Help copy shown on the pairing screen. Kept in one place so it stays in sync with the
 * plugin's pairing flow (the local-control endpoint requires a loopback request with the
 * local-control secret header; opening it in a browser is rejected with 403).
 */
object PairingCopy {
    const val INTRO: String = "在电脑上完成 Relay 插件的配对准备，然后把配对链接粘贴到这里。"

    const val HELP_TITLE: String = "如何获取配对链接"

    const val HELP_STEP_1: String = "1. 在电脑上启动 DSH，并确认 Relay 插件已启用。"

    const val HELP_STEP_2: String =
        "2. 按插件 README 与 docs/PLUGIN_DEV.md §5 的说明获取配对链接：在本机带上 local-control 口令（X-DSH-Relay-Local-Token 请求头）请求回环接口，不要只在浏览器直接打开地址。"

    const val HELP_STEP_3: String = "3. 让手机与电脑连接同一局域网，把链接粘贴到上方。"

    /** Plain-text reference to the plugin documentation; not rendered as a clickable link. */
    const val HELP_DOC_URL: String = "https://github.com/Auiowu/dsh-plugin-relay/blob/main/docs/PLUGIN_DEV.md"

    const val HELP_TIP: String = "配对链接包含一次性配对码，请勿分享给他人。"
}
