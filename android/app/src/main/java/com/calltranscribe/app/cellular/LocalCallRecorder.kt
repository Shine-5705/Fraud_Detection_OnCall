package com.calltranscribe.app.cellular

import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class LocalCallRecorder(private val outputFile: File) {

    private var outputStream: FileOutputStream? = null
    private var totalPcmBytes = 0
    private val sampleRate = 16000
    private val channels = 1
    private val bitsPerSample = 16

    fun start() {
        outputFile.parentFile?.mkdirs()
        outputStream = FileOutputStream(outputFile)
        totalPcmBytes = 0
        Log.d(TAG, "Recording to ${outputFile.absolutePath}")
    }

    fun writePcm(pcmData: ByteArray) {
        outputStream?.write(pcmData)
        totalPcmBytes += pcmData.size
    }

    fun stop(): String? {
        return try {
            val stream = outputStream ?: return null
            stream.flush()
            stream.close()
            outputStream = null
            writeWavHeader(outputFile, totalPcmBytes)
            Log.d(TAG, "Recording saved: ${outputFile.absolutePath} ($totalPcmBytes bytes PCM)")
            outputFile.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save recording", e)
            null
        }
    }

    private fun writeWavHeader(file: File, pcmBytes: Int) {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(36 + pcmBytes)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1)
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        val byteRate = sampleRate * channels * bitsPerSample / 8
        header.putInt(byteRate)
        header.putShort((channels * bitsPerSample / 8).toShort())
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray())
        header.putInt(pcmBytes)

        val bytes = file.readBytes()
        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(bytes)
        }
    }

    companion object {
        private const val TAG = "CallTranscribe"
    }
}
