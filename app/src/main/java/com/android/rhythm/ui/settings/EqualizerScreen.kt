package com.android.rhythm.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.playback.AudioEffects
import com.android.rhythm.ui.LocalAppActions
import com.android.rhythm.ui.components.MessageBox
import java.util.Locale

@Composable
fun EqualizerScreen() {
    val settings by Rhythm.settings.values.collectAsStateWithLifecycle()
    val capabilities by AudioEffects.capabilities.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { actions.back() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                )
            }
            Text(
                text = stringResource(R.string.equalizer),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = settings.equalizerEnabled,
                onCheckedChange = { Rhythm.settings.setEqualizerEnabled(it) },
            )
        }

        val caps = capabilities
        if (caps == null) {
            // The effects exist once the player has an audio session
            MessageBox(
                message = stringResource(R.string.equalizer_not_ready),
                icon = Icons.Rounded.Equalizer,
            )
        } else {
            EqualizerControls(caps)
        }
    }
}

@Composable
private fun EqualizerControls(caps: AudioEffects.Capabilities) {
    val settings by Rhythm.settings.values.collectAsStateWithLifecycle()

    val levels: List<Int> = remember(settings.equalizerPreset, settings.equalizerBands, caps) {
        when {
            settings.equalizerPreset >= 0 ->
                AudioEffects.presetLevels(settings.equalizerPreset)
                    ?: List(caps.bands.size) { 0 }

            else -> List(caps.bands.size) { settings.equalizerBands.getOrElse(it) { 0 } }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        // Presets
        if (caps.presets.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = settings.equalizerPreset < 0,
                        onClick = {
                            Rhythm.settings.setEqualizerPreset(-1, levels)
                        },
                        label = { Text(stringResource(R.string.equalizer_custom)) },
                    )
                }
                items(caps.presets.size) { index ->
                    FilterChip(
                        selected = settings.equalizerPreset == index,
                        onClick = {
                            Rhythm.settings.setEqualizerPreset(
                                index,
                                AudioEffects.presetLevels(index),
                            )
                        },
                        label = { Text(caps.presets[index]) },
                    )
                }
            }
        }

        // Bands
        caps.bands.forEachIndexed { index, band ->
            val level = levels.getOrElse(index) { 0 }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatFrequency(band.centerHz),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.width(64.dp),
                )
                Slider(
                    value = level.toFloat(),
                    onValueChange = { value ->
                        Rhythm.settings.setEqualizerBand(
                            index,
                            value.toInt(),
                            caps.bands.size,
                        )
                    },
                    valueRange = caps.minLevel.toFloat()..caps.maxLevel.toFloat(),
                    enabled = settings.equalizerEnabled,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatDecibels(level),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(56.dp),
                )
            }
        }

        // Bass boost
        if (caps.hasBassBoost) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.equalizer_bass_boost),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Slider(
                    value = settings.bassBoost.toFloat(),
                    onValueChange = { Rhythm.settings.setBassBoost(it.toInt()) },
                    valueRange = 0f..1000f,
                    enabled = settings.equalizerEnabled,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "%${settings.bassBoost / 10}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(56.dp),
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        OutlinedButton(
            onClick = { Rhythm.settings.resetEqualizer() },
            modifier = Modifier.padding(horizontal = 20.dp),
        ) {
            Text(stringResource(R.string.equalizer_reset))
        }
    }
}

private fun formatFrequency(hz: Int): String = when {
    hz >= 1000 -> String.format(Locale.getDefault(), "%.1f kHz", hz / 1000f)
        .replace(",0 ", " ").replace(".0 ", " ")

    else -> "$hz Hz"
}

private fun formatDecibels(millibels: Int): String =
    String.format(Locale.getDefault(), "%+.1f dB", millibels / 100f)
