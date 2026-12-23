package com.example.data.remote

import android.os.Build
import com.example.crypto.PrivoraCryptoEngine
import com.example.data.model.AccountStatus
import com.example.data.model.BlockedUser
import com.example.data.model.DeviceSession
import com.example.data.model.OnlineStatus
import com.example.data.model.PrivateUser
import com.example.data.model.PublicProfile
import com.example.data.model.ReportReason
import com.example.data.model.ReportStatus
import com.example.data.model.ReportTargetType
import com.example.data.preferences.SecurityPreferences
import com.google.firebase.Firebase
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

class UserSecurityRepository(
    private val db: FirebaseFirestore,
    private val prefs: SecurityPreferences
) {
    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in before accessing Firestore.")

    fun observePublicProfile(userId: String): Flow<PublicProfile?> =
        db.collection("public_profiles").document(userId)
            .snapshots()
            .map { snap -> snap.toObject(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                unwrapAndRethrowOrLog(error, OperationType.GET, "public_profiles/$userId", userId)
            }

    fun observeActiveProfiles(): Flow<List<PublicProfile>> = flow {
        val uid = requireUserId()
        val path = "public_profiles"
        emitAll(
            db.collection(path)
                .whereEqualTo("accountStatus", AccountStatus.ACTIVE.name)
                .snapshots()
                .map { snap -> snap.toObjects(PublicProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error -> unwrapAndRethrowOrLog(error, OperationType.LIST, path, uid) }
        )
    }

    fun observePrivateUser(userId: String): Flow<PrivateUser?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { snap -> snap.toObject(PrivateUser::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                unwrapAndRethrowOrLog(error, OperationType.GET, "users/$userId", userId)
            }

    fun observeDevices(userId: String): Flow<List<DeviceSession>> =
        db.collection("users").document(userId).collection("devices")
            .snapshots()
            .map { snap -> snap.toObjects(DeviceSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                unwrapAndRethrowOrLog(error, OperationType.LIST, "users/$userId/devices", userId)
            }

    fun observeBlockedUsers(userId: String): Flow<List<BlockedUser>> =
        db.collection("users").document(userId).collection("blocked")
            .snapshots()
            .map { snap -> snap.toObjects(BlockedUser::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                unwrapAndRethrowOrLog(error, OperationType.LIST, "users/$userId/blocked", userId)
            }

    suspend fun claimProfileAndKeys(
        usernameRaw: String,
        displayNameRaw: String,
        bioRaw: String,
        avatarColorHex: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val username = usernameRaw.trim().lowercase()
        val displayName = displayNameRaw.trim()
        val bio = bioRaw.trim()

        if (!username.matches(Regex("^[a-z0-9_]{3,24}$"))) {
            return Result.failure(IllegalArgumentException("Username must be 3-24 characters (a-z, 0-9, underscore)."))
        }
        if (displayName.isBlank() || displayName.length > 48) {
            return Result.failure(IllegalArgumentException("Display name must be 1-48 characters."))
        }
        if (bio.length > 160) {
            return Result.failure(IllegalArgumentException("Bio must be at most 160 characters."))
        }

        return try {
            val existingClaim = db.collection("usernames").document(username).get().await()
            if (existingClaim.exists() && existingClaim.getString("userId") != uid) {
                return Result.failure(IllegalStateException("@$username is already taken. Choose another username."))
            }

            val keys = prefs.getOrCreateIdentityKeys(uid)
            val deviceId = prefs.getOrCreateDeviceId()

            val existingPublic = db.collection("public_profiles").document(uid).get().await()
            val oldUsername = existingPublic.getString("username")

            if (!existingClaim.exists()) {
                val claimMap = mapOf(
                    "username" to username,
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                db.collection("usernames").document(username).set(claimMap).await()
            }

            if (oldUsername != null && oldUsername != username) {
                runCatching { db.collection("usernames").document(oldUsername).delete().await() }
            }

            if (!existingPublic.exists()) {
                val publicPayload = mapOf(
                    "userId" to uid,
                    "username" to username,
                    "displayName" to displayName,
                    "bio" to bio,
                    "avatarColorHex" to avatarColorHex,
                    "identityPublicKeyB64" to keys.x25519PublicB64,
                    "signingPublicKeyB64" to keys.ed25519PublicB64,
                    "safetyKeyFingerprint" to keys.safetyKeyFingerprint,
                    "showOnlineStatus" to true,
                    "showLastSeen" to true,
                    "onlineStatus" to OnlineStatus.ONLINE.name,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "accountStatus" to AccountStatus.ACTIVE.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.collection("public_profiles").document(uid).set(publicPayload).await()
            } else {
                db.collection("public_profiles").document(uid).update(
                    mapOf(
                        "username" to username,
                        "displayName" to displayName,
                        "bio" to bio,
                        "avatarColorHex" to avatarColorHex,
                        "identityPublicKeyB64" to keys.x25519PublicB64,
                        "signingPublicKeyB64" to keys.ed25519PublicB64,
                        "safetyKeyFingerprint" to keys.safetyKeyFingerprint,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val existingPrivate = db.collection("users").document(uid).get().await()
            val email = auth.currentUser?.email
            val phone = auth.currentUser?.phoneNumber
            if (!existingPrivate.exists()) {
                val privatePayload = mapOf(
                    "userId" to uid,
                    "email" to email,
                    "phoneNumber" to phone,
                    "hideNotificationPreviews" to prefs.getHideNotificationPreviewsSnapshot(),
                    "disappearingDefaultSeconds" to 0L,
                    "accountStatus" to AccountStatus.ACTIVE.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                db.collection("users").document(uid).set(privatePayload).await()
            }

            registerOrRefreshDevice(uid, deviceId, keys.safetyKeyFingerprint)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "public_profiles/$uid")
            Result.failure(e)
        }
    }

    suspend fun registerOrRefreshDevice(
        uid: String,
        deviceId: String,
        keyFingerprint: String
    ): Result<Unit> {
        val path = "users/$uid/devices/$deviceId"
        return try {
            val docRef = db.collection("users").document(uid).collection("devices").document(deviceId)
            val snap = docRef.get().await()
            val deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".take(60)
            if (!snap.exists()) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "deviceName" to deviceName,
                        "platform" to "Android ${Build.VERSION.RELEASE}",
                        "keyFingerprint" to keyFingerprint,
                        "revoked" to false,
                        "lastActiveAt" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "deviceName" to deviceName,
                        "keyFingerprint" to keyFingerprint,
                        "revoked" to false,
                        "lastActiveAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun revokeDevice(deviceId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/devices/$deviceId"
        return try {
            db.collection("users").document(uid).collection("devices").document(deviceId)
                .update(mapOf("revoked" to true, "lastActiveAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePrivacySettings(
        showOnlineStatus: Boolean,
        showLastSeen: Boolean,
        hideNotificationPreviews: Boolean,
        disappearingDefaultSeconds: Long
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            prefs.setHideNotificationPreviews(hideNotificationPreviews)
            val onlineStatus = if (showOnlineStatus) OnlineStatus.ONLINE.name else OnlineStatus.HIDDEN.name
            db.collection("public_profiles").document(uid).update(
                mapOf(
                    "showOnlineStatus" to showOnlineStatus,
                    "showLastSeen" to showLastSeen,
                    "onlineStatus" to onlineStatus,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("users").document(uid).update(
                mapOf(
                    "hideNotificationPreviews" to hideNotificationPreviews,
                    "disappearingDefaultSeconds" to disappearingDefaultSeconds,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun setOnlinePresence(isOnline: Boolean, showOnlineStatus: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        val status = when {
            !showOnlineStatus -> OnlineStatus.HIDDEN.name
            isOnline -> OnlineStatus.ONLINE.name
            else -> OnlineStatus.OFFLINE.name
        }
        try {
            db.collection("public_profiles").document(uid).update(
                mapOf(
                    "onlineStatus" to status,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "public_profiles/$uid")
        }
    }

    suspend fun blockUser(targetUid: String, reason: String = "Blocked by user"): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/blocked/$targetUid"
        return try {
            db.collection("users").document(uid).collection("blocked").document(targetUid)
                .set(
                    mapOf(
                        "userId" to uid,
                        "blockedUserId" to targetUid,
                        "reason" to reason.take(200),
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

    suspend fun unblockUser(targetUid: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/blocked/$targetUid"
        return try {
            db.collection("users").document(uid).collection("blocked").document(targetUid)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun submitReport(
        targetId: String,
        targetType: ReportTargetType,
        reason: ReportReason,
        details: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = db.collection("reports").document()
        return try {
            docRef.set(
                mapOf(
                    "reporterId" to uid,
                    "targetId" to targetId,
                    "targetType" to targetType.name,
                    "reason" to reason.name,
                    "details" to details.trim().take(500),
                    "status" to ReportStatus.OPEN.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    private fun unwrapAndRethrowOrLog(
        error: Throwable,
        op: OperationType,
        path: String,
        expectedUid: String
    ): Nothing {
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
