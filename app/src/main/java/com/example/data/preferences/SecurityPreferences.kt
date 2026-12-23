package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.crypto.KeyStoreManager
import com.example.crypto.PrivoraCryptoEngine
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.privoraDataStore: DataStore<Preferences> by preferencesDataStore(name = "privora_secure_prefs")

class SecurityPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val HIDE_NOTIF_PREVIEWS = booleanPreferencesKey("hide_notif_previews")
        val DEVICE_ID = stringPreferencesKey("device_id")

        // Keystore-wrapped private identity keys scoped per UID
        fun wrappedXPriv(uid: String) = stringPreferencesKey("wrapped_x_priv_$uid")
        fun xPub(uid: String) = stringPreferencesKey("x_pub_$uid")
        fun wrappedEdPriv(uid: String) = stringPreferencesKey("wrapped_ed_priv_$uid")
        fun edPub(uid: String) = stringPreferencesKey("ed_pub_$uid")
        fun safetyFingerprint(uid: String) = stringPreferencesKey("safety_fp_$uid")
    }

    val themePreference: Flow<ThemePreference> = context.privoraDataStore.data.map { prefs ->
        val raw = prefs[Keys.THEME_MODE] ?: ThemePreference.SYSTEM.name
        ThemePreference.entries.firstOrNull { it.name == raw } ?: ThemePreference.SYSTEM
    }

    val appLockEnabled: Flow<Boolean> = context.privoraDataStore.data.map { prefs ->
        prefs[Keys.APP_LOCK_ENABLED] ?: false
    }

    val biometricEnabled: Flow<Boolean> = context.privoraDataStore.data.map { prefs ->
        prefs[Keys.BIOMETRIC_ENABLED] ?: false
    }

    val hideNotificationPreviews: Flow<Boolean> = context.privoraDataStore.data.map { prefs ->
        prefs[Keys.HIDE_NOTIF_PREVIEWS] ?: false
    }

    val hasPinConfigured: Flow<Boolean> = context.privoraDataStore.data.map { prefs ->
        !prefs[Keys.PIN_HASH].isNullOrBlank()
    }

    suspend fun setThemePreference(mode: ThemePreference) {
        context.privoraDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setHideNotificationPreviews(hide: Boolean) {
        context.privoraDataStore.edit { it[Keys.HIDE_NOTIF_PREVIEWS] = hide }
    }

    suspend fun getHideNotificationPreviewsSnapshot(): Boolean {
        return context.privoraDataStore.data.first()[Keys.HIDE_NOTIF_PREVIEWS] ?: false
    }

    suspend fun configurePinLock(pin: String, enableBiometric: Boolean) {
        val (hash, salt) = PrivoraCryptoEngine.hashPin(pin)
        context.privoraDataStore.edit { prefs ->
            prefs[Keys.PIN_HASH] = hash
            prefs[Keys.PIN_SALT] = salt
            prefs[Keys.APP_LOCK_ENABLED] = true
            prefs[Keys.BIOMETRIC_ENABLED] = enableBiometric
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.privoraDataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun disableAppLock() {
        context.privoraDataStore.edit { prefs ->
            prefs[Keys.APP_LOCK_ENABLED] = false
            prefs[Keys.BIOMETRIC_ENABLED] = false
            prefs.remove(Keys.PIN_HASH)
            prefs.remove(Keys.PIN_SALT)
        }
    }

    suspend fun verifyPin(pin: String): Boolean {
        val prefs = context.privoraDataStore.data.first()
        val hash = prefs[Keys.PIN_HASH] ?: return false
        val salt = prefs[Keys.PIN_SALT] ?: return false
        return PrivoraCryptoEngine.verifyPin(pin, hash, salt)
    }

    suspend fun getOrCreateDeviceId(): String {
        val existing = context.privoraDataStore.data.first()[Keys.DEVICE_ID]
        if (!existing.isNullOrBlank()) return existing
        val created = "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        context.privoraDataStore.edit { it[Keys.DEVICE_ID] = created }
        return created
    }

    suspend fun getOrCreateIdentityKeys(uid: String): PrivoraCryptoEngine.IdentityKeyPair {
        val prefs = context.privoraDataStore.data.first()
        val wrappedX = prefs[Keys.wrappedXPriv(uid)]
        val xPub = prefs[Keys.xPub(uid)]
        val wrappedEd = prefs[Keys.wrappedEdPriv(uid)]
        val edPub = prefs[Keys.edPub(uid)]
        val fp = prefs[Keys.safetyFingerprint(uid)]

        if (!wrappedX.isNullOrBlank() && !xPub.isNullOrBlank() &&
            !wrappedEd.isNullOrBlank() && !edPub.isNullOrBlank() && !fp.isNullOrBlank()
        ) {
            return PrivoraCryptoEngine.IdentityKeyPair(
                x25519PrivateB64 = KeyStoreManager.unwrapSecret(wrappedX),
                x25519PublicB64 = xPub,
                ed25519PrivateB64 = KeyStoreManager.unwrapSecret(wrappedEd),
                ed25519PublicB64 = edPub,
                safetyKeyFingerprint = fp
            )
        }

        val generated = PrivoraCryptoEngine.generateIdentityKeys()
        saveIdentityKeys(uid, generated)
        return generated
    }

    suspend fun getIdentityKeysIfPresent(uid: String): PrivoraCryptoEngine.IdentityKeyPair? {
        val prefs = context.privoraDataStore.data.first()
        val wrappedX = prefs[Keys.wrappedXPriv(uid)] ?: return null
        val xPub = prefs[Keys.xPub(uid)] ?: return null
        val wrappedEd = prefs[Keys.wrappedEdPriv(uid)] ?: return null
        val edPub = prefs[Keys.edPub(uid)] ?: return null
        val fp = prefs[Keys.safetyFingerprint(uid)] ?: return null
        return runCatching {
            PrivoraCryptoEngine.IdentityKeyPair(
                x25519PrivateB64 = KeyStoreManager.unwrapSecret(wrappedX),
                x25519PublicB64 = xPub,
                ed25519PrivateB64 = KeyStoreManager.unwrapSecret(wrappedEd),
                ed25519PublicB64 = edPub,
                safetyKeyFingerprint = fp
            )
        }.getOrNull()
    }

    private suspend fun saveIdentityKeys(uid: String, keys: PrivoraCryptoEngine.IdentityKeyPair) {
        val wrappedX = KeyStoreManager.wrapSecret(keys.x25519PrivateB64)
        val wrappedEd = KeyStoreManager.wrapSecret(keys.ed25519PrivateB64)
        context.privoraDataStore.edit { prefs ->
            prefs[Keys.wrappedXPriv(uid)] = wrappedX
            prefs[Keys.xPub(uid)] = keys.x25519PublicB64
            prefs[Keys.wrappedEdPriv(uid)] = wrappedEd
            prefs[Keys.edPub(uid)] = keys.ed25519PublicB64
            prefs[Keys.safetyFingerprint(uid)] = keys.safetyKeyFingerprint
        }
    }

    suspend fun clearSessionKeys(uid: String) {
        context.privoraDataStore.edit { prefs ->
            prefs.remove(Keys.wrappedXPriv(uid))
            prefs.remove(Keys.xPub(uid))
            prefs.remove(Keys.wrappedEdPriv(uid))
            prefs.remove(Keys.edPub(uid))
            prefs.remove(Keys.safetyFingerprint(uid))
            prefs[Keys.APP_LOCK_ENABLED] = false
            prefs[Keys.BIOMETRIC_ENABLED] = false
            prefs.remove(Keys.PIN_HASH)
            prefs.remove(Keys.PIN_SALT)
        }
    }
}
