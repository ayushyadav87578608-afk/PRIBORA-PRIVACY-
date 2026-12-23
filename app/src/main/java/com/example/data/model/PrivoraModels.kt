package com.example.data.model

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

enum class AccountStatus { ACTIVE, SUSPENDED, BANNED }
enum class OnlineStatus { ONLINE, OFFLINE, HIDDEN }
enum class ChatType { DIRECT, GROUP }
enum class ChatStatus { ACTIVE, DISABLED }
enum class MessageType { TEXT, IMAGE, VIDEO, DOCUMENT, VOICE, SYSTEM }
enum class CallType { VOICE, VIDEO }
enum class CallStatus { RINGING, ACTIVE, ENDED, DECLINED, MISSED }
enum class ReportTargetType { USER, GROUP }
enum class ReportReason { SPAM, HARASSMENT, IMPERSONATION, MALICIOUS_CONTENT, OTHER }
enum class ReportStatus { OPEN, REVIEWED, ACTION_TAKEN, DISMISSED }

@Keep
@IgnoreExtraProperties
data class PublicProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val username: String = "",
    val displayName: String = "",
    val bio: String = "",
    val avatarColorHex: String = "#1E88E5",
    val identityPublicKeyB64: String = "",
    val signingPublicKeyB64: String = "",
    val safetyKeyFingerprint: String = "",
    val showOnlineStatus: Boolean = true,
    val showLastSeen: Boolean = true,
    val onlineStatus: String = OnlineStatus.ONLINE.name,
    val lastSeenAt: Timestamp? = null,
    val accountStatus: String = AccountStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun safeAccountStatus(): AccountStatus =
        AccountStatus.entries.firstOrNull { it.name == accountStatus } ?: AccountStatus.ACTIVE

    fun safeOnlineStatus(): OnlineStatus =
        OnlineStatus.entries.firstOrNull { it.name == onlineStatus } ?: OnlineStatus.OFFLINE
}

@Keep
@IgnoreExtraProperties
data class PrivateUser(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val phoneNumber: String = "",
    val fcmToken: String = "",
    val hideNotificationPreviews: Boolean = false,
    val disappearingDefaultSeconds: Long = 0L,
    val accountStatus: String = AccountStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DeviceSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceName: String = "",
    val platform: String = "Android",
    val keyFingerprint: String = "",
    val revoked: Boolean = false,
    @ServerTimestamp val lastActiveAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BlockedUser(
    @DocumentId val id: String = "",
    val userId: String = "",
    val blockedUserId: String = "",
    val reason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatThread(
    @DocumentId val id: String = "",
    val chatType: String = ChatType.DIRECT.name,
    val title: String = "",
    val description: String = "",
    val memberUids: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val onlyAdminsCanSend: Boolean = false,
    val onlyAdminsCanAddMembers: Boolean = false,
    val disappearingSeconds: Long = 0L,
    val keyVersion: Long = 1L,
    val pinnedByUids: List<String> = emptyList(),
    val archivedByUids: List<String> = emptyList(),
    val typingUids: List<String> = emptyList(),
    val lastMessagePreviewCiphertextB64: String? = null,
    val lastMessageIvB64: String? = null,
    val lastMessageEphemeralPubKeyB64: String? = null,
    val lastMessageSenderId: String? = null,
    val lastMessageAt: Timestamp? = null,
    val status: String = ChatStatus.ACTIVE.name,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun safeChatType(): ChatType =
        ChatType.entries.firstOrNull { it.name == chatType } ?: ChatType.DIRECT

    fun safeStatus(): ChatStatus =
        ChatStatus.entries.firstOrNull { it.name == status } ?: ChatStatus.ACTIVE
}

@Keep
@IgnoreExtraProperties
data class MemberKeyEnvelope(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val targetUid: String = "",
    val senderUid: String = "",
    val keyVersion: Long = 1L,
    val wrappedKeyCiphertextB64: String = "",
    val ivB64: String = "",
    val ephemeralPubKeyB64: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EncryptedMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val memberUids: List<String> = emptyList(),
    val messageType: String = MessageType.TEXT.name,
    val ciphertextB64: String = "",
    val ivB64: String = "",
    val ephemeralPubKeyB64: String = "",
    val senderSignatureB64: String = "",
    val aad: String = "",
    val keyVersion: Long = 1L,
    val mediaId: String? = null,
    val replyToMessageId: String? = null,
    val forwardedFrom: Boolean = false,
    val edited: Boolean = false,
    val deletedForEveryone: Boolean = false,
    val deletedForUids: List<String> = emptyList(),
    val readByUids: List<String> = emptyList(),
    val reactions: Map<String, List<String>> = emptyMap(),
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun safeType(): MessageType =
        MessageType.entries.firstOrNull { it.name == messageType } ?: MessageType.TEXT
}

/**
 * Decrypted in-memory representation of a message. Never written back to Firestore.
 */
data class DecryptedMessagePayload(
    val text: String = "",
    val fileName: String? = null,
    val mimeType: String? = null,
    val mediaKeyB64: String? = null,
    val mediaIvB64: String? = null,
    val mediaSha256B64: String? = null,
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val verificationFailed: Boolean = false
)

data class DecryptedMessage(
    val raw: EncryptedMessage,
    val payload: DecryptedMessagePayload
)

@Keep
@IgnoreExtraProperties
data class EncryptedMediaBlob(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val memberUids: List<String> = emptyList(),
    val encryptedBytesB64: String = "",
    val mediaIvB64: String = "",
    val sha256B64: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val callerId: String = "",
    val calleeId: String = "",
    val participantUids: List<String> = emptyList(),
    val callType: String = CallType.VOICE.name,
    val status: String = CallStatus.RINGING.name,
    val encryptedOfferSdp: String? = null,
    val offerIvB64: String? = null,
    val encryptedAnswerSdp: String? = null,
    val answerIvB64: String? = null,
    val ephemeralPubKeyB64: String? = null,
    val durationSeconds: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    val endedAt: Timestamp? = null
) {
    fun safeCallType(): CallType =
        CallType.entries.firstOrNull { it.name == callType } ?: CallType.VOICE

    fun safeStatus(): CallStatus =
        CallStatus.entries.firstOrNull { it.name == status } ?: CallStatus.RINGING
}

@Keep
@IgnoreExtraProperties
data class IceCandidateRecord(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val participantUids: List<String> = emptyList(),
    val sdpMid: String = "",
    val sdpMLineIndex: Long = 0L,
    val candidate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ModerationReport(
    @DocumentId val id: String = "",
    val reporterId: String = "",
    val targetId: String = "",
    val targetType: String = ReportTargetType.USER.name,
    val reason: String = ReportReason.SPAM.name,
    val details: String = "",
    val status: String = ReportStatus.OPEN.name,
    val adminNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun safeReason(): ReportReason =
        ReportReason.entries.firstOrNull { it.name == reason } ?: ReportReason.OTHER

    fun safeStatus(): ReportStatus =
        ReportStatus.entries.firstOrNull { it.name == status } ?: ReportStatus.OPEN
}
