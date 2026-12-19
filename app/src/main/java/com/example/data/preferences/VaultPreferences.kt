package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AiMode
import com.example.data.model.LanguageMode
import com.example.data.model.ThemeMode
import com.example.data.model.VaultSettingsState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vaultDataStore: DataStore<Preferences> by preferencesDataStore(name = "vault_settings")

class VaultPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE_MODE = stringPreferencesKey("language_mode")
        val AI_MODE = stringPreferencesKey("ai_mode")
        val CLOUD_AI_CONSENT = booleanPreferencesKey("cloud_ai_consent")
        val LOCK_ENABLED = booleanPreferencesKey("lock_enabled")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val LAST_INDEXED_AT = longPreferencesKey("last_indexed_at")
        val HAS_SEEDED_WELCOME = booleanPreferencesKey("has_seeded_welcome")
        val REVIEW_REVIEWED_COUNT = intPreferencesKey("review_reviewed_count")
        val REVIEW_MASTERED_COUNT = intPreferencesKey("review_mastered_count")
    }

    val settings: Flow<VaultSettingsState> = context.vaultDataStore.data.map { prefs ->
        VaultSettingsState(
            themeMode = ThemeMode.from(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.storageValue),
            languageMode = LanguageMode.from(prefs[Keys.LANGUAGE_MODE] ?: LanguageMode.SYSTEM.storageValue),
            aiMode = AiMode.from(prefs[Keys.AI_MODE] ?: AiMode.OFFLINE_LOCAL.storageValue),
            cloudAiConsentGranted = prefs[Keys.CLOUD_AI_CONSENT] ?: false,
            lockEnabled = prefs[Keys.LOCK_ENABLED] ?: false,
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            pinHash = prefs[Keys.PIN_HASH] ?: "",
            pinSalt = prefs[Keys.PIN_SALT] ?: "",
            lastBackupAt = prefs[Keys.LAST_BACKUP_AT] ?: 0L,
            lastIndexedAt = prefs[Keys.LAST_INDEXED_AT] ?: 0L,
            hasSeededWelcome = prefs[Keys.HAS_SEEDED_WELCOME] ?: false,
            reviewReviewedCount = prefs[Keys.REVIEW_REVIEWED_COUNT] ?: 0,
            reviewMasteredCount = prefs[Keys.REVIEW_MASTERED_COUNT] ?: 0
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.vaultDataStore.edit { it[Keys.THEME_MODE] = mode.storageValue }
    }

    suspend fun setLanguageMode(mode: LanguageMode) {
        context.vaultDataStore.edit { it[Keys.LANGUAGE_MODE] = mode.storageValue }
    }

    suspend fun setAiMode(mode: AiMode) {
        context.vaultDataStore.edit { it[Keys.AI_MODE] = mode.storageValue }
    }

    suspend fun setCloudAiConsent(granted: Boolean) {
        context.vaultDataStore.edit {
            it[Keys.CLOUD_AI_CONSENT] = granted
            if (!granted) {
                it[Keys.AI_MODE] = AiMode.OFFLINE_LOCAL.storageValue
            }
        }
    }

    suspend fun savePinLock(pinHash: String, pinSalt: String, biometric: Boolean) {
        context.vaultDataStore.edit {
            it[Keys.LOCK_ENABLED] = true
            it[Keys.PIN_HASH] = pinHash
            it[Keys.PIN_SALT] = pinSalt
            it[Keys.BIOMETRIC_ENABLED] = biometric
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.vaultDataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun disableLock() {
        context.vaultDataStore.edit {
            it[Keys.LOCK_ENABLED] = false
            it[Keys.BIOMETRIC_ENABLED] = false
            it[Keys.PIN_HASH] = ""
            it[Keys.PIN_SALT] = ""
        }
    }

    suspend fun setLastBackupAt(timestamp: Long) {
        context.vaultDataStore.edit { it[Keys.LAST_BACKUP_AT] = timestamp }
    }

    suspend fun setLastIndexedAt(timestamp: Long) {
        context.vaultDataStore.edit { it[Keys.LAST_INDEXED_AT] = timestamp }
    }

    suspend fun markWelcomeSeeded() {
        context.vaultDataStore.edit { it[Keys.HAS_SEEDED_WELCOME] = true }
    }

    suspend fun recordReviewAnswer(mastered: Boolean) {
        context.vaultDataStore.edit { prefs ->
            prefs[Keys.REVIEW_REVIEWED_COUNT] = (prefs[Keys.REVIEW_REVIEWED_COUNT] ?: 0) + 1
            if (mastered) {
                prefs[Keys.REVIEW_MASTERED_COUNT] = (prefs[Keys.REVIEW_MASTERED_COUNT] ?: 0) + 1
            }
        }
    }

    suspend fun clearAll() {
        context.vaultDataStore.edit { it.clear() }
    }
}
