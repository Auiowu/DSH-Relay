package com.dshrelay.app.ui.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dshrelay.app.ui.theme.DeviceNameStore
import com.dshrelay.app.util.PairingErrors
import com.dshrelay.core.data.PairOutcome
import com.dshrelay.core.data.RelayRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PairingUiState(
    val uri: String = "",
    val deviceName: String = "",
    val pairing: Boolean = false,
    val errorTitle: String? = null,
    val errorDetail: String? = null,
) {
    val canSubmit: Boolean get() = uri.isNotBlank() && !pairing
}

class PairingViewModel(
    private val repository: RelayRepository,
    private val deviceNameStore: DeviceNameStore,
    defaultDeviceName: String,
) : ViewModel() {

    private val _state = MutableStateFlow(
        PairingUiState(
            deviceName = deviceNameStore.load()?.takeIf { it.isNotBlank() }
                ?: defaultDeviceName.ifBlank { "Android" },
        ),
    )
    val state: StateFlow<PairingUiState> = _state.asStateFlow()

    fun onUriChange(value: String) {
        _state.update { it.copy(uri = value.take(MAX_URI_LENGTH), errorTitle = null, errorDetail = null) }
    }

    fun onDeviceNameChange(value: String) {
        _state.update { it.copy(deviceName = value.take(MAX_DEVICE_NAME_LENGTH)) }
    }

    /** Called when the paste button finds no text in the clipboard. */
    fun onClipboardEmpty() {
        _state.update {
            it.copy(
                errorTitle = "剪贴板里没有配对链接",
                errorDetail = "请先在电脑上复制配对链接，再回来点击粘贴。",
            )
        }
    }

    fun pair() {
        val snapshot = _state.value
        if (snapshot.pairing) return
        val uri = snapshot.uri.trim()
        if (uri.isEmpty()) {
            _state.update {
                it.copy(
                    errorTitle = "请先粘贴配对链接",
                    errorDetail = "在电脑上获取以 dshrelay:// 开头的配对链接，粘贴到上面的输入框。",
                )
            }
            return
        }
        val deviceName = snapshot.deviceName.trim().ifEmpty { "Android" }
        deviceNameStore.save(deviceName)
        _state.update { it.copy(pairing = true, deviceName = deviceName, errorTitle = null, errorDetail = null) }
        viewModelScope.launch {
            val outcome = try {
                repository.pair(uri, deviceName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PairOutcome.Failure("exception", e.message.orEmpty())
            }
            when (outcome) {
                is PairOutcome.Success -> _state.update {
                    it.copy(pairing = false, uri = "", errorTitle = null, errorDetail = null)
                }
                is PairOutcome.Failure -> {
                    val friendly = PairingErrors.friendly(outcome.code, outcome.message)
                    _state.update {
                        it.copy(pairing = false, errorTitle = friendly.title, errorDetail = friendly.detail)
                    }
                }
            }
        }
    }

    companion object {
        const val MAX_URI_LENGTH = 4096
        const val MAX_DEVICE_NAME_LENGTH = 40
    }
}
