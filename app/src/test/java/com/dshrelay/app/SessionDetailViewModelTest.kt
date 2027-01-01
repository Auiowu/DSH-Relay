package com.dshrelay.app

import com.dshrelay.app.ui.detail.ComposerOverlay
import com.dshrelay.app.ui.detail.SessionDetailViewModel
import com.dshrelay.core.data.ActionResult
import com.dshrelay.core.data.ConnectionState
import com.dshrelay.core.data.SendOutcome
import com.dshrelay.core.data.SessionDetail
import com.dshrelay.core.data.SessionSettings
import com.dshrelay.core.data.TimelineItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionDetailViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private class Fixture(
        val repo: FakeRelayRepository,
        val flow: MutableStateFlow<SessionDetail>,
    )

    private fun fixture(
        settings: SessionSettings = SessionSettings(),
        options: com.dshrelay.core.data.RelayOptions = testOptions(),
        start: SessionDetail? = null,
    ): Fixture {
        val repo = FakeRelayRepository()
        repo.options.value = options
        repo.connection.value = ConnectionState.Connected("我的电脑", "0.1.0")
        val flow = repo.detail("s1")
        flow.value = start ?: testDetail(settings = settings)
        return Fixture(repo, flow)
    }

    private fun TestScope.newVm(repo: FakeRelayRepository): SessionDetailViewModel {
        val vm = SessionDetailViewModel(repo, "s1")
        advanceUntilIdle()
        return vm
    }

    @Test
    fun timelineAndStreamingUpdatesAreCollected() = runTest {
        val repo = FakeRelayRepository().apply {
            options.value = testOptions()
            connection.value = ConnectionState.Connected("我的电脑", "0.1.0")
        }
        val flow = repo.detail("s1")
        flow.value = testDetail(items = listOf(user(), assistant(content = "正在", streaming = true)))
        val vm = newVm(repo)
        assertEquals(2, vm.detail.value.items.size)
        assertEquals(1, repo.observeCalls)

        flow.value = flow.value.copy(items = listOf(user(), assistant(content = "正在处理文档", streaming = true)))
        advanceUntilIdle()
        val streamed = vm.detail.value.items.last() as TimelineItem.AssistantMessage
        assertEquals("正在处理文档", streamed.content)
        assertTrue(streamed.streaming)

        flow.value = flow.value.copy(items = listOf(user(), assistant(content = "正在处理文档，稍候。", streaming = false)))
        advanceUntilIdle()
        assertFalse((vm.detail.value.items.last() as TimelineItem.AssistantMessage).streaming)
    }

    @Test
    fun sendSuccessClearsDraftAndCallsRepository() = runTest {
        val f = fixture()
        val vm = newVm(f.repo)
        vm.expand()
        vm.onDraftChange("  帮我看下  ")
        vm.send()
        advanceUntilIdle()
        assertEquals(listOf("s1" to "帮我看下"), f.repo.sentMessages)
        assertEquals("", vm.draft.value)
        assertFalse(vm.sending.value)
        assertNull(vm.message.value)
    }

    @Test
    fun sendFailureKeepsDraftAndShowsMessage() = runTest {
        val f = fixture()
        f.repo.sendOutcome = SendOutcome.Failure("network", "连接中断")
        val vm = newVm(f.repo)
        vm.onDraftChange("hello")
        vm.send()
        advanceUntilIdle()
        assertEquals("hello", vm.draft.value)
        assertEquals(1, f.repo.sentMessages.size)
        assertFalse(vm.sending.value)
        val message = vm.message.value
        assertNotNull(message)
        assertTrue(message!!.text.contains("草稿已保留"))
    }

    @Test
    fun sendWhenDisconnectedKeepsDraftAndDoesNotCallRepository() = runTest {
        val f = fixture()
        f.repo.connection.value = ConnectionState.Reconnecting("我的电脑", 2)
        val vm = newVm(f.repo)
        vm.onDraftChange("离线时的草稿")
        vm.send()
        advanceUntilIdle()
        assertTrue(f.repo.sentMessages.isEmpty())
        assertEquals("离线时的草稿", vm.draft.value)
        assertNotNull(vm.message.value)
    }

    @Test
    fun sendIgnoresBlankDraftAndDuplicateTaps() = runTest {
        val f = fixture()
        val vm = newVm(f.repo)
        vm.onDraftChange("   ")
        vm.send()
        advanceUntilIdle()
        assertTrue(f.repo.sentMessages.isEmpty())

        val gate = CompletableDeferred<Unit>()
        f.repo.sendGate = gate
        vm.onDraftChange("hi")
        vm.send()
        runCurrent()
        assertTrue(vm.sending.value)
        vm.send()
        runCurrent()
        assertEquals(1, f.repo.sentMessages.size)
        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.sending.value)
        assertEquals("", vm.draft.value)
    }

    @Test
    fun sendKeepsNewDraftTypedWhilePreviousWasInFlight() = runTest {
        val f = fixture()
        val gate = CompletableDeferred<Unit>()
        f.repo.sendGate = gate
        val vm = newVm(f.repo)
        vm.onDraftChange("第一条")
        vm.send()
        runCurrent()
        vm.onDraftChange("第二条草稿")
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("第二条草稿", vm.draft.value)
    }

    @Test
    fun cancelTurnCallsRepositoryAndSurfacesFailure() = runTest {
        val f = fixture()
        val vm = newVm(f.repo)
        vm.cancelTurn()
        advanceUntilIdle()
        assertEquals(1, f.repo.cancelCalls)
        assertFalse(vm.cancelling.value)
        assertNull(vm.message.value)

        f.repo.cancelResult = ActionResult.Failure("timeout", "超时")
        vm.cancelTurn()
        advanceUntilIdle()
        assertEquals(2, f.repo.cancelCalls)
        assertFalse(vm.cancelling.value)
        assertTrue(vm.message.value!!.text.contains("停止任务失败"))
    }

    @Test
    fun loadOlderCallsRepositoryAndSurfacesFailure() = runTest {
        val f = fixture()
        val vm = newVm(f.repo)
        f.repo.loadOlderResult = true
        vm.loadOlder()
        advanceUntilIdle()
        assertEquals(1, f.repo.loadOlderCalls)
        assertFalse(vm.loadingOlder.value)
        assertNull(vm.message.value)

        f.repo.loadOlderFailure = RuntimeException("page failed")
        vm.loadOlder()
        advanceUntilIdle()
        assertEquals(2, f.repo.loadOlderCalls)
        assertTrue(vm.message.value!!.text.contains("加载更早"))
        assertFalse(vm.loadingOlder.value)
    }

    @Test
    fun composerExpansionAndOverlayTransitions() = runTest {
        val f = fixture()
        val vm = newVm(f.repo)
        assertFalse(vm.expanded.value)
        vm.expand()
        assertTrue(vm.expanded.value)
        vm.openSelector()
        assertEquals(ComposerOverlay.SELECTOR, vm.overlay.value)
        vm.openModels()
        assertEquals(ComposerOverlay.MODELS, vm.overlay.value)
        vm.closeOverlay()
        assertEquals(ComposerOverlay.NONE, vm.overlay.value)
        vm.openReasoning()
        assertEquals(ComposerOverlay.REASONING, vm.overlay.value)
        vm.openTeam()
        assertEquals(ComposerOverlay.TEAM, vm.overlay.value)
        vm.onDraftChange("保留草稿")
        vm.collapse()
        assertFalse(vm.expanded.value)
        assertEquals(ComposerOverlay.NONE, vm.overlay.value)
        assertEquals("保留草稿", vm.draft.value)
    }

    @Test
    fun unsupportedCapabilitiesAreDisabledHonestly() = runTest {
        val f = fixture(
            options = testOptions(modelsSupported = false, teamSupported = false),
            start = testDetail(settings = SessionSettings()),
        )
        val vm = newVm(f.repo)
        vm.openModels()
        assertEquals(ComposerOverlay.NONE, vm.overlay.value)
        assertTrue(vm.message.value!!.text.contains("不支持"))
        vm.dismissMessage()
        vm.openReasoning()
        assertEquals(ComposerOverlay.NONE, vm.overlay.value)
        assertTrue(vm.message.value!!.text.contains("不支持"))
        vm.dismissMessage()
        vm.openTeam()
        assertEquals(ComposerOverlay.NONE, vm.overlay.value)
        assertTrue(vm.message.value!!.text.contains("不支持"))

        vm.setTeamEnabled(true)
        advanceUntilIdle()
        vm.setTeamParallel(5)
        advanceUntilIdle()
        vm.selectModel(testOptions().models[0])
        advanceUntilIdle()
        assertTrue(f.repo.teamEnabledCalls.isEmpty())
        assertTrue(f.repo.teamParallelCalls.isEmpty())
        assertTrue(f.repo.modelCalls.isEmpty())
    }

    @Test
    fun selectModelAppliesOptimisticallyThenWaitsForRepositoryAndClosesSheet() = runTest {
        val f = fixture(settings = SessionSettings(modelId = "flash", reasoning = "balanced"))
        val vm = newVm(f.repo)
        assertEquals("flash", vm.settings.value.modelId)
        val gate = CompletableDeferred<Unit>()
        f.repo.selectModelGate = gate
        vm.expand()
        vm.openSelector()
        vm.openModels()
        assertEquals(ComposerOverlay.MODELS, vm.overlay.value)

        val pro = f.repo.options.value.models.first { it.id == "pro" }
        vm.selectModel(pro)
        runCurrent()
        assertEquals(ComposerOverlay.NONE, vm.overlay.value)
        assertTrue(vm.expanded.value)
        assertEquals(listOf(Triple("s1", "pro", null)), f.repo.modelCalls)
        assertEquals("pro", vm.settings.value.modelId)
        assertNull(vm.settings.value.reasoning)
        assertTrue(vm.updatingSettings.value)

        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.updatingSettings.value)
        f.flow.value = f.flow.value.copy(settings = SessionSettings(modelId = "pro", reasoning = null))
        advanceUntilIdle()
        assertNull(vm.settingsOverride.value)
        assertEquals("pro", vm.settings.value.modelId)
    }

    @Test
    fun selectModelFailureRollsBackAndShowsMessage() = runTest {
        val f = fixture(settings = SessionSettings(modelId = "flash", reasoning = "balanced"))
        f.repo.selectModelResult = ActionResult.Failure("unsupported_model", "模型不可用")
        val vm = newVm(f.repo)
        val pro = f.repo.options.value.models.first { it.id == "pro" }
        vm.selectModel(pro)
        advanceUntilIdle()
        assertNull(vm.settingsOverride.value)
        assertEquals("flash", vm.settings.value.modelId)
        assertEquals("balanced", vm.settings.value.reasoning)
        assertTrue(vm.message.value!!.text.contains("切换模型失败"))
    }

    @Test
    fun selectReasoningUpdatesSettingsAndRollsBackOnFailure() = runTest {
        val f = fixture(settings = SessionSettings(modelId = "flash", reasoning = "balanced"))
        val vm = newVm(f.repo)
        vm.expand()
        vm.openSelector()
        vm.openReasoning()
        assertEquals(ComposerOverlay.REASONING, vm.overlay.value)
        vm.selectReasoning("max")
        advanceUntilIdle()
        assertEquals(ComposerOverlay.NONE, vm.overlay.value)
        assertEquals(listOf("s1" to "max"), f.repo.reasoningCalls)
        assertEquals("max", vm.settings.value.reasoning)
        f.flow.value = f.flow.value.copy(settings = SessionSettings(modelId = "flash", reasoning = "max"))
        advanceUntilIdle()
        assertNull(vm.settingsOverride.value)

        f.repo.selectReasoningResult = ActionResult.Failure("nope", "不支持该档位")
        vm.selectReasoning("fast")
        advanceUntilIdle()
        assertEquals("max", vm.settings.value.reasoning)
        assertNull(vm.settingsOverride.value)
        assertTrue(vm.message.value!!.text.contains("切换推理等级失败"))
    }

    @Test
    fun teamToggleAndParallelLimitUpdateSettings() = runTest {
        val f = fixture(settings = SessionSettings(teamEnabled = false))
        val vm = newVm(f.repo)
        vm.openTeam()
        assertEquals(ComposerOverlay.TEAM, vm.overlay.value)
        vm.setTeamEnabled(true)
        advanceUntilIdle()
        assertEquals(listOf("s1" to true), f.repo.teamEnabledCalls)
        assertTrue(vm.settings.value.teamEnabled)

        vm.setTeamParallel(5)
        advanceUntilIdle()
        assertEquals(listOf("s1" to 5), f.repo.teamParallelCalls)
        assertEquals(5, vm.settings.value.teamMaxParallel)

        f.flow.value = f.flow.value.copy(settings = SessionSettings(teamEnabled = true, teamMaxParallel = 5))
        advanceUntilIdle()
        assertNull(vm.settingsOverride.value)

        vm.setTeamParallel(99)
        advanceUntilIdle()
        assertEquals(listOf("s1" to 5, "s1" to 8), f.repo.teamParallelCalls)
        assertEquals(8, vm.settings.value.teamMaxParallel)
    }

    @Test
    fun teamParallelIsIgnoredWhenTeamDisabledOrCapabilityMissing() = runTest {
        val disabled = fixture(settings = SessionSettings(teamEnabled = false))
        val vm = newVm(disabled.repo)
        vm.setTeamParallel(5)
        advanceUntilIdle()
        assertTrue(disabled.repo.teamParallelCalls.isEmpty())

        val noLimit = fixture(
            options = testOptions(teamParallelSupported = false),
            settings = SessionSettings(teamEnabled = true),
        )
        val vm2 = newVm(noLimit.repo)
        vm2.openTeam()
        assertEquals(ComposerOverlay.TEAM, vm2.overlay.value)
        vm2.setTeamParallel(3)
        advanceUntilIdle()
        assertTrue(noLimit.repo.teamParallelCalls.isEmpty())
        assertTrue(vm2.message.value!!.text.contains("不支持在手机上设置并行上限"))
    }

    @Test
    fun teamFailureRollsBackAndShowsMessage() = runTest {
        val f = fixture(settings = SessionSettings(teamEnabled = false))
        f.repo.teamEnabledResult = ActionResult.Failure("forbidden", "没有权限")
        f.repo.teamParallelResult = ActionResult.Failure("forbidden", "没有权限")
        val vm = newVm(f.repo)
        vm.setTeamEnabled(true)
        advanceUntilIdle()
        assertFalse(vm.settings.value.teamEnabled)
        assertNull(vm.settingsOverride.value)
        assertTrue(vm.message.value!!.text.contains("更新团队协作失败"))

        vm.dismissMessage()
        vm.setTeamEnabled(true)
        advanceUntilIdle()
        // Simulate accepted enable so the stepper is reachable.
        f.flow.value = f.flow.value.copy(settings = SessionSettings(teamEnabled = true))
        advanceUntilIdle()
        vm.dismissMessage()
        vm.setTeamParallel(6)
        advanceUntilIdle()
        assertNull(vm.settingsOverride.value)
        assertNull(vm.settings.value.teamMaxParallel)
        assertTrue(vm.message.value!!.text.contains("更新并行上限失败"))
    }

    @Test
    fun retryLoadRestartsObservationAfterError() = runTest {
        val repo = FakeRelayRepository().apply {
            options.value = testOptions()
            connection.value = ConnectionState.Connected("我的电脑", "0.1.0")
            observeFailure = RuntimeException("snapshot failed")
        }
        val vm = newVm(repo)
        assertEquals("snapshot failed", vm.detail.value.error)
        assertFalse(vm.detail.value.loading)
        assertEquals(1, repo.observeCalls)

        repo.observeFailure = null
        val flow = repo.detail("s1")
        flow.value = testDetail(items = listOf(user()))
        vm.retryLoad()
        advanceUntilIdle()
        assertEquals(2, repo.observeCalls)
        assertNull(vm.detail.value.error)
        assertEquals(1, vm.detail.value.items.size)
    }

    @Test
    fun toolCardsToggleAndMessagesDismiss() = runTest {
        val f = fixture()
        val vm = newVm(f.repo)
        vm.toggleTool("t1")
        assertEquals(setOf("t1"), vm.expandedTools.value)
        vm.toggleTool("t2")
        assertEquals(setOf("t1", "t2"), vm.expandedTools.value)
        vm.toggleTool("t1")
        assertEquals(setOf("t2"), vm.expandedTools.value)

        vm.showMessage("提示")
        assertEquals("提示", vm.message.value?.text)
        vm.dismissMessage()
        assertNull(vm.message.value)
    }
}
