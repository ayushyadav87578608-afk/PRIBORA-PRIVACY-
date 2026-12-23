package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CallType
import com.example.data.model.ChatThread
import com.example.data.model.ChatType
import com.example.data.model.DecryptedMessage
import com.example.data.model.MessageType
import com.example.data.model.OnlineStatus
import com.example.data.model.PublicProfile
import com.example.data.model.ReportReason
import com.example.data.model.ReportTargetType
import com.example.data.model.UiState
import com.example.ui.components.PrivoraAvatar
import com.example.ui.components.formatCallDuration
import com.example.ui.components.formatChatTime
import com.example.ui.components.formatDisappearingLabel
import com.example.ui.theme.BubbleIncomingDark
import com.example.ui.theme.BubbleIncomingLight
import com.example.ui.theme.BubbleOutgoingDark
import com.example.ui.theme.BubbleOutgoingLight
import com.example.ui.theme.PrivoraBrightCyan
import com.example.ui.theme.PrivoraVerifiedGreen
import com.example.ui.viewmodel.ChatSessionViewModel
import kotlinx.coroutines.launch

private val QUICK_REACTIONS = listOf("❤️", "👍", "🔥", "😂", "👏", "🔒")
private val DISAPPEARING_OPTIONS = listOf(0L, 30L, 300L, 3600L, 86400L, 604800L)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ChatDetailScreen(
    viewModel: ChatSessionViewModel,
    profilesByUid: Map<String, PublicProfile>,
    allActiveProfiles: List<PublicProfile>,
    allChats: List<ChatThread>,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onStartCall: (PublicProfile, CallType) -> Unit,
    onBlockUser: (String) -> Unit,
    onSubmitReport: (targetId: String, type: ReportTargetType, reason: ReportReason, details: String) -> Unit
) {
    if (showBackButton) {
        BackHandler { onBack() }
    }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val messagesState by viewModel.decryptedMessages.collectAsStateWithLifecycle()
    val mediaCache by viewModel.mediaCache.collectAsStateWithLifecycle()
    val replyingTo by viewModel.replyingTo.collectAsStateWithLifecycle()
    val editingMessage by viewModel.editingMessage.collectAsStateWithLifecycle()
    val isRecording by viewModel.isRecordingVoice.collectAsStateWithLifecycle()
    val recordingSec by viewModel.recordingSeconds.collectAsStateWithLifecycle()
    val playingMessageId by viewModel.playingMessageId.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()

    val chat = (chatState as? UiState.Success)?.data
    val currentUid = viewModel.currentUserId
    val isGroup = chat?.safeChatType() == ChatType.GROUP
    val peerUid = if (!isGroup) chat?.memberUids?.firstOrNull { it != currentUid } else null
    val peerProfile = peerUid?.let { profilesByUid[it] }

    var inputText by remember(viewModel.chatId) { mutableStateOf("") }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSafetyDialog by remember { mutableStateOf(false) }
    var safetyNumberText by remember { mutableStateOf<String?>(null) }
    var showDisappearingDialog by remember { mutableStateOf(false) }
    var showGroupInfoDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var actionTargetMessage by remember { mutableStateOf<DecryptedMessage?>(null) }
    var forwardTargetMessage by remember { mutableStateOf<DecryptedMessage?>(null) }

    LaunchedEffect(editingMessage) {
        val edit = editingMessage
        if (edit != null) {
            inputText = edit.payload.text
        }
    }

    // Zero-permission Photo Picker for images/videos
    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            val isVideo = mime.startsWith("video/")
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) {
                val name = resolveFileName(context, uri) ?: if (isVideo) "video.mp4" else "photo.jpg"
                viewModel.sendMedia(
                    rawBytes = bytes,
                    type = if (isVideo) MessageType.VIDEO else MessageType.IMAGE,
                    fileName = name,
                    mimeType = mime
                )
            }
        }
    }

    // Zero-permission Document Picker (SAF)
    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) {
                val name = resolveFileName(context, uri) ?: "document.bin"
                viewModel.sendMedia(
                    rawBytes = bytes,
                    type = MessageType.DOCUMENT,
                    fileName = name,
                    mimeType = mime
                )
            }
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startVoiceRecording()
        }
    }

    val listState = rememberLazyListState()
    val messagesList = (messagesState as? UiState.Success)?.data.orEmpty()
    val filteredMessages = remember(messagesList, searchQuery) {
        if (searchQuery.isBlank()) messagesList
        else messagesList.filter { it.payload.text.contains(searchQuery, ignoreCase = true) }
    }

    LaunchedEffect(filteredMessages.size) {
        if (filteredMessages.isNotEmpty() && searchQuery.isBlank()) {
            listState.animateScrollToItem(filteredMessages.lastIndex)
        }
    }

    val headerTitle = if (chat != null) resolveChatTitle(chat, currentUid, profilesByUid) else "Encrypted Chat"
    val isTyping = chat?.typingUids?.any { it != currentUid } == true
    val subtitleText = when {
        isTyping -> "typing..."
        isGroup -> "${chat?.memberUids?.size ?: 0} members • Group E2EE"
        peerProfile != null && peerProfile.showOnlineStatus && peerProfile.safeOnlineStatus() == OnlineStatus.ONLINE -> "online • E2EE"
        peerProfile != null && peerProfile.showLastSeen && peerProfile.lastSeenAt != null ->
            "last seen ${formatChatTime(peerProfile.lastSeenAt)}"
        else -> "End-to-End Encrypted"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isGroup) showGroupInfoDialog = true
                                else if (peerProfile != null) {
                                    scope.launch {
                                        safetyNumberText = viewModel.computeSafetyNumberForDirectChat(peerProfile)
                                        showSafetyDialog = true
                                    }
                                }
                            }
                    ) {
                        PrivoraAvatar(
                            name = headerTitle,
                            colorHex = peerProfile?.avatarColorHex ?: "#1E88E5",
                            size = 40.dp,
                            isOnline = peerProfile?.showOnlineStatus == true && peerProfile.safeOnlineStatus() == OnlineStatus.ONLINE,
                            isGroup = isGroup
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(
                                    Icons.Filled.Lock,
                                    contentDescription = "E2EE",
                                    tint = PrivoraVerifiedGreen,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = headerTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isTyping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (!isGroup && peerProfile != null) {
                        IconButton(
                            onClick = { onStartCall(peerProfile, CallType.VOICE) },
                            modifier = Modifier.testTag("chat_voice_call_button")
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = "Voice Call")
                        }
                        IconButton(
                            onClick = { onStartCall(peerProfile, CallType.VIDEO) },
                            modifier = Modifier.testTag("chat_video_call_button")
                        ) {
                            Icon(Icons.Filled.Videocam, contentDescription = "Video Call")
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { showMoreMenu = true },
                            modifier = Modifier.testTag("chat_more_menu_button")
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Search Messages") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                onClick = { showMoreMenu = false; showSearchBar = !showSearchBar }
                            )
                            DropdownMenuItem(
                                text = { Text("Disappearing Messages (${formatDisappearingLabel(chat?.disappearingSeconds ?: 0L)})") },
                                leadingIcon = { Icon(Icons.Filled.Timer, contentDescription = null) },
                                onClick = { showMoreMenu = false; showDisappearingDialog = true }
                            )
                            if (!isGroup && peerProfile != null) {
                                DropdownMenuItem(
                                    text = { Text("Verify Safety Number") },
                                    leadingIcon = { Icon(Icons.Filled.VerifiedUser, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        scope.launch {
                                            safetyNumberText = viewModel.computeSafetyNumberForDirectChat(peerProfile)
                                            showSafetyDialog = true
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Block User") },
                                    leadingIcon = { Icon(Icons.Filled.Block, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        onBlockUser(peerProfile.userId)
                                        if (showBackButton) onBack()
                                    }
                                )
                            } else if (isGroup) {
                                DropdownMenuItem(
                                    text = { Text("Group Info & Members") },
                                    leadingIcon = { Icon(Icons.Filled.Group, contentDescription = null) },
                                    onClick = { showMoreMenu = false; showGroupInfoDialog = true }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Report ${if (isGroup) "Group" else "User"}") },
                                leadingIcon = { Icon(Icons.Filled.Report, contentDescription = null) },
                                onClick = { showMoreMenu = false; showReportDialog = true }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .navigationBarsPadding()
        ) {
            AnimatedVisibility(visible = showSearchBar) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search decrypted messages...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { searchQuery = ""; showSearchBar = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close Search")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            if (errorBanner != null) {
                Surface(
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = errorBanner.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { viewModel.clearError() }) {
                            Icon(Icons.Filled.Close, contentDescription = "Dismiss")
                        }
                    }
                }
            }

            // Messages feed
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (messagesState) {
                    is UiState.Loading -> {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                    is UiState.Error -> {
                        Text(
                            text = (messagesState as UiState.Error).message,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.align(Alignment.Center).padding(24.dp)
                        )
                    }
                    is UiState.Success -> {
                        if (filteredMessages.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Filled.Lock, contentDescription = null, tint = PrivoraVerifiedGreen, modifier = Modifier.size(16.dp))
                                        Text(
                                            text = "Messages are X25519 + AES-256-GCM encrypted. Zero plaintext is stored on servers.",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(filteredMessages, key = { it.raw.id }) { decMsg ->
                                    val isMine = decMsg.raw.senderId == currentUid
                                    val senderName = profilesByUid[decMsg.raw.senderId]?.displayName
                                        ?: decMsg.raw.senderId.take(8)
                                    val repliedMsg = decMsg.raw.replyToMessageId?.let { rId ->
                                        messagesList.firstOrNull { it.raw.id == rId }
                                    }
                                    val mediaBytes = decMsg.raw.mediaId?.let { mediaCache[it] }

                                    LaunchedEffect(decMsg.raw.mediaId) {
                                        if (decMsg.raw.mediaId != null &&
                                            decMsg.raw.safeType() == MessageType.IMAGE &&
                                            mediaBytes == null
                                        ) {
                                            viewModel.loadMediaIfNeeded(decMsg)
                                        }
                                    }

                                    MessageBubbleItem(
                                        message = decMsg,
                                        isMine = isMine,
                                        showSenderName = isGroup && !isMine,
                                        senderName = senderName,
                                        repliedPreview = repliedMsg?.payload?.text,
                                        mediaBytes = mediaBytes,
                                        isPlayingVoice = playingMessageId == decMsg.raw.id,
                                        onPlayVoice = { viewModel.playOrStopVoice(decMsg) },
                                        onDownloadMedia = { viewModel.loadMediaIfNeeded(decMsg) },
                                        onReactionClick = { emoji -> viewModel.toggleReaction(decMsg.raw, emoji) },
                                        onLongClick = { actionTargetMessage = decMsg }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Reply / Edit Banner
            AnimatedVisibility(visible = replyingTo != null || editingMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (editingMessage != null) Icons.Filled.Edit else Icons.AutoMirrored.Filled.Reply,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (editingMessage != null) "Editing message" else "Replying",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = (editingMessage ?: replyingTo)?.payload?.text.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            viewModel.setReplyingTo(null)
                            viewModel.setEditingMessage(null)
                            if (editingMessage != null) inputText = ""
                        }) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel")
                        }
                    }
                }
            }

            // Composer Bar
            val canSend = chat == null || !chat.onlyAdminsCanSend || currentUid in chat.adminUids
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (!canSend) {
                    Text(
                        text = "Only group admins can send messages in this group.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                } else if (isRecording) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = { viewModel.cancelVoiceRecording() }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Cancel Recording", tint = MaterialTheme.colorScheme.error)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error))
                            Text(
                                text = "Recording E2EE Voice • ${formatCallDuration(recordingSec)}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        IconButton(
                            onClick = { viewModel.stopAndSendVoiceRecording() },
                            modifier = Modifier.testTag("send_voice_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send Voice Note", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            IconButton(
                                onClick = { showAttachMenu = true },
                                modifier = Modifier.testTag("attach_button")
                            ) {
                                Icon(Icons.Filled.AttachFile, contentDescription = "Attach encrypted file")
                            }
                            DropdownMenu(expanded = showAttachMenu, onDismissRequest = { showAttachMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Photo / Video (Photo Picker)") },
                                    leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
                                    onClick = {
                                        showAttachMenu = false
                                        mediaPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Document (PDF / File)") },
                                    leadingIcon = { Icon(Icons.Filled.Description, contentDescription = null) },
                                    onClick = {
                                        showAttachMenu = false
                                        docPicker.launch(arrayOf("*/*"))
                                    }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = inputText,
                            onValueChange = {
                                inputText = it
                                viewModel.onTypingChanged(it.isNotBlank())
                            },
                            placeholder = { Text("Encrypted message...") },
                            maxLines = 4,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("message_input")
                        )

                        Spacer(modifier = Modifier.width(4.dp))

                        if (inputText.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    val toSend = inputText
                                    inputText = ""
                                    viewModel.sendText(toSend)
                                },
                                modifier = Modifier.testTag("send_message_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send Encrypted Message",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    val hasMic = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasMic) viewModel.startVoiceRecording()
                                    else audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                modifier = Modifier.testTag("record_voice_button")
                            ) {
                                Icon(
                                    Icons.Filled.Mic,
                                    contentDescription = "Record Voice Message",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Long-press Message Action Dialog
    actionTargetMessage?.let { msg ->
        val isMine = msg.raw.senderId == currentUid
        AlertDialog(
            onDismissRequest = { actionTargetMessage = null },
            title = { Text("Message Options") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        QUICK_REACTIONS.forEach { emoji ->
                            Text(
                                text = emoji,
                                style = MaterialTheme.typography.headlineSmall,
                                modifier = Modifier
                                    .clickable {
                                        viewModel.toggleReaction(msg.raw, emoji)
                                        actionTargetMessage = null
                                    }
                                    .padding(6.dp)
                            )
                        }
                    }
                    HorizontalDivider()
                    TextButton(
                        onClick = { viewModel.setReplyingTo(msg); actionTargetMessage = null },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Reply", modifier = Modifier.weight(1f))
                    }
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(msg.payload.text))
                            actionTargetMessage = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Copy Text", modifier = Modifier.weight(1f))
                    }
                    TextButton(
                        onClick = { forwardTargetMessage = msg; actionTargetMessage = null },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Forward, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Forward", modifier = Modifier.weight(1f))
                    }
                    if (isMine && msg.raw.safeType() == MessageType.TEXT && !msg.raw.deletedForEveryone) {
                        TextButton(
                            onClick = { viewModel.setEditingMessage(msg); actionTargetMessage = null },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Edit", modifier = Modifier.weight(1f))
                        }
                    }
                    TextButton(
                        onClick = { viewModel.deleteForMe(msg.raw.id); actionTargetMessage = null },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Delete for Me", modifier = Modifier.weight(1f))
                    }
                    if (isMine && !msg.raw.deletedForEveryone) {
                        TextButton(
                            onClick = { viewModel.deleteForEveryone(msg.raw.id); actionTargetMessage = null },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Delete for Everyone", color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { actionTargetMessage = null }) { Text("Close") } }
        )
    }

    // Forward Message Picker
    forwardTargetMessage?.let { msgToForward ->
        AlertDialog(
            onDismissRequest = { forwardTargetMessage = null },
            title = { Text("Forward Encrypted Message") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(allChats, key = { it.id }) { targetChat ->
                        val title = resolveChatTitle(targetChat, currentUid, profilesByUid)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.forwardToChat(targetChat, msgToForward)
                                    forwardTargetMessage = null
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PrivoraAvatar(name = title, size = 36.dp, isGroup = targetChat.safeChatType() == ChatType.GROUP)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(title, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { forwardTargetMessage = null }) { Text("Cancel") } }
        )
    }

    // Safety Number Dialog
    if (showSafetyDialog && peerProfile != null) {
        AlertDialog(
            onDismissRequest = { showSafetyDialog = false },
            title = { Text("Verify Safety Number", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Compare this 60-digit X25519 safety number with ${peerProfile.displayName} (@${peerProfile.username}) to confirm no man-in-the-middle interception:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = safetyNumberText ?: "Computing...",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                    Text(
                        text = "Peer Key Fingerprint:\n${peerProfile.safetyKeyFingerprint}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showSafetyDialog = false }) { Text("Verified") } }
        )
    }

    // Disappearing Timer Dialog
    if (showDisappearingDialog && chat != null) {
        AlertDialog(
            onDismissRequest = { showDisappearingDialog = false },
            title = { Text("Disappearing Messages") },
            text = {
                Column {
                    DISAPPEARING_OPTIONS.forEach { sec ->
                        val selected = chat.disappearingSeconds == sec
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setDisappearingTimer(sec)
                                    showDisappearingDialog = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(if (sec == 0L) "Off (Persistent)" else "Auto-expire after ${formatDisappearingLabel(sec)}")
                            if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDisappearingDialog = false }) { Text("Close") } }
        )
    }

    // Group Info Dialog
    if (showGroupInfoDialog && chat != null && isGroup) {
        GroupInfoDialog(
            chat = chat,
            currentUserId = currentUid,
            profilesByUid = profilesByUid,
            allActiveProfiles = allActiveProfiles,
            onDismiss = { showGroupInfoDialog = false },
            onUpdatePermissions = { send, add -> viewModel.updateGroupPermissions(send, add) },
            onAddMember = { profile -> viewModel.addGroupMember(profile) },
            onRemoveMember = { targetUid -> viewModel.removeGroupMemberWithRotation(targetUid, profilesByUid) },
            onToggleAdmin = { targetUid -> viewModel.toggleGroupAdmin(targetUid) }
        )
    }

    // Report Dialog
    if (showReportDialog && chat != null) {
        var reason by remember { mutableStateOf(ReportReason.SPAM) }
        var details by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text("Report ${if (isGroup) "Group" else "Account"}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Only metadata (account/group ID and your reason) is sent to moderators. Private message contents remain 100% encrypted and unreadable.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ReportReason.entries.forEach { r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { reason = r }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.RadioButton(selected = reason == r, onClick = { reason = r })
                            Text(r.name.replace("_", " "), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    OutlinedTextField(
                        value = details,
                        onValueChange = { details = it.take(500) },
                        label = { Text("Additional details (no sensitive text)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val targetId = if (isGroup) chat.id else (peerProfile?.userId ?: chat.id)
                        val type = if (isGroup) ReportTargetType.GROUP else ReportTargetType.USER
                        onSubmitReport(targetId, type, reason, details)
                        showReportDialog = false
                    }
                ) { Text("Submit Report") }
            },
            dismissButton = { TextButton(onClick = { showReportDialog = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun MessageBubbleItem(
    message: DecryptedMessage,
    isMine: Boolean,
    showSenderName: Boolean,
    senderName: String,
    repliedPreview: String?,
    mediaBytes: ByteArray?,
    isPlayingVoice: Boolean,
    onPlayVoice: () -> Unit,
    onDownloadMedia: () -> Unit,
    onReactionClick: (String) -> Unit,
    onLongClick: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val bubbleColor = when {
        isMine && isDark -> BubbleOutgoingDark
        isMine && !isDark -> BubbleOutgoingLight
        !isMine && isDark -> BubbleIncomingDark
        else -> BubbleIncomingLight
    }
    val textColor = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface
    val mutedColor = if (isMine) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = bubbleColor,
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isMine) 18.dp else 4.dp,
                bottomEnd = if (isMine) 4.dp else 18.dp
            ),
            tonalElevation = if (isMine) 0.dp else 2.dp,
            modifier = Modifier
                .widthIn(max = 310.dp)
                .combinedClickable(
                    onClick = {},
                    onLongClick = onLongClick
                )
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (showSenderName) {
                    Text(
                        text = senderName,
                        style = MaterialTheme.typography.labelMedium,
                        color = PrivoraBrightCyan,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (message.raw.forwardedFrom) {
                    Text(
                        text = "Forwarded",
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor,
                        fontStyle = FontStyle.Italic
                    )
                }

                if (!repliedPreview.isNullOrBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = repliedPreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                when (message.raw.safeType()) {
                    MessageType.IMAGE -> {
                        if (mediaBytes != null) {
                            val bmp = remember(mediaBytes) {
                                BitmapFactory.decodeByteArray(mediaBytes, 0, mediaBytes.size)?.asImageBitmap()
                            }
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = message.payload.fileName ?: "Encrypted Image",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 210.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                            }
                        } else {
                            TextButton(onClick = onDownloadMedia) {
                                Text("Decrypt Photo (${message.payload.sizeBytes / 1024} KB)", color = textColor)
                            }
                        }
                    }
                    MessageType.VOICE -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(onClick = onPlayVoice) {
                                Icon(
                                    imageVector = if (isPlayingVoice) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                    contentDescription = if (isPlayingVoice) "Stop Voice Note" else "Play Voice Note",
                                    tint = textColor
                                )
                            }
                            Text(
                                text = "Voice • ${formatCallDuration(message.payload.durationMs / 1000L)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = textColor
                            )
                        }
                    }
                    MessageType.DOCUMENT, MessageType.VIDEO -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.clickable { onDownloadMedia() }
                        ) {
                            Icon(Icons.Filled.Description, contentDescription = null, tint = textColor)
                            Column {
                                Text(
                                    text = message.payload.fileName ?: "Encrypted File",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = textColor,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = if (mediaBytes != null) "Decrypted & Verified (${mediaBytes.size / 1024} KB)"
                                    else "Tap to decrypt (${message.payload.sizeBytes / 1024} KB)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mutedColor
                                )
                            }
                        }
                    }
                    else -> {
                        Text(
                            text = message.payload.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor,
                            fontStyle = if (message.raw.deletedForEveryone) FontStyle.Italic else FontStyle.Normal
                        )
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (message.raw.expiresAt != null) {
                        Icon(Icons.Filled.Timer, contentDescription = "Disappearing", tint = mutedColor, modifier = Modifier.size(12.dp))
                    }
                    if (message.raw.edited && !message.raw.deletedForEveryone) {
                        Text("edited", style = MaterialTheme.typography.labelSmall, color = mutedColor)
                    }
                    Text(
                        text = formatChatTime(message.raw.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor
                    )
                    if (isMine) {
                        val isReadByPeer = message.raw.readByUids.size > 1
                        Icon(
                            imageVector = if (isReadByPeer) Icons.Filled.DoneAll else Icons.Filled.Check,
                            contentDescription = if (isReadByPeer) "Read" else "Sent",
                            tint = if (isReadByPeer) PrivoraBrightCyan else mutedColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        if (message.raw.reactions.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 3.dp)
            ) {
                message.raw.reactions.forEach { (emoji, uids) ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable { onReactionClick(emoji) }
                    ) {
                        Text(
                            text = "$emoji ${uids.size}",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun resolveFileName(context: android.content.Context, uri: android.net.Uri): String? {
    return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
    }
}
