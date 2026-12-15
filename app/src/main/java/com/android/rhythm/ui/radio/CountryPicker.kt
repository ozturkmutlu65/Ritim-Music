package com.android.rhythm.ui.radio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.RadioCatalog
import com.android.rhythm.data.RadioRepository
import com.android.rhythm.data.Result
import java.util.Locale

/**
 * Flag emoji of a country code: "TR" is 🇹🇷, the world 🌍.
 */
fun countryFlag(code: String): String {
    if (code == RadioRepository.WORLD || code.length != 2) {
        return "🌍"
    }
    return code.uppercase(Locale.ROOT).map { char ->
        String(Character.toChars(0x1F1E6 + (char - 'A')))
    }.joinToString("")
}

/**
 * Name of a country in the device language: "TR" is "Türkiye".
 */
@Composable
fun countryName(code: String): String = when (code) {
    RadioRepository.WORLD -> stringResource(R.string.radio_world)
    else -> displayCountry(code)
}

private fun displayCountry(code: String): String = runCatching {
    Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.getDefault())
}.getOrNull()?.takeIf { it.isNotBlank() } ?: code

/**
 * The radio page's country, tap to change it.
 */
@Composable
fun CountryButton(countryCode: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick) {
        Text(text = countryFlag(countryCode))
        Spacer(Modifier.width(6.dp))
        Text(
            text = countryName(countryCode),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 140.dp),
        )
        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
    }
}

/**
 * All the countries with radio stations, searchable, "whole world" first.
 */
@Composable
fun CountryPickerDialog(
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var countries by remember { mutableStateOf<List<RadioRepository.Country>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        when (val result = Rhythm.radio.countries()) {
            is Result.Success -> countries = result.data
            is Result.Failure -> failed = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.radio_choose_country)) },
        text = {
            Column {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = { Text(stringResource(R.string.radio_search_country)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))

                val list = countries
                when {
                    failed -> Text(
                        text = stringResource(R.string.radio_error),
                        modifier = Modifier.padding(vertical = 16.dp),
                    )

                    list == null -> Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }

                    else -> {
                        val query = RadioCatalog.normalize(filter)
                        val named = list.map { it to displayCountry(it.code) }
                            .filter { (country, name) ->
                                query.isEmpty() ||
                                        RadioCatalog.normalize(name).contains(query) ||
                                        country.code.equals(query, ignoreCase = true)
                            }
                            .sortedWith(
                                compareByDescending<Pair<RadioRepository.Country, String>> {
                                    it.first.code == selected
                                }.thenBy { RadioCatalog.normalize(it.second) }
                            )

                        LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                            if (query.isEmpty()) {
                                item(key = RadioRepository.WORLD) {
                                    CountryRow(
                                        flag = countryFlag(RadioRepository.WORLD),
                                        name = stringResource(R.string.radio_world),
                                        count = null,
                                        isSelected = selected == RadioRepository.WORLD,
                                        onClick = { onSelect(RadioRepository.WORLD) },
                                    )
                                }
                            }
                            items(named, key = { it.first.code }) { (country, name) ->
                                CountryRow(
                                    flag = countryFlag(country.code),
                                    name = name,
                                    count = country.stationCount,
                                    isSelected = selected == country.code,
                                    onClick = { onSelect(country.code) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun CountryRow(
    flag: String,
    name: String,
    count: Int?,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = flag, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = when (isSelected) {
                    true -> MaterialTheme.colorScheme.primary
                    false -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            count?.let {
                Text(
                    text = pluralStringResource(R.plurals.station_count, it, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
