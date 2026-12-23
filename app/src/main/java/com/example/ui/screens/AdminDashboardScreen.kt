package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Report
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AccountStatus
import com.example.data.model.ChatStatus
import com.example.data.model.ChatThread
import com.example.data.model.ModerationReport
import com.example.data.model.PrivateUser
import com.example.data.model.PublicProfile
import com.example.data.model.ReportStatus
import com.example.ui.components.PrivoraAvatar
import com.example.ui.components.formatChatTime
import com.example.ui.theme.PrivoraDangerRed
import com.example.ui.theme.PrivoraVerifiedGreen
import com.example.ui.theme.PrivoraWarningAmber

@Composable
fun AdminDashboardScreen(
    users: List<PrivateUser>,
    profiles: List<PublicProfile>,
    groups: List<ChatThread>,
    reports: List<ModerationReport>,
    onModerateUser: (targetUid: String, status: AccountStatus) -> Unit,
    onModerateGroup: (chatId: String, status: ChatStatus) -> Unit,
    onResolveReport: (reportId: String, status: ReportStatus, note: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val profilesMap = remember(profiles) { profiles.associateBy { it.userId } }
    var selectedTab by remember { mutableIntStateOf(0) }
    var resolvingReport by remember { mutableStateOf<ModerationReport?>(null) }

    val activeCount = profiles.count { it.safeAccountStatus() == AccountStatus.ACTIVE }
    val suspendedOrBannedCount = profiles.count { it.safeAccountStatus() != AccountStatus.ACTIVE }
    val openReportsCount = reports.count { it.safeStatus() == ReportStatus.OPEN }

    Column(modifier = modifier.fillMaxSize()) {
        // Zero-Knowledge Admin Guarantee Banner
        Surface(
            color = PrivoraVerifiedGreen.copy(alpha = 0.12f),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = PrivoraVerifiedGreen)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Zero-Knowledge Moderation Mode",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = PrivoraVerifiedGreen
                    )
                    Text(
                        "Firestore security rules strictly deny admin read access to E2EE messages, media blobs, and group key envelopes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Live KPI Strip
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                AdminStatCard(
                    icon = Icons.Filled.People,
                    label = "Total Users",
                    value = maxOf(users.size, profiles.size).toString(),
                    accent = MaterialTheme.colorScheme.primary
                )
            }
            item {
                AdminStatCard(
                    icon = Icons.Filled.CheckCircle,
                    label = "Active",
                    value = activeCount.toString(),
                    accent = PrivoraVerifiedGreen
                )
            }
            item {
                AdminStatCard(
                    icon = Icons.Filled.Block,
                    label = "Moderated",
                    value = suspendedOrBannedCount.toString(),
                    accent = PrivoraDangerRed
                )
            }
            item {
                AdminStatCard(
                    icon = Icons.Filled.Group,
                    label = "Groups",
                    value = groups.size.toString(),
                    accent = MaterialTheme.colorScheme.secondary
                )
            }
            item {
                AdminStatCard(
                    icon = Icons.Filled.Report,
                    label = "Open Reports",
                    value = openReportsCount.toString(),
                    accent = PrivoraWarningAmber
                )
            }
        }

        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Users (${profiles.size})") },
                modifier = Modifier.testTag("admin_tab_users")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Reports ($openReportsCount)") },
                modifier = Modifier.testTag("admin_tab_reports")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Groups (${groups.size})") },
                modifier = Modifier.testTag("admin_tab_groups")
            )
        }

        when (selectedTab) {
            0 -> {
                val usersById = remember(users) { users.associateBy { it.userId } }
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(profiles, key = { it.userId }) { profile ->
                        val priv = usersById[profile.userId]
                        val status = profile.safeAccountStatus()
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    PrivoraAvatar(name = profile.displayName, colorHex = profile.avatarColorHex, size = 44.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${profile.displayName} (@${profile.username})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        val contactInfo = listOfNotNull(priv?.email?.takeIf { it.isNotBlank() }, priv?.phoneNumber?.takeIf { it.isNotBlank() })
                                            .joinToString(" • ").ifBlank { "UID: ${profile.userId.take(12)}" }
                                        Text(contactInfo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    StatusBadge(status.name)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (status != AccountStatus.ACTIVE) {
                                        OutlinedButton(onClick = { onModerateUser(profile.userId, AccountStatus.ACTIVE) }) {
                                            Text("Activate")
                                        }
                                    }
                                    if (status != AccountStatus.SUSPENDED) {
                                        OutlinedButton(onClick = { onModerateUser(profile.userId, AccountStatus.SUSPENDED) }) {
                                            Text("Suspend")
                                        }
                                    }
                                    if (status != AccountStatus.BANNED) {
                                        OutlinedButton(
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PrivoraDangerRed),
                                            onClick = { onModerateUser(profile.userId, AccountStatus.BANNED) }
                                        ) {
                                            Text("Ban")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                if (reports.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("No Abuse Reports", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(reports, key = { it.id }) { rep ->
                            val reporterName = profilesMap[rep.reporterId]?.username ?: rep.reporterId.take(8)
                            val targetName = profilesMap[rep.targetId]?.username ?: rep.targetId.take(10)
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("${rep.targetType}: @$targetName", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        StatusBadge(rep.status)
                                    }
                                    Text("Reason: ${rep.reason} • Reported by @$reporterName • ${formatChatTime(rep.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (rep.details.isNotBlank()) {
                                        Text(rep.details, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    if (!rep.adminNote.isNullOrBlank()) {
                                        Text("Admin Note: ${rep.adminNote}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { resolvingReport = rep },
                                            modifier = Modifier.testTag("review_report_${rep.id}")
                                        ) {
                                            Text("Resolve")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(groups, key = { it.id }) { group ->
                        val gStatus = group.safeStatus()
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(group.title.ifBlank { "Group ${group.id.take(6)}" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text("${group.memberUids.size} members • Key Epoch v${group.keyVersion} • E2EE", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    StatusBadge(gStatus.name)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (gStatus == ChatStatus.ACTIVE) {
                                        OutlinedButton(
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PrivoraDangerRed),
                                            onClick = { onModerateGroup(group.id, ChatStatus.DISABLED) }
                                        ) { Text("Disable Group") }
                                    } else {
                                        OutlinedButton(onClick = { onModerateGroup(group.id, ChatStatus.ACTIVE) }) {
                                            Text("Re-enable Group")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    resolvingReport?.let { rep ->
        var note by remember { mutableStateOf(rep.adminNote.orEmpty()) }
        var selectedStatus by remember { mutableStateOf(ReportStatus.REVIEWED) }
        AlertDialog(
            onDismissRequest = { resolvingReport = null },
            title = { Text("Resolve Abuse Report", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Target ID: ${rep.targetId} (${rep.reason})", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(ReportStatus.REVIEWED, ReportStatus.ACTION_TAKEN, ReportStatus.DISMISSED).forEach { st ->
                            OutlinedButton(
                                onClick = { selectedStatus = st },
                                colors = if (selectedStatus == st) {
                                    ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                                } else ButtonDefaults.outlinedButtonColors()
                            ) {
                                Text(st.name.replace("_", " "), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.take(500) },
                        label = { Text("Moderation Note") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onResolveReport(rep.id, selectedStatus, note)
                    resolvingReport = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { resolvingReport = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AdminStatCard(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            Column {
                Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun StatusBadge(status: String) {
    val color = when (status) {
        "ACTIVE", "ACTION_TAKEN" -> PrivoraVerifiedGreen
        "SUSPENDED", "OPEN", "REVIEWED" -> PrivoraWarningAmber
        "BANNED", "DISABLED" -> PrivoraDangerRed
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = status,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
