package com.zyvo.stockora.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "stockora_prefs")

data class AppPrefs(
    val shopId: String = "",
    val userId: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val role: String = "",
    val themeMode: String = "system",
    val supabaseUrl: String = "",
    val anonKey: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val tokenExpiresAt: Long = 0L,
    val lastPullAt: Long = 0L,
    val deviceId: String = "",
    val alertDays: Int = 30,
    val lastSyncAt: Long = 0L,
    val lastSyncError: String = ""
) {
    val isLoggedIn: Boolean get() = userId.isNotBlank() && shopId.isNotBlank()
    val supabaseConfigured: Boolean get() = supabaseUrl.isNotBlank() && anonKey.isNotBlank()
}

class Prefs(private val context: Context) {
    private object K {
        val shopId = stringPreferencesKey("shop_id")
        val userId = stringPreferencesKey("user_id")
        val userName = stringPreferencesKey("user_name")
        val userEmail = stringPreferencesKey("user_email")
        val role = stringPreferencesKey("role")
        val theme = stringPreferencesKey("theme_mode")
        val url = stringPreferencesKey("supabase_url")
        val key = stringPreferencesKey("supabase_key")
        val access = stringPreferencesKey("access_token")
        val refresh = stringPreferencesKey("refresh_token")
        val expiry = longPreferencesKey("token_expires_at")
        val lastPull = longPreferencesKey("last_pull_at")
        val deviceId = stringPreferencesKey("device_id")
        val alertDays = stringPreferencesKey("alert_days")
        val lastSync = longPreferencesKey("last_sync_at")
        val lastError = stringPreferencesKey("last_sync_error")
    }

    val data: Flow<AppPrefs> = context.dataStore.data.map { p ->
        AppPrefs(
            shopId = p[K.shopId] ?: "",
            userId = p[K.userId] ?: "",
            userName = p[K.userName] ?: "",
            userEmail = p[K.userEmail] ?: "",
            role = p[K.role] ?: "",
            themeMode = p[K.theme] ?: "system",
            supabaseUrl = p[K.url] ?: "",
            anonKey = p[K.key] ?: "",
            accessToken = p[K.access] ?: "",
            refreshToken = p[K.refresh] ?: "",
            tokenExpiresAt = p[K.expiry] ?: 0L,
            lastPullAt = p[K.lastPull] ?: 0L,
            deviceId = p[K.deviceId] ?: "",
            alertDays = (p[K.alertDays] ?: "30").toIntOrNull() ?: 30,
            lastSyncAt = p[K.lastSync] ?: 0L,
            lastSyncError = p[K.lastError] ?: ""
        )
    }

    suspend fun saveSession(user: User) {
        context.dataStore.edit {
            it[K.shopId] = user.shopId
            it[K.userId] = user.id
            it[K.userName] = user.name
            it[K.userEmail] = user.email
            it[K.role] = user.role
        }
    }

    suspend fun saveRole(role: String) {
        context.dataStore.edit { it[K.role] = role }
    }

    suspend fun clearSession() {
        context.dataStore.edit {
            it.remove(K.shopId); it.remove(K.userId); it.remove(K.userName)
            it.remove(K.userEmail); it.remove(K.role)
            it.remove(K.access); it.remove(K.refresh); it.remove(K.expiry)
        }
    }

    suspend fun saveSupabase(url: String, key: String) {
        context.dataStore.edit {
            it[K.url] = url.trim().trimEnd('/')
            it[K.key] = key.trim()
        }
    }

    suspend fun saveTokens(access: String, refresh: String, expiresAt: Long) {
        context.dataStore.edit {
            it[K.access] = access
            it[K.refresh] = refresh
            it[K.expiry] = expiresAt
        }
    }

    suspend fun saveLastPull(at: Long) {
        context.dataStore.edit { it[K.lastPull] = at }
    }

    suspend fun saveTheme(mode: String) {
        context.dataStore.edit { it[K.theme] = mode }
    }

    suspend fun saveAlertDays(days: Int) {
        context.dataStore.edit { it[K.alertDays] = days.toString() }
    }

    suspend fun saveSyncResult(at: Long, error: String) {
        context.dataStore.edit {
            it[K.lastSync] = at
            it[K.lastError] = error
        }
    }

    suspend fun deviceId(): String {
        var id = ""
        context.dataStore.edit { prefs ->
            val existing = prefs[K.deviceId]
            if (existing.isNullOrBlank()) {
                id = UUID.randomUUID().toString()
                prefs[K.deviceId] = id
            } else id = existing
        }
        return id
    }
}
