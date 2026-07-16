package com.calltranscribe.app.cellular

import android.util.Log
import com.calltranscribe.app.network.NetworkClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

class CellularAudioStreamer(
    private val wsUrl: String,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var webSocket: WebSocket? = null

    @Volatile
    var isConnected = false
        private set

    fun connect(onConnected: () -> Unit, onFailure: (Throwable) -> Unit) {
        Log.d(TAG, "Connecting audio WS: $wsUrl")

        val request = Request.Builder().url(wsUrl).build()
        webSocket = NetworkClient.okHttp.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "Audio WS connected")
                isConnected = true
                onConnected()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "Audio WS failed: ${t.message}", t)
                isConnected = false
                onFailure(t)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "Audio WS closed: $code $reason")
                isConnected = false
            }
        })
    }

    fun sendPcmChunk(pcmData: ByteArray) {
        val ws = webSocket ?: return
        if (!isConnected) return
        ws.send(okio.ByteString.of(*pcmData))
    }

    fun disconnect() {
        webSocket?.close(1000, "Call ended")
        webSocket = null
        isConnected = false
        scope.cancel()
    }

    companion object {
        private const val TAG = "CallTranscribe"

        fun buildUrl(callId: String, token: String, direction: String): String {
            val base = com.calltranscribe.app.BuildConfig.BACKEND_BASE_URL
                .replace("https://", "wss://")
                .replace("http://", "ws://")
            return "${base.trimEnd('/')}/device-audio?token=$token&callId=$callId&direction=$direction"
        }
    }
}
