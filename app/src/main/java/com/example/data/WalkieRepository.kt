package com.example.data

import android.content.Context
import com.example.R
import com.example.audio.WalkieAudioEngine
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

class WalkieRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        if (uid != userId || uid.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(defaultCallsign: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeCallsign = sanitizeCallsign(defaultCallsign)
                val payload = mapOf(
                    "userId" to uid,
                    "callsign" to safeCallsign,
                    "rogerBeepEnabled" to true,
                    "monitorSelfEnabled" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateUserSettings(
        callsign: String,
        rogerBeepEnabled: Boolean,
        monitorSelfEnabled: Boolean
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val cleanCallsign = sanitizeCallsign(callsign)
            require(cleanCallsign.length in 2..30) { "Callsign must be 2 to 30 characters." }
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "callsign" to cleanCallsign,
                    "rogerBeepEnabled" to rogerBeepEnabled,
                    "monitorSelfEnabled" to monitorSelfEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    fun observeMyChannels(userId: String): Flow<List<RadioChannel>> = flow {
        val uid = requireUserId()
        if (uid != userId || uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "channels"
        emitAll(
            db.collection("channels")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RadioChannel::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun createChannel(
        name: String,
        frequencyLabel: String,
        requestedCode: String? = null
    ): Result<RadioChannel> {
        var docPath = "channels"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(40)
            val cleanFreq = frequencyLabel.trim().take(24)
            require(cleanName.length in 2..40) { "Channel name must be 2 to 40 characters." }
            require(cleanFreq.length in 3..24) { "Frequency label must be 3 to 24 characters." }

            val code = if (!requestedCode.isNullOrBlank()) {
                normalizeChannelCode(requestedCode)
            } else {
                generateRandomCode()
            }
            require(code.length in 4..16 && code.matches(Regex("^[A-Z0-9_\\-]+$"))) {
                "Channel code must be 4-16 letters/numbers (A-Z, 0-9)."
            }

            val docRef = db.collection("channels").document(code)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                return Result.failure(IllegalStateException("Channel code $code already exists. Try another code or join it."))
            }

            val payload = mapOf(
                "ownerId" to uid,
                "name" to cleanName,
                "frequencyLabel" to cleanFreq,
                "channelCode" to code,
                "memberUids" to listOf(uid),
                "activeSpeakerId" to "",
                "activeSpeakerName" to "",
                "activeTransmissionId" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()

            val created = RadioChannel(
                id = code,
                ownerId = uid,
                name = cleanName,
                frequencyLabel = cleanFreq,
                channelCode = code,
                memberUids = listOf(uid)
            )
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun joinChannelByCode(rawCode: String): Result<RadioChannel> {
        val code = normalizeChannelCode(rawCode)
        var docPath = "channels/$code"
        return try {
            val uid = requireUserId()
            require(code.length in 4..16 && code.matches(Regex("^[A-Z0-9_\\-]+$"))) {
                "Enter a valid 4-16 character channel code."
            }
            val docRef = db.collection("channels").document(code)
            docPath = docRef.path
            val snap = docRef.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalArgumentException("No channel found with code $code."))
            }
            val channel = snap.toObject(RadioChannel::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Unable to read channel $code."))

            if (uid in channel.memberUids) {
                return Result.success(channel)
            }
            if (channel.memberUids.size >= 50) {
                return Result.failure(IllegalStateException("Channel $code is at maximum capacity (50 members)."))
            }

            val updatedMembers = channel.memberUids + uid
            docRef.update(
                mapOf(
                    "memberUids" to updatedMembers,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(channel.copy(memberUids = updatedMembers))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun leaveOrDeleteChannel(channel: RadioChannel): Result<Unit> {
        val docPath = "channels/${channel.id}"
        return try {
            val uid = requireUserId()
            require(channel.id.isNotBlank()) { "Channel ID cannot be blank." }
            val docRef = db.collection("channels").document(channel.id)
            if (channel.ownerId == uid) {
                docRef.delete().await()
            } else {
                val updatedMembers = channel.memberUids.filter { it != uid }
                docRef.update(
                    mapOf(
                        "memberUids" to updatedMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeTransmissions(channelId: String, userId: String): Flow<List<Transmission>> = flow {
        val uid = requireUserId()
        if (uid != userId || uid.isBlank() || channelId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "channels/$channelId/transmissions"
        emitAll(
            db.collection("channels").document(channelId).collection("transmissions")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Transmission::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                        .take(25)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeTransmissionFrames(channelId: String, transmissionId: String, userId: String): Flow<List<AudioFrame>> = flow {
        val uid = requireUserId()
        if (uid != userId || uid.isBlank() || channelId.isBlank() || transmissionId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "channels/$channelId/transmissions/$transmissionId/frames"
        emitAll(
            db.collection("channels").document(channelId)
                .collection("transmissions").document(transmissionId)
                .collection("frames")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(AudioFrame::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.seq }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun fetchTransmissionFrames(channelId: String, transmissionId: String): Result<List<AudioFrame>> {
        val path = "channels/$channelId/transmissions/$transmissionId/frames"
        return try {
            val uid = requireUserId()
            require(channelId.isNotBlank() && transmissionId.isNotBlank())
            val snap = db.collection("channels").document(channelId)
                .collection("transmissions").document(transmissionId)
                .collection("frames")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val frames = snap.toObjects(AudioFrame::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedBy { it.seq }
            Result.success(frames)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun startPttTransmission(
        channel: RadioChannel,
        speakerName: String
    ): Result<String> {
        val channelPath = "channels/${channel.id}"
        return try {
            val uid = requireUserId()
            require(channel.id.isNotBlank()) { "Channel ID required." }
            val cleanSpeaker = sanitizeCallsign(speakerName).take(40)
            val txRef = db.collection("channels").document(channel.id)
                .collection("transmissions").document()
            val txId = txRef.id

            // 1. Claim channel PTT floor
            db.collection("channels").document(channel.id).update(
                mapOf(
                    "activeSpeakerId" to uid,
                    "activeSpeakerName" to cleanSpeaker,
                    "activeTransmissionId" to txId,
                    "pttStartedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // 2. Create LIVE transmission document
            val safeMembers = if (uid in channel.memberUids) channel.memberUids else channel.memberUids + uid
            txRef.set(
                mapOf(
                    "channelId" to channel.id,
                    "speakerId" to uid,
                    "speakerName" to cleanSpeaker,
                    "memberUids" to safeMembers.take(50),
                    "status" to TransmissionStatus.LIVE.name,
                    "durationMs" to 0L,
                    "frameCount" to 0L,
                    "sampleRate" to WalkieAudioEngine.SAMPLE_RATE.toLong(),
                    "waveform" to emptyList<Long>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(txId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, channelPath)
            Result.failure(e)
        }
    }

    suspend fun uploadAudioFrame(
        channelId: String,
        transmissionId: String,
        memberUids: List<String>,
        seq: Int,
        base64Payload: String,
        rmsLevel: Int
    ): Result<Unit> {
        val frameId = "f_${seq.toString().padStart(4, '0')}"
        val path = "channels/$channelId/transmissions/$transmissionId/frames/$frameId"
        return try {
            val uid = requireUserId()
            val safeMembers = (if (uid in memberUids) memberUids else memberUids + uid).take(50)
            val clampedSeq = seq.coerceIn(0, 500).toLong()
            val clampedRms = rmsLevel.coerceIn(0, 100).toLong()
            require(base64Payload.isNotEmpty() && base64Payload.length <= 48_000) {
                "Frame payload size out of bounds."
            }

            db.collection("channels").document(channelId)
                .collection("transmissions").document(transmissionId)
                .collection("frames").document(frameId)
                .set(
                    mapOf(
                        "transmissionId" to transmissionId,
                        "speakerId" to uid,
                        "memberUids" to safeMembers,
                        "seq" to clampedSeq,
                        "encoding" to WalkieAudioEngine.ENCODING_NAME,
                        "audioBase64" to base64Payload,
                        "rmsLevel" to clampedRms,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun finishPttTransmission(
        channelId: String,
        transmissionId: String?,
        durationMs: Long,
        frameCount: Int,
        waveform: List<Int>
    ): Result<Unit> {
        val channelPath = "channels/$channelId"
        return try {
            requireUserId()
            if (!transmissionId.isNullOrBlank()) {
                val txRef = db.collection("channels").document(channelId)
                    .collection("transmissions").document(transmissionId)
                val safeDuration = durationMs.coerceIn(0L, 120_000L)
                val safeCount = frameCount.coerceIn(0, 500).toLong()
                val safeWave = downsampleWaveform(waveform, 40).map { it.coerceIn(0, 100).toLong() }
                try {
                    txRef.update(
                        mapOf(
                            "status" to TransmissionStatus.ENDED.name,
                            "durationMs" to safeDuration,
                            "frameCount" to safeCount,
                            "waveform" to safeWave,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.UPDATE, txRef.path)
                }
            }

            db.collection("channels").document(channelId).update(
                mapOf(
                    "activeSpeakerId" to "",
                    "activeSpeakerName" to "",
                    "activeTransmissionId" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, channelPath)
            Result.failure(e)
        }
    }

    private fun handleFlowError(error: Throwable, operationType: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    private fun downsampleWaveform(samples: List<Int>, maxBars: Int): List<Int> {
        if (samples.size <= maxBars) return samples
        val step = samples.size.toFloat() / maxBars
        return List(maxBars) { idx ->
            val start = (idx * step).toInt().coerceIn(0, samples.lastIndex)
            val end = (((idx + 1) * step).toInt()).coerceIn(start + 1, samples.size)
            samples.subList(start, end).maxOrNull() ?: 0
        }
    }

    companion object {
        fun normalizeChannelCode(raw: String): String {
            return raw.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9_\\-]"), "")
        }

        fun sanitizeCallsign(raw: String): String {
            val cleaned = raw.trim().replace(Regex("\\s+"), " ").take(30)
            return if (cleaned.length >= 2) cleaned else "UNIT-01"
        }

        fun generateRandomCode(): String {
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            return (1..6).map { chars.random() }.joinToString("")
        }
    }
}
