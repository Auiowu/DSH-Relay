package com.dshrelay.app

import com.dshrelay.app.ui.pairing.PairingViewModel
import com.dshrelay.core.data.PairOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PairingViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    @Test
    fun deviceNameDefaultsToModelOrAndroidAndRemembersLastValue() {
        val fresh = PairingViewModel(FakeRelayRepository(), testDeviceStore(), "Xiaomi 14")
        assertEquals("Xiaomi 14", fresh.state.value.deviceName)
        val blankModel = PairingViewModel(FakeRelayRepository(), testDeviceStore(), "   ")
        assertEquals("Android", blankModel.state.value.deviceName)
        val remembered = PairingViewModel(FakeRelayRepository(), testDeviceStore("我的红米"), "Xiaomi 14")
        assertEquals("我的红米", remembered.state.value.deviceName)
    }

    @Test
    fun blankUriIsRejectedWithoutCallingRepository() = runTest {
        val repo = FakeRelayRepository()
        val vm = PairingViewModel(repo, testDeviceStore(), "Xiaomi 14")
        vm.onUriChange("   ")
        vm.pair()
        advanceUntilIdle()
        assertTrue(repo.pairCalls.isEmpty())
        assertEquals("请先粘贴配对链接", vm.state.value.errorTitle)
        assertFalse(vm.state.value.pairing)
    }

    @Test
    fun successTrimsInputsClearsUriAndPersistsDeviceName() = runTest {
        val repo = FakeRelayRepository().apply { pairOutcome = PairOutcome.Success(testServer()) }
        val store = testDeviceStore()
        val vm = PairingViewModel(repo, store, "Xiaomi 14")
        vm.onUriChange("  dshrelay://pair?code=abc  ")
        vm.onDeviceNameChange("  小明的手机  ")
        vm.pair()
        assertTrue(vm.state.value.pairing)
        advanceUntilIdle()
        assertEquals(listOf("dshrelay://pair?code=abc" to "小明的手机"), repo.pairCalls)
        assertFalse(vm.state.value.pairing)
        assertEquals("", vm.state.value.uri)
        assertNull(vm.state.value.errorTitle)
        assertEquals("小明的手机", store.load())
    }

    @Test
    fun failureKeepsUriAndMapsCodeToFriendlyCopy() = runTest {
        val repo = FakeRelayRepository().apply {
            pairOutcome = PairOutcome.Failure("fingerprint_mismatch", "pin mismatch")
        }
        val vm = PairingViewModel(repo, testDeviceStore(), "Xiaomi 14")
        vm.onUriChange("dshrelay://pair?code=abc")
        vm.pair()
        advanceUntilIdle()
        val state = vm.state.value
        assertFalse(state.pairing)
        assertEquals("dshrelay://pair?code=abc", state.uri)
        assertEquals("证书指纹不匹配", state.errorTitle)
        assertTrue(state.errorDetail.orEmpty().contains("重新生成配对链接"))
    }

    @Test
    fun editingUriClearsPreviousError() = runTest {
        val repo = FakeRelayRepository().apply {
            pairOutcome = PairOutcome.Failure("network", "unreachable")
        }
        val vm = PairingViewModel(repo, testDeviceStore(), "Xiaomi 14")
        vm.onUriChange("dshrelay://pair?code=abc")
        vm.pair()
        advanceUntilIdle()
        assertEquals("无法连接到电脑", vm.state.value.errorTitle)
        vm.onUriChange("dshrelay://pair?code=def")
        assertNull(vm.state.value.errorTitle)
        assertNull(vm.state.value.errorDetail)
    }

    @Test
    fun blankDeviceNameFallsBackToAndroid() = runTest {
        val repo = FakeRelayRepository().apply { pairOutcome = PairOutcome.Success(testServer()) }
        val store = testDeviceStore()
        val vm = PairingViewModel(repo, store, "Xiaomi 14")
        vm.onUriChange("dshrelay://pair?code=abc")
        vm.onDeviceNameChange("   ")
        vm.pair()
        advanceUntilIdle()
        assertEquals("Android", repo.pairCalls.single().second)
        assertEquals("Android", store.load())
    }

    @Test
    fun secondTapWhilePairingIsIgnored() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repo = FakeRelayRepository().apply {
            pairOutcome = PairOutcome.Success(testServer())
            pairGate = gate
        }
        val vm = PairingViewModel(repo, testDeviceStore(), "Xiaomi 14")
        vm.onUriChange("dshrelay://pair?code=abc")
        vm.pair()
        runCurrent()
        assertTrue(vm.state.value.pairing)
        vm.pair()
        runCurrent()
        assertEquals(1, repo.pairCalls.size)
        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.state.value.pairing)
        assertEquals(1, repo.pairCalls.size)
    }

    @Test
    fun clipboardEmptyShowsHint() {
        val vm = PairingViewModel(FakeRelayRepository(), testDeviceStore(), "Xiaomi 14")
        vm.onClipboardEmpty()
        assertEquals("剪贴板里没有配对链接", vm.state.value.errorTitle)
    }

    @Test
    fun repositoryExceptionBecomesFailureNotCrash() = runTest {
        val repo = FakeRelayRepository().apply { pairFailure = IllegalStateException("boom") }
        val vm = PairingViewModel(repo, testDeviceStore(), "Xiaomi 14")
        vm.onUriChange("dshrelay://pair?code=abc")
        vm.pair()
        advanceUntilIdle()
        assertFalse(vm.state.value.pairing)
        assertEquals("配对失败", vm.state.value.errorTitle)
    }
}
