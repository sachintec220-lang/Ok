package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ghostOtpDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ghostotp_preferences"
)

class PreferencesManager(private val context: Context) {

    val preferencesFlow: Flow<GhostOtpPreferences> = context.ghostOtpDataStore.data.map { prefs ->
        GhostOtpPreferences(
            selectedProviderId = prefs[KEY_PROVIDER_ID] ?: SmsProvider.RECEIVE_SMSS_COM.id,
            pollIntervalSeconds = (prefs[KEY_POLL_INTERVAL] ?: 5).coerceIn(5, 30),
            autoPollOnSelect = prefs[KEY_AUTO_POLL] ?: true,
            hapticOnNewOtp = prefs[KEY_HAPTIC_OTP] ?: true
        )
    }

    suspend fun setProvider(provider: SmsProvider) {
        context.ghostOtpDataStore.edit { it[KEY_PROVIDER_ID] = provider.id }
    }

    suspend fun setPollInterval(seconds: Int) {
        context.ghostOtpDataStore.edit { it[KEY_POLL_INTERVAL] = seconds.coerceIn(5, 30) }
    }

    suspend fun setAutoPollOnSelect(enabled: Boolean) {
        context.ghostOtpDataStore.edit { it[KEY_AUTO_POLL] = enabled }
    }

    suspend fun setHapticOnNewOtp(enabled: Boolean) {
        context.ghostOtpDataStore.edit { it[KEY_HAPTIC_OTP] = enabled }
    }

    companion object {
        private val KEY_PROVIDER_ID = stringPreferencesKey("selected_provider_id")
        private val KEY_POLL_INTERVAL = intPreferencesKey("poll_interval_seconds")
        private val KEY_AUTO_POLL = booleanPreferencesKey("auto_poll_on_select")
        private val KEY_HAPTIC_OTP = booleanPreferencesKey("haptic_on_new_otp")
    }
}
