package com.calltranscribe.app.telecom

import android.telecom.PhoneAccount
import android.net.Uri
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import com.calltranscribe.app.cellular.CellularCallManager

class DialerConnectionService : ConnectionService() {

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest,
    ): Connection {
        val number = request.address?.schemeSpecificPart ?: "Unknown"
        Log.d(TAG, "Incoming connection: $number")
        CellularCallManager.pendingNumber = number
        CellularCallManager.pendingDirection = "inbound"
        CellularCallManager.onRinging(number)

        val connection = DialerConnection(applicationContext, number, "inbound")
        connection.setAddress(Uri.fromParts(PhoneAccount.SCHEME_TEL, number, null), TelecomManager.PRESENTATION_ALLOWED)
        connection.setRinging()
        return connection
    }

    override fun onCreateOutgoingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest,
    ): Connection {
        val number = request.address?.schemeSpecificPart ?: "Unknown"
        Log.d(TAG, "Outgoing connection: $number")
        CellularCallManager.pendingNumber = number
        CellularCallManager.pendingDirection = "outbound"

        val connection = DialerConnection(applicationContext, number, "outbound")
        connection.setAddress(Uri.fromParts(PhoneAccount.SCHEME_TEL, number, null), TelecomManager.PRESENTATION_ALLOWED)
        connection.setDialing()
        return connection
    }

    override fun onCreateIncomingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest,
    ) {
        Log.e(TAG, "Incoming connection failed: ${request.address}")
    }

    override fun onCreateOutgoingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest,
    ) {
        Log.e(TAG, "Outgoing connection failed: ${request.address}")
    }

    private companion object {
        const val TAG = "CallTranscribe"
    }
}
