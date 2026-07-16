package com.calltranscribe.app.telecom

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.PhoneAccount
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.content.ContextCompat

object OutgoingCallHelper {

    fun placeCall(context: Context, phoneNumber: String): Boolean {
        if (!DialerRoleHelper.isDefaultDialer(context)) {
            Log.w(TAG, "App is not default dialer — cannot place call")
            return false
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "CALL_PHONE permission not granted")
            return false
        }

        val telecom = context.getSystemService(TelecomManager::class.java) ?: return false
        val uri = Uri.fromParts(PhoneAccount.SCHEME_TEL, phoneNumber, null)
        val extras = Bundle().apply {
            putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, PhoneAccountRegistrar.phoneAccountHandle(context))
        }

        return try {
            telecom.placeCall(uri, extras)
            Log.d(TAG, "Placing call to $phoneNumber")
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "placeCall failed", e)
            false
        }
    }

    private const val TAG = "CallTranscribe"
}
