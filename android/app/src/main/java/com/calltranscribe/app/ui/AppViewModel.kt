package com.calltranscribe.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.calltranscribe.app.CallTranscribeApp
import com.calltranscribe.app.cellular.CellularCallManager
import com.calltranscribe.app.cellular.CellularCallState
import com.calltranscribe.app.data.CallRepository
import com.calltranscribe.app.data.ConsentMode
import com.calltranscribe.app.data.TranscriptLine
import com.calltranscribe.app.data.local.TranscriptLineEntity
import com.calltranscribe.app.network.ApiClient
import com.calltranscribe.app.network.TranscriptWebSocketClient
import com.calltranscribe.app.security.SecureStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AppViewModel(
    private val app: CallTranscribeApp,
    private val secureStorage: SecureStorage,
    private val callRepository: CallRepository,
    private val transcriptClient: TranscriptWebSocketClient,
) : ViewModel() {

    val callState: StateFlow<CellularCallState> = CellularCallManager.state

    private val _transcriptLines = MutableStateFlow<List<TranscriptLine>>(emptyList())
    val transcriptLines: StateFlow<List<TranscriptLine>> = _transcriptLines.asStateFlow()

    private val _calls = MutableStateFlow<List<com.calltranscribe.app.data.local.CallEntity>>(emptyList())
    val calls: StateFlow<List<com.calltranscribe.app.data.local.CallEntity>> = _calls.asStateFlow()

    private val _consentConfigured = MutableStateFlow(secureStorage.consentConfigured)
    val consentConfigured: StateFlow<Boolean> = _consentConfigured.asStateFlow()

    private val _monitoringActive = MutableStateFlow(false)
    val monitoringActive: StateFlow<Boolean> = _monitoringActive.asStateFlow()

    private var activeCallId: String? = null

    init {
        viewModelScope.launch {
            transcriptClient.lines.collect { line ->
                val current = _transcriptLines.value.toMutableList()
                val existingIndex = current.indexOfFirst { it.id == line.id }
                if (existingIndex >= 0) {
                    current[existingIndex] = line
                } else {
                    current.add(line)
                }
                _transcriptLines.value = current.sortedBy { it.timestampMs }

                if (line.isFinal) {
                    callRepository.saveTranscriptLine(
                        TranscriptLineEntity(
                            id = line.id,
                            callId = line.callId,
                            speaker = line.speaker,
                            text = line.text,
                            isFinal = true,
                            timestampMs = line.timestampMs,
                        ),
                    )
                }
            }
        }

        viewModelScope.launch {
            CellularCallManager.state.collect { state ->
                when (state) {
                    is CellularCallState.Active -> {
                        if (activeCallId != state.callId) {
                            activeCallId = state.callId
                            _transcriptLines.value = emptyList()
                        }
                    }
                    is CellularCallState.Ended -> {
                        loadCalls()
                        state.callId?.let { callId ->
                            viewModelScope.launch {
                                val local = callRepository.getTranscript(callId)
                                if (local.isNotEmpty()) {
                                    _transcriptLines.value = local.map { entity ->
                                        TranscriptLine(
                                            id = entity.id,
                                            callId = entity.callId,
                                            speaker = entity.speaker,
                                            text = entity.text,
                                            isFinal = entity.isFinal,
                                            timestampMs = entity.timestampMs,
                                        )
                                    }
                                }
                            }
                        }
                        kotlinx.coroutines.delay(500)
                        CellularCallManager.resetToIdle()
                        activeCallId = null
                    }
                    else -> Unit
                }
            }
        }

        loadCalls()
    }

    fun setConsentMode(mode: ConsentMode) {
        secureStorage.consentMode = mode.value
        secureStorage.consentConfigured = true
        _consentConfigured.value = true
    }

    fun getConsentMode(): ConsentMode = ConsentMode.fromValue(secureStorage.consentMode)

    fun getRetentionDays(): Int = secureStorage.retentionDays

    fun setRetentionDays(days: Int) {
        secureStorage.retentionDays = days
        viewModelScope.launch {
            callRepository.purgeOlderThan(days)
            loadCalls()
        }
    }

    fun startMonitoring() {
        app.startCallMonitoring()
        _monitoringActive.value = true
    }

    fun stopMonitoring() {
        app.stopCallMonitoring()
        _monitoringActive.value = false
    }

    fun loadCalls() {
        viewModelScope.launch {
            _calls.value = callRepository.getAllCalls()
        }
    }

    suspend fun getTranscriptForCall(callId: String) = callRepository.getTranscript(callId)

    fun deleteAllData() {
        viewModelScope.launch {
            try {
                secureStorage.authToken?.let { token ->
                    ApiClient.service.deleteAllData("Bearer $token")
                }
            } catch (_: Exception) {
            }
            callRepository.deleteAllData()
            secureStorage.clearAll()
            _calls.value = emptyList()
            _transcriptLines.value = emptyList()
        }
    }

    class Factory(private val app: CallTranscribeApp) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AppViewModel(
                app,
                app.secureStorage,
                app.callRepository,
                app.transcriptClient,
            ) as T
        }
    }
}
