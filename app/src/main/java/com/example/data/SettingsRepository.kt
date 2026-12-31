package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.assistantSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "assistant_settings"
)

/**
 * Local-only DataStore repository for application settings.
 * No network calls or external servers are used.
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val BUBBLE_SIZE = stringPreferencesKey("bubble_size")
        val BUBBLE_OPACITY = floatPreferencesKey("bubble_opacity")
        val SNAP_TO_EDGE = booleanPreferencesKey("snap_to_edge")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val AUTO_START_ON_OPEN = booleanPreferencesKey("auto_start_on_open")
        val SHOW_DETAILED_NOTIFICATION = booleanPreferencesKey("show_detailed_notification")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val BUBBLE_POS_X = intPreferencesKey("bubble_pos_x")
        val BUBBLE_POS_Y = intPreferencesKey("bubble_pos_y")
        val MONITOR_WHATSAPP = booleanPreferencesKey("monitor_whatsapp")
        val MONITOR_WHATSAPP_BUSINESS = booleanPreferencesKey("monitor_whatsapp_business")
        val ONLY_SHOW_IN_WHATSAPP = booleanPreferencesKey("only_show_in_whatsapp")
    }

    val settingsFlow: Flow<AssistantSettings> = context.assistantSettingsDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            AssistantSettings(
                bubbleSize = BubbleSize.fromName(prefs[Keys.BUBBLE_SIZE]),
                bubbleOpacity = (prefs[Keys.BUBBLE_OPACITY] ?: 0.96f)
                    .coerceIn(AssistantSettings.MIN_OPACITY, AssistantSettings.MAX_OPACITY),
                snapToEdge = prefs[Keys.SNAP_TO_EDGE] ?: true,
                hapticFeedback = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
                autoStartOnOpen = prefs[Keys.AUTO_START_ON_OPEN] ?: false,
                showDetailedNotification = prefs[Keys.SHOW_DETAILED_NOTIFICATION] ?: true,
                themeMode = ThemeMode.fromName(prefs[Keys.THEME_MODE]),
                bubblePosX = prefs[Keys.BUBBLE_POS_X] ?: AssistantSettings.UNSET_POSITION,
                bubblePosY = prefs[Keys.BUBBLE_POS_Y] ?: AssistantSettings.UNSET_POSITION,
                monitorWhatsApp = prefs[Keys.MONITOR_WHATSAPP] ?: true,
                monitorWhatsAppBusiness = prefs[Keys.MONITOR_WHATSAPP_BUSINESS] ?: true,
                onlyShowInWhatsApp = prefs[Keys.ONLY_SHOW_IN_WHATSAPP] ?: true
            )
        }

    suspend fun setBubbleSize(size: BubbleSize) {
        context.assistantSettingsDataStore.edit { it[Keys.BUBBLE_SIZE] = size.name }
    }

    suspend fun setBubbleOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(AssistantSettings.MIN_OPACITY, AssistantSettings.MAX_OPACITY)
        context.assistantSettingsDataStore.edit { it[Keys.BUBBLE_OPACITY] = clamped }
    }

    suspend fun setSnapToEdge(enabled: Boolean) {
        context.assistantSettingsDataStore.edit { it[Keys.SNAP_TO_EDGE] = enabled }
    }

    suspend fun setHapticFeedback(enabled: Boolean) {
        context.assistantSettingsDataStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
    }

    suspend fun setAutoStartOnOpen(enabled: Boolean) {
        context.assistantSettingsDataStore.edit { it[Keys.AUTO_START_ON_OPEN] = enabled }
    }

    suspend fun setShowDetailedNotification(enabled: Boolean) {
        context.assistantSettingsDataStore.edit { it[Keys.SHOW_DETAILED_NOTIFICATION] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.assistantSettingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setMonitorWhatsApp(enabled: Boolean) {
        context.assistantSettingsDataStore.edit { it[Keys.MONITOR_WHATSAPP] = enabled }
    }

    suspend fun setMonitorWhatsAppBusiness(enabled: Boolean) {
        context.assistantSettingsDataStore.edit { it[Keys.MONITOR_WHATSAPP_BUSINESS] = enabled }
    }

    suspend fun setOnlyShowInWhatsApp(enabled: Boolean) {
        context.assistantSettingsDataStore.edit { it[Keys.ONLY_SHOW_IN_WHATSAPP] = enabled }
    }

    suspend fun saveBubblePosition(x: Int, y: Int) {
        context.assistantSettingsDataStore.edit {
            it[Keys.BUBBLE_POS_X] = x
            it[Keys.BUBBLE_POS_Y] = y
        }
    }

    suspend fun resetBubblePosition() {
        context.assistantSettingsDataStore.edit {
            it[Keys.BUBBLE_POS_X] = AssistantSettings.UNSET_POSITION
            it[Keys.BUBBLE_POS_Y] = AssistantSettings.UNSET_POSITION
        }
    }
}
