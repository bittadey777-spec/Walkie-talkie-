package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class TransmissionStatus {
    LIVE,
    ENDED;

    companion object {
        fun fromRaw(raw: String?): TransmissionStatus {
            return entries.firstOrNull { it.name == raw } ?: ENDED
        }
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val callsign: String = "UNIT-01",
    val rogerBeepEnabled: Boolean = true,
    val monitorSelfEnabled: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RadioChannel(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val name: String = "",
    val frequencyLabel: String = "462.562 MHz",
    val channelCode: String = "",
    val memberUids: List<String> = emptyList(),
    val activeSpeakerId: String = "",
    val activeSpeakerName: String = "",
    val activeTransmissionId: String = "",
    val pttStartedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Transmission(
    @DocumentId val id: String = "",
    val channelId: String = "",
    val speakerId: String = "",
    val speakerName: String = "",
    val memberUids: List<String> = emptyList(),
    val status: String = TransmissionStatus.ENDED.name,
    val durationMs: Long = 0L,
    val frameCount: Long = 0L,
    val sampleRate: Long = 16_000L,
    val waveform: List<Long> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: TransmissionStatus
        get() = TransmissionStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class AudioFrame(
    @DocumentId val id: String = "",
    val transmissionId: String = "",
    val speakerId: String = "",
    val memberUids: List<String> = emptyList(),
    val seq: Long = 0L,
    val encoding: String = "IMA_ADPCM_16K",
    val audioBase64: String = "",
    val rmsLevel: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)
