package com.calltranscribe.app.data

enum class ConsentMode(val value: String) {
    ONE_PARTY("one_party"),
    ALL_PARTY("all_party");

    companion object {
        fun fromValue(value: String): ConsentMode =
            entries.find { it.value == value } ?: ONE_PARTY
    }
}

data class TranscriptLine(
    val id: String,
    val callId: String,
    val speaker: String,
    val text: String,
    val isFinal: Boolean,
    val timestampMs: Long,
)
