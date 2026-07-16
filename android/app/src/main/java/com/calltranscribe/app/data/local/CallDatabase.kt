package com.calltranscribe.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(tableName = "calls")
data class CallEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "remote_number") val remoteNumber: String,
    @ColumnInfo(name = "direction") val direction: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long?,
    @ColumnInfo(name = "duration_seconds") val durationSeconds: Int,
    @ColumnInfo(name = "consent_mode") val consentMode: String,
    @ColumnInfo(name = "recording_path") val recordingPath: String? = null,
)

@Entity(tableName = "transcript_lines")
data class TranscriptLineEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "call_id") val callId: String,
    @ColumnInfo(name = "speaker") val speaker: String,
    @ColumnInfo(name = "text") val text: String,
    @ColumnInfo(name = "is_final") val isFinal: Boolean,
    @ColumnInfo(name = "timestamp_ms") val timestampMs: Long,
)

@Dao
interface CallDao {
    @Query("SELECT * FROM calls ORDER BY started_at DESC")
    suspend fun getAllCalls(): List<CallEntity>

    @Query("SELECT * FROM calls WHERE id = :callId")
    suspend fun getCall(callId: String): CallEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCall(call: CallEntity)

    @Query("UPDATE calls SET ended_at = :endedAt, duration_seconds = :duration, recording_path = :recordingPath WHERE id = :callId")
    suspend fun endCall(callId: String, endedAt: Long, duration: Int, recordingPath: String?)

    @Query("DELETE FROM calls")
    suspend fun deleteAllCalls()
}

@Dao
interface TranscriptDao {
    @Query("SELECT * FROM transcript_lines WHERE call_id = :callId ORDER BY timestamp_ms ASC")
    suspend fun getLinesForCall(callId: String): List<TranscriptLineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLine(line: TranscriptLineEntity)

    @Query("DELETE FROM transcript_lines WHERE call_id IN (SELECT id FROM calls WHERE started_at < :cutoff)")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("DELETE FROM transcript_lines")
    suspend fun deleteAllLines()
}
