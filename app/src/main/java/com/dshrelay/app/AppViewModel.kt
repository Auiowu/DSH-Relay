package com.dshrelay.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dshrelay.app.ui.theme.ThemeMode
import com.dshrelay.app.ui.theme.ThemePreferenceStore
import com.dshrelay.core.data.ConnectionState
import com.dshrelay.core.data.PairedServer
import com.dshrelay.core.data.RelayRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MainTab(val label: String) {
    TASKS("任务"),
    PROJECTS("项目"),
    ME("我的"),
}

/**
 * Process-level UI state: theme preference, startup restore, tab/session navigation and
 * repository-wide actions (retry, revoke). The repository itself is owned by RelayApplication.
 */
class AppViewModel(
    private val repository: RelayRepository,
    private val themeStore: ThemePreferenceStore,
) : ViewModel() {

    private val _themeMode = MutableStateFlow(themeStore.load())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _bootstrapped = MutableStateFlow(false)
    val bootstrapped: StateFlow<Boolean> = _bootstrapped.asStateFlow()

    private val _selectedTab = MutableStateFlow(MainTab.TASKS)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _selectedSessionId = MutableStateFlow<String?>(null)
    val selectedSessionId: StateFlow<String?> = _selectedSessionId.asStateFlow()

    private val _pairingNotice = MutableStateFlow<String?>(null)
    val pairingNotice: StateFlow<String?> = _pairingNotice.asStateFlow()

    private val _revoking = MutableStateFlow(false)
    val revoking: StateFlow<Boolean> = _revoking.asStateFlow()

    private val _reconnecting = MutableStateFlow(false)
    val reconnecting: StateFlow<Boolean> = _reconnecting.asStateFlow()

    val connection: StateFlow<ConnectionState> = repository.connection
    val server: StateFlow<PairedServer?> = repository.server

    init {
        viewModelScope.launch {
            repository.server.collect { server ->
                if (server != null) _bootstrapped.value = true
            }
        }
        viewModelScope.launch {
            try {
                repository.restoreAndConnect()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // restoreAndConnect is documented not to throw; keep the pairing screen usable anyway.
            } finally {
                _bootstrapped.value = true
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        if (_themeMode.value == mode) return
        _themeMode.value = mode
        themeStore.save(mode)
    }

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    fun openSession(sessionId: String) {
        if (sessionId.isNotBlank()) _selectedSessionId.value = sessionId
    }

    fun closeSession() {
        _selectedSessionId.value = null
    }

    fun retryConnection() {
        if (_reconnecting.value) return
        _reconnecting.value = true
        viewModelScope.launch {
            try {
                repository.reconnect()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The connection StateFlow carries the failure; nothing else to surface here.
            } finally {
                _reconnecting.value = false
            }
        }
    }

    fun revokeAndForget() {
        if (_revoking.value) return
        _revoking.value = true
        viewModelScope.launch {
            try {
                repository.revokeAndForget()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Contract: the repository clears local pairing even when the unpair request fails.
            } finally {
                _revoking.value = false
                _selectedSessionId.value = null
                _selectedTab.value = MainTab.TASKS
                _pairingNotice.value = "已断开并忘记这台电脑。"
            }
        }
    }

    fun dismissPairingNotice() {
        _pairingNotice.value = null
    }
}
