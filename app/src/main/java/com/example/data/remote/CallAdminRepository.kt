package com.example.data.remote

import com.example.crypto.PrivoraCryptoEngine
import com.example.data.model.AccountStatus
import com.example.data.model.CallSession
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.ChatStatus
import com.example.data.model.ChatThread
import com.example.data.model.ChatType
import com.example.data.model.IceCandidateRecord
import com.example.data.model.ModerationReport
import com.example.data.model.PrivateUser
import com.example.data.model.PublicProfile
import com.example.data.model.ReportStatus
import com.example.data.preferences.SecurityPreferences
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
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

class CallAdminRepository(
    private val db: FirebaseFirestore,
    private val prefs: SecurityPreferences
) {
    private val auth = Firebase.auth

    companion object {
        private const val BOOTSTRAPPED_ADMIN_EMAIL = "ayushyadav87578608@gmail.com"
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in.")

    // --- WebRTC Signaling & Call History ---

    fun observeCalls(): Flow<List<CallSession>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("calls")
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> unwrapError(error, OperationType.LIST, "calls", uid) }
        )
    }

    fun observeIceCandidates(callId: String): Flow<List<IceCandidateRecord>> = flow {
        val uid = requireUserId()
        val path = "calls/$callId/candidates"
        emitAll(
            db.collection("calls").document(callId).collection("candidates")
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snap -> snap.toObjects(IceCandidateRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error -> unwrapError(error, OperationType.LIST, path, uid) }
        )
    }

    suspend fun createCallOffer(
        calleeUid: String,
        callType: CallType,
        offerSdp: String
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val myKeys = prefs.getIdentityKeysIfPresent(uid)
            ?: return Result.failure(IllegalStateException("Identity keys missing"))

        val callRef = db.collection("calls").document()
        return try {
            val peerProfile = db.collection("public_profiles").document(calleeUid).get().await()
                .toObject(PublicProfile::class.java)
                ?: return Result.failure(IllegalStateException("Recipient public key not found"))

            val env = PrivoraCryptoEngine.encryptDirectMessage(
                plaintext = offerSdp,
                aad = "CALL-OFFER|${callRef.id}|$uid",
                senderX25519PrivB64 = myKeys.x25519PrivateB64,
                recipientX25519PubB64 = peerProfile.identityPublicKeyB64,
                senderEd25519PrivB64 = myKeys.ed25519PrivateB64
            )

            callRef.set(
                mapOf(
                    "callerId" to uid,
                    "calleeId" to calleeUid,
                    "participantUids" to listOf(uid, calleeUid),
                    "callType" to callType.name,
                    "status" to CallStatus.RINGING.name,
                    "encryptedOfferSdp" to env.ciphertextB64,
                    "offerIvB64" to env.ivB64,
                    "ephemeralPubKeyB64" to env.ephemeralPubKeyB64,
                    "durationSeconds" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(callRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, callRef.path)
            Result.failure(e)
        }
    }

    suspend fun decryptCallSdp(
        call: CallSession,
        encryptedSdp: String,
        ivB64: String,
        ephPubB64: String,
        isOffer: Boolean
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val myKeys = prefs.getIdentityKeysIfPresent(uid)
            ?: return Result.failure(IllegalStateException("Identity keys missing"))
        val peerUid = if (call.callerId == uid) call.calleeId else call.callerId
        val aadPrefix = if (isOffer) "CALL-OFFER|${call.id}|${call.callerId}" else "CALL-ANSWER|${call.id}|${call.calleeId}"

        return try {
            val peerProfile = db.collection("public_profiles").document(peerUid).get().await()
                .toObject(PublicProfile::class.java)
                ?: return Result.failure(IllegalStateException("Peer profile missing"))

            val sdp = PrivoraCryptoEngine.decryptDirectMessage(
                ciphertextB64 = encryptedSdp,
                ivB64 = ivB64,
                ephemeralPubKeyB64 = ephPubB64,
                aad = aadPrefix,
                senderSignatureB64 = "",
                myX25519PrivB64 = myKeys.x25519PrivateB64,
                peerX25519PubB64 = peerProfile.identityPublicKeyB64,
                senderEd25519PubB64 = null
            )
            Result.success(sdp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitCallAnswer(call: CallSession, answerSdp: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val myKeys = prefs.getIdentityKeysIfPresent(uid)
            ?: return Result.failure(IllegalStateException("Identity keys missing"))
        return try {
            val peerProfile = db.collection("public_profiles").document(call.callerId).get().await()
                .toObject(PublicProfile::class.java)
                ?: return Result.failure(IllegalStateException("Caller key missing"))

            val env = PrivoraCryptoEngine.encryptDirectMessage(
                plaintext = answerSdp,
                aad = "CALL-ANSWER|${call.id}|$uid",
                senderX25519PrivB64 = myKeys.x25519PrivateB64,
                recipientX25519PubB64 = peerProfile.identityPublicKeyB64,
                senderEd25519PrivB64 = myKeys.ed25519PrivateB64
            )
            db.collection("calls").document(call.id).update(
                mapOf(
                    "status" to CallStatus.ACTIVE.name,
                    "encryptedAnswerSdp" to env.ciphertextB64,
                    "answerIvB64" to env.ivB64,
                    "ephemeralPubKeyB64" to env.ephemeralPubKeyB64,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "calls/${call.id}")
            Result.failure(e)
        }
    }

    suspend fun endCall(callId: String, finalStatus: CallStatus, durationSeconds: Long): Result<Unit> {
        val path = "calls/$callId"
        return try {
            db.document(path).update(
                mapOf(
                    "status" to finalStatus.name,
                    "durationSeconds" to durationSeconds.coerceIn(0L, 86400L),
                    "endedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendIceCandidate(
        callId: String,
        participantUids: List<String>,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidate: String
    ) {
        val uid = auth.currentUser?.uid ?: return
        val candRef = db.collection("calls").document(callId).collection("candidates").document()
        try {
            candRef.set(
                mapOf(
                    "senderId" to uid,
                    "participantUids" to participantUids,
                    "sdpMid" to sdpMid.take(64),
                    "sdpMLineIndex" to sdpMLineIndex.toLong(),
                    "candidate" to candidate.take(2048),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, candRef.path)
        }
    }

    // --- Admin Dashboard (Zero Plaintext Private Message Access) ---

    suspend fun isCurrentUserAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        if (user.isEmailVerified && user.email == BOOTSTRAPPED_ADMIN_EMAIL) return true
        return runCatching {
            db.collection("admins").document(user.uid).get().await().exists()
        }.getOrDefault(false)
    }

    fun observeAllUsersForAdmin(): Flow<List<PrivateUser>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snap -> snap.toObjects(PrivateUser::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error -> unwrapError(error, OperationType.LIST, "users", uid) }
        )
    }

    fun observeAllProfilesForAdmin(): Flow<List<PublicProfile>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("public_profiles")
                .snapshots()
                .map { snap -> snap.toObjects(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error -> unwrapError(error, OperationType.LIST, "public_profiles", uid) }
        )
    }

    fun observeAllGroupsForAdmin(): Flow<List<ChatThread>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("chats")
                .whereEqualTo("chatType", ChatType.GROUP.name)
                .snapshots()
                .map { snap -> snap.toObjects(ChatThread::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error -> unwrapError(error, OperationType.LIST, "chats", uid) }
        )
    }

    fun observeAllReportsForAdmin(): Flow<List<ModerationReport>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("reports")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ModerationReport::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> unwrapError(error, OperationType.LIST, "reports", uid) }
        )
    }

    suspend fun moderateUserAccount(targetUid: String, newStatus: AccountStatus): Result<Unit> {
        return try {
            db.collection("public_profiles").document(targetUid).update(
                mapOf("accountStatus" to newStatus.name, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            db.collection("users").document(targetUid).update(
                mapOf("accountStatus" to newStatus.name, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$targetUid")
            Result.failure(e)
        }
    }

    suspend fun moderateGroupStatus(chatId: String, newStatus: ChatStatus): Result<Unit> {
        return try {
            db.collection("chats").document(chatId).update(
                mapOf("status" to newStatus.name, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun resolveReport(reportId: String, status: ReportStatus, adminNote: String): Result<Unit> {
        return try {
            db.collection("reports").document(reportId).update(
                mapOf(
                    "status" to status.name,
                    "adminNote" to adminNote.take(500),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "reports/$reportId")
            Result.failure(e)
        }
    }

    private fun unwrapError(error: Throwable, op: OperationType, path: String, expectedUid: String): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(ex, op, path)
        }
        throw error
    }
}
