package com.calltranscribe.app.telecom

import android.content.Intent
import android.telecom.Call
import android.telecom.InCallService
import android.util.Log
import com.calltranscribe.app.MainActivity
import com.calltranscribe.app.cellular.CallMonitorService
import com.calltranscribe.app.cellular.CellularCallManager

class DialerInCallService : InCallService() {

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            val number = DialerCallRegistry.callNumber(call)
            Log.d(TAG, "Call state changed: $state number=$number")

            when (state) {
                Call.STATE_RINGING -> {
                    CellularCallManager.pendingNumber = number
                    CellularCallManager.pendingDirection = "inbound"
                    CellularCallManager.onRinging(number)
                    launchInCallUi()
                }
                Call.STATE_ACTIVE -> {
                    val direction = if (call.details.callDirection == Call.Details.DIRECTION_INCOMING) {
                        "inbound"
                    } else {
                        "outbound"
                    }
                    CallMonitorService.onDialerCallActive(applicationContext, number, direction)
                    launchInCallUi()
                }
                Call.STATE_DISCONNECTED -> {
                    CallMonitorService.onDialerCallEnded(applicationContext)
                    DialerCallRegistry.setActiveCall(null)
                }
            }
        }
    }

    override fun onCallAdded(call: Call) {
        Log.d(TAG, "Call added: ${DialerCallRegistry.callNumber(call)} state=${call.state}")
        DialerCallRegistry.setActiveCall(call)
        call.registerCallback(callCallback)

        when (call.state) {
            Call.STATE_RINGING -> {
                CellularCallManager.onRinging(DialerCallRegistry.callNumber(call))
                launchInCallUi()
            }
            Call.STATE_ACTIVE -> {
                val direction = if (call.details.callDirection == Call.Details.DIRECTION_INCOMING) {
                    "inbound"
                } else {
                    "outbound"
                }
                CallMonitorService.onDialerCallActive(
                    applicationContext,
                    DialerCallRegistry.callNumber(call),
                    direction,
                )
                launchInCallUi()
            }
        }
    }

    override fun onCallRemoved(call: Call) {
        Log.d(TAG, "Call removed: ${DialerCallRegistry.callNumber(call)}")
        call.unregisterCallback(callCallback)
        if (DialerCallRegistry.getActiveCall() == call) {
            DialerCallRegistry.setActiveCall(null)
        }
        CallMonitorService.onDialerCallEnded(applicationContext)
    }

    private fun launchInCallUi() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(CallMonitorService.EXTRA_OPEN_IN_CALL, true)
        }
        startActivity(intent)
    }

    private companion object {
        const val TAG = "CallTranscribe"
    }
}
