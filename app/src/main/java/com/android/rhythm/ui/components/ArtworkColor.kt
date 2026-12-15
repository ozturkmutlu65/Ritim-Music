package com.android.rhythm.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The main color of a cover, darkened enough for white text on top of it. Animated, so
 * switching songs fades the background.
 */
@Composable
fun rememberArtworkColor(url: String?, fallback: Color): Color {
    val context = LocalContext.current
    var extracted by remember { mutableStateOf<Color?>(null) }

    LaunchedEffect(url) {
        if (url == null) {
            extracted = null
            return@LaunchedEffect
        }

        val color = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .size(PALETTE_SIZE)
                    .allowHardware(false)
                    .build()
                val bitmap = context.imageLoader.execute(request).image?.toBitmap()
                    ?: return@runCatching null

                val palette = Palette.from(bitmap).generate()
                val argb = palette.vibrantSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                    ?: palette.mutedSwatch?.rgb
                    ?: return@runCatching null

                darken(argb)
            }.getOrNull()
        }

        extracted = color?.let { Color(it) }
    }

    val animated by animateColorAsState(
        targetValue = extracted ?: fallback,
        animationSpec = tween(durationMillis = 600),
        label = "artworkColor",
    )
    return animated
}

/**
 * Keep the hue, cap the lightness so white text stays readable.
 */
private fun darken(argb: Int): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(argb, hsl)
    hsl[2] = hsl[2].coerceIn(0.18f, 0.32f)
    hsl[1] = hsl[1].coerceAtMost(0.65f)
    return ColorUtils.HSLToColor(hsl)
}

private const val PALETTE_SIZE = 128
