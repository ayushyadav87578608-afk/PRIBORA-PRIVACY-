# PRIVORA — Architecture, Security & Setup Guide

**Tagline:** *Your Privacy. Your World.*

## 1. Cryptographic Architecture (Audited Zero-Knowledge E2EE)
- **Primitive Library:** Google Tink (`com.google.crypto.tink:tink-android:1.15.0`) + JCA `AES/GCM/NoPadding` + Android Keystore (`KeyStoreManager`).
- **Identity Keys:** On first profile setup, each device generates an **X25519** keypair (for ECDH key agreement) and an **Ed25519** keypair (for sender authenticity signatures). Private keys are wrapped locally using an Android Keystore AES-256-GCM master key (`privora_identity_master_v1`) and never leave the device.
- **1:1 Direct Messaging:** Derives shared secret via `X25519(myPriv, peerPub)`, stretches per-message key with `HKDF-HMAC-SHA256` using an ephemeral X25519 salt and AAD (`DIRECT|<chatId>|<msgId>|<senderUid>`), encrypts with **AES-256-GCM**, and signs metadata + ciphertext with **Ed25519**.
- **Group Messaging:** Uses a 256-bit AES-256-GCM group key distributed to each member as an `X25519 + HKDF-SHA256 + AES-256-GCM` wrapped `MemberKeyEnvelope` in `/chats/{chatId}/memberKeys/{memberUid}`. Removing a member immediately generates a new key epoch (`keyVersion + 1`) and re-wraps only for remaining members.
- **Media Attachments:** Images, videos, voice notes, and documents are encrypted client-side with a random 256-bit key + AES-256-GCM + SHA-256 digest before upload. The key/IV/SHA-256 travel inside the encrypted message payload.
- **WebRTC Calling:** 1:1 voice and video calls use `io.getstream:stream-webrtc-android` (DTLS-SRTP media encryption) with E2EE-encrypted SDP offers/answers over `/calls/{callId}`.
- **App Lock:** 6-digit PIN hashed with `PBKDF2WithHmacSHA256` (120,000 iterations) + AndroidX `BiometricPrompt` fingerprint unlock.

## 2. Zero-Knowledge Admin Privacy
- Firestore security rules (`firestore.rules`) strictly separate:
  - `/public_profiles/{userId}` (public handle, display name, public keys, presence)
  - `/users/{userId}` (private PII, owner & admin only)
  - `/chats/{chatId}/messages`, `/memberKeys`, `/media` (**strictly `memberUids` only — admins have ZERO read access**).
- Administrators can view aggregate user/group counts, manage `accountStatus` (`ACTIVE`, `SUSPENDED`, `BANNED`), disable abusive groups, and resolve metadata-only `/reports` without ever accessing private messages.

## 3. Firebase Console Setup Checklist
1. **Google Sign-In:** Already provisioned via `google-services.json` and `default_web_client_id`.
2. **Phone OTP Sign-In:** In Firebase Console -> **Authentication -> Sign-in method**, enable **Phone** (and add Play Integrity / reCAPTCHA SHA-1/SHA-256 fingerprints if distributing outside debug builds).
3. **Firebase Cloud Messaging (FCM):** Enable Cloud Messaging API in Google Cloud Console and deploy a Cloud Function trigger on `/chats/{chatId}/messages/{messageId}` and `/calls/{callId}` that sends a data payload (`type: "message" | "call"`, `senderTitle`, `preview`, `callId`) to the recipient's `fcmToken` stored in `/users/{userId}`. `PrivoraMessagingService` honors the user's `hideNotificationPreviews` privacy toggle automatically.
4. **Optional Large Media Storage:** Encrypted media blobs up to 600 KB are stored end-to-end encrypted in `/chats/{chatId}/media/{mediaId}` out of the box. For multi-megabyte video files, enable Firebase Cloud Storage in the console and upload `PrivoraCryptoEngine.encryptMediaBytes()` ciphertext directly to Storage buckets.
