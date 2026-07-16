package com.calltranscribe.app.telecom

import android.telecom.Call
import android.telecom.VideoProfile
import android.util.Log

object DialerCallRegistry {

    @Volatile
    private var activeCall: Call? = null

    fun setActiveCall(call: Call?) {
        activeCall = call
    }

    fun getActiveCall(): Call? = activeCall

    fun answer() {
        val call = activeCall
        if (call == null) {
            Log.w(TAG, "No active call to answer")
            return
        }
        try {
            call.answer(VideoProfile.STATE_AUDIO_ONLY)
            Log.d(TAG, "Call answered")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to answer call", e)
        }
    }

    fun reject() {
        val call = activeCall
        if (call == null) {
            Log.w(TAG, "No active call to reject")
            return
        }
        try {
            call.reject(false, null)
            Log.d(TAG, "Call rejected")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to reject call", e)
        }
    }

    fun disconnect() {
        val call = activeCall
        if (call == null) {
            Log.w(TAG, "No active call to disconnect")
            return
        }
        try {
            call.disconnect()
            Log.d(TAG, "Call disconnected")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to disconnect call", e)
        }
    }

    fun callNumber(call: Call?): String {
        return call?.details?.handle?.schemeSpecificPart ?: "Unknown"
    }

    private const val TAG = "CallTranscribe"
}
