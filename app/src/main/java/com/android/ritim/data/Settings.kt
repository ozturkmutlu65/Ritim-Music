package com.android.ritim.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * App settings, kept in SharedPreferences and exposed as flows.
 */
class Settings(context: Context) {
    enum class ThemeMode { SYSTEM, DARK, LIGHT }

    data class Values(
        val region: String,
        val language: String,
        val autoplay: Boolean,
        val stopOnTaskRemoved: Boolean,
        val themeMode: ThemeMode,
        val dynamicColor: Boolean,
        val pureBlack: Boolean,
        val searchHistory: List<String>,
        /** Country of the radio page, empty to follow [region] */
        val radioCountry: String,
    ) {
        /** The country whose radio stations are shown, or [RadioRepository.WORLD] */
        val radioCountryCode: String
            get() = radioCountry.ifEmpty { region }
    }

    private val preferences: SharedPreferences =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    private val _values = MutableStateFlow(load())
    val values: StateFlow<Values> = _values.asStateFlow()

    val current get() = _values.value

    fun setRegion(region: String) = update {
        it.copy(region = region.trim().uppercase(Locale.ROOT).ifEmpty { defaultRegion() })
    }

    fun setLanguage(language: String) = update {
        it.copy(language = language.trim().lowercase(Locale.ROOT).ifEmpty { defaultLanguage() })
    }

    fun setAutoplay(enabled: Boolean) = update { it.copy(autoplay = enabled) }

    fun setRadioCountry(code: String) = update { it.copy(radioCountry = code) }

    fun setStopOnTaskRemoved(enabled: Boolean) = update { it.copy(stopOnTaskRemoved = enabled) }

    fun setThemeMode(mode: ThemeMode) = update { it.copy(themeMode = mode) }

    fun setDynamicColor(enabled: Boolean) = update { it.copy(dynamicColor = enabled) }

    fun setPureBlack(enabled: Boolean) = update { it.copy(pureBlack = enabled) }

    fun addSearchQuery(query: String) = update { values ->
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            values
        } else {
            values.copy(
                searchHistory = (listOf(trimmed) + values.searchHistory.filter {
                    !it.equals(trimmed, ignoreCase = true)
                }).take(MAX_SEARCH_HISTORY)
            )
        }
    }

    fun removeSearchQuery(query: String) = update { values ->
        values.copy(searchHistory = values.searchHistory.filter { it != query })
    }

    fun clearSearchHistory() = update { it.copy(searchHistory = listOf()) }

    @Synchronized
    private fun update(block: (Values) -> Values) {
        val new = block(_values.value)
        _values.value = new
        save(new)
    }

    private fun load() = Values(
        region = preferences.getString(KEY_REGION, null) ?: defaultRegion(),
        language = preferences.getString(KEY_LANGUAGE, null) ?: defaultLanguage(),
        autoplay = preferences.getBoolean(KEY_AUTOPLAY, true),
        stopOnTaskRemoved = preferences.getBoolean(KEY_STOP_ON_TASK_REMOVED, true),
        themeMode = preferences.getString(KEY_THEME_MODE, null)
            ?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
            ?: ThemeMode.DARK,
        dynamicColor = preferences.getBoolean(KEY_DYNAMIC_COLOR, true),
        pureBlack = preferences.getBoolean(KEY_PURE_BLACK, false),
        searchHistory = preferences.getString(KEY_SEARCH_HISTORY, null)
            ?.split(SEPARATOR)
            ?.filter { it.isNotBlank() }
            .orEmpty(),
        radioCountry = preferences.getString(KEY_RADIO_COUNTRY, null).orEmpty(),
    )

    private fun save(values: Values) {
        preferences.edit()
            .putString(KEY_REGION, values.region)
            .putString(KEY_LANGUAGE, values.language)
            .putBoolean(KEY_AUTOPLAY, values.autoplay)
            .putString(KEY_RADIO_COUNTRY, values.radioCountry)
            .putBoolean(KEY_STOP_ON_TASK_REMOVED, values.stopOnTaskRemoved)
            .putString(KEY_THEME_MODE, values.themeMode.name)
            .putBoolean(KEY_DYNAMIC_COLOR, values.dynamicColor)
            .putBoolean(KEY_PURE_BLACK, values.pureBlack)
            .putString(KEY_SEARCH_HISTORY, values.searchHistory.joinToString(SEPARATOR))
            .apply()
    }

    companion object {
        private const val PREFERENCES_NAME = "settings"

        private const val KEY_REGION = "region"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_AUTOPLAY = "autoplay"
        private const val KEY_RADIO_COUNTRY = "radio_country"
        private const val KEY_STOP_ON_TASK_REMOVED = "stop_on_task_removed"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_PURE_BLACK = "pure_black"
        private const val KEY_SEARCH_HISTORY = "search_history"

        private const val SEPARATOR = "\u001f"
        private const val MAX_SEARCH_HISTORY = 15

        fun defaultRegion(): String = Locale.getDefault().country.ifEmpty { "TR" }
        fun defaultLanguage(): String = Locale.getDefault().language.ifEmpty { "tr" }
    }
}
