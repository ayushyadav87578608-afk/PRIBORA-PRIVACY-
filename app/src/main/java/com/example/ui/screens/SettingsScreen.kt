package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.BlockedUser
import com.example.data.model.DeviceSession
import com.example.data.model.PrivateUser
import com.example.data.model.PublicProfile
import com.example.security.AppLockHelper
import com.example.ui.components.E2eeShieldPill
import com.example.ui.components.PrivoraAvatar
import com.example.ui.components.formatChatTime
import com.example.ui.components.formatDisappearingLabel
import com.example.ui.theme.ThemePreference

private val DEFAULT_TIMER_OPTIONS = listOf(0L, 300L, 3600L, 86400L, 604800L)

@Composable
fun SettingsTab(
    profile: PublicProfile?,
    privateUser: PrivateUser?,
    profilesByUid: Map<String, PublicProfile>,
    themePreference: ThemePreference,
    appLockEnabled: Boolean,
    biometricEnabled: Boolean,
    hideNotificationPreviews: Boolean,
    blockedUsers: List<BlockedUser>,
    devices: List<DeviceSession>,
    currentDeviceId: String,
    onChangeTheme: (ThemePreference) -> Unit,
    onEditProfile: (username: String, displayName: String, bio: String, colorHex: String, onDone: (Result<Unit>) -> Unit) -> Unit,
    onUpdatePrivacy: (showOnline: Boolean, showLastSeen: Boolean, hidePreviews: Boolean, disappearingDefaultSec: Long) -> Unit,
    onConfigureAppLock: (pin: String, enableBiometric: Boolean) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onDisableAppLock: () -> Unit,
    onUnblockUser: (String) -> Unit,
    onRevokeDevice: (String) -> Unit,
    onSignOut: (wipeLocalKeys: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val biometricHardwareReady = remember(context) { AppLockHelper.isBiometricAvailable(context) }

    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showPinSetupDialog by remember { mutableStateOf(false) }
    var showSafetyKeyDialog by remember { mutableStateOf(false) }
    var showBlockedDialog by remember { mutableStateOf(false) }
    var showDevicesDialog by remember { mutableStateOf(false) }
    var showDisappearingDefaultDialog by remember { mutableStateOf(false) }
    var showSetupGuideDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }

    val showOnline = profile?.showOnlineStatus ?: true
    val showLastSeen = profile?.showLastSeen ?: true
    val defaultDisappearing = privateUser?.disappearingDefaultSeconds ?: 0L

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // Profile Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PrivoraAvatar(
                        name = profile?.displayName ?: "Privora",
                        colorHex = profile?.avatarColorHex ?: "#1E88E5",
                        size = 64.dp,
                        isOnline = showOnline
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile?.displayName ?: "Setting up...",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "@${profile?.username ?: "username"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (!profile?.bio.isNullOrBlank()) {
                            Text(
                                text = profile?.bio.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        E2eeShieldPill("X25519 + Ed25519 Active")
                    }
                    OutlinedButton(
                        onClick = { showEditProfileDialog = true },
                        modifier = Modifier.testTag("settings_edit_profile_button")
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Edit")
                    }
                }
            }
        }

        // Appearance Section
        item {
            SectionLabel("Appearance")
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("App Theme", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemePreference.entries.forEach { mode ->
                            FilterChip(
                                selected = themePreference == mode,
                                onClick = { onChangeTheme(mode) },
                                label = {
                                    Text(
                                        when (mode) {
                                            ThemePreference.SYSTEM -> "System"
                                            ThemePreference.LIGHT -> "Light"
                                            ThemePreference.DARK -> "Dark"
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        // Privacy & Security Controls
        item {
            SectionLabel("Privacy & E2EE Security")
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column {
                    SettingsSwitchRow(
                        icon = Icons.Filled.Visibility,
                        title = "Show Online Status",
                        subtitle = "Allow contacts to see when PRIVORA is open",
                        checked = showOnline,
                        testTag = "privacy_online_switch",
                        onCheckedChange = {
                            onUpdatePrivacy(it, showLastSeen, hideNotificationPreviews, defaultDisappearing)
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsSwitchRow(
                        icon = Icons.Filled.Timer,
                        title = "Show Last Seen Timestamp",
                        subtitle = "Share approximate last activity time",
                        checked = showLastSeen,
                        testTag = "privacy_last_seen_switch",
                        onCheckedChange = {
                            onUpdatePrivacy(showOnline, it, hideNotificationPreviews, defaultDisappearing)
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsSwitchRow(
                        icon = Icons.Filled.NotificationsOff,
                        title = "Hide Notification Previews",
                        subtitle = "Mask sender name and message text on lock screen",
                        checked = hideNotificationPreviews,
                        testTag = "privacy_hide_previews_switch",
                        onCheckedChange = {
                            onUpdatePrivacy(showOnline, showLastSeen, it, defaultDisappearing)
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsActionRow(
                        icon = Icons.Filled.Timer,
                        title = "Default Disappearing Timer",
                        subtitle = "Currently: ${formatDisappearingLabel(defaultDisappearing)}",
                        testTag = "settings_disappearing_default_row",
                        onClick = { showDisappearingDefaultDialog = true }
                    )
                }
            }
        }

        // App Lock & Key Management
        item {
            SectionLabel("App Lock & Key Management")
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column {
                    SettingsSwitchRow(
                        icon = Icons.Filled.Lock,
                        title = "PIN App Lock",
                        subtitle = if (appLockEnabled) "6-digit PBKDF2-SHA256 lock active" else "Require 6-digit PIN on launch & resume",
                        checked = appLockEnabled,
                        testTag = "settings_app_lock_switch",
                        onCheckedChange = { wantEnable ->
                            if (wantEnable) {
                                showPinSetupDialog = true
                            } else {
                                onDisableAppLock()
                            }
                        }
                    )
                    if (appLockEnabled && biometricHardwareReady) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SettingsSwitchRow(
                            icon = Icons.Filled.Fingerprint,
                            title = "Fingerprint / Biometric Unlock",
                            subtitle = "Use device biometrics alongside PIN",
                            checked = biometricEnabled,
                            testTag = "settings_biometric_switch",
                            onCheckedChange = onToggleBiometric
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsActionRow(
                        icon = Icons.Filled.Key,
                        title = "My E2EE Identity Key Fingerprint",
                        subtitle = profile?.safetyKeyFingerprint?.take(23)?.plus("...") ?: "Not generated",
                        testTag = "settings_key_fingerprint_row",
                        onClick = { showSafetyKeyDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsActionRow(
                        icon = Icons.Filled.Devices,
                        title = "Linked Devices",
                        subtitle = "${devices.count { !it.revoked }} active device session(s)",
                        testTag = "settings_devices_row",
                        onClick = { showDevicesDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsActionRow(
                        icon = Icons.Filled.Block,
                        title = "Blocked Users",
                        subtitle = "${blockedUsers.size} blocked contact(s)",
                        testTag = "settings_blocked_row",
                        onClick = { showBlockedDialog = true }
                    )
                }
            }
        }

        // Setup & Account Session
        item {
            SectionLabel("Session & Setup")
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column {
                    SettingsActionRow(
                        icon = Icons.Filled.Info,
                        title = "Backend & Protocol Setup Guide",
                        subtitle = "Phone OTP, FCM push triggers & security overview",
                        testTag = "settings_setup_guide_row",
                        onClick = { showSetupGuideDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showLogoutDialog = true }
                            .padding(16.dp)
                            .testTag("settings_logout_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = "Secure Logout",
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Secure Logout",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "End session with optional local key wipe",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    // Edit Profile Dialog
    if (showEditProfileDialog && profile != null) {
        var editDisplayName by remember { mutableStateOf(profile.displayName) }
        var editUsername by remember { mutableStateOf(profile.username) }
        var editBio by remember { mutableStateOf(profile.bio) }
        var saving by remember { mutableStateOf(false) }
        var err by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { if (!saving) showEditProfileDialog = false },
            title = { Text("Edit Profile", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editDisplayName,
                        onValueChange = { editDisplayName = it.take(48) },
                        label = { Text("Display Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editUsername,
                        onValueChange = { editUsername = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' }.take(24) },
                        label = { Text("Username") },
                        prefix = { Text("@") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editBio,
                        onValueChange = { editBio = it.take(160) },
                        label = { Text("Bio") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (err != null) {
                        Text(err.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !saving && editUsername.length >= 3 && editDisplayName.isNotBlank(),
                    onClick = {
                        saving = true
                        err = null
                        onEditProfile(editUsername, editDisplayName, editBio, profile.avatarColorHex) { res ->
                            saving = false
                            res.onSuccess { showEditProfileDialog = false }
                                .onFailure { err = it.message }
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { showEditProfileDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Configure PIN App Lock Dialog
    if (showPinSetupDialog) {
        var pin1 by remember { mutableStateOf("") }
        var pin2 by remember { mutableStateOf("") }
        var useBio by remember { mutableStateOf(biometricHardwareReady) }
        var pinErr by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showPinSetupDialog = false },
            title = { Text("Configure 6-Digit App Lock", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pin1,
                        onValueChange = { pin1 = it.filter(Char::isDigit).take(6) },
                        label = { Text("Enter 6-digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("setup_pin_input")
                    )
                    OutlinedTextField(
                        value = pin2,
                        onValueChange = { pin2 = it.filter(Char::isDigit).take(6) },
                        label = { Text("Confirm 6-digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("confirm_pin_input")
                    )
                    if (biometricHardwareReady) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Enable Fingerprint Unlock", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = useBio, onCheckedChange = { useBio = it })
                        }
                    }
                    if (pinErr != null) {
                        Text(pinErr.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when {
                            pin1.length != 6 -> pinErr = "PIN must be 6 digits"
                            pin1 != pin2 -> pinErr = "PINs do not match"
                            else -> {
                                onConfigureAppLock(pin1, useBio)
                                showPinSetupDialog = false
                            }
                        }
                    },
                    modifier = Modifier.testTag("save_pin_button")
                ) { Text("Enable Lock") }
            },
            dismissButton = {
                TextButton(onClick = { showPinSetupDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Safety Key Fingerprint Dialog
    if (showSafetyKeyDialog) {
        AlertDialog(
            onDismissRequest = { showSafetyKeyDialog = false },
            title = { Text("Your Identity Keys", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Private keys are wrapped by Android Keystore AES-GCM hardware-backed keys and never leave this device.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(
                            text = "Fingerprint:\n${profile?.safetyKeyFingerprint.orEmpty()}\n\nX25519 Public:\n${profile?.identityPublicKeyB64.orEmpty()}",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSafetyKeyDialog = false }) { Text("Close") } }
        )
    }

    // Disappearing Default Timer Dialog
    if (showDisappearingDefaultDialog) {
        AlertDialog(
            onDismissRequest = { showDisappearingDefaultDialog = false },
            title = { Text("Default Disappearing Timer") },
            text = {
                Column {
                    DEFAULT_TIMER_OPTIONS.forEach { sec ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdatePrivacy(showOnline, showLastSeen, hideNotificationPreviews, sec)
                                    showDisappearingDefaultDialog = false
                                }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (sec == 0L) "Off (Persistent)" else "After ${formatDisappearingLabel(sec)}")
                            if (defaultDisappearing == sec) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDisappearingDefaultDialog = false }) { Text("Done") } }
        )
    }

    // Linked Devices Dialog
    if (showDevicesDialog) {
        AlertDialog(
            onDismissRequest = { showDevicesDialog = false },
            title = { Text("Linked Devices", fontWeight = FontWeight.Bold) },
            text = {
                if (devices.isEmpty()) {
                    Text("No active devices recorded.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(devices, key = { it.id }) { dev ->
                            val isThisDevice = dev.id == currentDeviceId
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = dev.deviceName + if (isThisDevice) " (This Device)" else "",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${dev.platform} • ${if (dev.revoked) "Revoked" else "Active"} • ${formatChatTime(dev.lastActiveAt)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!dev.revoked && !isThisDevice) {
                                        TextButton(onClick = { onRevokeDevice(dev.id) }) {
                                            Text("Revoke", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDevicesDialog = false }) { Text("Close") } }
        )
    }

    // Blocked Users Dialog
    if (showBlockedDialog) {
        AlertDialog(
            onDismissRequest = { showBlockedDialog = false },
            title = { Text("Blocked Users", fontWeight = FontWeight.Bold) },
            text = {
                if (blockedUsers.isEmpty()) {
                    Text("You have not blocked any users.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(blockedUsers, key = { it.blockedUserId }) { blocked ->
                            val p = profilesByUid[blocked.blockedUserId]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(p?.displayName ?: blocked.blockedUserId.take(10), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    p?.username?.let { Text("@$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                                TextButton(onClick = { onUnblockUser(blocked.blockedUserId) }) {
                                    Text("Unblock")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBlockedDialog = false }) { Text("Close") } }
        )
    }

    // Setup Guide Dialog
    if (showSetupGuideDialog) {
        AlertDialog(
            onDismissRequest = { showSetupGuideDialog = false },
            title = { Text("PRIVORA Architecture & Setup", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("• Cryptography: Google Tink X25519 ECDH + HKDF-SHA256 + AES-256-GCM + Ed25519 signatures, wrapped by Android Keystore.", style = MaterialTheme.typography.bodySmall)
                    Text("• Zero-Knowledge Server: Messages, group keys, media, and WebRTC SDP offers/answers are stored exclusively as ciphertext. Admins cannot read private chats.", style = MaterialTheme.typography.bodySmall)
                    Text("• Phone OTP & Push: Enable the Phone sign-in provider in Firebase Authentication Console for SMS login. FCM device tokens sync automatically to your private profile.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { showSetupGuideDialog = false }) { Text("OK") } }
        )
    }

    // Secure Logout Dialog
    if (showLogoutDialog) {
        var wipeKeys by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Secure Logout", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Sign out of your PRIVORA session cleanly.")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { wipeKeys = !wipeKeys },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = wipeKeys, onCheckedChange = { wipeKeys = it })
                        Column {
                            Text("Wipe local identity keys on this device", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Destructive: previous encrypted messages will no longer decrypt on this device.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showLogoutDialog = false
                        onSignOut(wipeKeys)
                    },
                    modifier = Modifier.testTag("confirm_logout_button")
                ) {
                    Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sign Out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(horizontal = 4.dp)
    ) {
        Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
