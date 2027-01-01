package com.dshrelay.app

import com.dshrelay.app.ui.home.HomeViewModel
import com.dshrelay.core.data.Workspace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class HomeViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    @Test
    fun sessionsAreSortedNewestFirstAndWorkspacesExposed() = runTest {
        val repo = FakeRelayRepository().apply {
            sessions.value = listOf(
                testSession(id = "old", updatedAt = 100L),
                testSession(id = "new", updatedAt = 300L),
                testSession(id = "mid", updatedAt = 200L),
            )
            workspaces.value = listOf(Workspace("w1", "dsh-plugin-relay"), Workspace("w2", "文档站"))
        }
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        assertEquals(listOf("new", "mid", "old"), vm.sessions.value.map { it.id })
        assertEquals(listOf("dsh-plugin-relay", "文档站"), vm.workspaces.value.map { it.name })
    }

    @Test
    fun refreshIfStaleIsThrottledAndManualRefreshAlwaysRuns() = runTest {
        val repo = FakeRelayRepository()
        var now = 1_000L
        val vm = HomeViewModel(repo) { now }
        advanceUntilIdle()
        vm.refreshIfStale()
        advanceUntilIdle()
        assertEquals(1, repo.refreshCalls)
        now += 5_000L
        vm.refreshIfStale()
        advanceUntilIdle()
        assertEquals(1, repo.refreshCalls)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(2, repo.refreshCalls)
        now += 16_000L
        vm.refreshIfStale()
        advanceUntilIdle()
        assertEquals(3, repo.refreshCalls)
    }

    @Test
    fun refreshShowsProgressAndIgnoresDuplicates() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repo = FakeRelayRepository().apply { refreshGate = gate }
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        assertFalse(vm.refreshing.value)
        vm.refresh()
        runCurrent()
        assertTrue(vm.refreshing.value)
        vm.refresh()
        runCurrent()
        assertEquals(1, repo.refreshCalls)
        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.refreshing.value)
    }

    @Test
    fun refreshFailureSurfacesErrorMessage() = runTest {
        val repo = FakeRelayRepository().apply { refreshFailure = RuntimeException("socket closed") }
        val vm = HomeViewModel(repo)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        assertNotNull(vm.errorMessage.value)
        assertFalse(vm.refreshing.value)
        vm.dismissError()
        assertNull(vm.errorMessage.value)
    }
}
