package com.example.ui.viewmodel

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.PrivoraCryptoEngine
import com.example.data.model.ChatThread
import com.example.data.model.ChatType
import com.example.data.model.DecryptedMessage
import com.example.data.model.EncryptedMessage
import com.example.data.model.MessageType
import com.example.data.model.PublicProfile
import com.example.data.model.UiState
import com.example.data.preferences.SecurityPreferences
import com.example.data.remote.MessagingRepository
import com.example.data.remote.UserSecurityRepository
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
import java.io.File

class ChatSessionViewModel(
    val chatId: String,
    val currentUserId: String,
    db: FirebaseFirestore,
    private val prefs: SecurityPreferences,
    private val appContext: Context
) : ViewModel() {

    private val msgRepo = MessagingRepository(db, prefs)
    private val userRepo = UserSecurityRepository(db, prefs)

    val chatState: StateFlow<UiState<ChatThread?>> = msgRepo.observeChat(chatId)
        .map<ChatThread?, UiState<ChatThread?>> { UiState.Success(it) }
        .catch { error -> emitFirestoreError(error, "Unable to load chat") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val encryptedMessages = msgRepo.observeEncryptedMessages(chatId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
        }

    private val activeProfiles = userRepo.observeActiveProfiles()
        .map { list -> list.associateBy { it.userId } }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyMap())
        }

    private val _decryptedMessages = MutableStateFlow<UiState<List<DecryptedMessage>>>(UiState.Loading)
    val decryptedMessages: StateFlow<UiState<List<DecryptedMessage>>> = _decryptedMessages.asStateFlow()

    private val _mediaCache = MutableStateFlow<Map<String, ByteArray>>(emptyMap())
    val mediaCache: StateFlow<Map<String, ByteArray>> = _mediaCache.asStateFlow()

    private val _replyingTo = MutableStateFlow<DecryptedMessage?>(null)
    val replyingTo: StateFlow<DecryptedMessage?> = _replyingTo.asStateFlow()

    private val _editingMessage = MutableStateFlow<DecryptedMessage?>(null)
    val editingMessage: StateFlow<DecryptedMessage?> = _editingMessage.asStateFlow()

    private val _isRecordingVoice = MutableStateFlow(false)
    val isRecordingVoice: StateFlow<Boolean> = _isRecordingVoice.asStateFlow()

    private val _recordingSeconds = MutableStateFlow(0L)
    val recordingSeconds: StateFlow<Long> = _recordingSeconds.asStateFlow()

    private val _playingMessageId = MutableStateFlow<String?>(null)
    val playingMessageId: StateFlow<String?> = _playingMessageId.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    private val groupKeyCache = mutableMapOf<String, String>()
    private var typingDebounceJob: Job? = null
    private var recordingJob: Job? = null
    private var mediaRecorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var mediaPlayer: MediaPlayer? = null

    init {
        viewModelScope.launch {
            combine(chatState, encryptedMessages, activeProfiles) { cState, msgs, profiles ->
                Triple(cState, msgs, profiles)
            }.collectLatest { (cState, msgs, profiles) ->
                val chat = (cState as? UiState.Success)?.data
                if (cState is UiState.Error) {
                    _decryptedMessages.value = UiState.Error(cState.message)
                    return@collectLatest
                }
                if (chat == null) return@collectLatest

                val decrypted = withContext(Dispatchers.Default) {
                    msgs.map { m ->
                        msgRepo.decryptMessage(m, chat, currentUserId, profiles, groupKeyCache)
                    }
                }
                _decryptedMessages.value = UiState.Success(decrypted)

                // Mark unread incoming messages as read
                msgs.filter { it.senderId != currentUserId && currentUserId !in it.readByUids }
                    .forEach { unread ->
                        launch { msgRepo.markMessageRead(chatId, unread.id) }
                    }
            }
        }
    }

    fun sendText(text: String) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        val editTarget = _editingMessage.value
        if (editTarget != null) {
            _editingMessage.value = null
            viewModelScope.launch {
                msgRepo.editEncryptedMessage(chat, editTarget.raw, trimmed)
                    .onFailure { _errorBanner.value = it.message }
            }
            return
        }

        val replyId = _replyingTo.value?.raw?.id
        _replyingTo.value = null
        onTypingChanged(false)

        viewModelScope.launch {
            msgRepo.sendEncryptedMessage(
                chat = chat,
                text = trimmed,
                messageType = MessageType.TEXT,
                replyToMessageId = replyId
            ).onFailure { _errorBanner.value = it.message }
        }
    }

    fun sendMedia(rawBytes: ByteArray, type: MessageType, fileName: String, mimeType: String, durationMs: Long = 0L) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            msgRepo.sendEncryptedMediaMessage(
                chat = chat,
                rawBytes = rawBytes,
                messageType = type,
                fileName = fileName,
                mimeType = mimeType,
                durationMs = durationMs
            ).onFailure { _errorBanner.value = it.message }
        }
    }

    fun loadMediaIfNeeded(message: DecryptedMessage) {
        val mediaId = message.raw.mediaId ?: return
        if (_mediaCache.value.containsKey(mediaId)) return
        viewModelScope.launch {
            msgRepo.fetchAndDecryptMedia(chatId, mediaId, message.payload)
                .onSuccess { bytes ->
                    _mediaCache.value = _mediaCache.value + (mediaId to bytes)
                }
                .onFailure { _errorBanner.value = it.message }
        }
    }

    fun startVoiceRecording() {
        if (_isRecordingVoice.value) return
        val outFile = File(appContext.cacheDir, "privora_voice_${System.currentTimeMillis()}.m4a")
        recordingFile = outFile
        try {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(appContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(48_000)
            recorder.setAudioSamplingRate(22_050)
            recorder.setOutputFile(outFile.absolutePath)
            recorder.prepare()
            recorder.start()
            mediaRecorder = recorder
            _isRecordingVoice.value = true
            _recordingSeconds.value = 0L
            recordingJob = viewModelScope.launch {
                while (true) {
                    delay(1000L)
                    _recordingSeconds.value += 1L
                }
            }
        } catch (e: Exception) {
            _errorBanner.value = "Unable to access microphone: ${e.message}"
            cleanupRecorder()
        }
    }

    fun stopAndSendVoiceRecording() {
        if (!_isRecordingVoice.value) return
        val durationMs = _recordingSeconds.value * 1000L
        val file = recordingFile
        try {
            mediaRecorder?.stop()
        } catch (_: Exception) {
        }
        cleanupRecorder()
        if (file != null && file.exists() && file.length() > 0L) {
            val bytes = file.readBytes()
            file.delete()
            sendMedia(
                rawBytes = bytes,
                type = MessageType.VOICE,
                fileName = "Voice_${durationMs / 1000}s.m4a",
                mimeType = "audio/mp4",
                durationMs = durationMs
            )
        }
    }

    fun cancelVoiceRecording() {
        try {
            mediaRecorder?.stop()
        } catch (_: Exception) {
        }
        cleanupRecorder()
        recordingFile?.delete()
    }

    fun playOrStopVoice(message: DecryptedMessage) {
        val mediaId = message.raw.mediaId ?: return
        if (_playingMessageId.value == message.raw.id) {
            stopAudioPlayback()
            return
        }
        viewModelScope.launch {
            val bytes = _mediaCache.value[mediaId] ?: run {
                msgRepo.fetchAndDecryptMedia(chatId, mediaId, message.payload).getOrNull()?.also {
                    _mediaCache.value = _mediaCache.value + (mediaId to it)
                }
            } ?: return@launch

            stopAudioPlayback()
            val tempFile = File(appContext.cacheDir, "play_$mediaId.m4a").apply { writeBytes(bytes) }
            try {
                val player = MediaPlayer().apply {
                    setDataSource(tempFile.absolutePath)
                    setOnCompletionListener {
                        _playingMessageId.value = null
                        tempFile.delete()
                    }
                    prepare()
                    start()
                }
                mediaPlayer = player
                _playingMessageId.value = message.raw.id
            } catch (e: Exception) {
                _errorBanner.value = "Playback error: ${e.message}"
            }
        }
    }

    private fun stopAudioPlayback() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _playingMessageId.value = null
    }

    private fun cleanupRecorder() {
        recordingJob?.cancel()
        recordingJob = null
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        _isRecordingVoice.value = false
        _recordingSeconds.value = 0L
    }

    fun onTypingChanged(isTyping: Boolean) {
        typingDebounceJob?.cancel()
        if (!isTyping) {
            viewModelScope.launch { msgRepo.setTyping(chatId, false) }
            return
        }
        viewModelScope.launch { msgRepo.setTyping(chatId, true) }
        typingDebounceJob = viewModelScope.launch {
            delay(3500L)
            msgRepo.setTyping(chatId, false)
        }
    }

    fun setReplyingTo(msg: DecryptedMessage?) {
        _editingMessage.value = null
        _replyingTo.value = msg
    }

    fun setEditingMessage(msg: DecryptedMessage?) {
        _replyingTo.value = null
        _editingMessage.value = msg
    }

    fun toggleReaction(msg: EncryptedMessage, emoji: String) {
        viewModelScope.launch { msgRepo.toggleReaction(chatId, msg, emoji) }
    }

    fun deleteForMe(messageId: String) {
        viewModelScope.launch { msgRepo.deleteMessageForMe(chatId, messageId) }
    }

    fun deleteForEveryone(messageId: String) {
        viewModelScope.launch { msgRepo.deleteMessageForEveryone(chatId, messageId) }
    }

    fun forwardToChat(targetChat: ChatThread, message: DecryptedMessage) {
        viewModelScope.launch {
            msgRepo.sendEncryptedMessage(
                chat = targetChat,
                text = message.payload.text,
                messageType = MessageType.TEXT,
                forwardedFrom = true
            ).onFailure { _errorBanner.value = it.message }
        }
    }

    fun setDisappearingTimer(seconds: Long) {
        viewModelScope.launch { msgRepo.setDisappearingTimer(chatId, seconds) }
    }

    fun updateGroupPermissions(onlyAdminsCanSend: Boolean, onlyAdminsCanAdd: Boolean) {
        viewModelScope.launch {
            msgRepo.updateGroupPermissions(chatId, onlyAdminsCanSend, onlyAdminsCanAdd)
                .onFailure { _errorBanner.value = it.message }
        }
    }

    fun addGroupMember(profile: PublicProfile) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            msgRepo.addGroupMember(chat, profile)
                .onFailure { _errorBanner.value = it.message }
        }
    }

    fun removeGroupMemberWithRotation(targetUid: String, profilesByUid: Map<String, PublicProfile>) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            msgRepo.removeGroupMemberAndRotateKey(chat, targetUid, profilesByUid)
                .onFailure { _errorBanner.value = it.message }
        }
    }

    fun toggleGroupAdmin(targetUid: String) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            msgRepo.toggleGroupAdmin(chat, targetUid)
                .onFailure { _errorBanner.value = it.message }
        }
    }

    suspend fun computeSafetyNumberForDirectChat(peerProfile: PublicProfile): String? {
        val myKeys = prefs.getIdentityKeysIfPresent(currentUserId) ?: return null
        return PrivoraCryptoEngine.computeSafetyNumber(
            uidA = currentUserId,
            x25519PubA_B64 = myKeys.x25519PublicB64,
            uidB = peerProfile.userId,
            x25519PubB_B64 = peerProfile.identityPublicKeyB64
        )
    }

    fun clearError() {
        _errorBanner.value = null
    }

    override fun onCleared() {
        super.onCleared()
        cleanupRecorder()
        stopAudioPlayback()
        typingDebounceJob?.cancel()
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
}
