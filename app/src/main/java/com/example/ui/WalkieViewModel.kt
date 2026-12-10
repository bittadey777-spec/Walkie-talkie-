package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.WalkieAudioEngine
import com.example.data.AudioFrame
import com.example.data.RadioChannel
import com.example.data.Transmission
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.WalkieRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface PttStatus {
    data object Idle : PttStatus
    data object Connecting : PttStatus
    data class Transmitting(val elapsedMs: Long, val frameCount: Int) : PttStatus
    data class Receiving(val speakerName: String) : PttStatus
    data class Busy(val speakerName: String) : PttStatus
}

@OptIn(ExperimentalCoroutinesApi::class)
class WalkieViewModel(
    private val repository: WalkieRepository,
    private val audioEngine: WalkieAudioEngine,
    private val currentUserId: String,
    private val defaultCallsign: String
) : ViewModel() {

    companion object {
        private const val TAG = "WalkieVM"
        private const val STOP_TIMEOUT_MS = 5000L
        private const val MAX_PTT_MS = 60_000L
    }

    val userProfile: StateFlow<UserProfile?> = repository.observeUserProfile(currentUserId)
        .catch { error ->
            val fsErr = unwrapFirestoreError(error)
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing user profile", fsErr ?: error)
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = null
        )

    val channelsState: StateFlow<UiState<List<RadioChannel>>> = repository.observeMyChannels(currentUserId)
        .map<List<RadioChannel>, UiState<List<RadioChannel>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = unwrapFirestoreError(error)
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing channels", root)
            emit(UiState.Error(root.message ?: "Failed to load channels"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    private val _selectedChannelId = MutableStateFlow<String?>(null)

    val selectedChannel: StateFlow<RadioChannel?> = combine(
        channelsState,
        _selectedChannelId
    ) { state, selectedId ->
        val list = (state as? UiState.Success)?.data ?: return@combine null
        list.firstOrNull { it.id == selectedId } ?: list.firstOrNull()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = null
    )

    val transmissionsState: StateFlow<UiState<List<Transmission>>> = selectedChannel
        .flatMapLatest { channel ->
            if (channel == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeTransmissions(channel.id, currentUserId)
                    .map<List<Transmission>, UiState<List<Transmission>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsErr = unwrapFirestoreError(error)
                        if (fsErr == null && error is CancellationException) throw error
                        val root = fsErr ?: error
                        Log.w(TAG, "Error observing transmissions", root)
                        emit(UiState.Error(root.message ?: "Failed to load transmissions"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val liveAmplitude: StateFlow<Float> = audioEngine.liveAmplitude

    private val _isTransmittingLocal = MutableStateFlow(false)
    private val _isConnectingPtt = MutableStateFlow(false)
    private val _txElapsedMs = MutableStateFlow(0L)
    private val _txFrameCount = MutableStateFlow(0)

    val pttStatus: StateFlow<PttStatus> = combine(
        selectedChannel,
        _isTransmittingLocal,
        _isConnectingPtt,
        _txElapsedMs,
        _txFrameCount
    ) { channel, isTx, isConn, elapsed, frames ->
        when {
            isConn -> PttStatus.Connecting
            isTx -> PttStatus.Transmitting(elapsed, frames)
            channel != null && channel.activeSpeakerId.isNotBlank() && channel.activeSpeakerId != currentUserId -> {
                if (channel.activeTransmissionId.isNotBlank()) {
                    PttStatus.Receiving(channel.activeSpeakerName.ifBlank { "REMOTE UNIT" })
                } else {
                    PttStatus.Busy(channel.activeSpeakerName.ifBlank { "REMOTE UNIT" })
                }
            }
            else -> PttStatus.Idle
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = PttStatus.Idle
    )

    private val _latchMode = MutableStateFlow(false)
    val latchMode: StateFlow<Boolean> = _latchMode.asStateFlow()

    private val _playingTransmissionId = MutableStateFlow<String?>(null)
    val playingTransmissionId: StateFlow<String?> = _playingTransmissionId.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var activeTxId: String? = null
    private var activeTxChannelId: String? = null
    private var txStartTimeMs: Long = 0L
    private var txTimerJob: Job? = null
    private val txWaveform = mutableListOf<Int>()
    private var txFramesSent = 0

    private var liveRxJob: Job? = null
    private var liveRxTxId: String? = null
    private var replayJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(defaultCallsign)
        }
        observeIncomingLiveAudio()
    }

    private fun observeIncomingLiveAudio() {
        viewModelScope.launch {
            selectedChannel.collect { channel ->
                val incomingTxId = channel?.activeTransmissionId?.takeIf {
                    it.isNotBlank() && channel.activeSpeakerId != currentUserId
                }

                if (incomingTxId == null) {
                    if (liveRxTxId != null) {
                        liveRxJob?.cancel()
                        liveRxJob = null
                        liveRxTxId = null
                        audioEngine.clearPlaybackAmplitude()
                    }
                    return@collect
                }

                if (incomingTxId == liveRxTxId) return@collect

                liveRxJob?.cancel()
                liveRxTxId = incomingTxId
                val chId = channel.id

                liveRxJob = viewModelScope.launch {
                    val frameQueue = Channel<AudioFrame>(Channel.UNLIMITED)
                    val playedSeqs = HashSet<Long>()
                    val playConsumer = launch {
                        for (frame in frameQueue) {
                            audioEngine.playEncodedFrame(frame.audioBase64, frame.rmsLevel.toInt())
                        }
                    }

                    try {
                        repository.observeTransmissionFrames(chId, incomingTxId, currentUserId)
                            .catch { error ->
                                val fsErr = unwrapFirestoreError(error)
                                if (fsErr == null && error is CancellationException) throw error
                                Log.w(TAG, "Live RX stream error", fsErr ?: error)
                            }
                            .collect { frames ->
                                for (frame in frames) {
                                    if (playedSeqs.add(frame.seq)) {
                                        frameQueue.send(frame)
                                    }
                                }
                            }
                    } finally {
                        frameQueue.close()
                        playConsumer.cancel()
                        audioEngine.clearPlaybackAmplitude()
                        if (userProfile.value?.rogerBeepEnabled == true && playedSeqs.isNotEmpty()) {
                            audioEngine.playKeyChirp(isStart = false)
                        }
                    }
                }
            }
        }
    }

    fun selectChannel(channelId: String) {
        if (_isTransmittingLocal.value || _isConnectingPtt.value) {
            stopPtt()
        }
        _selectedChannelId.value = channelId
    }

    fun toggleLatchMode() {
        _latchMode.value = !_latchMode.value
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun startPtt() {
        if (_isTransmittingLocal.value || _isConnectingPtt.value) return
        val channel = selectedChannel.value ?: run {
            _statusMessage.value = "Create or join a radio channel first."
            return
        }
        if (channel.activeSpeakerId.isNotBlank() && channel.activeSpeakerId != currentUserId) {
            _statusMessage.value = "${channel.activeSpeakerName.ifBlank { "Another unit" }} is currently transmitting."
            return
        }

        stopReplay()
        _isConnectingPtt.value = true
        val speakerName = userProfile.value?.callsign ?: defaultCallsign

        viewModelScope.launch {
            val claimResult = repository.startPttTransmission(channel, speakerName)
            claimResult.onFailure { err ->
                _isConnectingPtt.value = false
                _statusMessage.value = err.localizedMessage ?: "Channel busy—try again."
                return@launch
            }

            val txId = claimResult.getOrThrow()
            activeTxId = txId
            activeTxChannelId = channel.id
            txStartTimeMs = System.currentTimeMillis()
            txFramesSent = 0
            txWaveform.clear()
            _txElapsedMs.value = 0L
            _txFrameCount.value = 0
            _isConnectingPtt.value = false
            _isTransmittingLocal.value = true

            if (userProfile.value?.rogerBeepEnabled != false) {
                audioEngine.playKeyChirp(isStart = true)
            }

            txTimerJob?.cancel()
            txTimerJob = launch {
                while (_isTransmittingLocal.value) {
                    val elapsed = System.currentTimeMillis() - txStartTimeMs
                    _txElapsedMs.value = elapsed
                    if (elapsed >= MAX_PTT_MS) {
                        stopPtt()
                        break
                    }
                    delay(100L)
                }
            }

            val membersSnapshot = channel.memberUids
            audioEngine.startCapture(
                scope = viewModelScope,
                onChunkEncoded = { chunk ->
                    if (chunk.seq <= 500) {
                        txWaveform.add(chunk.rmsLevel)
                        txFramesSent++
                        _txFrameCount.value = txFramesSent
                        repository.uploadAudioFrame(
                            channelId = channel.id,
                            transmissionId = txId,
                            memberUids = membersSnapshot,
                            seq = chunk.seq,
                            base64Payload = chunk.base64Payload,
                            rmsLevel = chunk.rmsLevel
                        )
                    }
                },
                onError = { msg ->
                    _statusMessage.value = msg
                    stopPtt()
                }
            )
        }
    }

    fun stopPtt() {
        if (!_isTransmittingLocal.value && !_isConnectingPtt.value) return
        _isConnectingPtt.value = false
        _isTransmittingLocal.value = false
        txTimerJob?.cancel()
        txTimerJob = null
        audioEngine.stopCapture()

        val chId = activeTxChannelId ?: selectedChannel.value?.id
        val txId = activeTxId
        val duration = (System.currentTimeMillis() - txStartTimeMs).coerceAtLeast(0L)
        val count = txFramesSent
        val waveCopy = txWaveform.toList()

        activeTxId = null
        activeTxChannelId = null
        _txElapsedMs.value = 0L
        _txFrameCount.value = 0

        if (chId != null) {
            viewModelScope.launch {
                if (userProfile.value?.rogerBeepEnabled != false) {
                    audioEngine.playKeyChirp(isStart = false)
                }
                repository.finishPttTransmission(
                    channelId = chId,
                    transmissionId = txId,
                    durationMs = duration,
                    frameCount = count,
                    waveform = waveCopy
                )

                // Solo Radio Check: if monitorSelfEnabled is on, play back the just-streamed audio
                if (userProfile.value?.monitorSelfEnabled == true && txId != null && count > 0) {
                    delay(250L)
                    replayTransmissionById(chId, txId)
                }
            }
        }
    }

    fun replayTransmission(transmission: Transmission) {
        if (_playingTransmissionId.value == transmission.id) {
            stopReplay()
            return
        }
        replayTransmissionById(transmission.channelId, transmission.id)
    }

    private fun replayTransmissionById(channelId: String, transmissionId: String) {
        stopReplay()
        _playingTransmissionId.value = transmissionId
        replayJob = viewModelScope.launch {
            try {
                val framesResult = repository.fetchTransmissionFrames(channelId, transmissionId)
                val frames = framesResult.getOrElse { err ->
                    _statusMessage.value = err.localizedMessage ?: "Failed to load audio frames."
                    return@launch
                }
                if (frames.isEmpty()) {
                    _statusMessage.value = "No audio frames recorded in this clip."
                    return@launch
                }
                for (frame in frames) {
                    audioEngine.playEncodedFrame(frame.audioBase64, frame.rmsLevel.toInt())
                }
                if (userProfile.value?.rogerBeepEnabled != false) {
                    audioEngine.playKeyChirp(isStart = false)
                }
            } finally {
                audioEngine.clearPlaybackAmplitude()
                if (_playingTransmissionId.value == transmissionId) {
                    _playingTransmissionId.value = null
                }
            }
        }
    }

    fun stopReplay() {
        replayJob?.cancel()
        replayJob = null
        _playingTransmissionId.value = null
        audioEngine.stopPlayback()
    }

    fun createChannel(name: String, frequencyLabel: String, customCode: String?) {
        viewModelScope.launch {
            val result = repository.createChannel(name, frequencyLabel, customCode)
            result.onSuccess { ch ->
                _selectedChannelId.value = ch.id
                _statusMessage.value = "Channel ${ch.name} (${ch.channelCode}) ready."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Could not create channel."
            }
        }
    }

    fun joinChannel(code: String) {
        viewModelScope.launch {
            val result = repository.joinChannelByCode(code)
            result.onSuccess { ch ->
                _selectedChannelId.value = ch.id
                _statusMessage.value = "Tuned to ${ch.name} (${ch.channelCode})."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Could not join channel."
            }
        }
    }

    fun leaveOrDeleteChannel(channel: RadioChannel) {
        viewModelScope.launch {
            val result = repository.leaveOrDeleteChannel(channel)
            result.onSuccess {
                if (_selectedChannelId.value == channel.id) {
                    _selectedChannelId.value = null
                }
                _statusMessage.value = if (channel.ownerId == currentUserId) {
                    "Deleted channel ${channel.name}."
                } else {
                    "Left channel ${channel.name}."
                }
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to update channel."
            }
        }
    }

    fun updateSettings(callsign: String, rogerBeep: Boolean, monitorSelf: Boolean) {
        viewModelScope.launch {
            val result = repository.updateUserSettings(callsign, rogerBeep, monitorSelf)
            result.onSuccess {
                _statusMessage.value = "Radio settings saved."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to save settings."
            }
        }
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? {
        return generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
    }

    override fun onCleared() {
        super.onCleared()
        liveRxJob?.cancel()
        replayJob?.cancel()
        txTimerJob?.cancel()
        audioEngine.release()
    }
}
