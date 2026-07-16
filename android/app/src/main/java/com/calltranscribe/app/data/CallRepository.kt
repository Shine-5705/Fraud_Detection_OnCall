package com.calltranscribe.app.data

import com.calltranscribe.app.data.local.AppDatabase
import com.calltranscribe.app.data.local.CallEntity
import com.calltranscribe.app.data.local.TranscriptLineEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class CallRepository(private val database: AppDatabase) {

    fun observeCalls(): Flow<List<CallEntity>> = flow {
        emit(database.callDao().getAllCalls())
    }

    suspend fun getAllCalls(): List<CallEntity> = database.callDao().getAllCalls()

    suspend fun getCall(callId: String) = database.callDao().getCall(callId)

    suspend fun saveCall(call: CallEntity) = database.callDao().insertCall(call)

    suspend fun endCall(callId: String, endedAt: Long, durationSeconds: Int, recordingPath: String? = null) {
        database.callDao().endCall(callId, endedAt, durationSeconds, recordingPath)
    }

    suspend fun getTranscript(callId: String): List<TranscriptLineEntity> =
        database.transcriptDao().getLinesForCall(callId)

    suspend fun saveTranscriptLine(line: TranscriptLineEntity) =
        database.transcriptDao().insertLine(line)

    suspend fun deleteAllData() {
        database.transcriptDao().deleteAllLines()
        database.callDao().deleteAllCalls()
    }

    suspend fun purgeOlderThan(retentionDays: Int) {
        val cutoff = System.currentTimeMillis() - retentionDays * 24L * 60 * 60 * 1000
        database.transcriptDao().deleteOlderThan(cutoff)
    }
}
