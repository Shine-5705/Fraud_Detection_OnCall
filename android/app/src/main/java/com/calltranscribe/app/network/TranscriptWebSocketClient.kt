package com.calltranscribe.app.network

import com.calltranscribe.app.BuildConfig
import com.calltranscribe.app.data.TranscriptLine
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import android.util.Log
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

data class TranscriptWsMessage(
    @SerializedName("type") val type: String,
    @SerializedName("data") val data: TranscriptLineData?,
    @SerializedName("callId") val callId: String?,
)

data class TranscriptLineData(
    @SerializedName("id") val id: String,
    @SerializedName("callId") val callId: String,
    @SerializedName("speaker") val speaker: String,
    @SerializedName("text") val text: String,
    @SerializedName("isFinal") val isFinal: Boolean,
    @SerializedName("timestampMs") val timestampMs: Long,
)

class TranscriptWebSocketClient {

    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var webSocket: WebSocket? = null
    private var currentUrl: String? = null
    private val receivedIds = mutableSetOf<String>()

    private val _lines = MutableSharedFlow<TranscriptLine>(extraBufferCapacity = 64)
    val lines: SharedFlow<TranscriptLine> = _lines.asSharedFlow()

    fun connect(url: String) {
        if (currentUrl == url && webSocket != null) return
        disconnect()
        currentUrl = url
        receivedIds.clear()
        connectInternal(url)
    }

    private fun connectInternal(url: String) {
        Log.d(TAG, "Connecting transcript WS: $url")
        val request = Request.Builder().url(url).build()
        webSocket = NetworkClient.okHttp.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "Transcript WS connected")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleMessage(text)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "Transcript WS closed: $code $reason")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "Transcript WS failed: ${t.message}", t)
                scope.launch {
                    kotlinx.coroutines.delay(2000)
                    currentUrl?.let { connectInternal(it) }
                }
            }
        })
    }

    private fun handleMessage(text: String) {
        try {
            val msg = gson.fromJson(text, TranscriptWsMessage::class.java)
            if (msg.type != "transcript" || msg.data == null) return

            val data = msg.data
            if (receivedIds.contains(data.id)) return
            receivedIds.add(data.id)

            val line = TranscriptLine(
                id = data.id,
                callId = data.callId,
                speaker = data.speaker,
                text = data.text,
                isFinal = data.isFinal,
                timestampMs = data.timestampMs,
            )
            scope.launch { _lines.emit(line) }
        } catch (_: Exception) {
        }
    }

    fun disconnect() {
        webSocket?.close(1000, "Client disconnect")
        webSocket = null
        currentUrl = null
    }

    companion object {
        private const val TAG = "CallTranscribe"
    }
}
