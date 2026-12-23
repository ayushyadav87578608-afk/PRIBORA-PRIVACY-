package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.model.UiState
import com.example.data.preferences.SecurityPreferences
import com.example.data.remote.AuthRepository
import com.example.data.remote.authStateFlow
import com.example.notifications.PrivoraNotificationHelper
import com.example.ui.screens.AppLockScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ProfileSetupScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.PrivoraTheme
import com.example.ui.theme.ThemePreference
import com.example.ui.viewmodel.PrivoraMainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PrivoraNotificationHelper.ensureChannels(this)

        setContent {
            val context = applicationContext
            val scope = rememberCoroutineScope()
            val prefs = remember { SecurityPreferences(context) }
            val db = remember {
                FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
            }
            val credentialManager = remember { CredentialManager.create(this) }

            val themePreference by prefs.themePreference.collectAsStateWithLifecycle(ThemePreference.SYSTEM)
            val appLockEnabled by prefs.appLockEnabled.collectAsStateWithLifecycle(false)
            val biometricEnabled by prefs.biometricEnabled.collectAsStateWithLifecycle(false)
            val hidePreviews by prefs.hideNotificationPreviews.collectAsStateWithLifecycle(false)
            val currentUser by Firebase.auth.authStateFlow().collectAsStateWithLifecycle(Firebase.auth.currentUser)

            var showSplash by remember { mutableStateOf(true) }
            var isLocked by remember { mutableStateOf(false) }
            var currentDeviceId by remember { mutableStateOf("") }

            LaunchedEffect(Unit) {
                currentDeviceId = prefs.getOrCreateDeviceId()
            }

            // Lock on resume if PIN/biometric app lock is configured
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner, appLockEnabled, currentUser?.uid) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP && appLockEnabled && currentUser != null) {
                        isLocked = true
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            PrivoraTheme(themePreference = themePreference) {
                when {
                    showSplash -> {
                        SplashScreen(
                            onFinished = {
                                showSplash = false
                                if (appLockEnabled && currentUser != null) {
                                    isLocked = true
                                }
                            }
                        )
                    }

                    currentUser == null -> {
                        AuthScreen(onAuthSuccess = {})
                    }

                    isLocked && appLockEnabled -> {
                        AppLockScreen(
                            biometricEnabled = biometricEnabled,
                            onVerifyPin = { pin -> prefs.verifyPin(pin) },
                            onUnlocked = { isLocked = false }
                        )
                    }

                    else -> {
                        val user = currentUser!!
                        key(user.uid) {
                            val mainVm: PrivoraMainViewModel = viewModel(
                                key = "privora_${user.uid}",
                                factory = viewModelFactory {
                                    initializer {
                                        PrivoraMainViewModel(
                                            currentUserId = user.uid,
                                            db = db,
                                            prefs = prefs,
                                            appContext = context
                                        )
                                    }
                                }
                            )

                            val myProfileState by mainVm.myProfileState.collectAsStateWithLifecycle()

                            // Update online presence and sync FCM token while signed in
                            DisposableEffect(lifecycleOwner, myProfileState) {
                                val profile = (myProfileState as? UiState.Success)?.data
                                val observer = LifecycleEventObserver { _, event ->
                                    if (profile == null) return@LifecycleEventObserver
                                    when (event) {
                                        Lifecycle.Event.ON_START -> scope.launch {
                                            mainVm.userRepo.setOnlinePresence(
                                                isOnline = true,
                                                showOnlineStatus = profile.showOnlineStatus
                                            )
                                        }
                                        Lifecycle.Event.ON_STOP -> scope.launch {
                                            mainVm.userRepo.setOnlinePresence(
                                                isOnline = false,
                                                showOnlineStatus = profile.showOnlineStatus
                                            )
                                        }
                                        else -> {}
                                    }
                                }
                                lifecycleOwner.lifecycle.addObserver(observer)
                                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                            }

                            LaunchedEffect(user.uid, myProfileState) {
                                if ((myProfileState as? UiState.Success)?.data != null) {
                                    runCatching {
                                        val token = FirebaseMessaging.getInstance().token.await()
                                        if (token.isNotBlank()) {
                                            db.collection("users").document(user.uid)
                                                .update(
                                                    mapOf(
                                                        "fcmToken" to token,
                                                        "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                                                    )
                                                )
                                                .await()
                                        }
                                    }
                                }
                            }

                            when (val state = myProfileState) {
                                is UiState.Loading -> {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator()
                                    }
                                }
                                is UiState.Error -> {
                                    ProfileSetupScreen(
                                        onSaveProfile = { username, displayName, bio, color, cb ->
                                            mainVm.saveProfile(username, displayName, bio, color, cb)
                                        },
                                        onSignOut = {
                                            AuthRepository.signOut(credentialManager, scope)
                                        }
                                    )
                                }
                                is UiState.Success -> {
                                    if (state.data == null) {
                                        ProfileSetupScreen(
                                            onSaveProfile = { username, displayName, bio, color, cb ->
                                                mainVm.saveProfile(username, displayName, bio, color, cb)
                                            },
                                            onSignOut = {
                                                AuthRepository.signOut(credentialManager, scope)
                                            }
                                        )
                                    } else {
                                        HomeScreen(
                                            mainViewModel = mainVm,
                                            themePreference = themePreference,
                                            appLockEnabled = appLockEnabled,
                                            biometricEnabled = biometricEnabled,
                                            hideNotificationPreviews = hidePreviews,
                                            currentDeviceId = currentDeviceId,
                                            onChangeTheme = { mode ->
                                                scope.launch { prefs.setThemePreference(mode) }
                                            },
                                            onConfigureAppLock = { pin, enableBio ->
                                                scope.launch { prefs.configurePinLock(pin, enableBio) }
                                            },
                                            onToggleBiometric = { enabled ->
                                                scope.launch { prefs.setBiometricEnabled(enabled) }
                                            },
                                            onDisableAppLock = {
                                                scope.launch { prefs.disableAppLock() }
                                            },
                                            onSignOut = { wipeKeys ->
                                                AuthRepository.signOut(
                                                    credentialManager = credentialManager,
                                                    scope = scope,
                                                    onBeforeSignOut = { mainVm.prepareSignOut(wipeKeys) },
                                                    onSignOutComplete = { isLocked = false }
                                                )
                                            }
                                        )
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
