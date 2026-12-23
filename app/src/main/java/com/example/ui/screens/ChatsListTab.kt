package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ChatThread
import com.example.data.model.ChatType
import com.example.data.model.OnlineStatus
import com.example.data.model.PublicProfile
import com.example.data.model.UiState
import com.example.ui.components.PrivoraAvatar
import com.example.ui.components.formatChatTime
import com.example.ui.theme.PrivoraVerifiedGreen

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatsListTab(
    currentUserId: String,
    chatsState: UiState<List<ChatThread>>,
    profilesByUid: Map<String, PublicProfile>,
    previews: Map<String, String>,
    blockedUids: Set<String>,
    selectedChatId: String?,
    onOpenChat: (String) -> Unit,
    onTogglePin: (ChatThread) -> Unit,
    onToggleArchive: (ChatThread) -> Unit,
    onNewChatClick: () -> Unit,
    onCreateGroupClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var showArchived by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Search & Archive filter bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search encrypted chats...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chats_search_input")
                )
            }

            when (chatsState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = chatsState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                is UiState.Success -> {
                    val allChats = chatsState.data.filter { chat ->
                        if (chat.safeChatType() == ChatType.DIRECT) {
                            val peer = chat.memberUids.firstOrNull { it != currentUserId }
                            peer == null || peer !in blockedUids
                        } else true
                    }
                    val archivedCount = allChats.count { currentUserId in it.archivedByUids }
                    val visibleChats = allChats
                        .filter { chat ->
                            val isArchived = currentUserId in chat.archivedByUids
                            if (showArchived) isArchived else !isArchived
                        }
                        .filter { chat ->
                            if (searchQuery.isBlank()) true
                            else {
                                val title = resolveChatTitle(chat, currentUserId, profilesByUid)
                                val preview = previews[chat.id].orEmpty()
                                title.contains(searchQuery, ignoreCase = true) ||
                                    preview.contains(searchQuery, ignoreCase = true)
                            }
                        }

                    if (archivedCount > 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = !showArchived,
                                onClick = { showArchived = false },
                                label = { Text("Active Chats") }
                            )
                            FilterChip(
                                selected = showArchived,
                                onClick = { showArchived = true },
                                label = { Text("Archived ($archivedCount)") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Archive,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("archived_chats_chip")
                            )
                        }
                    }

                    if (visibleChats.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ChatBubbleOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(56.dp)
                                )
                                Text(
                                    text = if (showArchived) "No archived chats" else "Start a Private Conversation",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Every 1:1 and group chat on PRIVORA uses X25519 + AES-256-GCM end-to-end encryption.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 88.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(visibleChats, key = { it.id }) { chat ->
                                var menuExpanded by remember { mutableStateOf(false) }
                                val isPinned = currentUserId in chat.pinnedByUids
                                val isArchived = currentUserId in chat.archivedByUids
                                val isSelected = chat.id == selectedChatId
                                val peerUid = if (chat.safeChatType() == ChatType.DIRECT) {
                                    chat.memberUids.firstOrNull { it != currentUserId }
                                } else null
                                val peer = peerUid?.let { profilesByUid[it] }
                                val title = resolveChatTitle(chat, currentUserId, profilesByUid)
                                val isOnline = peer != null &&
                                    peer.showOnlineStatus &&
                                    peer.safeOnlineStatus() == OnlineStatus.ONLINE
                                val isTyping = chat.typingUids.any { it != currentUserId }
                                val preview = when {
                                    isTyping -> "typing..."
                                    previews[chat.id] != null -> previews[chat.id].orEmpty()
                                    chat.safeChatType() == ChatType.GROUP -> "${chat.memberUids.size} members • Encrypted group"
                                    else -> "End-to-end encrypted chat"
                                }

                                Box {
                                    Surface(
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        } else {
                                            MaterialTheme.colorScheme.background
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .combinedClickable(
                                                onClick = { onOpenChat(chat.id) },
                                                onLongClick = { menuExpanded = true }
                                            )
                                            .testTag("chat_item_${chat.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            PrivoraAvatar(
                                                name = title,
                                                colorHex = peer?.avatarColorHex ?: "#1E88E5",
                                                size = 52.dp,
                                                isOnline = isOnline,
                                                isGroup = chat.safeChatType() == ChatType.GROUP
                                            )

                                            Spacer(modifier = Modifier.width(14.dp))

                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Lock,
                                                        contentDescription = "Encrypted",
                                                        tint = PrivoraVerifiedGreen,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = title,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (chat.disappearingSeconds > 0L) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Timer,
                                                            contentDescription = "Disappearing messages active",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                }

                                                Spacer(modifier = Modifier.height(3.dp))

                                                Text(
                                                    text = preview,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = if (isTyping) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            Column(
                                                horizontalAlignment = Alignment.End,
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = formatChatTime(chat.lastMessageAt ?: chat.updatedAt),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                if (isPinned) {
                                                    Icon(
                                                        imageVector = Icons.Filled.PushPin,
                                                        contentDescription = "Pinned",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(if (isPinned) "Unpin Chat" else "Pin Chat") },
                                            leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                onTogglePin(chat)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (isArchived) "Unarchive Chat" else "Archive Chat") },
                                            leadingIcon = {
                                                Icon(
                                                    if (isArchived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                                                    contentDescription = null
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                onToggleArchive(chat)
                                            }
                                        )
                                    }
                                }
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 82.dp, end = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.End
        ) {
            FloatingActionButton(
                onClick = onCreateGroupClick,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("new_group_fab")
            ) {
                Icon(Icons.Filled.GroupAdd, contentDescription = "Create Encrypted Group")
            }

            FloatingActionButton(
                onClick = onNewChatClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("new_chat_fab")
            ) {
                Icon(Icons.Filled.Search, contentDescription = "New Encrypted Chat")
            }
        }
    }
}

fun resolveChatTitle(
    chat: ChatThread,
    currentUserId: String,
    profilesByUid: Map<String, PublicProfile>
): String {
    return if (chat.safeChatType() == ChatType.GROUP) {
        chat.title.ifBlank { "Encrypted Group" }
    } else {
        val peerUid = chat.memberUids.firstOrNull { it != currentUserId }
        val peer = peerUid?.let { profilesByUid[it] }
        peer?.displayName ?: "@${peer?.username ?: peerUid?.take(8) ?: "Unknown"}"
    }
}
