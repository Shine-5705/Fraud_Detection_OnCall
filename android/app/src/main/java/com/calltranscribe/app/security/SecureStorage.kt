package com.calltranscribe.app.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.SecureRandom
import java.util.Base64

class SecureStorage(context: Context) {

    private val prefs: SharedPreferences

    init {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        prefs = EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun getOrCreateDbPassphrase(): String {
        val existing = prefs.getString(KEY_DB_PASSPHRASE, null)
        if (existing != null) return existing

        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        val passphrase = Base64.getEncoder().encodeToString(bytes)
        prefs.edit().putString(KEY_DB_PASSPHRASE, passphrase).apply()
        return passphrase
    }

    var authToken: String?
        get() = prefs.getString(KEY_AUTH_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_AUTH_TOKEN, value).apply()

    var userId: String?
        get() = prefs.getString(KEY_USER_ID, null)
        set(value) = prefs.edit().putString(KEY_USER_ID, value).apply()

    var identity: String?
        get() = prefs.getString(KEY_IDENTITY, null)
        set(value) = prefs.edit().putString(KEY_IDENTITY, value).apply()

    var deviceId: String
        get() {
            val existing = prefs.getString(KEY_DEVICE_ID, null)
            if (existing != null) return existing
            val id = java.util.UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, id).apply()
            return id
        }
        set(value) = prefs.edit().putString(KEY_DEVICE_ID, value).apply()

    var consentConfigured: Boolean
        get() = prefs.getBoolean(KEY_CONSENT_CONFIGURED, false)
        set(value) = prefs.edit().putBoolean(KEY_CONSENT_CONFIGURED, value).apply()

    var consentMode: String
        get() = prefs.getString(KEY_CONSENT_MODE, "one_party") ?: "one_party"
        set(value) = prefs.edit().putString(KEY_CONSENT_MODE, value).apply()

    var retentionDays: Int
        get() = prefs.getInt(KEY_RETENTION_DAYS, 90)
        set(value) = prefs.edit().putInt(KEY_RETENTION_DAYS, value).apply()

    fun clearAll() {
        val deviceId = deviceId
        prefs.edit().clear().apply()
        prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply()
    }

    companion object {
        private const val PREFS_NAME = "call_transcribe_secure_prefs"
        private const val KEY_DB_PASSPHRASE = "db_passphrase"
        private const val KEY_AUTH_TOKEN = "auth_token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_IDENTITY = "identity"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_CONSENT_CONFIGURED = "consent_configured"
        private const val KEY_CONSENT_MODE = "consent_mode"
        private const val KEY_RETENTION_DAYS = "retention_days"
    }
}
