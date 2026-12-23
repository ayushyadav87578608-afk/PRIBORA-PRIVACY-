package com.example.data.remote

import com.example.crypto.PrivoraCryptoEngine
import com.example.data.model.ChatStatus
import com.example.data.model.ChatThread
import com.example.data.model.ChatType
import com.example.data.model.DecryptedMessage
import com.example.data.model.DecryptedMessagePayload
import com.example.data.model.EncryptedMediaBlob
import com.example.data.model.EncryptedMessage
import com.example.data.model.MemberKeyEnvelope
import com.example.data.model.MessageType
import com.example.data.model.PublicProfile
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Date

@Serializable
private data class WireMessagePayload(
    val text: String = "",
    val fileName: String? = null,
    val mimeType: String? = null,
    val mediaKeyB64: String? = null,
    val mediaIvB64: String? = null,
    val mediaSha256B64: String? = null,
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L
)

class MessagingRepository(
    private val db: FirebaseFirestore,
    private val prefs: SecurityPreferences
) {
    private val auth = Firebase.auth
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in.")

    fun observeChats(): Flow<List<ChatThread>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("chats")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatThread::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareByDescending<ChatThread> { uid in it.pinnedByUids }
                                .thenByDescending { it.lastMessageAt ?: it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                        )
                }
                .catch { error -> unwrapError(error, OperationType.LIST, "chats", uid) }
        )
    }

    fun observeChat(chatId: String): Flow<ChatThread?> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("chats").document(chatId)
                .snapshots()
                .map { snap -> snap.toObject(ChatThread::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error -> unwrapError(error, OperationType.GET, "chats/$chatId", uid) }
        )
    }

    fun observeEncryptedMessages(chatId: String): Flow<List<EncryptedMessage>> = flow {
        val uid = requireUserId()
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    val now = Date()
                    snap.toObjects(EncryptedMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { msg ->
                            uid !in msg.deletedForUids &&
                                (msg.expiresAt == null || msg.expiresAt.toDate().after(now))
                        }
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> unwrapError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeMemberKey(chatId: String, uid: String): Flow<MemberKeyEnvelope?> =
        db.collection("chats").document(chatId).collection("memberKeys").document(uid)
            .snapshots()
            .map { snap -> snap.toObject(MemberKeyEnvelope::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error -> unwrapError(error, OperationType.GET, "chats/$chatId/memberKeys/$uid", uid) }

    suspend fun decryptMessage(
        msg: EncryptedMessage,
        chat: ChatThread,
        currentUid: String,
        profilesByUid: Map<String, PublicProfile>,
        cachedGroupKeys: MutableMap<String, String>
    ): DecryptedMessage {
        if (msg.deletedForEveryone) {
            return DecryptedMessage(
                raw = msg,
                payload = DecryptedMessagePayload(text = "This message was deleted")
            )
        }

        val myKeys = prefs.getIdentityKeysIfPresent(currentUid)
            ?: return DecryptedMessage(
                raw = msg,
                payload = DecryptedMessagePayload(
                    text = "[Identity keys unavailable on this device]",
                    verificationFailed = true
                )
            )

        val senderProfile = profilesByUid[msg.senderId]

        return try {
            val plaintextJson = if (chat.safeChatType() == ChatType.DIRECT) {
                val peerUid = if (msg.senderId == currentUid) {
                    chat.memberUids.firstOrNull { it != currentUid } ?: currentUid
                } else {
                    msg.senderId
                }
                val peerProfile = profilesByUid[peerUid]
                    ?: db.collection("public_profiles").document(peerUid).get().await()
                        .toObject(PublicProfile::class.java)
                val peerPub = peerProfile?.identityPublicKeyB64
                    ?: return DecryptedMessage(
                        raw = msg,
                        payload = DecryptedMessagePayload(text = "[Peer key missing]", verificationFailed = true)
                    )

                PrivoraCryptoEngine.decryptDirectMessage(
                    ciphertextB64 = msg.ciphertextB64,
                    ivB64 = msg.ivB64,
                    ephemeralPubKeyB64 = msg.ephemeralPubKeyB64,
                    aad = msg.aad,
                    senderSignatureB64 = msg.senderSignatureB64,
                    myX25519PrivB64 = myKeys.x25519PrivateB64,
                    peerX25519PubB64 = peerPub,
                    senderEd25519PubB64 = senderProfile?.signingPublicKeyB64
                )
            } else {
                val cacheKey = "${chat.id}:${msg.keyVersion}"
                val groupKeyB64 = cachedGroupKeys[cacheKey] ?: run {
                    val envelope = db.collection("chats").document(chat.id)
                        .collection("memberKeys").document(currentUid)
                        .get().await()
                        .toObject(MemberKeyEnvelope::class.java)
                        ?: return DecryptedMessage(
                            raw = msg,
                            payload = DecryptedMessagePayload(
                                text = "[Encrypted for current group members only]",
                                verificationFailed = true
                            )
                        )
                    val unwrapped = PrivoraCryptoEngine.unwrapGroupKey(
                        wrappedKeyCiphertextB64 = envelope.wrappedKeyCiphertextB64,
                        ivB64 = envelope.ivB64,
                        ephemeralPubKeyB64 = envelope.ephemeralPubKeyB64,
                        chatId = chat.id,
                        keyVersion = envelope.keyVersion.toInt(),
                        myX25519PrivB64 = myKeys.x25519PrivateB64
                    )
                    cachedGroupKeys["${chat.id}:${envelope.keyVersion}"] = unwrapped
                    if (envelope.keyVersion == msg.keyVersion) unwrapped else return DecryptedMessage(
                        raw = msg,
                        payload = DecryptedMessagePayload(
                            text = "[Rotated group key v${msg.keyVersion} — cannot decrypt prior epoch]",
                            verificationFailed = true
                        )
                    )
                }

                PrivoraCryptoEngine.decryptGroupMessage(
                    ciphertextB64 = msg.ciphertextB64,
                    ivB64 = msg.ivB64,
                    saltB64 = msg.ephemeralPubKeyB64,
                    aad = msg.aad,
                    senderSignatureB64 = msg.senderSignatureB64,
                    groupKeyB64 = groupKeyB64,
                    senderEd25519PubB64 = senderProfile?.signingPublicKeyB64
                )
            }

            val wire = runCatching { json.decodeFromString<WireMessagePayload>(plaintextJson) }
                .getOrElse { WireMessagePayload(text = plaintextJson) }

            DecryptedMessage(
                raw = msg,
                payload = DecryptedMessagePayload(
                    text = wire.text,
                    fileName = wire.fileName,
                    mimeType = wire.mimeType,
                    mediaKeyB64 = wire.mediaKeyB64,
                    mediaIvB64 = wire.mediaIvB64,
                    mediaSha256B64 = wire.mediaSha256B64,
                    durationMs = wire.durationMs,
                    sizeBytes = wire.sizeBytes
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            DecryptedMessage(
                raw = msg,
                payload = DecryptedMessagePayload(
                    text = "[Unable to decrypt message — key verification failed]",
                    verificationFailed = true
                )
            )
        }
    }

    suspend fun getOrCreateDirectChat(peerUid: String): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val sorted = listOf(uid, peerUid).sorted()
        val chatId = "dm_${sorted[0]}_${sorted[1]}".take(120)
        return try {
            val docRef = db.collection("chats").document(chatId)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val payload = mapOf(
                    "chatType" to ChatType.DIRECT.name,
                    "title" to "",
                    "memberUids" to sorted,
                    "adminUids" to sorted,
                    "onlyAdminsCanSend" to false,
                    "onlyAdminsCanAddMembers" to false,
                    "disappearingSeconds" to 0L,
                    "keyVersion" to 1L,
                    "pinnedByUids" to emptyList<String>(),
                    "archivedByUids" to emptyList<String>(),
                    "typingUids" to emptyList<String>(),
                    "status" to ChatStatus.ACTIVE.name,
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun createGroupChat(
        title: String,
        description: String,
        memberProfiles: List<PublicProfile>,
        disappearingSeconds: Long = 0L,
        onlyAdminsCanSend: Boolean = false,
        onlyAdminsCanAddMembers: Boolean = true
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val trimmedTitle = title.trim()
        if (trimmedTitle.isBlank() || trimmedTitle.length > 64) {
            return Result.failure(IllegalArgumentException("Group title must be 1-64 characters."))
        }
        val allMembers = (memberProfiles.map { it.userId } + uid).distinct()
        if (allMembers.size > 50) {
            return Result.failure(IllegalArgumentException("Groups support up to 50 members."))
        }

        val chatRef = db.collection("chats").document()
        val chatId = chatRef.id
        return try {
            val myProfile = db.collection("public_profiles").document(uid).get().await()
                .toObject(PublicProfile::class.java)
                ?: return Result.failure(IllegalStateException("Complete your profile first."))

            val allProfilesMap = memberProfiles.associateBy { it.userId }.toMutableMap()
            allProfilesMap[uid] = myProfile

            val groupKeyB64 = PrivoraCryptoEngine.generateGroupKeyB64()

            chatRef.set(
                mapOf(
                    "chatType" to ChatType.GROUP.name,
                    "title" to trimmedTitle,
                    "description" to description.trim().take(200),
                    "memberUids" to allMembers,
                    "adminUids" to listOf(uid),
                    "onlyAdminsCanSend" to onlyAdminsCanSend,
                    "onlyAdminsCanAddMembers" to onlyAdminsCanAddMembers,
                    "disappearingSeconds" to disappearingSeconds,
                    "keyVersion" to 1L,
                    "pinnedByUids" to emptyList<String>(),
                    "archivedByUids" to emptyList<String>(),
                    "typingUids" to emptyList<String>(),
                    "status" to ChatStatus.ACTIVE.name,
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            allMembers.forEach { targetUid ->
                val targetPub = allProfilesMap[targetUid]?.identityPublicKeyB64 ?: return@forEach
                val wrapped = PrivoraCryptoEngine.wrapGroupKeyForMember(
                    groupKeyB64 = groupKeyB64,
                    chatId = chatId,
                    keyVersion = 1,
                    recipientX25519PubB64 = targetPub
                )
                db.collection("chats").document(chatId)
                    .collection("memberKeys").document(targetUid)
                    .set(
                        mapOf(
                            "chatId" to chatId,
                            "targetUid" to targetUid,
                            "senderUid" to uid,
                            "keyVersion" to 1L,
                            "wrappedKeyCiphertextB64" to wrapped.wrappedKeyCiphertextB64,
                            "ivB64" to wrapped.ivB64,
                            "ephemeralPubKeyB64" to wrapped.ephemeralPubKeyB64,
                            "memberUids" to allMembers,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }

            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, chatRef.path)
            Result.failure(e)
        }
    }

    suspend fun sendEncryptedMessage(
        chat: ChatThread,
        text: String,
        messageType: MessageType = MessageType.TEXT,
        replyToMessageId: String? = null,
        forwardedFrom: Boolean = false,
        mediaId: String? = null,
        fileName: String? = null,
        mimeType: String? = null,
        mediaKeyB64: String? = null,
        mediaIvB64: String? = null,
        mediaSha256B64: String? = null,
        durationMs: Long = 0L,
        sizeBytes: Long = 0L
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (chat.onlyAdminsCanSend && uid !in chat.adminUids) {
            return Result.failure(IllegalStateException("Only group admins can send messages in this group."))
        }
        val myKeys = prefs.getIdentityKeysIfPresent(uid)
            ?: return Result.failure(IllegalStateException("Identity keys missing on this device."))

        val msgRef = db.collection("chats").document(chat.id).collection("messages").document()
        val msgId = msgRef.id
        val aad = "${chat.id}|$uid|$msgId|${chat.keyVersion}"

        val wirePayload = json.encodeToString(
            WireMessagePayload(
                text = text,
                fileName = fileName,
                mimeType = mimeType,
                mediaKeyB64 = mediaKeyB64,
                mediaIvB64 = mediaIvB64,
                mediaSha256B64 = mediaSha256B64,
                durationMs = durationMs,
                sizeBytes = sizeBytes
            )
        )

        return try {
            val envelope = if (chat.safeChatType() == ChatType.DIRECT) {
                val peerUid = chat.memberUids.firstOrNull { it != uid } ?: uid
                val peerProfile = db.collection("public_profiles").document(peerUid).get().await()
                    .toObject(PublicProfile::class.java)
                    ?: return Result.failure(IllegalStateException("Recipient public key unavailable."))

                PrivoraCryptoEngine.encryptDirectMessage(
                    plaintext = wirePayload,
                    aad = aad,
                    senderX25519PrivB64 = myKeys.x25519PrivateB64,
                    recipientX25519PubB64 = peerProfile.identityPublicKeyB64,
                    senderEd25519PrivB64 = myKeys.ed25519PrivateB64
                )
            } else {
                val keyDoc = db.collection("chats").document(chat.id)
                    .collection("memberKeys").document(uid).get().await()
                    .toObject(MemberKeyEnvelope::class.java)
                    ?: return Result.failure(IllegalStateException("Group key envelope not found."))
                val groupKeyB64 = PrivoraCryptoEngine.unwrapGroupKey(
                    wrappedKeyCiphertextB64 = keyDoc.wrappedKeyCiphertextB64,
                    ivB64 = keyDoc.ivB64,
                    ephemeralPubKeyB64 = keyDoc.ephemeralPubKeyB64,
                    chatId = chat.id,
                    keyVersion = keyDoc.keyVersion.toInt(),
                    myX25519PrivB64 = myKeys.x25519PrivateB64
                )
                PrivoraCryptoEngine.encryptGroupMessage(
                    plaintext = wirePayload,
                    aad = aad,
                    groupKeyB64 = groupKeyB64,
                    senderEd25519PrivB64 = myKeys.ed25519PrivateB64
                )
            }

            val expiresAt = if (chat.disappearingSeconds > 0L) {
                Timestamp(Date(System.currentTimeMillis() + chat.disappearingSeconds * 1000L))
            } else null

            val payload = mapOf(
                "chatId" to chat.id,
                "senderId" to uid,
                "memberUids" to chat.memberUids,
                "messageType" to messageType.name,
                "ciphertextB64" to envelope.ciphertextB64,
                "ivB64" to envelope.ivB64,
                "ephemeralPubKeyB64" to envelope.ephemeralPubKeyB64,
                "senderSignatureB64" to envelope.senderSignatureB64,
                "aad" to envelope.aad,
                "keyVersion" to chat.keyVersion,
                "mediaId" to mediaId,
                "replyToMessageId" to replyToMessageId,
                "forwardedFrom" to forwardedFrom,
                "edited" to false,
                "deletedForEveryone" to false,
                "deletedForUids" to emptyList<String>(),
                "readByUids" to listOf(uid),
                "reactions" to emptyMap<String, List<String>>(),
                "expiresAt" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            msgRef.set(payload).await()

            // Store ONLY an encrypted summary preview on the chat document (zero plaintext!)
            val previewText = when (messageType) {
                MessageType.TEXT -> text.take(80)
                MessageType.IMAGE -> "Encrypted Photo"
                MessageType.VIDEO -> "Encrypted Video"
                MessageType.VOICE -> "Voice Message"
                MessageType.DOCUMENT -> fileName ?: "Encrypted Document"
                MessageType.SYSTEM -> text.take(80)
            }
            val previewEnv = if (chat.safeChatType() == ChatType.DIRECT) {
                val peerUid = chat.memberUids.firstOrNull { it != uid } ?: uid
                val peerProfile = db.collection("public_profiles").document(peerUid).get().await()
                    .toObject(PublicProfile::class.java)
                if (peerProfile != null) {
                    PrivoraCryptoEngine.encryptDirectMessage(
                        plaintext = previewText,
                        aad = "PREVIEW|${chat.id}",
                        senderX25519PrivB64 = myKeys.x25519PrivateB64,
                        recipientX25519PubB64 = peerProfile.identityPublicKeyB64,
                        senderEd25519PrivB64 = myKeys.ed25519PrivateB64
                    )
                } else null
            } else null

            val chatUpdate = mutableMapOf<String, Any>(
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (previewEnv != null) {
                chatUpdate["lastMessagePreviewCiphertextB64"] = previewEnv.ciphertextB64.take(1024)
                chatUpdate["lastMessageIvB64"] = previewEnv.ivB64
                chatUpdate["lastMessageEphemeralPubKeyB64"] = previewEnv.ephemeralPubKeyB64
            }
            db.collection("chats").document(chat.id).update(chatUpdate).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun sendEncryptedMediaMessage(
        chat: ChatThread,
        rawBytes: ByteArray,
        messageType: MessageType,
        fileName: String,
        mimeType: String,
        durationMs: Long = 0L
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (rawBytes.size > 600_000) {
            return Result.failure(
                IllegalArgumentException("Encrypted inline media limit is 600 KB. Enable Firebase Storage in Firebase Console for larger files.")
            )
        }
        val encrypted = PrivoraCryptoEngine.encryptMediaBytes(rawBytes)
        val encryptedB64 = PrivoraCryptoEngine.encodeB64(encrypted.encryptedBytes)
        val mediaRef = db.collection("chats").document(chat.id).collection("media").document()

        return try {
            mediaRef.set(
                mapOf(
                    "chatId" to chat.id,
                    "senderId" to uid,
                    "memberUids" to chat.memberUids,
                    "encryptedBytesB64" to encryptedB64,
                    "mediaIvB64" to encrypted.mediaIvB64,
                    "sha256B64" to encrypted.sha256B64,
                    "mimeType" to mimeType.take(100),
                    "sizeBytes" to rawBytes.size.toLong(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            sendEncryptedMessage(
                chat = chat,
                text = fileName,
                messageType = messageType,
                mediaId = mediaRef.id,
                fileName = fileName,
                mimeType = mimeType,
                mediaKeyB64 = encrypted.mediaKeyB64,
                mediaIvB64 = encrypted.mediaIvB64,
                mediaSha256B64 = encrypted.sha256B64,
                durationMs = durationMs,
                sizeBytes = rawBytes.size.toLong()
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, mediaRef.path)
            Result.failure(e)
        }
    }

    suspend fun fetchAndDecryptMedia(
        chatId: String,
        mediaId: String,
        payload: DecryptedMessagePayload
    ): Result<ByteArray> {
        return try {
            val blob = db.collection("chats").document(chatId).collection("media").document(mediaId)
                .get().await()
                .toObject(EncryptedMediaBlob::class.java)
                ?: return Result.failure(IllegalStateException("Media blob not found"))

            val mediaKey = payload.mediaKeyB64
                ?: return Result.failure(IllegalStateException("Media key missing"))
            val mediaIv = payload.mediaIvB64 ?: blob.mediaIvB64
            val sha = payload.mediaSha256B64 ?: blob.sha256B64
            val decrypted = PrivoraCryptoEngine.decryptMediaBytes(
                encryptedBytes = PrivoraCryptoEngine.decodeB64(blob.encryptedBytesB64),
                mediaKeyB64 = mediaKey,
                mediaIvB64 = mediaIv,
                expectedSha256B64 = sha
            )
            Result.success(decrypted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "chats/$chatId/media/$mediaId")
            Result.failure(e)
        }
    }

    suspend fun editEncryptedMessage(chat: ChatThread, message: EncryptedMessage, newText: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (message.senderId != uid) return Result.failure(IllegalStateException("Only sender can edit"))
        val myKeys = prefs.getIdentityKeysIfPresent(uid)
            ?: return Result.failure(IllegalStateException("Identity keys missing"))

        val aad = "${chat.id}|$uid|${message.id}|${message.keyVersion}"
        val wire = json.encodeToString(WireMessagePayload(text = newText))

        return try {
            val envelope = if (chat.safeChatType() == ChatType.DIRECT) {
                val peerUid = chat.memberUids.firstOrNull { it != uid } ?: uid
                val peerProfile = db.collection("public_profiles").document(peerUid).get().await()
                    .toObject(PublicProfile::class.java)!!
                PrivoraCryptoEngine.encryptDirectMessage(
                    plaintext = wire,
                    aad = aad,
                    senderX25519PrivB64 = myKeys.x25519PrivateB64,
                    recipientX25519PubB64 = peerProfile.identityPublicKeyB64,
                    senderEd25519PrivB64 = myKeys.ed25519PrivateB64
                )
            } else {
                val keyDoc = db.collection("chats").document(chat.id)
                    .collection("memberKeys").document(uid).get().await()
                    .toObject(MemberKeyEnvelope::class.java)!!
                val groupKeyB64 = PrivoraCryptoEngine.unwrapGroupKey(
                    keyDoc.wrappedKeyCiphertextB64, keyDoc.ivB64, keyDoc.ephemeralPubKeyB64,
                    chat.id, keyDoc.keyVersion.toInt(), myKeys.x25519PrivateB64
                )
                PrivoraCryptoEngine.encryptGroupMessage(wire, aad, groupKeyB64, myKeys.ed25519PrivateB64)
            }

            db.collection("chats").document(chat.id).collection("messages").document(message.id)
                .update(
                    mapOf(
                        "ciphertextB64" to envelope.ciphertextB64,
                        "ivB64" to envelope.ivB64,
                        "ephemeralPubKeyB64" to envelope.ephemeralPubKeyB64,
                        "senderSignatureB64" to envelope.senderSignatureB64,
                        "aad" to envelope.aad,
                        "edited" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}/messages/${message.id}")
            Result.failure(e)
        }
    }

    suspend fun deleteMessageForEveryone(chatId: String, messageId: String): Result<Unit> =
        updateMessageFields(
            chatId, messageId,
            mapOf("deletedForEveryone" to true, "updatedAt" to FieldValue.serverTimestamp())
        )

    suspend fun deleteMessageForMe(chatId: String, messageId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return updateMessageFields(
            chatId, messageId,
            mapOf("deletedForUids" to FieldValue.arrayUnion(uid), "updatedAt" to FieldValue.serverTimestamp())
        )
    }

    suspend fun markMessageRead(chatId: String, messageId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return updateMessageFields(
            chatId, messageId,
            mapOf("readByUids" to FieldValue.arrayUnion(uid), "updatedAt" to FieldValue.serverTimestamp())
        )
    }

    suspend fun toggleReaction(chatId: String, message: EncryptedMessage, emoji: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val updated = message.reactions.toMutableMap()
        val currentUsers = (updated[emoji] ?: emptyList()).toMutableList()
        if (uid in currentUsers) currentUsers.remove(uid) else currentUsers.add(uid)
        if (currentUsers.isEmpty()) updated.remove(emoji) else updated[emoji] = currentUsers

        return updateMessageFields(
            chatId, message.id,
            mapOf("reactions" to updated, "updatedAt" to FieldValue.serverTimestamp())
        )
    }

    suspend fun togglePinChat(chat: ChatThread): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val next = if (uid in chat.pinnedByUids) chat.pinnedByUids - uid else chat.pinnedByUids + uid
        return updateChatFields(chat.id, mapOf("pinnedByUids" to next, "updatedAt" to FieldValue.serverTimestamp()))
    }

    suspend fun toggleArchiveChat(chat: ChatThread): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val next = if (uid in chat.archivedByUids) chat.archivedByUids - uid else chat.archivedByUids + uid
        return updateChatFields(chat.id, mapOf("archivedByUids" to next, "updatedAt" to FieldValue.serverTimestamp()))
    }

    suspend fun setTyping(chatId: String, typing: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        val op = if (typing) FieldValue.arrayUnion(uid) else FieldValue.arrayRemove(uid)
        runCatching {
            db.collection("chats").document(chatId)
                .update(mapOf("typingUids" to op, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
        }
    }

    suspend fun setDisappearingTimer(chatId: String, seconds: Long): Result<Unit> =
        updateChatFields(chatId, mapOf("disappearingSeconds" to seconds, "updatedAt" to FieldValue.serverTimestamp()))

    suspend fun updateGroupPermissions(
        chatId: String,
        onlyAdminsCanSend: Boolean,
        onlyAdminsCanAddMembers: Boolean
    ): Result<Unit> = updateChatFields(
        chatId,
        mapOf(
            "onlyAdminsCanSend" to onlyAdminsCanSend,
            "onlyAdminsCanAddMembers" to onlyAdminsCanAddMembers,
            "updatedAt" to FieldValue.serverTimestamp()
        )
    )

    suspend fun addGroupMember(chat: ChatThread, newMember: PublicProfile): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (chat.onlyAdminsCanAddMembers && uid !in chat.adminUids) {
            return Result.failure(IllegalStateException("Only group admins can add members."))
        }
        if (newMember.userId in chat.memberUids) return Result.success(Unit)
        val newMembers = chat.memberUids + newMember.userId

        return try {
            val myKeys = prefs.getIdentityKeysIfPresent(uid)
                ?: return Result.failure(IllegalStateException("Identity keys missing"))
            val myKeyEnvelope = db.collection("chats").document(chat.id)
                .collection("memberKeys").document(uid).get().await()
                .toObject(MemberKeyEnvelope::class.java)
                ?: return Result.failure(IllegalStateException("Current group key envelope missing"))
            val groupKeyB64 = PrivoraCryptoEngine.unwrapGroupKey(
                myKeyEnvelope.wrappedKeyCiphertextB64, myKeyEnvelope.ivB64,
                myKeyEnvelope.ephemeralPubKeyB64, chat.id,
                myKeyEnvelope.keyVersion.toInt(), myKeys.x25519PrivateB64
            )

            db.collection("chats").document(chat.id).update(
                mapOf("memberUids" to newMembers, "updatedAt" to FieldValue.serverTimestamp())
            ).await()

            val wrapped = PrivoraCryptoEngine.wrapGroupKeyForMember(
                groupKeyB64 = groupKeyB64,
                chatId = chat.id,
                keyVersion = chat.keyVersion.toInt(),
                recipientX25519PubB64 = newMember.identityPublicKeyB64
            )
            db.collection("chats").document(chat.id)
                .collection("memberKeys").document(newMember.userId)
                .set(
                    mapOf(
                        "chatId" to chat.id,
                        "targetUid" to newMember.userId,
                        "senderUid" to uid,
                        "keyVersion" to chat.keyVersion,
                        "wrappedKeyCiphertextB64" to wrapped.wrappedKeyCiphertextB64,
                        "ivB64" to wrapped.ivB64,
                        "ephemeralPubKeyB64" to wrapped.ephemeralPubKeyB64,
                        "memberUids" to newMembers,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun removeGroupMemberAndRotateKey(
        chat: ChatThread,
        targetUid: String,
        profilesByUid: Map<String, PublicProfile>
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (uid !in chat.adminUids) return Result.failure(IllegalStateException("Admin permission required"))
        val remainingMembers = chat.memberUids.filter { it != targetUid }
        val remainingAdmins = chat.adminUids.filter { it != targetUid }.ifEmpty { listOf(uid) }
        val nextVersion = chat.keyVersion + 1L
        val newGroupKeyB64 = PrivoraCryptoEngine.generateGroupKeyB64()

        return try {
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "memberUids" to remainingMembers,
                    "adminUids" to remainingAdmins,
                    "keyVersion" to nextVersion,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            runCatching {
                db.collection("chats").document(chat.id).collection("memberKeys").document(targetUid).delete().await()
            }

            remainingMembers.forEach { memberUid ->
                val profile = profilesByUid[memberUid] ?: db.collection("public_profiles").document(memberUid)
                    .get().await().toObject(PublicProfile::class.java)
                val pub = profile?.identityPublicKeyB64 ?: return@forEach
                val wrapped = PrivoraCryptoEngine.wrapGroupKeyForMember(
                    groupKeyB64 = newGroupKeyB64,
                    chatId = chat.id,
                    keyVersion = nextVersion.toInt(),
                    recipientX25519PubB64 = pub
                )
                db.collection("chats").document(chat.id).collection("memberKeys").document(memberUid)
                    .update(
                        mapOf(
                            "senderUid" to uid,
                            "keyVersion" to nextVersion,
                            "wrappedKeyCiphertextB64" to wrapped.wrappedKeyCiphertextB64,
                            "ivB64" to wrapped.ivB64,
                            "ephemeralPubKeyB64" to wrapped.ephemeralPubKeyB64,
                            "memberUids" to remainingMembers,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun toggleGroupAdmin(chat: ChatThread, targetUid: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (uid !in chat.adminUids) return Result.failure(IllegalStateException("Admin permission required"))
        val nextAdmins = if (targetUid in chat.adminUids) {
            (chat.adminUids - targetUid).ifEmpty { listOf(uid) }
        } else {
            chat.adminUids + targetUid
        }
        return updateChatFields(chat.id, mapOf("adminUids" to nextAdmins, "updatedAt" to FieldValue.serverTimestamp()))
    }

    private suspend fun updateMessageFields(chatId: String, messageId: String, fields: Map<String, Any>): Result<Unit> {
        val path = "chats/$chatId/messages/$messageId"
        return try {
            db.document(path).update(fields).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private suspend fun updateChatFields(chatId: String, fields: Map<String, Any>): Result<Unit> {
        val path = "chats/$chatId"
        return try {
            db.document(path).update(fields).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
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
