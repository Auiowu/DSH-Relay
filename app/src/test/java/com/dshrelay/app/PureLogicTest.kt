package com.dshrelay.app

import com.dshrelay.app.ui.theme.InMemoryThemePreferenceStore
import com.dshrelay.app.ui.theme.ThemeController
import com.dshrelay.app.ui.theme.ThemeMode
import com.dshrelay.app.ui.theme.resolveDark
import com.dshrelay.app.util.ActionErrors
import com.dshrelay.app.util.ComposerSettings
import com.dshrelay.app.util.ConnectionUi
import com.dshrelay.app.util.MarkdownLite
import com.dshrelay.app.util.MdBlock
import com.dshrelay.app.util.PairingErrors
import com.dshrelay.app.util.SessionUi
import com.dshrelay.app.util.TimeFormat
import com.dshrelay.core.data.ConnectionState
import com.dshrelay.core.data.SessionSettings
import com.dshrelay.core.data.SessionStatus
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PureLogicTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    // ---- TimeFormat --------------------------------------------------------------------------

    @Test
    fun relativeTimeFormatsChineseLabels() {
        val now = millis(2027, 1, 1, 12, 0)
        assertEquals("刚刚", TimeFormat.relative(now, now - 30_000, zone))
        assertEquals("5 分钟前", TimeFormat.relative(now, millis(2027, 1, 1, 11, 55), zone))
        assertEquals("2 小时前", TimeFormat.relative(now, millis(2027, 1, 1, 10, 0), zone))
        assertEquals("昨天", TimeFormat.relative(now, millis(2026, 12, 31, 20, 0), zone))
        assertEquals("3 天前", TimeFormat.relative(now, millis(2026, 12, 29, 12, 0), zone))
        assertEquals("2026 年 12 月 20 日", TimeFormat.relative(now, millis(2026, 12, 20, 12, 0), zone))
        assertEquals("5 月 20 日", TimeFormat.relative(millis(2027, 6, 1, 12, 0), millis(2027, 5, 20, 12, 0), zone))
        assertEquals("刚刚", TimeFormat.relative(now, now + 60_000, zone))
    }

    @Test
    fun timelineDividerLabelsAreDayAware() {
        val now = millis(2027, 1, 1, 20, 0)
        assertEquals("今天 14:06", TimeFormat.dividerLabel(now, millis(2027, 1, 1, 14, 6), zone))
        assertEquals("昨天 14:06", TimeFormat.dividerLabel(now, millis(2026, 12, 31, 14, 6), zone))
        assertEquals("2026 年 12 月 28 日 14:06", TimeFormat.dividerLabel(now, millis(2026, 12, 28, 14, 6), zone))
        assertEquals("2025 年 12 月 28 日 14:06", TimeFormat.dividerLabel(now, millis(2025, 12, 28, 14, 6), zone))
    }

    // ---- Theme preference --------------------------------------------------------------------

    @Test
    fun themeModeParsingAndResolution() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromKey(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromKey("bogus"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromKey("LIGHT"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromKey("DARK"))
        assertTrue(ThemeMode.SYSTEM.resolveDark(true))
        assertFalse(ThemeMode.SYSTEM.resolveDark(false))
        assertTrue(ThemeMode.DARK.resolveDark(false))
        assertFalse(ThemeMode.LIGHT.resolveDark(true))
        assertEquals("跟随系统", ThemeMode.SYSTEM.label)
    }

    @Test
    fun themeControllerPersistsChangesOnly() {
        val store = InMemoryThemePreferenceStore(ThemeMode.LIGHT)
        val controller = ThemeController(store)
        assertEquals(ThemeMode.LIGHT, controller.mode.value)
        controller.setMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, controller.mode.value)
        assertEquals(ThemeMode.DARK, store.load())
        val reloaded = ThemeController(store)
        assertEquals(ThemeMode.DARK, reloaded.mode.value)
        val same = InMemoryThemePreferenceStore(ThemeMode.SYSTEM)
        val c2 = ThemeController(same)
        c2.setMode(ThemeMode.SYSTEM)
        assertEquals(ThemeMode.SYSTEM, same.load())
    }

    // ---- Composer settings -------------------------------------------------------------------

    @Test
    fun modelLabelsComeFromOptionsAndDegradeHonestly() {
        val options = testOptions()
        val flashSettings = SessionSettings(modelId = "flash")
        assertTrue(ComposerSettings.modelsSelectable(options))
        assertEquals("DeepSeek V4.1 Flash", ComposerSettings.modelPillLabel(options, flashSettings))
        assertEquals("DeepSeek V4.1 Flash", ComposerSettings.modelSelectorValue(options, flashSettings))
        assertEquals("flash", ComposerSettings.effectiveModel(options, flashSettings)?.id)
        assertEquals("flash", ComposerSettings.effectiveModel(options, SessionSettings())?.id)
        assertEquals("DeepSeek V4.1", ComposerSettings.effectiveModel(options, SessionSettings(modelId = "pro"))?.label)
        assertEquals("flash", ComposerSettings.effectiveModel(options, SessionSettings(modelId = "unknown"))?.id)

        val noModels = testOptions(modelsSupported = false)
        assertFalse(ComposerSettings.modelsSelectable(noModels))
        assertEquals("模型不可用", ComposerSettings.modelPillLabel(noModels, SessionSettings()))
        assertEquals("不支持", ComposerSettings.modelSelectorValue(noModels, SessionSettings()))
        assertFalse(ComposerSettings.reasoningSelectable(noModels, SessionSettings()))
        assertEquals("不支持", ComposerSettings.reasoningLabel(noModels, SessionSettings()))
    }

    @Test
    fun reasoningResolutionFollowsSelectedModelAndDefaults() {
        val options = testOptions()
        val flash = SessionSettings(modelId = "flash")
        assertTrue(ComposerSettings.reasoningSelectable(options, flash))
        assertEquals("balanced", ComposerSettings.currentReasoningId(options, flash))
        assertEquals("均衡", ComposerSettings.reasoningLabel(options, flash))
        assertEquals("max", ComposerSettings.currentReasoningId(options, flash.copy(reasoning = "max")))
        assertEquals("Max", ComposerSettings.reasoningLabel(options, flash.copy(reasoning = "max")))
        assertEquals("balanced", ComposerSettings.currentReasoningId(options, flash.copy(reasoning = "bogus")))

        val pro = SessionSettings(modelId = "pro")
        assertFalse(ComposerSettings.reasoningSelectable(options, pro))
        assertEquals("不支持", ComposerSettings.reasoningLabel(options, pro))

        val flashModel = options.models.first { it.id == "flash" }
        val proModel = options.models.first { it.id == "pro" }
        assertEquals("max", ComposerSettings.reasoningForModel(flashModel, "max"))
        assertEquals("balanced", ComposerSettings.reasoningForModel(flashModel, "unknown"))
        assertEquals("balanced", ComposerSettings.reasoningForModel(flashModel, null))
        assertNull(ComposerSettings.reasoningForModel(proModel, "max"))
    }

    @Test
    fun teamSettingsFollowCapabilities() {
        val options = testOptions()
        val off = SessionSettings(teamEnabled = false)
        val on = SessionSettings(teamEnabled = true)
        assertEquals("关闭", ComposerSettings.teamSelectorValue(options, off))
        assertEquals("开启", ComposerSettings.teamSelectorValue(options, on))
        assertEquals(1..8, ComposerSettings.teamParallelRange(options))
        assertEquals(4, ComposerSettings.teamParallelValue(options, off))
        assertEquals(6, ComposerSettings.teamParallelValue(options, on.copy(teamMaxParallel = 6)))
        assertEquals(8, ComposerSettings.teamParallelValue(options, on.copy(teamMaxParallel = 99)))
        assertEquals(1, ComposerSettings.teamParallelValue(options, on.copy(teamMaxParallel = 0)))
        assertNull(ComposerSettings.teamUnavailableNote(options))

        val noTeam = testOptions(teamSupported = false)
        assertEquals("不支持", ComposerSettings.teamSelectorValue(noTeam, on))
        assertNull(ComposerSettings.teamParallelRange(noTeam))
        assertNull(ComposerSettings.teamParallelValue(noTeam, on))
        assertTrue(ComposerSettings.teamUnavailableNote(noTeam)!!.contains("不支持"))

        val noLimit = testOptions(teamParallelSupported = false)
        assertNull(ComposerSettings.teamParallelRange(noLimit))
        assertEquals("当前 DSH 版本不支持在手机上设置上限", ComposerSettings.teamUnavailableNote(noLimit))
        assertEquals("关闭", ComposerSettings.teamSelectorValue(noLimit, off))
    }

    // ---- Errors & connection copy ------------------------------------------------------------

    @Test
    fun pairingErrorsMapCodesToChineseCopy() {
        assertEquals("配对链接格式不正确", PairingErrors.friendly("invalid_uri", "bad").title)
        assertEquals("证书指纹不匹配", PairingErrors.friendly("fingerprint_mismatch", "pin").title)
        assertEquals("证书指纹不匹配", PairingErrors.friendly("cert_mismatch", "").title)
        assertEquals("版本不支持", PairingErrors.friendly("unsupported_version", "v2").title)
        assertEquals("无法连接到电脑", PairingErrors.friendly("network_unreachable", "").title)
        assertEquals("无法连接到电脑", PairingErrors.friendly("timeout", "").title)
        val auth = PairingErrors.friendly("pairing_code_invalid", "code expired")
        assertEquals("配对失败", auth.title)
        assertTrue(auth.detail.contains("配对码"))
        val unknown = PairingErrors.friendly("weird", "服务器说不行")
        assertEquals("配对失败", unknown.title)
        assertEquals("服务器说不行", unknown.detail)
        assertTrue(PairingErrors.friendly("weird", "").detail.isNotBlank())
    }

    @Test
    fun actionErrorsKeepDraftAndMentionRetry() {
        val offline = ActionErrors.send("offline", "")
        assertTrue(offline.contains("草稿已保留"))
        val auth = ActionErrors.send("unauthorized", "")
        assertTrue(auth.contains("重新配对"))
        val generic = ActionErrors.send("server_error", "内部错误")
        assertTrue(generic.contains("内部错误"))
        assertTrue(generic.contains("草稿已保留"))
        assertTrue(ActionErrors.action("切换模型", "network_down", "").startsWith("切换模型失败"))
        assertTrue(ActionErrors.action("切换模型", "server_error", "模型不可用").contains("模型不可用"))
        assertTrue(ActionErrors.action("切换模型", "whatever", "").contains("请稍后重试"))
    }

    @Test
    fun connectionStateMapsToHeaderAndBanner() {
        assertTrue(ConnectionUi.isConnected(ConnectionState.Connected("电脑", "0.1.0")))
        assertFalse(ConnectionUi.isConnected(ConnectionState.Reconnecting("电脑", 1)))
        assertEquals("已连接 · 电脑", ConnectionUi.statusLabel(ConnectionState.Connected("电脑", "0.1.0")))
        assertEquals("连接中…", ConnectionUi.statusLabel(ConnectionState.Connecting("电脑")))
        assertEquals("重连中…", ConnectionUi.statusLabel(ConnectionState.Reconnecting("电脑", 2)))
        assertEquals("未连接", ConnectionUi.statusLabel(ConnectionState.Error("boom")))
        assertEquals("未配对", ConnectionUi.statusLabel(ConnectionState.Unpaired))

        assertNull(ConnectionUi.banner(ConnectionState.Connected("电脑", "0.1.0")))
        assertNull(ConnectionUi.banner(ConnectionState.Unpaired))
        val connecting = ConnectionUi.banner(ConnectionState.Connecting(null))!!
        assertEquals("连接中…", connecting.title)
        assertFalse(connecting.canRetry)
        val reconnecting = ConnectionUi.banner(ConnectionState.Reconnecting("电脑", 3))!!
        assertEquals("重连中…", reconnecting.title)
        assertTrue(reconnecting.canRetry)
        val error = ConnectionUi.banner(ConnectionState.Error("无法连接"))!!
        assertEquals("未连接", error.title)
        assertEquals("无法连接", error.detail)
        assertTrue(error.canRetry)
        val errorNoRetry = ConnectionUi.banner(ConnectionState.Error("", canRetry = false))!!
        assertTrue(errorNoRetry.detail!!.isNotBlank())
        assertFalse(errorNoRetry.canRetry)
    }

    @Test
    fun sessionSubtitleCombinesWorkspaceAndStatus() {
        assertEquals("dsh-plugin-relay · 运行中", SessionUi.detailSubtitle("dsh-plugin-relay", SessionStatus.RUNNING, running = true))
        assertEquals("dsh-plugin-relay · 运行中", SessionUi.detailSubtitle("dsh-plugin-relay", SessionStatus.IDLE, running = true))
        assertEquals("文档站 · 等待处理", SessionUi.detailSubtitle("文档站", SessionStatus.AWAITING_ACTION, running = false))
        assertEquals("dsh-plugin-relay", SessionUi.detailSubtitle("dsh-plugin-relay", SessionStatus.IDLE, running = false))
        assertEquals("会话", SessionUi.detailSubtitle(null, SessionStatus.UNKNOWN, running = false))
        assertEquals("运行中", SessionUi.statusLabel(SessionStatus.RUNNING))
        assertNull(SessionUi.statusLabel(SessionStatus.IDLE))
        assertTrue(SessionUi.isRunning(SessionStatus.RUNNING))
    }

    // ---- Markdown-lite -----------------------------------------------------------------------

    @Test
    fun markdownLiteParsesBlocksAndKeepsLineBreaks() {
        val source = "# 标题\n正文第一行\n第二行\n\n- 项目一\n- **粗体** 和 `code`\n```\nval x = 1\nval y = 2\n```\n结尾"
        val blocks = MarkdownLite.parse(source)
        assertEquals(6, blocks.size)
        assertEquals(MdBlock.Heading("标题"), blocks[0])
        assertEquals(MdBlock.Paragraph("正文第一行\n第二行"), blocks[1])
        assertEquals(MdBlock.Bullet("项目一"), blocks[2])
        assertEquals(MdBlock.Bullet("**粗体** 和 `code`"), blocks[3])
        assertEquals(MdBlock.Code("val x = 1\nval y = 2"), blocks[4])
        assertEquals(MdBlock.Paragraph("结尾"), blocks[5])
        assertTrue(MarkdownLite.parse("").isEmpty())
        assertTrue(MarkdownLite.parse("   \n  ").isEmpty())
        assertEquals(listOf(MdBlock.Code("unterminated")), MarkdownLite.parse("```\nunterminated"))
    }

    @Test
    fun markdownLiteParsesInlineBoldAndCode() {
        val runs = MarkdownLite.parseInline("a **b** `c` d")
        assertEquals(listOf("a ", "b", " ", "c", " d"), runs.map { it.text })
        assertEquals(listOf(false, true, false, false, false), runs.map { it.bold })
        assertEquals(listOf(false, false, false, true, false), runs.map { it.code })
        val untouched = MarkdownLite.parseInline("**unclosed and `unclosed")
        assertTrue(untouched.all { !it.bold && !it.code })
        assertEquals("**unclosed and `unclosed", untouched.joinToString("") { it.text })
        val only = MarkdownLite.parseInline("")
        assertEquals(1, only.size)
        assertEquals("", only[0].text)
    }
}
