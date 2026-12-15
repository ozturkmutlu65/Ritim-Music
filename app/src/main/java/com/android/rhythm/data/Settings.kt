package com.android.rhythm.data

import android.content.Context
import android.content.SharedPreferences
import com.android.rhythm.data.youtube.YouTubeMusicClient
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
        val equalizerEnabled: Boolean,
        /** Equalizer preset, -1 for the user's own band levels */
        val equalizerPreset: Int,
        /** Band levels in millibels, when no preset */
        val equalizerBands: List<Int>,
        /** 0..1000 */
        val bassBoost: Int,
        val qualityWifi: YouTubeMusicClient.Quality,
        val qualityMobile: YouTubeMusicClient.Quality,
        /** Crossfade between songs, 0 for none */
        val crossfadeSeconds: Int,
        /** Play every song at the same loudness */
        val normalizeVolume: Boolean,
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

    fun setEqualizerEnabled(enabled: Boolean) = update { it.copy(equalizerEnabled = enabled) }

    /**
     * Use a preset; [levels] are its band levels, kept so moving a band starts from them.
     */
    fun setEqualizerPreset(preset: Int, levels: List<Int>?) = update {
        it.copy(
            equalizerEnabled = true,
            equalizerPreset = preset,
            equalizerBands = levels ?: it.equalizerBands,
        )
    }

    fun setEqualizerBand(band: Int, level: Int, bandCount: Int) = update { values ->
        val bands = values.equalizerBands.toMutableList()
        while (bands.size < bandCount) {
            bands.add(0)
        }
        if (band in bands.indices) {
            bands[band] = level
        }
        values.copy(equalizerEnabled = true, equalizerPreset = -1, equalizerBands = bands)
    }

    fun setBassBoost(strength: Int) = update {
        it.copy(equalizerEnabled = true, bassBoost = strength.coerceIn(0, 1000))
    }

    fun setQualityWifi(quality: YouTubeMusicClient.Quality) = update { it.copy(qualityWifi = quality) }

    fun setQualityMobile(quality: YouTubeMusicClient.Quality) =
        update { it.copy(qualityMobile = quality) }

    fun setCrossfadeSeconds(seconds: Int) =
        update { it.copy(crossfadeSeconds = seconds.coerceIn(0, MAX_CROSSFADE_SECONDS)) }

    fun setNormalizeVolume(enabled: Boolean) = update { it.copy(normalizeVolume = enabled) }

    fun resetEqualizer() = update {
        it.copy(equalizerPreset = -1, equalizerBands = listOf(), bassBoost = 0)
    }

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
        equalizerEnabled = preferences.getBoolean(KEY_EQUALIZER_ENABLED, false),
        equalizerPreset = preferences.getString(KEY_EQUALIZER_PRESET, null)?.toIntOrNull() ?: -1,
        equalizerBands = preferences.getString(KEY_EQUALIZER_BANDS, null)
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
            .orEmpty(),
        bassBoost = preferences.getString(KEY_BASS_BOOST, null)?.toIntOrNull() ?: 0,
        qualityWifi = quality(KEY_QUALITY_WIFI, YouTubeMusicClient.Quality.HIGH),
        qualityMobile = quality(KEY_QUALITY_MOBILE, YouTubeMusicClient.Quality.NORMAL),
        crossfadeSeconds = preferences.getString(KEY_CROSSFADE, null)?.toIntOrNull() ?: 0,
        normalizeVolume = preferences.getBoolean(KEY_NORMALIZE_VOLUME, true),
    )

    private fun quality(key: String, default: YouTubeMusicClient.Quality) =
        preferences.getString(key, null)
            ?.let { name -> YouTubeMusicClient.Quality.entries.firstOrNull { it.name == name } }
            ?: default

    private fun save(values: Values) {
        preferences.edit()
            .putString(KEY_REGION, values.region)
            .putString(KEY_LANGUAGE, values.language)
            .putBoolean(KEY_AUTOPLAY, values.autoplay)
            .putString(KEY_RADIO_COUNTRY, values.radioCountry)
            .putBoolean(KEY_EQUALIZER_ENABLED, values.equalizerEnabled)
            .putString(KEY_EQUALIZER_PRESET, values.equalizerPreset.toString())
            .putString(KEY_EQUALIZER_BANDS, values.equalizerBands.joinToString(","))
            .putString(KEY_BASS_BOOST, values.bassBoost.toString())
            .putString(KEY_QUALITY_WIFI, values.qualityWifi.name)
            .putString(KEY_QUALITY_MOBILE, values.qualityMobile.name)
            .putString(KEY_CROSSFADE, values.crossfadeSeconds.toString())
            .putBoolean(KEY_NORMALIZE_VOLUME, values.normalizeVolume)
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
        private const val KEY_EQUALIZER_ENABLED = "equalizer_enabled"
        private const val KEY_EQUALIZER_PRESET = "equalizer_preset"
        private const val KEY_EQUALIZER_BANDS = "equalizer_bands"
        private const val KEY_BASS_BOOST = "bass_boost"
        private const val KEY_QUALITY_WIFI = "quality_wifi"
        private const val KEY_QUALITY_MOBILE = "quality_mobile"
        private const val KEY_CROSSFADE = "crossfade_seconds"
        private const val KEY_NORMALIZE_VOLUME = "normalize_volume"

        const val MAX_CROSSFADE_SECONDS = 12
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
