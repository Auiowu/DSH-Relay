package com.dshrelay.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dshrelay.core.data.RelayRepository
import com.dshrelay.core.data.Session
import com.dshrelay.core.data.Workspace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** State for the three-tab home: sessions, workspaces and manual refresh. */
class HomeViewModel(
    private val repository: RelayRepository,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    val sessions: StateFlow<List<Session>> = repository.sessions
        .map { list -> list.sortedByDescending { it.updatedAt } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val workspaces: StateFlow<List<Workspace>> = repository.workspaces
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var lastRefreshAt = 0L
    private var fired = 0

    /** Called when the home becomes visible or the connection comes back; throttled to avoid request storms. */
    fun refreshIfStale(minIntervalMillis: Long = DEFAULT_REFRESH_INTERVAL_MS) {
        if (_refreshing.value) return
        val now = nowMillis()
        if (lastRefreshAt != 0L && now - lastRefreshAt < minIntervalMillis) return
        refresh()
    }

    fun refresh() {
        if (_refreshing.value) return
        fired += 1
        viewModelScope.launch {
            _refreshing.value = true
            _errorMessage.value = null
            try {
                repository.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _errorMessage.value = "刷新失败，请检查连接后重试。"
            } finally {
                _refreshing.value = false
                lastRefreshAt = nowMillis()
            }
        }
    }

    fun dismissError() {
        _errorMessage.value = null
    }

    companion object {
        const val DEFAULT_REFRESH_INTERVAL_MS = 15_000L
    }
}
