package com.calltranscribe.app

import android.app.Application
import android.util.Log
import com.calltranscribe.app.cellular.CallMonitorService
import com.calltranscribe.app.data.CallRepository
import com.calltranscribe.app.data.local.AppDatabase
import com.calltranscribe.app.network.ApiClient
import com.calltranscribe.app.network.TranscriptWebSocketClient
import com.calltranscribe.app.security.SecureStorage
import com.calltranscribe.app.telecom.PhoneAccountRegistrar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CallTranscribeApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var secureStorage: SecureStorage
        private set

    lateinit var callRepository: CallRepository
        private set

    val transcriptClient = TranscriptWebSocketClient()

    override fun onCreate() {
        super.onCreate()
        System.loadLibrary("sqlcipher")
        secureStorage = SecureStorage(this)
        val database = AppDatabase.getInstance(this, secureStorage)
        callRepository = CallRepository(database)

        ApiClient.setTokenProvider { secureStorage.authToken }

        appScope.launch {
            ensureAuthToken()
        }

        PhoneAccountRegistrar.register(this)
    }

    suspend fun ensureAuthToken(): String? {
        secureStorage.authToken?.let { return it }
        return try {
            val response = ApiClient.service.register(
                com.calltranscribe.app.network.RegisterRequest(secureStorage.deviceId),
            )
            secureStorage.authToken = response.token
            secureStorage.userId = response.userId
            secureStorage.identity = response.identity
            Log.d(TAG, "Device registered successfully")
            response.token
        } catch (e: Exception) {
            Log.e(TAG, "Device registration failed", e)
            null
        }
    }

    fun startCallMonitoring() {
        if (secureStorage.consentConfigured) {
            Log.d(TAG, "Starting call monitoring service")
            CallMonitorService.start(this)
        }
    }

    fun stopCallMonitoring() {
        CallMonitorService.stop(this)
    }

    companion object {
        private const val TAG = "CallTranscribe"
    }
}
