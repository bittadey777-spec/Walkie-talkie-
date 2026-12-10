package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class EncodedAudioChunk(
    val seq: Int,
    val base64Payload: String,
    val rmsLevel: Int
)

class WalkieAudioEngine {

    companion object {
        const val SAMPLE_RATE = 16_000
        const val CHUNK_SAMPLES = 4_000 // 250ms per streamed frame
        const val ENCODING_NAME = "IMA_ADPCM_16K"
        private const val TAG = "WalkieAudioEngine"
    }

    private val _liveAmplitude = MutableStateFlow(0f)
    val liveAmplitude: StateFlow<Float> = _liveAmplitude.asStateFlow()

    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private val trackLock = Any()

    @SuppressLint("MissingPermission")
    fun startCapture(
        scope: CoroutineScope,
        onChunkEncoded: suspend (EncodedAudioChunk) -> Unit,
        onError: (String) -> Unit
    ) {
        stopCapture()
        recordJob = scope.launch(Dispatchers.IO) {
            val minBufferBytes = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(CHUNK_SAMPLES * 2)

            val bufferSize = (minBufferBytes * 2).coerceAtLeast(CHUNK_SAMPLES * 4)
            var recorder: AudioRecord? = null
            try {
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder.release()
                    recorder = AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize
                    )
                }
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    onError("Unable to initialize microphone audio input.")
                    return@launch
                }

                audioRecord = recorder
                recorder.startRecording()

                val chunkBuffer = ShortArray(CHUNK_SAMPLES)
                var filled = 0
                var seq = 0
                val readSlice = ShortArray(1024)

                while (isActive) {
                    val readCount = recorder.read(readSlice, 0, readSlice.size)
                    if (readCount <= 0) {
                        if (readCount < 0) {
                            Log.w(TAG, "AudioRecord read error code=$readCount")
                            break
                        }
                        continue
                    }

                    // Update immediate RMS for responsive UI meter
                    val instantRms = ImaAdpcmCodec.computeRmsLevel(readSlice, readCount)
                    _liveAmplitude.value = (instantRms / 100f).coerceIn(0f, 1f)

                    var offset = 0
                    while (offset < readCount) {
                        val copyLen = minOf(CHUNK_SAMPLES - filled, readCount - offset)
                        System.arraycopy(readSlice, offset, chunkBuffer, filled, copyLen)
                        filled += copyLen
                        offset += copyLen

                        if (filled == CHUNK_SAMPLES) {
                            val rms = ImaAdpcmCodec.computeRmsLevel(chunkBuffer, CHUNK_SAMPLES)
                            val adpcm = ImaAdpcmCodec.encode(chunkBuffer, CHUNK_SAMPLES)
                            val b64 = Base64.encodeToString(adpcm, Base64.NO_WRAP)
                            onChunkEncoded(EncodedAudioChunk(seq++, b64, rms))
                            filled = 0
                        }
                    }
                }

                // Flush partial trailing audio if > 30ms
                if (filled > 480) {
                    val rms = ImaAdpcmCodec.computeRmsLevel(chunkBuffer, filled)
                    val adpcm = ImaAdpcmCodec.encode(chunkBuffer, filled)
                    val b64 = Base64.encodeToString(adpcm, Base64.NO_WRAP)
                    onChunkEncoded(EncodedAudioChunk(seq, b64, rms))
                }
            } catch (se: SecurityException) {
                Log.e(TAG, "RECORD_AUDIO permission missing", se)
                onError("Microphone permission is required to transmit.")
            } catch (e: Exception) {
                Log.e(TAG, "Audio capture error", e)
                onError(e.localizedMessage ?: "Audio capture error")
            } finally {
                _liveAmplitude.value = 0f
                try {
                    if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        recorder.stop()
                    }
                } catch (_: Exception) { }
                try {
                    recorder?.release()
                } catch (_: Exception) { }
                audioRecord = null
            }
        }
    }

    fun stopCapture() {
        recordJob?.cancel()
        recordJob = null
        try {
            if (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                audioRecord?.stop()
            }
        } catch (_: Exception) { }
        _liveAmplitude.value = 0f
    }

    suspend fun playEncodedFrame(base64Payload: String, rmsHint: Int? = null) = withContext(Dispatchers.IO) {
        if (base64Payload.isBlank()) return@withContext
        try {
            val bytes = Base64.decode(base64Payload, Base64.DEFAULT)
            val pcm = ImaAdpcmCodec.decode(bytes)
            if (pcm.isEmpty()) return@withContext

            val rms = rmsHint ?: ImaAdpcmCodec.computeRmsLevel(pcm, pcm.size)
            _liveAmplitude.value = (rms / 100f).coerceIn(0f, 1f)

            val track = ensureAudioTrack()
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
            }
            track.write(pcm, 0, pcm.size, AudioTrack.WRITE_BLOCKING)
        } catch (e: Exception) {
            Log.w(TAG, "Audio playback error: ${e.message}")
        }
    }

    fun clearPlaybackAmplitude() {
        _liveAmplitude.value = 0f
    }

    fun stopPlayback() {
        _liveAmplitude.value = 0f
        synchronized(trackLock) {
            try {
                audioTrack?.pause()
                audioTrack?.flush()
            } catch (_: Exception) { }
        }
    }

    suspend fun playKeyChirp(isStart: Boolean) = withContext(Dispatchers.IO) {
        try {
            val track = ensureAudioTrack()
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
            }
            if (isStart) {
                val chirp = ImaAdpcmCodec.generateTonePcm(SAMPLE_RATE, 1320.0, 55, 0.18)
                track.write(chirp, 0, chirp.size, AudioTrack.WRITE_BLOCKING)
            } else {
                // Classic dual-tone walkie-talkie Roger Beep
                val tone1 = ImaAdpcmCodec.generateTonePcm(SAMPLE_RATE, 1760.0, 70, 0.20)
                val tone2 = ImaAdpcmCodec.generateTonePcm(SAMPLE_RATE, 2093.0, 95, 0.22)
                track.write(tone1, 0, tone1.size, AudioTrack.WRITE_BLOCKING)
                track.write(tone2, 0, tone2.size, AudioTrack.WRITE_BLOCKING)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Tone synthesis error: ${e.message}")
        }
    }

    private fun ensureAudioTrack(): AudioTrack {
        synchronized(trackLock) {
            val existing = audioTrack
            if (existing != null && existing.state == AudioTrack.STATE_INITIALIZED) {
                return existing
            }
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(CHUNK_SAMPLES * 2)

            val created = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            audioTrack = created
            return created
        }
    }

    fun release() {
        stopCapture()
        synchronized(trackLock) {
            try {
                audioTrack?.stop()
                audioTrack?.release()
            } catch (_: Exception) { }
            audioTrack = null
        }
    }
}
