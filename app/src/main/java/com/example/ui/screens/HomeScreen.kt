package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.model.AccountStatus
import com.example.data.model.CallType
import com.example.data.model.PublicProfile
import com.example.data.model.UiState
import com.example.ui.components.E2eeShieldPill
import com.example.ui.theme.PrivoraVerifiedGreen
import com.example.ui.theme.ThemePreference
import com.example.ui.viewmodel.ChatSessionViewModel
import com.example.ui.viewmodel.PrivoraMainViewModel

private data class NavDestination(
    val title: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tag: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    mainViewModel: PrivoraMainViewModel,
    themePreference: ThemePreference,
    appLockEnabled: Boolean,
    biometricEnabled: Boolean,
    hideNotificationPreviews: Boolean,
    currentDeviceId: String,
    onChangeTheme: (ThemePreference) -> Unit,
    onConfigureAppLock: (String, Boolean) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onDisableAppLock: () -> Unit,
    onSignOut: (wipeLocalKeys: Boolean) -> Unit
) {
    val context = LocalContext.current
    val myProfileState by mainViewModel.myProfileState.collectAsStateWithLifecycle()
    val myPrivateUser by mainViewModel.myPrivateUser.collectAsStateWithLifecycle()
    val activeProfiles by mainViewModel.activeProfiles.collectAsStateWithLifecycle()
    val profilesByUid by mainViewModel.profilesByUid.collectAsStateWithLifecycle()
    val chatsState by mainViewModel.chatsState.collectAsStateWithLifecycle()
    val previews by mainViewModel.decryptedChatPreviews.collectAsStateWithLifecycle()
    val blockedUsers by mainViewModel.blockedUsers.collectAsStateWithLifecycle()
    val devices by mainViewModel.devices.collectAsStateWithLifecycle()
    val callHistory by mainViewModel.callHistory.collectAsStateWithLifecycle()
    val isAdmin by mainViewModel.isAdmin.collectAsStateWithLifecycle()
    val incomingCall by mainViewModel.incomingCall.collectAsStateWithLifecycle()
    val activeCall by mainViewModel.activeCall.collectAsStateWithLifecycle()
    val statusBanner by mainViewModel.statusBanner.collectAsStateWithLifecycle()

    val adminUsers by mainViewModel.adminUsers.collectAsStateWithLifecycle()
    val adminProfiles by mainViewModel.adminProfiles.collectAsStateWithLifecycle()
    val adminGroups by mainViewModel.adminGroups.collectAsStateWithLifecycle()
    val adminReports by mainViewModel.adminReports.collectAsStateWithLifecycle()

    val myProfile = (myProfileState as? UiState.Success)?.data
    val blockedUids = remember(blockedUsers) { blockedUsers.map { it.blockedUserId }.toSet() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedChatId by remember { mutableStateOf<String?>(null) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }

    // Pending call permissions
    var pendingCallRequest by remember { mutableStateOf<Pair<PublicProfile, CallType>?>(null) }

    val callPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val pending = pendingCallRequest
        pendingCallRequest = null
        if (pending != null) {
            val micOk = results[Manifest.permission.RECORD_AUDIO] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val camOk = pending.second == CallType.VOICE ||
                results[Manifest.permission.CAMERA] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            if (micOk && camOk) {
                mainViewModel.startOutgoingCall(pending.first, pending.second)
            }
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun launchCallWithPermissions(peer: PublicProfile, type: CallType) {
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (type == CallType.VIDEO) needed.add(Manifest.permission.CAMERA)
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            mainViewModel.startOutgoingCall(peer, type)
        } else {
            pendingCallRequest = peer to type
            callPermLauncher.launch(missing.toTypedArray())
        }
    }

    // Account suspended / banned guard
    if (myProfile != null && myProfile.safeAccountStatus() != AccountStatus.ACTIVE) {
        Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(56.dp))
                Text("Account ${myProfile.accountStatus}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("This account has been restricted by platform moderation.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.material3.Button(onClick = { onSignOut(false) }) {
                    Text("Sign Out")
                }
            }
        }
        return
    }

    val destinations = remember(isAdmin) {
        buildList {
            add(NavDestination("Chats", Icons.Filled.Chat, "nav_chats"))
            add(NavDestination("Calls", Icons.Filled.Call, "nav_calls"))
            add(NavDestination("Contacts", Icons.Filled.Contacts, "nav_contacts"))
            add(NavDestination("Settings", Icons.Filled.Settings, "nav_settings"))
            if (isAdmin) {
                add(NavDestination("Admin", Icons.Filled.AdminPanelSettings, "nav_admin"))
            }
        }
    }

    if (selectedTab >= destinations.size) selectedTab = 0

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedLayout = maxWidth >= 720.dp

        if (!isExpandedLayout && selectedChatId != null) {
            val chatId = selectedChatId!!
            val sessionVm: ChatSessionViewModel = viewModel(
                key = "chat_$chatId",
                factory = viewModelFactory {
                    initializer {
                        ChatSessionViewModel(
                            chatId = chatId,
                            currentUserId = mainViewModel.currentUserId,
                            db = mainViewModel.db,
                            prefs = mainViewModel.prefs,
                            appContext = context.applicationContext
                        )
                    }
                }
            )
            val allChats = (chatsState as? UiState.Success)?.data.orEmpty()
            ChatDetailScreen(
                viewModel = sessionVm,
                profilesByUid = profilesByUid,
                allActiveProfiles = activeProfiles,
                allChats = allChats,
                showBackButton = true,
                onBack = { selectedChatId = null },
                onStartCall = ::launchCallWithPermissions,
                onBlockUser = { mainViewModel.blockUser(it) },
                onSubmitReport = { tId, type, reason, details ->
                    mainViewModel.submitReport(tId, type, reason, details)
                }
            )
        } else {
            if (!isExpandedLayout && selectedTab != 0) {
                BackHandler { selectedTab = 0 }
            }

            Row(modifier = Modifier.fillMaxSize()) {
                if (isExpandedLayout) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Spacer(modifier = Modifier.size(12.dp))
                        destinations.forEachIndexed { idx, dest ->
                            NavigationRailItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                icon = { Icon(dest.icon, contentDescription = dest.title) },
                                label = { Text(dest.title) },
                                modifier = Modifier.testTag(dest.tag)
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }

                Scaffold(
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "PRIVORA",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    E2eeShieldPill("E2EE")
                                }
                            }
                        )
                    },
                    bottomBar = {
                        if (!isExpandedLayout) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                            ) {
                                destinations.forEachIndexed { idx, dest ->
                                    NavigationBarItem(
                                        selected = selectedTab == idx,
                                        onClick = { selectedTab = idx },
                                        icon = { Icon(dest.icon, contentDescription = dest.title) },
                                        label = { Text(dest.title) },
                                        modifier = Modifier.testTag(dest.tag)
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (statusBanner != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = statusBanner.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { mainViewModel.clearBanner() }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Dismiss")
                                    }
                                }
                            }
                        }

                        when (selectedTab) {
                            0 -> {
                                if (isExpandedLayout) {
                                    Row(modifier = Modifier.fillMaxSize()) {
                                        ChatsListTab(
                                            currentUserId = mainViewModel.currentUserId,
                                            chatsState = chatsState,
                                            profilesByUid = profilesByUid,
                                            previews = previews,
                                            blockedUids = blockedUids,
                                            selectedChatId = selectedChatId,
                                            onOpenChat = { selectedChatId = it },
                                            onTogglePin = { mainViewModel.togglePinChat(it) },
                                            onToggleArchive = { mainViewModel.toggleArchiveChat(it) },
                                            onNewChatClick = { selectedTab = 2 },
                                            onCreateGroupClick = { showCreateGroupDialog = true },
                                            modifier = Modifier.width(360.dp).fillMaxHeight()
                                        )
                                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                            val chatId = selectedChatId
                                            if (chatId == null) {
                                                Column(
                                                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(Icons.Filled.Lock, contentDescription = null, tint = PrivoraVerifiedGreen, modifier = Modifier.size(48.dp))
                                                    Text("Select an encrypted conversation", style = MaterialTheme.typography.titleMedium)
                                                }
                                            } else {
                                                val sessionVm: ChatSessionViewModel = viewModel(
                                                    key = "chat_$chatId",
                                                    factory = viewModelFactory {
                                                        initializer {
                                                            ChatSessionViewModel(
                                                                chatId = chatId,
                                                                currentUserId = mainViewModel.currentUserId,
                                                                db = mainViewModel.db,
                                                                prefs = mainViewModel.prefs,
                                                                appContext = context.applicationContext
                                                            )
                                                        }
                                                    }
                                                )
                                                val allChats = (chatsState as? UiState.Success)?.data.orEmpty()
                                                ChatDetailScreen(
                                                    viewModel = sessionVm,
                                                    profilesByUid = profilesByUid,
                                                    allActiveProfiles = activeProfiles,
                                                    allChats = allChats,
                                                    showBackButton = false,
                                                    onBack = { selectedChatId = null },
                                                    onStartCall = ::launchCallWithPermissions,
                                                    onBlockUser = { mainViewModel.blockUser(it) },
                                                    onSubmitReport = { tId, type, reason, details ->
                                                        mainViewModel.submitReport(tId, type, reason, details)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    ChatsListTab(
                                        currentUserId = mainViewModel.currentUserId,
                                        chatsState = chatsState,
                                        profilesByUid = profilesByUid,
                                        previews = previews,
                                        blockedUids = blockedUids,
                                        selectedChatId = selectedChatId,
                                        onOpenChat = { selectedChatId = it },
                                        onTogglePin = { mainViewModel.togglePinChat(it) },
                                        onToggleArchive = { mainViewModel.toggleArchiveChat(it) },
                                        onNewChatClick = { selectedTab = 2 },
                                        onCreateGroupClick = { showCreateGroupDialog = true }
                                    )
                                }
                            }

                            1 -> CallHistoryTab(
                                currentUserId = mainViewModel.currentUserId,
                                calls = callHistory,
                                profilesByUid = profilesByUid,
                                onCallBack = ::launchCallWithPermissions
                            )

                            2 -> ContactsTab(
                                currentUserId = mainViewModel.currentUserId,
                                profiles = activeProfiles,
                                blockedUids = blockedUids,
                                onStartChat = { peer ->
                                    mainViewModel.openDirectChat(peer.userId) { chatId ->
                                        selectedChatId = chatId
                                        selectedTab = 0
                                    }
                                },
                                onStartCall = ::launchCallWithPermissions,
                                onCreateGroupClick = { showCreateGroupDialog = true }
                            )

                            3 -> SettingsTab(
                                profile = myProfile,
                                privateUser = myPrivateUser,
                                profilesByUid = profilesByUid,
                                themePreference = themePreference,
                                appLockEnabled = appLockEnabled,
                                biometricEnabled = biometricEnabled,
                                hideNotificationPreviews = hideNotificationPreviews,
                                blockedUsers = blockedUsers,
                                devices = devices,
                                currentDeviceId = currentDeviceId,
                                onChangeTheme = onChangeTheme,
                                onEditProfile = { username, displayName, bio, color, cb ->
                                    mainViewModel.saveProfile(username, displayName, bio, color, cb)
                                },
                                onUpdatePrivacy = { online, lastSeen, hidePrev, timer ->
                                    mainViewModel.updatePrivacy(online, lastSeen, hidePrev, timer)
                                },
                                onConfigureAppLock = onConfigureAppLock,
                                onToggleBiometric = onToggleBiometric,
                                onDisableAppLock = onDisableAppLock,
                                onUnblockUser = { mainViewModel.unblockUser(it) },
                                onRevokeDevice = { mainViewModel.revokeDevice(it) },
                                onSignOut = onSignOut
                            )

                            4 -> if (isAdmin) {
                                AdminDashboardScreen(
                                    users = adminUsers,
                                    profiles = adminProfiles,
                                    groups = adminGroups,
                                    reports = adminReports,
                                    onModerateUser = { uid, st -> mainViewModel.moderateUser(uid, st) },
                                    onModerateGroup = { id, st -> mainViewModel.moderateGroup(id, st) },
                                    onResolveReport = { id, st, note -> mainViewModel.resolveReport(id, st, note) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateGroupDialog) {
        CreateGroupDialog(
            currentUserId = mainViewModel.currentUserId,
            availableProfiles = activeProfiles.filter { it.userId !in blockedUids },
            onDismiss = { showCreateGroupDialog = false },
            onCreate = { title, desc, members, timer, onlyAdminsSend, onlyAdminsAdd ->
                showCreateGroupDialog = false
                mainViewModel.createGroupChat(
                    title = title,
                    description = desc,
                    members = members,
                    disappearingSeconds = timer,
                    onlyAdminsCanSend = onlyAdminsSend,
                    onlyAdminsCanAddMembers = onlyAdminsAdd
                ) { createdChatId ->
                    selectedChatId = createdChatId
                    selectedTab = 0
                }
            }
        )
    }

    // Full-screen Incoming Call Overlay
    incomingCall?.let { call ->
        val callerProfile = profilesByUid[call.callerId]
        IncomingCallScreen(
            call = call,
            callerProfile = callerProfile,
            onAccept = {
                val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
                if (call.safeCallType() == CallType.VIDEO) needed.add(Manifest.permission.CAMERA)
                val missing = needed.filter {
                    ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isEmpty()) {
                    mainViewModel.acceptIncomingCall(call)
                } else {
                    callPermLauncher.launch(missing.toTypedArray())
                    mainViewModel.acceptIncomingCall(call)
                }
            },
            onDecline = { mainViewModel.declineIncomingCall(call) }
        )
    }

    // Full-screen Active Call Overlay
    activeCall?.let { callState ->
        ActiveCallScreen(
            state = callState,
            onAttachRenderers = { local, remote -> mainViewModel.attachCallRenderers(local, remote) },
            onToggleMute = { mainViewModel.toggleMute() },
            onToggleSpeaker = { mainViewModel.toggleSpeaker() },
            onToggleCamera = { mainViewModel.toggleCamera() },
            onSwitchCamera = { mainViewModel.switchCamera() },
            onEndCall = { mainViewModel.endActiveCall() }
        )
    }
}
