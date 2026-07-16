package com.calltranscribe.app.telecom

import android.content.ComponentName
import android.content.Context
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log

object PhoneAccountRegistrar {

    const val ACCOUNT_ID = "call_transcribe_cellular"

    fun register(context: Context) {
        val telecom = context.getSystemService(TelecomManager::class.java) ?: return
        val handle = phoneAccountHandle(context)
        val account = PhoneAccount.builder(handle, "Call Transcribe")
            .setCapabilities(
                PhoneAccount.CAPABILITY_CALL_PROVIDER or
                    PhoneAccount.CAPABILITY_CONNECTION_MANAGER,
            )
            .setShortDescription("Call Transcribe")
            .setSupportedUriSchemes(listOf(PhoneAccount.SCHEME_TEL))
            .build()

        try {
            telecom.registerPhoneAccount(account)
            Log.d(TAG, "Phone account registered")
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to register phone account", e)
        }
    }

    fun phoneAccountHandle(context: Context): PhoneAccountHandle {
        val component = ComponentName(context, DialerConnectionService::class.java)
        return PhoneAccountHandle(component, ACCOUNT_ID)
    }

    private const val TAG = "CallTranscribe"
}
