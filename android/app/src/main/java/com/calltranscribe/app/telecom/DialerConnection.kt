package com.calltranscribe.app.telecom

import android.content.Context
import android.telecom.Connection
import android.telecom.DisconnectCause
import android.util.Log
import com.calltranscribe.app.cellular.CallMonitorService

class DialerConnection(
    private val appContext: Context,
    private val phoneNumber: String,
    private val callDirection: String,
) : Connection() {

    init {
        connectionCapabilities = CAPABILITY_SUPPORT_HOLD or CAPABILITY_HOLD or CAPABILITY_MUTE
        audioModeIsVoip = false
    }

    override fun onAnswer() {
        Log.d(TAG, "onAnswer: $phoneNumber")
        setActive()
    }

    override fun onReject() {
        Log.d(TAG, "onReject: $phoneNumber")
        setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
        destroy()
        CallMonitorService.onDialerCallEnded(appContext)
    }

    override fun onDisconnect() {
        Log.d(TAG, "onDisconnect: $phoneNumber")
        setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
        destroy()
        CallMonitorService.onDialerCallEnded(appContext)
    }

    override fun onAbort() {
        Log.d(TAG, "onAbort: $phoneNumber")
        setDisconnected(DisconnectCause(DisconnectCause.CANCELED))
        destroy()
        CallMonitorService.onDialerCallEnded(appContext)
    }

    override fun onStateChanged(state: Int) {
        super.onStateChanged(state)
        Log.d(TAG, "Connection state=$state number=$phoneNumber")
        if (state == STATE_ACTIVE) {
            CallMonitorService.onDialerCallActive(appContext, phoneNumber, callDirection)
        }
    }

    private companion object {
        const val TAG = "CallTranscribe"
    }
}
