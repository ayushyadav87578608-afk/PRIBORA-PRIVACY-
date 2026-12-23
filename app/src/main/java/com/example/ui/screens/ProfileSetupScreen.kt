package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.PrivoraAvatar
import com.example.ui.components.SecurityVerifiedBadge
import com.example.ui.components.parseColorOrDefault
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

private val AVATAR_PALETTE = listOf(
    "#1E88E5", "#00897B", "#3949AB", "#6D28D9", "#0284C7", "#D97706"
)

@Composable
fun ProfileSetupScreen(
    onSaveProfile: (
        username: String,
        displayName: String,
        bio: String,
        avatarColorHex: String,
        onResult: (Result<Unit>) -> Unit
    ) -> Unit,
    onSignOut: () -> Unit
) {
    val authUser = Firebase.auth.currentUser
    val suggestedName = authUser?.displayName?.takeIf { it.isNotBlank() } ?: "Privora User"
    val suggestedUsername = (authUser?.email?.substringBefore("@") ?: "privora_${authUser?.uid?.take(5) ?: "user"}")
        .lowercase()
        .replace(Regex("[^a-z0-9_]"), "_")
        .take(20)

    var displayName by remember { mutableStateOf(suggestedName) }
    var username by remember { mutableStateOf(suggestedUsername) }
    var bio by remember { mutableStateOf("Encrypted on PRIVORA") }
    var selectedColor by remember { mutableStateOf(AVATAR_PALETTE.first()) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 500.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Create Your Private Identity",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "Claim your unique @username and initialize your device's hardware-protected X25519 & Ed25519 encryption keys.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            PrivoraAvatar(
                name = displayName,
                colorHex = selectedColor,
                size = 84.dp,
                isOnline = true
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AVATAR_PALETTE.forEach { hex ->
                    val c = parseColorOrDefault(hex)
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(
                                width = if (selectedColor == hex) 3.dp else 0.dp,
                                color = if (selectedColor == hex) MaterialTheme.colorScheme.onBackground else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { selectedColor = hex }
                            .semantics { contentDescription = "Select avatar color $hex" },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selectedColor == hex) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it.take(48) },
                        label = { Text("Display Name") },
                        leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_display_name_input")
                    )

                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(24) },
                        label = { Text("Unique Username") },
                        prefix = { Text("@") },
                        leadingIcon = { Icon(Icons.Filled.AlternateEmail, contentDescription = null) },
                        supportingText = { Text("3-24 lowercase letters, numbers, or underscore") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_username_input")
                    )

                    OutlinedTextField(
                        value = bio,
                        onValueChange = { bio = it.take(160) },
                        label = { Text("Bio (Public)") },
                        maxLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_bio_input")
                    )

                    SecurityVerifiedBadge(
                        text = "Your private keys never leave this device. Only public keys are published to your directory profile."
                    )

                    if (errorMsg != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = errorMsg.orEmpty(),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            errorMsg = null
                            isSaving = true
                            onSaveProfile(username, displayName, bio, selectedColor) { result ->
                                isSaving = false
                                result.onFailure { errorMsg = it.message ?: "Failed to create profile" }
                            }
                        },
                        enabled = !isSaving && username.length >= 3 && displayName.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("complete_profile_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Generate Keys & Enter PRIVORA")
                        }
                    }
                }
            }

            androidx.compose.material3.TextButton(
                onClick = onSignOut,
                modifier = Modifier.testTag("profile_setup_sign_out")
            ) {
                Text("Use another account")
            }
        }
    }
}
