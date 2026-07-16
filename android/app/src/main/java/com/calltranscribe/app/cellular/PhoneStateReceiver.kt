package com.calltranscribe.app.cellular

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log
import com.calltranscribe.app.CallTranscribeApp

/**
 * Backup call-state detection — more reliable on Oppo/OnePlus/ColorOS than TelephonyCallback alone.
 */
class PhoneStateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

        Log.d(TAG, "PHONE_STATE broadcast: state=$state number=$number")

        if (number != null && number.isNotBlank()) {
            CellularCallManager.pendingNumber = number
        }

        val app = context.applicationContext as? CallTranscribeApp ?: return
        if (com.calltranscribe.app.telecom.DialerRoleHelper.isDefaultDialer(context)) {
            return
        }

        val serviceIntent = Intent(context, CallMonitorService::class.java)

        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                CellularCallManager.pendingDirection = "inbound"
                CellularCallManager.onRinging(number ?: CellularCallManager.pendingNumber ?: "Unknown")
                context.startForegroundService(serviceIntent)
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                context.startForegroundService(serviceIntent)
                CallMonitorService.notifyOffhook(context)
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                CallMonitorService.notifyIdle(context)
            }
        }
    }

    companion object {
        private const val TAG = "CallTranscribe"
    }
}
