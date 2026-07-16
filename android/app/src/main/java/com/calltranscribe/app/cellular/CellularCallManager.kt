package com.calltranscribe.app.cellular

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class CellularCallState {
    data object Idle : CellularCallState()
    data object Ringing : CellularCallState()
    data class Active(
        val remoteNumber: String,
        val callId: String,
        val direction: String,
    ) : CellularCallState()
    data class Ended(val callId: String?, val remoteNumber: String?) : CellularCallState()
}

object CellularCallManager {
    private val _state = MutableStateFlow<CellularCallState>(CellularCallState.Idle)
    val state: StateFlow<CellularCallState> = _state.asStateFlow()

    private val _micBlocked = MutableStateFlow(false)
    val micBlocked: StateFlow<Boolean> = _micBlocked.asStateFlow()

    var pendingNumber: String? = null
    var pendingDirection: String = "inbound"

    fun onRinging(number: String?) {
        pendingNumber = number
        pendingDirection = "inbound"
        _micBlocked.value = false
        _state.value = CellularCallState.Ringing
    }

    fun onActive(number: String, callId: String, direction: String) {
        _micBlocked.value = false
        _state.value = CellularCallState.Active(number, callId, direction)
    }

    fun setMicBlocked(blocked: Boolean) {
        _micBlocked.value = blocked
    }

    fun onEnded(callId: String?, number: String?) {
        _state.value = CellularCallState.Ended(callId, number)
        _micBlocked.value = false
        pendingNumber = null
    }

    fun resetToIdle() {
        _state.value = CellularCallState.Idle
        _micBlocked.value = false
        pendingNumber = null
    }
}
