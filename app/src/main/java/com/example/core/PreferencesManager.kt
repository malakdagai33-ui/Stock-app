package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "smartstock_prefs")

enum class AppLanguage(val code: String, val nativeName: String, val isRtl: Boolean) {
    EN("en", "English", false),
    PS("ps", "پښتو", true),
    FA("fa", "دری", true);

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: EN
    }
}

enum class ThemeMode {
    SYSTEM, LIGHT, DARK;

    companion object {
        fun fromName(name: String?): ThemeMode =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

data class AppPreferences(
    val language: AppLanguage = AppLanguage.EN,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val activeCurrency: String = "AFN"
)

class PreferencesManager(private val context: Context) {
    private val keyLanguage = stringPreferencesKey("language")
    private val keyTheme = stringPreferencesKey("theme_mode")
    private val keyCurrency = stringPreferencesKey("active_currency")

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        AppPreferences(
            language = AppLanguage.fromCode(prefs[keyLanguage]),
            themeMode = ThemeMode.fromName(prefs[keyTheme]),
            activeCurrency = prefs[keyCurrency]?.takeIf { it == "AFN" || it == "USD" } ?: "AFN"
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[keyLanguage] = language.code }
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        context.dataStore.edit { it[keyTheme] = themeMode.name }
    }

    suspend fun setActiveCurrency(currency: String) {
        if (currency == "AFN" || currency == "USD") {
            context.dataStore.edit { it[keyCurrency] = currency }
        }
    }
}
