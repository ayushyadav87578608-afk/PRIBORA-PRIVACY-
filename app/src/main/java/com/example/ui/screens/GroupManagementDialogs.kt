package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ChatThread
import com.example.data.model.PublicProfile
import com.example.ui.components.PrivoraAvatar
import com.example.ui.components.formatDisappearingLabel

@Composable
fun CreateGroupDialog(
    currentUserId: String,
    availableProfiles: List<PublicProfile>,
    onDismiss: () -> Unit,
    onCreate: (
        title: String,
        description: String,
        selectedMembers: List<PublicProfile>,
        disappearingSeconds: Long,
        onlyAdminsCanSend: Boolean,
        onlyAdminsCanAdd: Boolean
    ) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var onlyAdminsCanSend by remember { mutableStateOf(false) }
    var onlyAdminsCanAdd by remember { mutableStateOf(true) }
    var disappearingSeconds by remember { mutableLongStateOf(0L) }

    val candidates = remember(availableProfiles, currentUserId) {
        availableProfiles.filter { it.userId != currentUserId }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Encrypted Group", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(64) },
                    label = { Text("Group Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_group_title_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(200) },
                    label = { Text("Description (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Only admins can send", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = onlyAdminsCanSend, onCheckedChange = { onlyAdminsCanSend = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Only admins can add members", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = onlyAdminsCanAdd, onCheckedChange = { onlyAdminsCanAdd = it })
                }
                Text("Select Members (${selectedIds.size} selected)", style = MaterialTheme.typography.labelLarge)
                LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                    items(candidates, key = { it.userId }) { profile ->
                        val checked = profile.userId in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedIds = if (checked) selectedIds - profile.userId else selectedIds + profile.userId
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selectedIds = if (checked) selectedIds - profile.userId else selectedIds + profile.userId
                                }
                            )
                            PrivoraAvatar(name = profile.displayName, colorHex = profile.avatarColorHex, size = 34.dp)
                            Spacer(modifier = Modifier.size(10.dp))
                            Column {
                                Text(profile.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text("@${profile.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = candidates.filter { it.userId in selectedIds }
                    onCreate(title, description, chosen, disappearingSeconds, onlyAdminsCanSend, onlyAdminsCanAdd)
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_group_button")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun GroupInfoDialog(
    chat: ChatThread,
    currentUserId: String,
    profilesByUid: Map<String, PublicProfile>,
    allActiveProfiles: List<PublicProfile>,
    onDismiss: () -> Unit,
    onUpdatePermissions: (onlyAdminsCanSend: Boolean, onlyAdminsCanAdd: Boolean) -> Unit,
    onAddMember: (PublicProfile) -> Unit,
    onRemoveMember: (String) -> Unit,
    onToggleAdmin: (String) -> Unit
) {
    val isAdmin = currentUserId in chat.adminUids
    val canAdd = isAdmin || !chat.onlyAdminsCanAddMembers
    var showAddPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(chat.title.ifBlank { "Encrypted Group" }, fontWeight = FontWeight.Bold)
                Text(
                    text = "Key Epoch v${chat.keyVersion} • Disappearing: ${formatDisappearingLabel(chat.disappearingSeconds)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (chat.description.isNotBlank()) {
                    Text(chat.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                if (isAdmin) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Only admins send", style = MaterialTheme.typography.bodySmall)
                                Switch(
                                    checked = chat.onlyAdminsCanSend,
                                    onCheckedChange = { onUpdatePermissions(it, chat.onlyAdminsCanAddMembers) }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Only admins add", style = MaterialTheme.typography.bodySmall)
                                Switch(
                                    checked = chat.onlyAdminsCanAddMembers,
                                    onCheckedChange = { onUpdatePermissions(chat.onlyAdminsCanSend, it) }
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Members (${chat.memberUids.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (canAdd) {
                        TextButton(onClick = { showAddPicker = !showAddPicker }) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text(if (showAddPicker) "Done" else "Add")
                        }
                    }
                }

                if (showAddPicker) {
                    val nonMembers = allActiveProfiles.filter { it.userId !in chat.memberUids }
                    LazyColumn(modifier = Modifier.heightIn(max = 130.dp)) {
                        items(nonMembers, key = { it.userId }) { candidate ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onAddMember(candidate) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PrivoraAvatar(name = candidate.displayName, colorHex = candidate.avatarColorHex, size = 32.dp)
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("${candidate.displayName} (@${candidate.username})", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    HorizontalDivider()
                }

                LazyColumn(modifier = Modifier.heightIn(max = 210.dp)) {
                    items(chat.memberUids, key = { it }) { memberUid ->
                        val profile = profilesByUid[memberUid]
                        val memberIsAdmin = memberUid in chat.adminUids
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PrivoraAvatar(
                                name = profile?.displayName ?: memberUid.take(4),
                                colorHex = profile?.avatarColorHex ?: "#1E88E5",
                                size = 36.dp
                            )
                            Spacer(modifier = Modifier.size(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile?.displayName ?: memberUid.take(10),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = if (memberIsAdmin) "Admin" else "Member",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (memberIsAdmin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isAdmin && memberUid != currentUserId) {
                                IconButton(onClick = { onToggleAdmin(memberUid) }) {
                                    Icon(
                                        Icons.Filled.AdminPanelSettings,
                                        contentDescription = "Toggle Admin",
                                        tint = if (memberIsAdmin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onRemoveMember(memberUid) }) {
                                    Icon(
                                        Icons.Filled.PersonRemove,
                                        contentDescription = "Remove & Rotate Group Key",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "Removing a member rotates the AES-256-GCM group key immediately.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
