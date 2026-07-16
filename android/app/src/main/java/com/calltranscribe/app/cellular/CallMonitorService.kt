package com.calltranscribe.app.cellular

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.database.Cursor
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.CallLog
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import com.calltranscribe.app.telecom.DialerRoleHelper
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.calltranscribe.app.CallTranscribeApp
import com.calltranscribe.app.MainActivity
import com.calltranscribe.app.R
import com.calltranscribe.app.data.local.CallEntity
import com.calltranscribe.app.network.ApiClient
import com.calltranscribe.app.network.CallInitRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executor

class CallMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var telephonyManager: TelephonyManager? = null
    private var audioRecord: AudioRecord? = null
    private var audioStreamer: CellularAudioStreamer? = null
    private var localRecorder: LocalCallRecorder? = null
    private var isRecording = false
    private var currentCallId: String? = null
    private var currentNumber: String? = null
    private var callStartTime: Long = 0
    private var wasRinging = false
    private var listenerRegistered = false
    @Volatile
    private var isStartingSession = false
    @Volatile
    private var isEndingSession = false
    @Volatile
    private var dialerDrivingSession = false

    private val app get() = application as CallTranscribeApp

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        telephonyManager = getSystemService(TelephonyManager::class.java)
        createNotificationChannel()
        Log.d(TAG, "CallMonitorService created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Must call startForeground immediately — Android kills the app otherwise
        promoteToForeground()

        when (intent?.action) {
            ACTION_OFFHOOK -> handleCallState(TelephonyManager.CALL_STATE_OFFHOOK)
            ACTION_IDLE -> handleCallState(TelephonyManager.CALL_STATE_IDLE)
            ACTION_REFRESH -> listenerRegistered = false
            ACTION_DIALER_ACTIVE -> {
                val number = intent.getStringExtra(EXTRA_NUMBER) ?: CellularCallManager.pendingNumber ?: "Unknown"
                val direction = intent.getStringExtra(EXTRA_DIRECTION) ?: "inbound"
                dialerDrivingSession = true
                wasRinging = direction == "inbound"
                CellularCallManager.pendingNumber = number
                CellularCallManager.pendingDirection = direction
                scope.launch { startCallSession() }
            }
            ACTION_DIALER_ENDED -> {
                dialerDrivingSession = false
                scope.launch { endCallSession() }
            }
        }

        registerCallStateListener()
        return START_STICKY
    }

    private fun promoteToForeground() {
        val notification = buildMonitoringNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val hasMic = ActivityCompat.checkSelfPermission(
                    this, Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                val type = if (hasMic) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                }
                startForeground(NOTIFICATION_MONITORING, notification, type)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_MONITORING, notification)
            } else {
                startForeground(NOTIFICATION_MONITORING, notification)
            }
            Log.d(TAG, "Foreground service promoted")
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed, retrying without type", e)
            startForeground(NOTIFICATION_MONITORING, notification)
        }
    }

    override fun onDestroy() {
        instance = null
        stopAudioCapture()
        unregisterCallStateListener()
        scope.cancel()
        super.onDestroy()
        Log.d(TAG, "CallMonitorService destroyed")
    }

    private fun registerCallStateListener() {
        if (listenerRegistered) return
        val tm = telephonyManager ?: return

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "READ_PHONE_STATE not granted — grant phone permission on home screen")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val executor: Executor = mainExecutor
            telephonyCallback?.let {
                tm.registerTelephonyCallback(executor, it)
                listenerRegistered = true
                Log.d(TAG, "TelephonyCallback registered")
            }
        } else {
            @Suppress("DEPRECATION")
            tm.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE)
            listenerRegistered = true
            Log.d(TAG, "PhoneStateListener registered")
        }
    }

    private fun unregisterCallStateListener() {
        if (!listenerRegistered) return
        val tm = telephonyManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            telephonyCallback?.let { tm.unregisterTelephonyCallback(it) }
        } else {
            @Suppress("DEPRECATION")
            tm.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE)
        }
        listenerRegistered = false
    }

    private val telephonyCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                Log.d(TAG, "TelephonyCallback state=$state")
                handleCallState(state)
            }
        }
    } else null

    @Suppress("DEPRECATION")
    private val phoneStateListener = object : PhoneStateListener() {
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
            Log.d(TAG, "PhoneStateListener state=$state number=$phoneNumber")
            if (!phoneNumber.isNullOrBlank()) {
                CellularCallManager.pendingNumber = phoneNumber
            }
            handleCallState(state)
        }
    }

    private fun handleCallState(state: Int) {
        if (dialerDrivingSession || DialerRoleHelper.isDefaultDialer(this)) {
            if (state == TelephonyManager.CALL_STATE_RINGING) {
                wasRinging = true
                CellularCallManager.pendingDirection = "inbound"
                val number = CellularCallManager.pendingNumber ?: "Unknown"
                CellularCallManager.onRinging(number)
            }
            return
        }

        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                wasRinging = true
                CellularCallManager.pendingDirection = "inbound"
                val number = CellularCallManager.pendingNumber ?: "Unknown"
                CellularCallManager.onRinging(number)
            }

            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (currentCallId == null && !isStartingSession) {
                    scope.launch { startCallSession() }
                }
            }

            TelephonyManager.CALL_STATE_IDLE -> {
                if (currentCallId != null && !isEndingSession) {
                    scope.launch { endCallSession() }
                } else if (currentCallId == null && !isEndingSession) {
                    wasRinging = false
                    CellularCallManager.resetToIdle()
                }
            }
        }
    }

    private suspend fun startCallSession() {
        if (currentCallId != null || isStartingSession) return
        isStartingSession = true

        if (!app.secureStorage.consentConfigured) {
            Log.w(TAG, "Consent not configured")
            isStartingSession = false
            return
        }

        val token = app.ensureAuthToken()
        if (token == null) {
            Log.e(TAG, "No auth token — cannot start call session")
            isStartingSession = false
            return
        }

        delay(800)

        if (currentCallId != null) {
            isStartingSession = false
            return
        }
        val number = CellularCallManager.pendingNumber
            ?: lookupLatestCallNumber(inboundOnly = wasRinging)
            ?: "Unknown"
        val direction = if (wasRinging) "inbound" else "outbound"

        Log.d(TAG, "Starting call session: number=$number direction=$direction")

        currentNumber = number
        currentDirection = direction

        try {
            val initResponse = ApiClient.service.initCall(
                "Bearer $token",
                CallInitRequest(
                    remoteNumber = number,
                    direction = direction,
                    consentMode = app.secureStorage.consentMode,
                ),
            )

            currentCallId = initResponse.callId
            callStartTime = System.currentTimeMillis()

            val recordingFile = File(filesDir, "recordings/${initResponse.callId}.wav")
            localRecorder = LocalCallRecorder(recordingFile)
            localRecorder?.start()

            app.callRepository.saveCall(
                CallEntity(
                    id = initResponse.callId,
                    remoteNumber = number,
                    direction = direction,
                    startedAt = callStartTime,
                    endedAt = null,
                    durationSeconds = 0,
                    consentMode = app.secureStorage.consentMode,
                    recordingPath = recordingFile.absolutePath,
                ),
            )

            CellularCallManager.onActive(number, initResponse.callId, direction)

            val transcriptUrl = ApiClient.wsTranscriptUrl(initResponse.callId, token)
            app.transcriptClient.connect(transcriptUrl)

            val audioUrl = CellularAudioStreamer.buildUrl(initResponse.callId, token, direction)
            audioStreamer = CellularAudioStreamer(audioUrl)
            audioStreamer?.connect(
                onConnected = { startAudioCapture() },
                onFailure = { t -> Log.e(TAG, "Audio stream failed, retrying capture anyway", t); startAudioCapture() },
            )

            showActiveCallNotification(number)
            launchInCallUi()
            Log.d(TAG, "Call session started: ${initResponse.callId}")
        } catch (e: Exception) {
            Log.e(TAG, "startCallSession failed", e)
            currentCallId = null
        } finally {
            isStartingSession = false
        }
    }

    private var currentDirection: String = "inbound"

    private suspend fun endCallSession() {
        if (isEndingSession) return
        val callId = currentCallId ?: return
        isEndingSession = true
        currentCallId = null

        val number = currentNumber
        val duration = if (callStartTime > 0) {
            ((System.currentTimeMillis() - callStartTime) / 1000).toInt()
        } else 0

        Log.d(TAG, "Ending call session: $callId duration=${duration}s")

        stopAudioCapture()
        audioStreamer?.disconnect()
        audioStreamer = null

        val recordingPath = localRecorder?.stop()
        localRecorder = null

        app.transcriptClient.disconnect()

        app.callRepository.endCall(callId, System.currentTimeMillis(), duration, recordingPath)
        uploadRecordingForTranscription(callId, recordingPath)
        syncTranscriptFromServer(callId)
        CellularCallManager.onEnded(callId, number)

        currentNumber = null
        callStartTime = 0
        wasRinging = false

        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_MONITORING, buildMonitoringNotification())

        isEndingSession = false
    }

    private suspend fun uploadRecordingForTranscription(
        callId: String,
        recordingPath: String?,
    ) {
        if (recordingPath.isNullOrBlank()) return
        val file = File(recordingPath)
        if (!file.exists() || file.length() < 1000) {
            Log.w(TAG, "Recording file missing or too small for transcription: $recordingPath")
            return
        }

        val token = app.ensureAuthToken() ?: return
        try {
            Log.d(TAG, "Uploading recording for transcription: ${file.length()} bytes")
            val response = ApiClient.service.transcribeRecording(
                "Bearer $token",
                callId,
                ApiClient.wavRequestBody(file),
            )
            var saved = 0
            for (segment in response.segments) {
                if (!segment.isFinal) continue
                app.callRepository.saveTranscriptLine(
                    com.calltranscribe.app.data.local.TranscriptLineEntity(
                        id = segment.id,
                        callId = callId,
                        speaker = segment.speaker,
                        text = segment.text,
                        isFinal = true,
                        timestampMs = segment.timestampMs,
                    ),
                )
                saved++
            }
            Log.d(TAG, "Post-call transcription saved $saved lines for $callId")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to upload recording for transcription", e)
        }
    }

    private suspend fun syncTranscriptFromServer(callId: String) {
        delay(3000)
        val token = app.ensureAuthToken() ?: return
        try {
            val response = ApiClient.service.getTranscript("Bearer $token", callId)
            var saved = 0
            for (segment in response.segments) {
                if (!segment.isFinal) continue
                app.callRepository.saveTranscriptLine(
                    com.calltranscribe.app.data.local.TranscriptLineEntity(
                        id = segment.id,
                        callId = callId,
                        speaker = segment.speaker,
                        text = segment.text,
                        isFinal = true,
                        timestampMs = segment.timestampMs,
                    ),
                )
                saved++
            }
            Log.d(TAG, "Synced $saved transcript lines from server for $callId")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to sync transcript from server for $callId", e)
        }
    }

    private fun startAudioCapture() {
        if (isRecording) return
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.e(TAG, "RECORD_AUDIO not granted")
            return
        }

        val audioManager = getSystemService(AudioManager::class.java)
        audioManager.mode = AudioManager.MODE_IN_CALL
        audioManager.isMicrophoneMute = false
        audioManager.isSpeakerphoneOn = true

        val sampleRate = 16000
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val audioFormat = AudioFormat.ENCODING_PCM_16BIT
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        val bufferSize = maxOf(minBuffer, sampleRate * 2)

        val sources = buildList {
            add(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                add(MediaRecorder.AudioSource.UNPROCESSED)
            }
            add(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            add(MediaRecorder.AudioSource.MIC)
        }

        for (source in sources) {
            try {
                val recorder = AudioRecord(source, sampleRate, channelConfig, audioFormat, bufferSize)
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder.release()
                    continue
                }
                audioRecord = recorder
                Log.d(TAG, "AudioRecord initialized with source=$source")
                break
            } catch (e: Exception) {
                Log.w(TAG, "AudioRecord source $source failed: ${e.message}")
            }
        }

        val recorder = audioRecord
        if (recorder == null) {
            Log.e(TAG, "Failed to initialize any AudioRecord source")
            return
        }

        isRecording = true
        recorder.startRecording()
        val recordingState = recorder.recordingState
        Log.d(TAG, "Audio capture started (recordingState=$recordingState, source=${recorder.audioSource})")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            recorder.registerAudioRecordingCallback(
                object : AudioRecord.AudioRecordingCallback() {
                    override fun onSilenced(silenced: Boolean) {
                        Log.w(TAG, "System silenced AudioRecord during call: silenced=$silenced")
                        if (silenced) {
                            CellularCallManager.setMicBlocked(true)
                        }
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        }

        scope.launch {
            val buffer = ByteArray(bufferSize)
            var reads = 0
            var silentReads = 0
            while (isActive && isRecording) {
                val read = recorder.read(buffer, 0, buffer.size)
                when {
                    read > 0 -> {
                        val chunk = buffer.copyOf(read)
                        val rms = computeRms(chunk)
                        audioStreamer?.sendPcmChunk(chunk)
                        localRecorder?.writePcm(chunk)
                        reads++
                        if (rms < 5) {
                            silentReads++
                        } else {
                            silentReads = 0
                            CellularCallManager.setMicBlocked(false)
                        }
                        if (reads == 10 || reads % 50 == 0) {
                            if (rms < 5) {
                                Log.w(TAG, "Mic silent during call (rms=$rms, silentReads=$silentReads)")
                            } else {
                                Log.d(TAG, "Audio level OK (rms=$rms)")
                            }
                        }
                        if (silentReads >= 30) {
                            CellularCallManager.setMicBlocked(true)
                        }
                    }
                    read == AudioRecord.ERROR_INVALID_OPERATION -> {
                        Log.e(TAG, "AudioRecord read ERROR_INVALID_OPERATION — mic blocked by phone app")
                        CellularCallManager.setMicBlocked(true)
                        delay(500)
                    }
                    read == AudioRecord.ERROR_BAD_VALUE -> {
                        Log.e(TAG, "AudioRecord read ERROR_BAD_VALUE")
                        delay(500)
                    }
                }
            }
        }
    }

    private fun computeRms(pcm: ByteArray): Double {
        if (pcm.size < 2) return 0.0
        var sum = 0.0
        val samples = pcm.size / 2
        var i = 0
        while (i < pcm.size - 1) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            var sample = lo or (hi shl 8)
            if (sample > 32767) sample -= 65536
            sum += sample * sample
            i += 2
        }
        return kotlin.math.sqrt(sum / samples)
    }

    private fun stopAudioCapture() {
        isRecording = false
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
        try {
            val audioManager = getSystemService(AudioManager::class.java)
            audioManager.mode = AudioManager.MODE_NORMAL
        } catch (_: Exception) {
        }
    }

    private fun lookupLatestCallNumber(inboundOnly: Boolean): String? {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG)
            != PackageManager.PERMISSION_GRANTED
        ) return null

        val cursor: Cursor? = contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.TYPE),
            null,
            null,
            "${CallLog.Calls.DATE} DESC",
        )

        cursor?.use {
            if (it.moveToFirst()) {
                val type = it.getInt(it.getColumnIndexOrThrow(CallLog.Calls.TYPE))
                if (inboundOnly && type != CallLog.Calls.INCOMING_TYPE) return null
                return it.getString(it.getColumnIndexOrThrow(CallLog.Calls.NUMBER))
            }
        }
        return null
    }

    private fun launchInCallUi() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_IN_CALL, true)
        }
        startActivity(intent)
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Call Monitoring", NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ACTIVE, "Active Call", NotificationManager.IMPORTANCE_HIGH),
        )
    }

    private fun buildMonitoringNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Call Transcribe active")
            .setContentText("Monitoring phone calls for live transcription")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun showActiveCallNotification(number: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_IN_CALL, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_ACTIVE,
            NotificationCompat.Builder(this, CHANNEL_ACTIVE)
                .setContentTitle("Live transcript — $number")
                .setContentText("Tap to view conversation")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setOngoing(true)
                .build(),
        )
    }

    companion object {
        private const val TAG = "CallTranscribe"
        const val EXTRA_OPEN_IN_CALL = "open_in_call"
        private const val CHANNEL_ID = "call_monitor"
        private const val CHANNEL_ACTIVE = "call_active"
        private const val NOTIFICATION_MONITORING = 2001
        private const val NOTIFICATION_ACTIVE = 2002
        private const val ACTION_OFFHOOK = "com.calltranscribe.OFFHOOK"
        private const val ACTION_IDLE = "com.calltranscribe.IDLE"
        private const val ACTION_REFRESH = "com.calltranscribe.REFRESH"
        private const val ACTION_DIALER_ACTIVE = "com.calltranscribe.DIALER_ACTIVE"
        private const val ACTION_DIALER_ENDED = "com.calltranscribe.DIALER_ENDED"
        const val EXTRA_NUMBER = "extra_number"
        const val EXTRA_DIRECTION = "extra_direction"

        @Volatile
        private var instance: CallMonitorService? = null

        fun onDialerCallActive(context: Context, number: String, direction: String) {
            val intent = Intent(context, CallMonitorService::class.java).apply {
                action = ACTION_DIALER_ACTIVE
                putExtra(EXTRA_NUMBER, number)
                putExtra(EXTRA_DIRECTION, direction)
            }
            context.startForegroundService(intent)
        }

        fun onDialerCallEnded(context: Context) {
            instance?.let {
                it.dialerDrivingSession = false
                it.scope.launch { it.endCallSession() }
            } ?: context.startForegroundService(
                Intent(context, CallMonitorService::class.java).apply { action = ACTION_DIALER_ENDED },
            )
        }

        fun start(context: Context) {
            context.startForegroundService(
                Intent(context, CallMonitorService::class.java).apply {
                    action = ACTION_REFRESH
                },
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CallMonitorService::class.java))
        }

        fun isRunning(): Boolean = instance != null

        fun notifyOffhook(context: Context) {
            val intent = Intent(context, CallMonitorService::class.java).apply {
                action = ACTION_OFFHOOK
            }
            context.startForegroundService(intent)
        }

        fun notifyIdle(context: Context) {
            instance?.handleCallState(TelephonyManager.CALL_STATE_IDLE)
                ?: context.startForegroundService(
                    Intent(context, CallMonitorService::class.java).apply { action = ACTION_IDLE },
                )
        }
    }
}
