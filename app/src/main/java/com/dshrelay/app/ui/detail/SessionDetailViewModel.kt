package com.dshrelay.app.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dshrelay.app.util.ActionErrors
import com.dshrelay.app.util.ComposerSettings
import com.dshrelay.core.data.ActionResult
import com.dshrelay.core.data.ConnectionState
import com.dshrelay.core.data.ModelChoice
import com.dshrelay.core.data.RelayOptions
import com.dshrelay.core.data.RelayRepository
import com.dshrelay.core.data.SendOutcome
import com.dshrelay.core.data.SessionDetail
import com.dshrelay.core.data.SessionSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ComposerOverlay { NONE, SELECTOR, MODELS, REASONING, TEAM }

data class DetailMessage(val text: String, val id: Long = System.nanoTime())

/**
 * Per-session state. One instance lives while the detail screen is on screen; the repository
 * Flow stays the source of truth for timeline items and persisted settings.
 */
class SessionDetailViewModel(
    private val repository: RelayRepository,
    val sessionId: String,
) : ViewModel() {

    private val _detail = MutableStateFlow(SessionDetail(sessionId = sessionId))
    val detail: StateFlow<SessionDetail> = _detail.asStateFlow()

    private val _settingsOverride = MutableStateFlow<SessionSettings?>(null)
    val settingsOverride: StateFlow<SessionSettings?> = _settingsOverride.asStateFlow()

    /** Effective settings for the composer: optimistic override while a mutation is in flight. */
    val settings: StateFlow<SessionSettings> = combine(_detail, _settingsOverride) { detail, override ->
        override ?: detail.settings
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SessionSettings())

    private val _draft = MutableStateFlow("")
    val draft: StateFlow<String> = _draft.asStateFlow()

    private val _expanded = MutableStateFlow(false)
    val expanded: StateFlow<Boolean> = _expanded.asStateFlow()

    private val _overlay = MutableStateFlow(ComposerOverlay.NONE)
    val overlay: StateFlow<ComposerOverlay> = _overlay.asStateFlow()

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    private val _cancelling = MutableStateFlow(false)
    val cancelling: StateFlow<Boolean> = _cancelling.asStateFlow()

    private val _loadingOlder = MutableStateFlow(false)
    val loadingOlder: StateFlow<Boolean> = _loadingOlder.asStateFlow()

    private val _updatingSettings = MutableStateFlow(false)
    val updatingSettings: StateFlow<Boolean> = _updatingSettings.asStateFlow()

    private val _message = MutableStateFlow<DetailMessage?>(null)
    val message: StateFlow<DetailMessage?> = _message.asStateFlow()

    private val _expandedTools = MutableStateFlow<Set<String>>(emptySet())
    val expandedTools: StateFlow<Set<String>> = _expandedTools.asStateFlow()

    val options: StateFlow<RelayOptions> = repository.options
    val connection: StateFlow<ConnectionState> = repository.connection

    private var observeJob: Job? = null
    private var overrideBaseline: SessionSettings? = null
    private var overridePrevious: SessionSettings? = null

    init {
        startObserving()
    }

    private fun startObserving() {
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            repository.observeSession(sessionId)
                .catch { error ->
                    _detail.update {
                        it.copy(
                            loading = false,
                            error = error.message?.takeIf { message -> message.isNotBlank() } ?: "无法加载会话",
                        )
                    }
                }
                .collect { incoming ->
                    _detail.value = incoming
                    val override = _settingsOverride.value
                    val baseline = overrideBaseline
                    if (override != null && (incoming.settings == override || (baseline != null && incoming.settings != baseline))) {
                        _settingsOverride.value = null
                        overrideBaseline = null
                        overridePrevious = null
                    }
                }
        }
    }

    /** Re-subscribes to the session after a load error. */
    fun retryLoad() {
        _detail.update { it.copy(loading = true, error = null) }
        startObserving()
    }

    // ---- Composer expansion / overlays -------------------------------------------------------

    fun expand() {
        if (!_expanded.value) {
            _expanded.value = true
            _overlay.value = ComposerOverlay.NONE
        }
    }

    fun collapse() {
        _overlay.value = ComposerOverlay.NONE
        _expanded.value = false
    }

    fun openSelector() {
        _expanded.value = true
        _overlay.value = ComposerOverlay.SELECTOR
    }

    fun openModels() {
        val options = repository.options.value
        if (!options.modelsSupported) {
            showMessage("当前 DSH 版本不支持在手机上切换模型。")
            return
        }
        if (options.models.isEmpty()) {
            showMessage("当前 DSH 没有提供可选的模型。")
            return
        }
        _overlay.value = ComposerOverlay.MODELS
    }

    fun openReasoning() {
        val options = repository.options.value
        if (ComposerSettings.reasoningChoice(options, settings.value) == null) {
            showMessage("当前模型不支持在手机上调整推理等级。")
            return
        }
        _overlay.value = ComposerOverlay.REASONING
    }

    fun openTeam() {
        if (!repository.options.value.teamSupported) {
            showMessage("当前 DSH 版本不支持智能体团队协作。")
            return
        }
        _overlay.value = ComposerOverlay.TEAM
    }

    fun closeOverlay() {
        _overlay.value = ComposerOverlay.NONE
    }

    // ---- Draft / send / cancel ---------------------------------------------------------------

    fun onDraftChange(value: String) {
        _draft.value = value.take(MAX_DRAFT_LENGTH)
    }

    fun send() {
        if (_sending.value) return
        val text = _draft.value.trim()
        if (text.isEmpty()) return
        if (repository.connection.value !is ConnectionState.Connected) {
            showMessage("当前未连接，消息没有发出，草稿已保留。")
            return
        }
        _sending.value = true
        viewModelScope.launch {
            try {
                val outcome = try {
                    repository.sendMessage(sessionId, text)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SendOutcome.Failure("exception", e.message.orEmpty())
                }
                when (outcome) {
                    is SendOutcome.Success -> {
                        if (_draft.value.trim() == text) _draft.value = ""
                        _overlay.value = ComposerOverlay.NONE
                    }
                    is SendOutcome.Failure -> {
                        _message.value = DetailMessage(ActionErrors.send(outcome.code, outcome.message))
                    }
                }
            } finally {
                _sending.value = false
            }
        }
    }

    fun cancelTurn() {
        if (_cancelling.value) return
        _cancelling.value = true
        viewModelScope.launch {
            try {
                val result = try {
                    repository.cancelTurn(sessionId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ActionResult.Failure("exception", e.message.orEmpty())
                }
                if (result is ActionResult.Failure) {
                    _message.value = DetailMessage(ActionErrors.action("停止任务", result.code, result.message))
                }
            } finally {
                _cancelling.value = false
            }
        }
    }

    fun loadOlder() {
        if (_loadingOlder.value) return
        _loadingOlder.value = true
        viewModelScope.launch {
            try {
                repository.loadOlder(sessionId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _message.value = DetailMessage("加载更早的消息失败，请重试。")
            } finally {
                _loadingOlder.value = false
            }
        }
    }

    // ---- Settings mutations ------------------------------------------------------------------

    private fun mutateSettings(label: String, next: SessionSettings, call: suspend () -> ActionResult) {
        if (_updatingSettings.value) return
        overrideBaseline = _detail.value.settings
        overridePrevious = _settingsOverride.value
        _settingsOverride.value = next
        _updatingSettings.value = true
        viewModelScope.launch {
            try {
                val result = try {
                    call()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ActionResult.Failure("exception", e.message.orEmpty())
                }
                if (result is ActionResult.Failure) {
                    if (_settingsOverride.value == next) _settingsOverride.value = overridePrevious
                    _message.value = DetailMessage(ActionErrors.action(label, result.code, result.message))
                }
            } finally {
                _updatingSettings.value = false
            }
        }
    }

    fun selectModel(model: ModelChoice) {
        if (_updatingSettings.value) return
        val options = repository.options.value
        if (!options.modelsSupported) {
            showMessage("当前 DSH 版本不支持在手机上切换模型。")
            return
        }
        val current = settings.value
        val reasoning = ComposerSettings.reasoningForModel(model, ComposerSettings.currentReasoningId(options, current))
        _overlay.value = ComposerOverlay.NONE
        mutateSettings("切换模型", current.copy(modelId = model.id, reasoning = reasoning)) {
            repository.selectModel(sessionId, model.id, reasoning)
        }
    }

    fun selectReasoning(optionId: String) {
        if (_updatingSettings.value) return
        val options = repository.options.value
        val current = settings.value
        if (ComposerSettings.reasoningChoice(options, current) == null) {
            showMessage("当前模型不支持在手机上调整推理等级。")
            return
        }
        _overlay.value = ComposerOverlay.NONE
        mutateSettings("切换推理等级", current.copy(reasoning = optionId)) {
            repository.selectReasoning(sessionId, optionId)
        }
    }

    fun setTeamEnabled(enabled: Boolean) {
        if (_updatingSettings.value) return
        val options = repository.options.value
        if (!options.teamSupported) {
            showMessage("当前 DSH 版本不支持智能体团队协作。")
            return
        }
        val current = settings.value
        if (current.teamEnabled == enabled) return
        mutateSettings("更新团队协作", current.copy(teamEnabled = enabled)) {
            repository.setTeamEnabled(sessionId, enabled)
        }
    }

    fun setTeamParallel(limit: Int) {
        if (_updatingSettings.value) return
        val options = repository.options.value
        val range = ComposerSettings.teamParallelRange(options)
        if (range == null) {
            showMessage("当前 DSH 版本不支持在手机上设置并行上限。")
            return
        }
        val current = settings.value
        if (!current.teamEnabled) return
        val target = limit.coerceIn(range.first, range.last)
        if (target == ComposerSettings.teamParallelValue(options, current)) return
        mutateSettings("更新并行上限", current.copy(teamMaxParallel = target)) {
            repository.setTeamMaxParallel(sessionId, target)
        }
    }

    // ---- Misc UI state -----------------------------------------------------------------------

    fun toggleTool(id: String) {
        _expandedTools.update { current -> if (id in current) current - id else current + id }
    }

    fun showMessage(text: String) {
        _message.value = DetailMessage(text)
    }

    fun dismissMessage() {
        _message.value = null
    }

    companion object {
        const val MAX_DRAFT_LENGTH = 20_000
        const val ENABLED_FEATURE_NOTE_VOICE = "语音输入"
    }
}
