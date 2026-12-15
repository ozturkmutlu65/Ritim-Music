package com.android.rhythm.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.Settings
import com.android.rhythm.data.youtube.YouTubeMusicClient
import com.android.rhythm.ui.LocalAppActions
import com.android.rhythm.ui.Routes
import com.android.rhythm.ui.detail.ConfirmDialog
import java.util.Locale

private val LANGUAGES = listOf(
    "tr", "en", "de", "fr", "es", "it", "pt", "nl", "ru", "uk", "ar", "fa", "az", "ja", "ko",
    "zh", "hi", "id", "pl", "sv",
)

@Composable
fun SettingsScreen() {
    val settings by Rhythm.settings.values.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current
    val context = LocalContext.current

    var pickingRegion by remember { mutableStateOf(false) }
    var pickingLanguage by remember { mutableStateOf(false) }
    var pickingTheme by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var pickingCrossfade by remember { mutableStateOf(false) }
    var pickingQualityWifi by remember { mutableStateOf(false) }
    var pickingQualityMobile by remember { mutableStateOf(false) }

    val displayLocale = Locale.getDefault()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { actions.back() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                )
            }
            Text(
                text = stringResource(R.string.settings),
                style = MaterialTheme.typography.titleLarge,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            GroupTitle(stringResource(R.string.settings_content))
            ClickRow(
                title = stringResource(R.string.settings_region),
                summary = regionLocale(settings.region).getDisplayCountry(displayLocale)
                    .ifEmpty { settings.region },
                onClick = { pickingRegion = true },
            )
            ClickRow(
                title = stringResource(R.string.settings_language),
                summary = Locale.forLanguageTag(settings.language).getDisplayLanguage(displayLocale)
                    .replaceFirstChar { it.titlecase(displayLocale) },
                onClick = { pickingLanguage = true },
            )

            GroupTitle(stringResource(R.string.settings_playback))
            SwitchRow(
                title = stringResource(R.string.settings_autoplay),
                summary = stringResource(R.string.settings_autoplay_summary),
                checked = settings.autoplay,
                onCheckedChange = { Rhythm.settings.setAutoplay(it) },
            )
            SwitchRow(
                title = stringResource(R.string.settings_stop_on_close),
                summary = stringResource(R.string.settings_stop_on_close_summary),
                checked = settings.stopOnTaskRemoved,
                onCheckedChange = { Rhythm.settings.setStopOnTaskRemoved(it) },
            )
            ClickRow(
                title = stringResource(R.string.settings_crossfade),
                summary = when (settings.crossfadeSeconds) {
                    0 -> stringResource(R.string.settings_crossfade_off)
                    else -> stringResource(R.string.seconds_short, settings.crossfadeSeconds)
                },
                onClick = { pickingCrossfade = true },
            )
            SwitchRow(
                title = stringResource(R.string.settings_normalize),
                summary = stringResource(R.string.settings_normalize_summary),
                checked = settings.normalizeVolume,
                onCheckedChange = { Rhythm.settings.setNormalizeVolume(it) },
            )
            ClickRow(
                title = stringResource(R.string.settings_quality_wifi),
                summary = stringResource(settings.qualityWifi.label()),
                onClick = { pickingQualityWifi = true },
            )
            ClickRow(
                title = stringResource(R.string.settings_quality_mobile),
                summary = stringResource(settings.qualityMobile.label()),
                onClick = { pickingQualityMobile = true },
            )

            ClickRow(
                title = stringResource(R.string.equalizer),
                summary = stringResource(
                    if (settings.equalizerEnabled) R.string.equalizer_on else R.string.equalizer_off
                ),
                onClick = { actions.navigate(Routes.EQUALIZER) },
            )

            GroupTitle(stringResource(R.string.settings_appearance))
            ClickRow(
                title = stringResource(R.string.settings_theme),
                summary = stringResource(settings.themeMode.label()),
                onClick = { pickingTheme = true },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SwitchRow(
                    title = stringResource(R.string.settings_dynamic_color),
                    summary = stringResource(R.string.settings_dynamic_color_summary),
                    checked = settings.dynamicColor,
                    onCheckedChange = { Rhythm.settings.setDynamicColor(it) },
                )
            }
            SwitchRow(
                title = stringResource(R.string.settings_pure_black),
                summary = stringResource(R.string.settings_pure_black_summary),
                checked = settings.pureBlack,
                onCheckedChange = { Rhythm.settings.setPureBlack(it) },
            )

            GroupTitle(stringResource(R.string.settings_data))
            ClickRow(
                title = stringResource(R.string.clear_history),
                summary = stringResource(R.string.clear_history_summary),
                onClick = { confirmClearHistory = true },
            )
            ClickRow(
                title = stringResource(R.string.clear_search_history),
                summary = null,
                onClick = {
                    Rhythm.settings.clearSearchHistory()
                    actions.toast(R.string.cleared)
                },
            )

            GroupTitle(stringResource(R.string.settings_about))
            val version = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull().orEmpty()
            ClickRow(
                title = stringResource(R.string.app_name),
                summary = stringResource(R.string.about_summary, version),
                onClick = {},
            )
        }
    }

    if (pickingRegion) {
        val regions = remember {
            Locale.getISOCountries()
                .map { code -> code to regionLocale(code).getDisplayCountry(displayLocale) }
                .sortedBy { it.second }
        }
        ChoiceDialog(
            title = stringResource(R.string.settings_region),
            options = regions,
            selected = settings.region,
            onSelect = {
                Rhythm.settings.setRegion(it)
                pickingRegion = false
            },
            onDismiss = { pickingRegion = false },
        )
    }

    if (pickingLanguage) {
        val languages = remember {
            LANGUAGES.map { code ->
                code to Locale.forLanguageTag(code).getDisplayLanguage(displayLocale)
                    .replaceFirstChar { it.titlecase(displayLocale) }
            }
        }
        ChoiceDialog(
            title = stringResource(R.string.settings_language),
            options = languages,
            selected = settings.language,
            onSelect = {
                Rhythm.settings.setLanguage(it)
                pickingLanguage = false
            },
            onDismiss = { pickingLanguage = false },
        )
    }

    if (pickingTheme) {
        ChoiceDialog(
            title = stringResource(R.string.settings_theme),
            options = Settings.ThemeMode.entries.map { it.name to stringResource(it.label()) },
            selected = settings.themeMode.name,
            onSelect = { name ->
                Settings.ThemeMode.entries.firstOrNull { it.name == name }
                    ?.let { Rhythm.settings.setThemeMode(it) }
                pickingTheme = false
            },
            onDismiss = { pickingTheme = false },
        )
    }

    if (pickingQualityWifi || pickingQualityMobile) {
        val wifi = pickingQualityWifi
        ChoiceDialog(
            title = stringResource(
                if (wifi) R.string.settings_quality_wifi else R.string.settings_quality_mobile
            ),
            options = YouTubeMusicClient.Quality.entries.map { it.name to stringResource(it.label()) },
            selected = (if (wifi) settings.qualityWifi else settings.qualityMobile).name,
            onSelect = { name ->
                YouTubeMusicClient.Quality.entries.firstOrNull { it.name == name }?.let {
                    if (wifi) Rhythm.settings.setQualityWifi(it) else Rhythm.settings.setQualityMobile(it)
                }
                pickingQualityWifi = false
                pickingQualityMobile = false
            },
            onDismiss = {
                pickingQualityWifi = false
                pickingQualityMobile = false
            },
        )
    }

    if (pickingCrossfade) {
        CrossfadeDialog(
            seconds = settings.crossfadeSeconds,
            onDismiss = { pickingCrossfade = false },
        )
    }

    if (confirmClearHistory) {
        ConfirmDialog(
            text = stringResource(R.string.clear_history_confirm),
            onConfirm = {
                Rhythm.library.clearHistory()
                confirmClearHistory = false
                actions.toast(R.string.cleared)
            },
            onDismiss = { confirmClearHistory = false },
        )
    }
}

private fun regionLocale(code: String): Locale =
    runCatching { Locale.Builder().setRegion(code).build() }.getOrDefault(Locale.ROOT)

private fun YouTubeMusicClient.Quality.label() = when (this) {
    YouTubeMusicClient.Quality.HIGH -> R.string.quality_high
    YouTubeMusicClient.Quality.NORMAL -> R.string.quality_normal
    YouTubeMusicClient.Quality.LOW -> R.string.quality_low
}

@Composable
private fun CrossfadeDialog(seconds: Int, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(seconds.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_crossfade)) },
        text = {
            Column {
                Text(
                    text = when (value.toInt()) {
                        0 -> stringResource(R.string.settings_crossfade_off)
                        else -> stringResource(R.string.seconds_short, value.toInt())
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                Slider(
                    value = value,
                    onValueChange = { value = it },
                    valueRange = 0f..Settings.MAX_CROSSFADE_SECONDS.toFloat(),
                    steps = Settings.MAX_CROSSFADE_SECONDS - 1,
                )
                Text(
                    text = stringResource(R.string.settings_crossfade_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    Rhythm.settings.setCrossfadeSeconds(value.toInt())
                    onDismiss()
                },
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

private fun Settings.ThemeMode.label() = when (this) {
    Settings.ThemeMode.SYSTEM -> R.string.theme_system
    Settings.ThemeMode.DARK -> R.string.theme_dark
    Settings.ThemeMode.LIGHT -> R.string.theme_light
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun ClickRow(title: String, summary: String?, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        summary?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    summary: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            summary?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ChoiceDialog(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(options, key = { it.first }) { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(value) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = label, modifier = Modifier.weight(1f))
                        if (value.equals(selected, ignoreCase = true)) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
