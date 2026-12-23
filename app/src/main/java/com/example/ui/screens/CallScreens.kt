package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.CallSession
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.PublicProfile
import com.example.ui.components.E2eeShieldPill
import com.example.ui.components.PrivoraAvatar
import com.example.ui.components.formatCallDuration
import com.example.ui.components.formatChatTime
import com.example.ui.theme.PrivoraDangerRed
import com.example.ui.theme.PrivoraNavyBg
import com.example.ui.theme.PrivoraNavySurfaceHigh
import com.example.ui.theme.PrivoraVerifiedGreen
import com.example.ui.viewmodel.ActiveCallUiState
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

@Composable
fun CallHistoryTab(
    currentUserId: String,
    calls: List<CallSession>,
    profilesByUid: Map<String, PublicProfile>,
    onCallBack: (PublicProfile, CallType) -> Unit,
    modifier: Modifier = Modifier
) {
    if (calls.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Call,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text("No Call History Yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "One-to-one WebRTC voice and video calls use encrypted SDP signaling.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(vertical = 8.dp),
        modifier = modifier.fillMaxSize()
    ) {
        items(calls, key = { it.id }) { call ->
            val isOutgoing = call.callerId == currentUserId
            val peerUid = if (isOutgoing) call.calleeId else call.callerId
            val peer = profilesByUid[peerUid]
            val peerName = peer?.displayName ?: peerUid.take(8)
            val status = call.safeStatus()
            val isMissedOrDeclined = status == CallStatus.MISSED || status == CallStatus.DECLINED

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = peer != null) {
                        peer?.let { onCallBack(it, call.safeCallType()) }
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PrivoraAvatar(
                    name = peerName,
                    colorHex = peer?.avatarColorHex ?: "#1E88E5",
                    size = 48.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = peerName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                isMissedOrDeclined -> Icons.AutoMirrored.Filled.CallMissed
                                isOutgoing -> Icons.AutoMirrored.Filled.CallMade
                                else -> Icons.AutoMirrored.Filled.CallReceived
                            },
                            contentDescription = null,
                            tint = if (isMissedOrDeclined) PrivoraDangerRed else PrivoraVerifiedGreen,
                            modifier = Modifier.size(15.dp)
                        )
                        val durLabel = if (call.durationSeconds > 0L) " (${formatCallDuration(call.durationSeconds)})" else ""
                        Text(
                            text = "${status.name.lowercase().replaceFirstChar { it.uppercase() }}$durLabel • ${formatChatTime(call.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (peer != null) {
                    IconButton(onClick = { onCallBack(peer, call.safeCallType()) }) {
                        Icon(
                            imageVector = if (call.safeCallType() == CallType.VIDEO) Icons.Filled.Videocam else Icons.Filled.Call,
                            contentDescription = "Call back",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(start = 76.dp, end = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        }
    }
}

@Composable
fun IncomingCallScreen(
    call: CallSession,
    callerProfile: PublicProfile?,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val isVideo = call.safeCallType() == CallType.VIDEO
    val callerName = callerProfile?.displayName ?: call.callerId.take(10)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(PrivoraNavyBg, PrivoraNavySurfaceHigh)))
            .systemBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(modifier = Modifier.height(24.dp))
                E2eeShieldPill(if (isVideo) "Encrypted Video Call" else "Encrypted Voice Call")
                Spacer(modifier = Modifier.height(36.dp))
                PrivoraAvatar(
                    name = callerName,
                    colorHex = callerProfile?.avatarColorHex ?: "#1E88E5",
                    size = 112.dp
                )
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = callerName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                callerProfile?.username?.let {
                    Text("@$it", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF9AB0D4))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text("Incoming PRIVORA Call...", style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.8f))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 32.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    FloatingActionButton(
                        onClick = onDecline,
                        containerColor = PrivoraDangerRed,
                        contentColor = Color.White,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(72.dp)
                            .testTag("decline_call_button")
                    ) {
                        Icon(Icons.Filled.CallEnd, contentDescription = "Decline Call", modifier = Modifier.size(30.dp))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Decline", color = Color.White, style = MaterialTheme.typography.labelLarge)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    FloatingActionButton(
                        onClick = onAccept,
                        containerColor = PrivoraVerifiedGreen,
                        contentColor = Color.White,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(72.dp)
                            .testTag("accept_call_button")
                    ) {
                        Icon(
                            imageVector = if (isVideo) Icons.Filled.Videocam else Icons.Filled.Call,
                            contentDescription = "Accept Call",
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Accept", color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun ActiveCallScreen(
    state: ActiveCallUiState,
    onAttachRenderers: (SurfaceViewRenderer?, SurfaceViewRenderer?) -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
    onEndCall: () -> Unit
) {
    val context = LocalContext.current
    val isVideo = state.call.safeCallType() == CallType.VIDEO
    val peerName = state.peerProfile?.displayName ?: state.call.calleeId.take(10)

    val remoteRenderer = remember { SurfaceViewRenderer(context) }
    val localRenderer = remember { SurfaceViewRenderer(context) }

    DisposableEffect(isVideo) {
        if (isVideo) {
            remoteRenderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            localRenderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            localRenderer.setZOrderMediaOverlay(true)
            onAttachRenderers(localRenderer, remoteRenderer)
        }
        onDispose {}
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(PrivoraNavyBg, PrivoraNavySurfaceHigh)))
            .systemBarsPadding()
    ) {
        if (isVideo) {
            AndroidView(
                factory = { remoteRenderer },
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(width = 112.dp, height = 160.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.5f))
            ) {
                if (state.isCameraEnabled) {
                    AndroidView(
                        factory = { localRenderer },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                E2eeShieldPill("WebRTC • E2EE Signaling")
                Spacer(modifier = Modifier.height(18.dp))
                if (!isVideo) {
                    Spacer(modifier = Modifier.height(48.dp))
                    PrivoraAvatar(
                        name = peerName,
                        colorHex = state.peerProfile?.avatarColorHex ?: "#1E88E5",
                        size = 116.dp
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                }
                Text(
                    text = peerName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (state.durationSeconds > 0L) formatCallDuration(state.durationSeconds)
                    else state.connectionState,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFF9AB0D4)
                )
            }

            // Call controls bar
            Surface(
                color = PrivoraNavyBg.copy(alpha = 0.82f),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onToggleMute, modifier = Modifier.testTag("call_mute_button")) {
                        Icon(
                            imageVector = if (state.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = if (state.isMuted) "Unmute" else "Mute",
                            tint = if (state.isMuted) PrivoraDangerRed else Color.White
                        )
                    }

                    IconButton(onClick = onToggleSpeaker, modifier = Modifier.testTag("call_speaker_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Speakerphone",
                            tint = if (state.isSpeakerOn) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }

                    if (isVideo) {
                        IconButton(onClick = onToggleCamera, modifier = Modifier.testTag("call_camera_button")) {
                            Icon(
                                imageVector = if (state.isCameraEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                                contentDescription = "Toggle Camera",
                                tint = if (!state.isCameraEnabled) PrivoraDangerRed else Color.White
                            )
                        }
                        IconButton(onClick = onSwitchCamera, modifier = Modifier.testTag("call_switch_camera_button")) {
                            Icon(
                                imageVector = Icons.Filled.Cameraswitch,
                                contentDescription = "Switch Camera",
                                tint = Color.White
                            )
                        }
                    }

                    FloatingActionButton(
                        onClick = onEndCall,
                        containerColor = PrivoraDangerRed,
                        contentColor = Color.White,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("end_call_button")
                    ) {
                        Icon(Icons.Filled.CallEnd, contentDescription = "End Call")
                    }
                }
            }
        }
    }
}
