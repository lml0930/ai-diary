package com.example.firstcc.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "diary_prefs")

@Singleton
class UserPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val apiKeyKey = stringPreferencesKey("claude_api_key")
    private val userEmailKey = stringPreferencesKey("user_email")
    private val xfyunAppIdKey = stringPreferencesKey("xfyun_app_id")
    private val xfyunSecretKeyKey = stringPreferencesKey("xfyun_secret_key")

    val apiKey: Flow<String> = context.dataStore.data.map { it[apiKeyKey] ?: "" }
    val userEmail: Flow<String> = context.dataStore.data.map { it[userEmailKey] ?: "" }
    val xfyunAppId: Flow<String> = context.dataStore.data.map { it[xfyunAppIdKey] ?: "" }
    val xfyunSecretKey: Flow<String> = context.dataStore.data.map { it[xfyunSecretKeyKey] ?: "" }

    suspend fun saveApiKey(key: String) {
        context.dataStore.edit { it[apiKeyKey] = key }
    }

    suspend fun saveUserEmail(email: String) {
        context.dataStore.edit { it[userEmailKey] = email }
    }

    suspend fun saveXfyunAppId(appId: String) {
        context.dataStore.edit { it[xfyunAppIdKey] = appId }
    }

    suspend fun saveXfyunSecretKey(secretKey: String) {
        context.dataStore.edit { it[xfyunSecretKeyKey] = secretKey }
    }

    suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }
}
