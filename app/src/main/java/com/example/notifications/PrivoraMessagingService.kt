package com.example.notifications

import android.util.Log
import com.example.R
import com.example.data.preferences.SecurityPreferences
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PrivoraMessagingService : FirebaseMessagingService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val uid = Firebase.auth.currentUser?.uid ?: return
        val dbId = applicationContext.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(dbId)
        db.collection("users").document(uid).update(
            mapOf(
                "fcmToken" to token,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).addOnFailureListener { e ->
            Log.w("PrivoraFCM", "Failed to sync refreshed FCM token: ${e.message}")
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val type = data["type"] ?: "MESSAGE"
        val title = data["senderName"] ?: message.notification?.title ?: "PRIVORA"
        val body = data["body"] ?: message.notification?.body ?: "New encrypted activity"

        scope.launch {
            val hidePreviews = SecurityPreferences(applicationContext).getHideNotificationPreviewsSnapshot()
            if (type == "INCOMING_CALL") {
                val callId = data["callId"] ?: return@launch
                val isVideo = data["callType"] == "VIDEO"
                PrivoraNotificationHelper.showIncomingCallNotification(
                    context = applicationContext,
                    callId = callId,
                    callerName = title,
                    isVideo = isVideo,
                    hidePreviews = hidePreviews
                )
            } else {
                PrivoraNotificationHelper.showMessageNotification(
                    context = applicationContext,
                    notificationId = (data["chatId"] ?: title).hashCode(),
                    senderTitle = title,
                    bodyPreview = body,
                    hidePreviews = hidePreviews
                )
            }
        }
    }
}
