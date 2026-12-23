package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.PrivoraCryptoEngine
import com.example.data.model.AccountStatus
import com.example.data.model.BlockedUser
import com.example.data.model.CallSession
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.ChatStatus
import com.example.data.model.ChatThread
import com.example.data.model.ChatType
import com.example.data.model.DeviceSession
import com.example.data.model.ModerationReport
import com.example.data.model.PrivateUser
import com.example.data.model.PublicProfile
import com.example.data.model.ReportReason
import com.example.data.model.ReportStatus
import com.example.data.model.ReportTargetType
import com.example.data.model.UiState
import com.example.data.preferences.SecurityPreferences
import com.example.data.remote.CallAdminRepository
import com.example.data.remote.MessagingRepository
import com.example.data.remote.UserSecurityRepository
import com.example.webrtc.WebRtcCallManager
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.webrtc.PeerConnection
import org.webrtc.SurfaceViewRenderer

data class ActiveCallUiState(
    val call: CallSession,
    val peerProfile: PublicProfile?,
    val isOutgoing: Boolean,
    val connectionState: String = "Connecting...",
    val durationSeconds: Long = 0L,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isCameraEnabled: Boolean = true
)

class PrivoraMainViewModel(
    val currentUserId: String,
    val db: FirebaseFirestore,
    val prefs: SecurityPreferences,
    private val appContext: Context
) : ViewModel() {

    val userRepo = UserSecurityRepository(db, prefs)
    val msgRepo = MessagingRepository(db, prefs)
    val callAdminRepo = CallAdminRepository(db, prefs)

    val myProfileState: StateFlow<UiState<PublicProfile?>> = userRepo.observePublicProfile(currentUserId)
        .map<PublicProfile?, UiState<PublicProfile?>> { UiState.Success(it) }
        .catch { error -> emitFirestoreError(error, "Failed to load profile") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val myPrivateUser: StateFlow<PrivateUser?> = userRepo.observePrivateUser(currentUserId)
        .catch { error -> rethrowIfPureCancellation(error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val activeProfiles: StateFlow<List<PublicProfile>> = userRepo.observeActiveProfiles()
        .catch { error -> rethrowIfPureCancellation(error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val profilesByUid: StateFlow<Map<String, PublicProfile>> = activeProfiles
        .map { list -> list.associateBy { it.userId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val chatsState: StateFlow<UiState<List<ChatThread>>> = msgRepo.observeChats()
        .map<List<ChatThread>, UiState<List<ChatThread>>> { UiState.Success(it) }
        .catch { error -> emitFirestoreError(error, "Failed to observe chats") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val blockedUsers: StateFlow<List<BlockedUser>> = userRepo.observeBlockedUsers(currentUserId)
        .catch { error -> rethrowIfPureCancellation(error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val devices: StateFlow<List<DeviceSession>> = userRepo.observeDevices(currentUserId)
        .catch { error -> rethrowIfPureCancellation(error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val callHistory: StateFlow<List<CallSession>> = callAdminRepo.observeCalls()
        .catch { error -> rethrowIfPureCancellation(error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    val adminUsers: StateFlow<List<PrivateUser>> = _isAdmin.let { adminFlow ->
        combine(adminFlow, callAdminRepo.observeAllUsersForAdmin().catch { emit(emptyList()) }) { isAdm, list ->
            if (isAdm) list else emptyList()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())
    }

    val adminProfiles: StateFlow<List<PublicProfile>> =
        combine(_isAdmin, callAdminRepo.observeAllProfilesForAdmin().catch { emit(emptyList()) }) { isAdm, list ->
            if (isAdm) list else emptyList()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val adminGroups: StateFlow<List<ChatThread>> =
        combine(_isAdmin, callAdminRepo.observeAllGroupsForAdmin().catch { emit(emptyList()) }) { isAdm, list ->
            if (isAdm) list else emptyList()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val adminReports: StateFlow<List<ModerationReport>> =
        combine(_isAdmin, callAdminRepo.observeAllReportsForAdmin().catch { emit(emptyList()) }) { isAdm, list ->
            if (isAdm) list else emptyList()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _decryptedChatPreviews = MutableStateFlow<Map<String, String>>(emptyMap())
    val decryptedChatPreviews: StateFlow<Map<String, String>> = _decryptedChatPreviews.asStateFlow()

    private val _incomingCall = MutableStateFlow<CallSession?>(null)
    val incomingCall: StateFlow<CallSession?> = _incomingCall.asStateFlow()

    private val _activeCall = MutableStateFlow<ActiveCallUiState?>(null)
    val activeCall: StateFlow<ActiveCallUiState?> = _activeCall.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private var webRtcManager: WebRtcCallManager? = null
    private var iceObserverJob: Job? = null
    private var callTimerJob: Job? = null
    private var processedCandidateIds = mutableSetOf<String>()
    private var remoteAnswerApplied = false

    init {
        viewModelScope.launch {
            _isAdmin.value = callAdminRepo.isCurrentUserAdmin()
        }
        observeCallSignaling()
        observeChatPreviews()
    }

    private fun observeChatPreviews() {
        viewModelScope.launch {
            combine(chatsState, profilesByUid) { state, profiles -> state to profiles }
                .collectLatest { (state, profiles) ->
                    val chats = (state as? UiState.Success)?.data ?: return@collectLatest
                    val myKeys = prefs.getIdentityKeysIfPresent(currentUserId) ?: return@collectLatest
                    val previews = mutableMapOf<String, String>()
                    for (chat in chats) {
                        val cipher = chat.lastMessagePreviewCiphertextB64
                        val iv = chat.lastMessageIvB64
                        val eph = chat.lastMessageEphemeralPubKeyB64
                        if (!cipher.isNullOrBlank() && !iv.isNullOrBlank() && !eph.isNullOrBlank() &&
                            chat.safeChatType() == ChatType.DIRECT
                        ) {
                            val peerUid = chat.memberUids.firstOrNull { it != currentUserId } ?: currentUserId
                            val peerPub = profiles[peerUid]?.identityPublicKeyB64
                            if (!peerPub.isNullOrBlank()) {
                                val text = runCatching {
                                    PrivoraCryptoEngine.decryptDirectMessage(
                                        ciphertextB64 = cipher,
                                        ivB64 = iv,
                                        ephemeralPubKeyB64 = eph,
                                        aad = "PREVIEW|${chat.id}",
                                        senderSignatureB64 = "",
                                        myX25519PrivB64 = myKeys.x25519PrivateB64,
                                        peerX25519PubB64 = peerPub,
                                        senderEd25519PubB64 = null
                                    )
                                }.getOrElse { "Encrypted message" }
                                previews[chat.id] = text
                            }
                        } else if (chat.lastMessageAt != null) {
                            previews[chat.id] = "Encrypted message"
                        }
                    }
                    _decryptedChatPreviews.value = previews
                }
        }
    }

    private fun observeCallSignaling() {
        viewModelScope.launch {
            callHistory.collectLatest { calls ->
                val blockedIds = blockedUsers.value.map { it.blockedUserId }.toSet()
                val ringingForMe = calls.firstOrNull {
                    it.calleeId == currentUserId &&
                        it.safeStatus() == CallStatus.RINGING &&
                        it.callerId !in blockedIds
                }
                if (_activeCall.value == null) {
                    _incomingCall.value = ringingForMe
                }

                val currentActive = _activeCall.value
                if (currentActive != null) {
                    val updated = calls.firstOrNull { it.id == currentActive.call.id }
                    if (updated != null) {
                        val status = updated.safeStatus()
                        if (status == CallStatus.ENDED || status == CallStatus.DECLINED || status == CallStatus.MISSED) {
                            teardownCallLocally()
                        } else {
                            if (currentActive.isOutgoing &&
                                !remoteAnswerApplied &&
                                !updated.encryptedAnswerSdp.isNullOrBlank() &&
                                !updated.answerIvB64.isNullOrBlank() &&
                                !updated.ephemeralPubKeyB64.isNullOrBlank()
                            ) {
                                remoteAnswerApplied = true
                                val res = callAdminRepo.decryptCallSdp(
                                    call = updated,
                                    encryptedSdp = updated.encryptedAnswerSdp,
                                    ivB64 = updated.answerIvB64,
                                    ephPubB64 = updated.ephemeralPubKeyB64,
                                    isOffer = false
                                )
                                res.onSuccess { answerSdp ->
                                    webRtcManager?.setRemoteAnswer(answerSdp) { err ->
                                        _statusBanner.value = err
                                    }
                                    startCallTimer()
                                }
                            }
                            _activeCall.value = currentActive.copy(call = updated)
                        }
                    }
                }
            }
        }
    }

    fun startOutgoingCall(peerProfile: PublicProfile, callType: CallType) {
        if (_activeCall.value != null) return
        remoteAnswerApplied = false
        processedCandidateIds.clear()

        val tempCall = CallSession(
            id = "",
            callerId = currentUserId,
            calleeId = peerProfile.userId,
            participantUids = listOf(currentUserId, peerProfile.userId),
            callType = callType.name,
            status = CallStatus.RINGING.name
        )

        val pendingCandidates = mutableListOf<org.webrtc.IceCandidate>()
        var createdCallId: String? = null

        val manager = WebRtcCallManager(
            context = appContext,
            onLocalIceCandidate = { candidate ->
                val id = createdCallId
                if (id != null) {
                    viewModelScope.launch {
                        callAdminRepo.sendIceCandidate(
                            callId = id,
                            participantUids = listOf(currentUserId, peerProfile.userId),
                            sdpMid = candidate.sdpMid ?: "0",
                            sdpMLineIndex = candidate.sdpMLineIndex,
                            candidate = candidate.sdp
                        )
                    }
                } else {
                    pendingCandidates.add(candidate)
                }
            },
            onConnectionStateChanged = { state ->
                val label = when (state) {
                    PeerConnection.PeerConnectionState.CONNECTED -> "E2EE Connected"
                    PeerConnection.PeerConnectionState.CONNECTING -> "Establishing P2P..."
                    PeerConnection.PeerConnectionState.FAILED -> "Connection Failed"
                    PeerConnection.PeerConnectionState.DISCONNECTED -> "Reconnecting..."
                    else -> state.name
                }
                _activeCall.value = _activeCall.value?.copy(connectionState = label)
                if (state == PeerConnection.PeerConnectionState.CONNECTED) {
                    startCallTimer()
                }
            }
        )
        webRtcManager = manager
        manager.initialize(isVideoCall = callType == CallType.VIDEO)
        manager.setSpeakerphoneOn(callType == CallType.VIDEO)

        _activeCall.value = ActiveCallUiState(
            call = tempCall,
            peerProfile = peerProfile,
            isOutgoing = true,
            connectionState = "Ringing...",
            isSpeakerOn = callType == CallType.VIDEO,
            isCameraEnabled = callType == CallType.VIDEO
        )

        manager.createOffer(
            onOfferCreated = { sdp ->
                viewModelScope.launch {
                    val result = callAdminRepo.createCallOffer(
                        calleeUid = peerProfile.userId,
                        callType = callType,
                        offerSdp = sdp.description
                    )
                    result.onSuccess { callId ->
                        createdCallId = callId
                        _activeCall.value = _activeCall.value?.let {
                            it.copy(call = it.call.copy(id = callId))
                        }
                        pendingCandidates.forEach { cand ->
                            callAdminRepo.sendIceCandidate(
                                callId = callId,
                                participantUids = listOf(currentUserId, peerProfile.userId),
                                sdpMid = cand.sdpMid ?: "0",
                                sdpMLineIndex = cand.sdpMLineIndex,
                                candidate = cand.sdp
                            )
                        }
                        pendingCandidates.clear()
                        observeRemoteIceCandidates(callId)
                    }.onFailure { err ->
                        _statusBanner.value = err.message ?: "Call failed"
                        teardownCallLocally()
                    }
                }
            },
            onError = { err ->
                _statusBanner.value = err
                teardownCallLocally()
            }
        )
    }

    fun acceptIncomingCall(call: CallSession) {
        _incomingCall.value = null
        remoteAnswerApplied = false
        processedCandidateIds.clear()
        val isVideo = call.safeCallType() == CallType.VIDEO
        val peerProfile = profilesByUid.value[call.callerId]

        val manager = WebRtcCallManager(
            context = appContext,
            onLocalIceCandidate = { candidate ->
                viewModelScope.launch {
                    callAdminRepo.sendIceCandidate(
                        callId = call.id,
                        participantUids = call.participantUids,
                        sdpMid = candidate.sdpMid ?: "0",
                        sdpMLineIndex = candidate.sdpMLineIndex,
                        candidate = candidate.sdp
                    )
                }
            },
            onConnectionStateChanged = { state ->
                val label = when (state) {
                    PeerConnection.PeerConnectionState.CONNECTED -> "E2EE Connected"
                    PeerConnection.PeerConnectionState.CONNECTING -> "Connecting..."
                    else -> state.name
                }
                _activeCall.value = _activeCall.value?.copy(connectionState = label)
                if (state == PeerConnection.PeerConnectionState.CONNECTED) {
                    startCallTimer()
                }
            }
        )
        webRtcManager = manager
        manager.initialize(isVideoCall = isVideo)
        manager.setSpeakerphoneOn(isVideo)

        _activeCall.value = ActiveCallUiState(
            call = call,
            peerProfile = peerProfile,
            isOutgoing = false,
            connectionState = "Connecting...",
            isSpeakerOn = isVideo,
            isCameraEnabled = isVideo
        )

        viewModelScope.launch {
            val offerCipher = call.encryptedOfferSdp
            val offerIv = call.offerIvB64
            val eph = call.ephemeralPubKeyB64
            if (offerCipher.isNullOrBlank() || offerIv.isNullOrBlank() || eph.isNullOrBlank()) {
                _statusBanner.value = "Encrypted offer missing"
                declineIncomingCall(call)
                return@launch
            }
            callAdminRepo.decryptCallSdp(call, offerCipher, offerIv, eph, isOffer = true)
                .onSuccess { offerSdp ->
                    manager.setRemoteOfferAndCreateAnswer(
                        remoteOfferSdp = offerSdp,
                        onAnswerCreated = { answer ->
                            viewModelScope.launch {
                                callAdminRepo.submitCallAnswer(call, answer.description)
                                observeRemoteIceCandidates(call.id)
                                startCallTimer()
                            }
                        },
                        onError = { err ->
                            _statusBanner.value = err
                            endActiveCall()
                        }
                    )
                }
                .onFailure { err ->
                    _statusBanner.value = err.message ?: "Failed to decrypt call offer"
                    declineIncomingCall(call)
                }
        }
    }

    fun declineIncomingCall(call: CallSession) {
        _incomingCall.value = null
        viewModelScope.launch {
            callAdminRepo.endCall(call.id, CallStatus.DECLINED, 0L)
        }
    }

    fun endActiveCall() {
        val current = _activeCall.value ?: return
        val callId = current.call.id
        val duration = current.durationSeconds
        val finalStatus = if (duration > 0L) CallStatus.ENDED else CallStatus.MISSED
        teardownCallLocally()
        if (callId.isNotBlank()) {
            viewModelScope.launch {
                callAdminRepo.endCall(callId, finalStatus, duration)
            }
        }
    }

    fun attachCallRenderers(local: SurfaceViewRenderer?, remote: SurfaceViewRenderer?) {
        webRtcManager?.attachRenderers(local, remote)
    }

    fun toggleMute() {
        val cur = _activeCall.value ?: return
        val next = !cur.isMuted
        webRtcManager?.setMuted(next)
        _activeCall.value = cur.copy(isMuted = next)
    }

    fun toggleSpeaker() {
        val cur = _activeCall.value ?: return
        val next = !cur.isSpeakerOn
        webRtcManager?.setSpeakerphoneOn(next)
        _activeCall.value = cur.copy(isSpeakerOn = next)
    }

    fun toggleCamera() {
        val cur = _activeCall.value ?: return
        val next = !cur.isCameraEnabled
        webRtcManager?.setCameraEnabled(next)
        _activeCall.value = cur.copy(isCameraEnabled = next)
    }

    fun switchCamera() {
        webRtcManager?.switchCamera()
    }

    private fun observeRemoteIceCandidates(callId: String) {
        iceObserverJob?.cancel()
        iceObserverJob = viewModelScope.launch {
            callAdminRepo.observeIceCandidates(callId)
                .catch { error -> rethrowIfPureCancellation(error) }
                .collectLatest { candidates ->
                    candidates.forEach { rec ->
                        if (rec.senderId != currentUserId && processedCandidateIds.add(rec.id)) {
                            webRtcManager?.addRemoteIceCandidate(
                                sdpMid = rec.sdpMid,
                                sdpMLineIndex = rec.sdpMLineIndex.toInt(),
                                candidate = rec.candidate
                            )
                        }
                    }
                }
        }
    }

    private fun startCallTimer() {
        if (callTimerJob?.isActive == true) return
        callTimerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val cur = _activeCall.value ?: break
                _activeCall.value = cur.copy(durationSeconds = cur.durationSeconds + 1L)
            }
        }
    }

    private fun teardownCallLocally() {
        callTimerJob?.cancel()
        callTimerJob = null
        iceObserverJob?.cancel()
        iceObserverJob = null
        webRtcManager?.release()
        webRtcManager = null
        _activeCall.value = null
    }

    // --- Profile, Privacy, Chats, Groups & Admin Actions ---

    fun saveProfile(
        username: String,
        displayName: String,
        bio: String,
        avatarColorHex: String,
        onResult: (Result<Unit>) -> Unit
    ) {
        viewModelScope.launch {
            val res = userRepo.claimProfileAndKeys(username, displayName, bio, avatarColorHex)
            onResult(res)
        }
    }

    fun updatePrivacy(
        showOnline: Boolean,
        showLastSeen: Boolean,
        hidePreviews: Boolean,
        disappearingDefaultSeconds: Long
    ) {
        viewModelScope.launch {
            userRepo.updatePrivacySettings(showOnline, showLastSeen, hidePreviews, disappearingDefaultSeconds)
                .onFailure { _statusBanner.value = it.message }
        }
    }

    fun openDirectChat(peerUid: String, onChatReady: (String) -> Unit) {
        viewModelScope.launch {
            msgRepo.getOrCreateDirectChat(peerUid)
                .onSuccess(onChatReady)
                .onFailure { _statusBanner.value = it.message ?: "Unable to open chat" }
        }
    }

    fun createGroupChat(
        title: String,
        description: String,
        members: List<PublicProfile>,
        disappearingSeconds: Long,
        onlyAdminsCanSend: Boolean,
        onlyAdminsCanAddMembers: Boolean,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            msgRepo.createGroupChat(
                title, description, members, disappearingSeconds,
                onlyAdminsCanSend, onlyAdminsCanAddMembers
            ).onSuccess(onCreated).onFailure { _statusBanner.value = it.message }
        }
    }

    fun togglePinChat(chat: ChatThread) {
        viewModelScope.launch { msgRepo.togglePinChat(chat) }
    }

    fun toggleArchiveChat(chat: ChatThread) {
        viewModelScope.launch { msgRepo.toggleArchiveChat(chat) }
    }

    fun blockUser(targetUid: String) {
        viewModelScope.launch {
            userRepo.blockUser(targetUid)
                .onSuccess { _statusBanner.value = "User blocked" }
                .onFailure { _statusBanner.value = it.message }
        }
    }

    fun unblockUser(targetUid: String) {
        viewModelScope.launch { userRepo.unblockUser(targetUid) }
    }

    fun submitReport(targetId: String, type: ReportTargetType, reason: ReportReason, details: String) {
        viewModelScope.launch {
            userRepo.submitReport(targetId, type, reason, details)
                .onSuccess { _statusBanner.value = "Report submitted securely (no message plaintext shared)" }
                .onFailure { _statusBanner.value = it.message }
        }
    }

    fun revokeDevice(deviceId: String) {
        viewModelScope.launch {
            userRepo.revokeDevice(deviceId)
                .onSuccess { _statusBanner.value = "Device session revoked" }
                .onFailure { _statusBanner.value = it.message }
        }
    }

    fun moderateUser(targetUid: String, status: AccountStatus) {
        viewModelScope.launch {
            callAdminRepo.moderateUserAccount(targetUid, status)
                .onSuccess { _statusBanner.value = "Account updated to ${status.name}" }
                .onFailure { _statusBanner.value = it.message }
        }
    }

    fun moderateGroup(chatId: String, status: ChatStatus) {
        viewModelScope.launch {
            callAdminRepo.moderateGroupStatus(chatId, status)
                .onSuccess { _statusBanner.value = "Group status updated to ${status.name}" }
                .onFailure { _statusBanner.value = it.message }
        }
    }

    fun resolveReport(reportId: String, status: ReportStatus, note: String) {
        viewModelScope.launch {
            callAdminRepo.resolveReport(reportId, status, note)
                .onSuccess { _statusBanner.value = "Report marked ${status.name}" }
                .onFailure { _statusBanner.value = it.message }
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    suspend fun prepareSignOut(wipeLocalKeys: Boolean) {
        withContext(Dispatchers.IO) {
            runCatching {
                val showOnline = (myProfileState.value as? UiState.Success)?.data?.showOnlineStatus ?: true
                userRepo.setOnlinePresence(isOnline = false, showOnlineStatus = showOnline)
            }
            if (wipeLocalKeys) {
                prefs.clearSessionKeys(currentUserId)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        teardownCallLocally()
    }

    private suspend fun <T> kotlinx.coroutines.flow.FlowCollector<UiState<T>>.emitFirestoreError(
        error: Throwable,
        fallback: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        emit(UiState.Error((firestoreError ?: error).message ?: fallback))
    }

    private fun rethrowIfPureCancellation(error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
    }
}
