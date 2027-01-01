package com.dshrelay.app

import androidx.lifecycle.viewmodel.viewModelFactory
import com.dshrelay.app.ui.theme.InMemoryThemePreferenceStore
import com.dshrelay.app.ui.theme.ThemeMode
import com.dshrelay.core.data.ConnectionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    @Test
    fun restoreBringsUpPairedSessionAndCompletesBootstrap() = runTest {
        val repo = FakeRelayRepository().apply {
            server.value = testServer()
            connection.value = ConnectionState.Connected("我的电脑", "0.1.0")
        }
        val vm = AppViewModel(repo, InMemoryThemePreferenceStore(ThemeMode.SYSTEM))
        assertFalse(vm.bootstrapped.value)
        advanceUntilIdle()
        assertEquals(1, repo.restoreCalls)
        assertTrue(vm.bootstrapped.value)
        assertEquals("我的电脑", vm.server.value?.name)
        assertEquals(ConnectionState.Connected("我的电脑", "0.1.0"), vm.connection.value)
    }

    @Test
    fun unpairedDeviceBootstrapsToPairing() = runTest {
        val repo = FakeRelayRepository()
        val vm = AppViewModel(repo, InMemoryThemePreferenceStore())
        advanceUntilIdle()
        assertTrue(vm.bootstrapped.value)
        assertNull(vm.server.value)
        assertEquals(ConnectionState.Unpaired, vm.connection.value)
    }

    @Test
    fun themePreferenceIsPersistedAndReloaded() = runTest {
        val store = InMemoryThemePreferenceStore(ThemeMode.SYSTEM)
        val vm = AppViewModel(FakeRelayRepository(), store)
        advanceUntilIdle()
        assertEquals(ThemeMode.SYSTEM, vm.themeMode.value)
        vm.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, vm.themeMode.value)
        assertEquals(ThemeMode.DARK, store.load())
        val reloaded = AppViewModel(FakeRelayRepository(), store)
        assertEquals(ThemeMode.DARK, reloaded.themeMode.value)
        advanceUntilIdle()
    }

    @Test
    fun retryConnectionCallsRepositoryAndResetsFlag() = runTest {
        val repo = FakeRelayRepository()
        val vm = AppViewModel(repo, InMemoryThemePreferenceStore())
        advanceUntilIdle()
        vm.retryConnection()
        advanceUntilIdle()
        assertEquals(1, repo.reconnectCalls)
        assertFalse(vm.reconnecting.value)
    }

    @Test
    fun revokeClearsNavigationAndShowsPairingNotice() = runTest {
        val repo = FakeRelayRepository().apply {
            server.value = testServer()
            connection.value = ConnectionState.Connected("我的电脑", "0.1.0")
        }
        val vm = AppViewModel(repo, InMemoryThemePreferenceStore())
        advanceUntilIdle()
        vm.selectTab(MainTab.PROJECTS)
        vm.openSession("s1")
        vm.revokeAndForget()
        advanceUntilIdle()
        assertEquals(1, repo.revokeCalls)
        assertNull(vm.server.value)
        assertNull(vm.selectedSessionId.value)
        assertEquals(MainTab.TASKS, vm.selectedTab.value)
        assertNotNull(vm.pairingNotice.value)
        assertFalse(vm.revoking.value)
        vm.dismissPairingNotice()
        assertNull(vm.pairingNotice.value)
    }

    @Test
    fun revokeFailureStillFinishesAndNotifies() = runTest {
        val repo = FakeRelayRepository().apply {
            server.value = testServer()
            revokeFailure = RuntimeException("network down")
        }
        val vm = AppViewModel(repo, InMemoryThemePreferenceStore())
        advanceUntilIdle()
        vm.revokeAndForget()
        advanceUntilIdle()
        assertEquals(1, repo.revokeCalls)
        assertFalse(vm.revoking.value)
        assertNotNull(vm.pairingNotice.value)
    }

    @Test
    fun navigationBetweenTabsAndSession() = runTest {
        val repo = FakeRelayRepository()
        val vm = AppViewModel(repo, InMemoryThemePreferenceStore())
        advanceUntilIdle()
        assertEquals(MainTab.TASKS, vm.selectedTab.value)
        vm.selectTab(MainTab.PROJECTS)
        vm.selectTab(MainTab.ME)
        assertEquals(MainTab.ME, vm.selectedTab.value)
        vm.openSession("abc")
        assertEquals("abc", vm.selectedSessionId.value)
        vm.openSession("  ")
        assertEquals("abc", vm.selectedSessionId.value)
        vm.closeSession()
        assertNull(vm.selectedSessionId.value)
        assertEquals(MainTab.ME, vm.selectedTab.value)
    }
}
