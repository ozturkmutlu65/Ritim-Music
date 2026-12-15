package com.android.rhythm.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log
import com.android.rhythm.data.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The equalizer and bass boost on the player's audio session. The playback service attaches
 * them to its session; the settings say how they're set.
 */
object AudioEffects {
    data class Band(
        val index: Short,
        /** Center frequency in Hz */
        val centerHz: Int,
    )

    /**
     * What this device's equalizer can do, known once a session is attached.
     */
    data class Capabilities(
        val bands: List<Band>,
        /** Band level range in millibels */
        val minLevel: Short,
        val maxLevel: Short,
        val presets: List<String>,
        val hasBassBoost: Boolean,
    )

    private const val LOG_TAG = "AudioEffects"

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null

    private val _capabilities = MutableStateFlow<Capabilities?>(null)
    val capabilities: StateFlow<Capabilities?> = _capabilities.asStateFlow()

    /**
     * Put the effects on [audioSessionId], set as in [values].
     */
    @Synchronized
    fun attach(audioSessionId: Int, values: Settings.Values) {
        release()
        if (audioSessionId <= 0) {
            return
        }

        equalizer = runCatching { Equalizer(0, audioSessionId) }
            .onFailure { Log.e(LOG_TAG, "No equalizer on this device", it) }
            .getOrNull()
        bassBoost = runCatching { BassBoost(0, audioSessionId) }
            .onFailure { Log.w(LOG_TAG, "No bass boost on this device", it) }
            .getOrNull()
            ?.takeIf { it.strengthSupported }

        equalizer?.let { eq ->
            val range = eq.bandLevelRange
            _capabilities.value = Capabilities(
                bands = (0 until eq.numberOfBands).map { band ->
                    Band(band.toShort(), eq.getCenterFreq(band.toShort()) / 1000)
                },
                minLevel = range[0],
                maxLevel = range[1],
                presets = (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) },
                hasBassBoost = bassBoost != null,
            )
        }

        apply(values)
    }

    /**
     * Set the effects as in [values] (when they change in the settings).
     */
    @Synchronized
    fun apply(values: Settings.Values) {
        runCatching {
            equalizer?.let { eq ->
                eq.setEnabled(values.equalizerEnabled)
                when {
                    values.equalizerPreset >= 0 && values.equalizerPreset < eq.numberOfPresets ->
                        eq.usePreset(values.equalizerPreset.toShort())

                    else -> values.equalizerBands.forEachIndexed { index, level ->
                        if (index < eq.numberOfBands) {
                            eq.setBandLevel(index.toShort(), level.toShort())
                        }
                    }
                }
            }
            bassBoost?.let { boost ->
                boost.setEnabled(values.equalizerEnabled && values.bassBoost > 0)
                boost.setStrength(values.bassBoost.coerceIn(0, 1000).toShort())
            }
        }.onFailure { Log.e(LOG_TAG, "Failed to set the effects", it) }
    }

    /**
     * Band levels of a preset, to show it on the sliders.
     */
    @Synchronized
    fun presetLevels(preset: Int): List<Int>? = runCatching {
        val eq = equalizer ?: return null
        val wasEnabled = eq.enabled
        val current = (0 until eq.numberOfBands).map { eq.getBandLevel(it.toShort()).toInt() }
        eq.usePreset(preset.toShort())
        val levels = (0 until eq.numberOfBands).map { eq.getBandLevel(it.toShort()).toInt() }
        // Put back what was playing; apply() sets it properly right after
        current.forEachIndexed { index, level -> eq.setBandLevel(index.toShort(), level.toShort()) }
        eq.setEnabled(wasEnabled)
        levels
    }.getOrNull()

    @Synchronized
    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
    }
}
