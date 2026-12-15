package com.android.rhythm.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlin.math.max

/**
 * Pictures for the widget, drawn from the song's cover: widgets can't blur or tint by
 * themselves.
 */
object WidgetArt {
    private const val BACKGROUND_WIDTH = 720
    private const val BACKGROUND_HEIGHT = 300
    private const val BACKGROUND_RADIUS = 56f

    private const val ARTWORK_SIZE = 256
    private const val ARTWORK_RADIUS = 40f

    /**
     * The widget's background: the cover blurred, washed with its colors, rounded.
     */
    fun background(artwork: Bitmap): Bitmap {
        val width = BACKGROUND_WIDTH
        val height = BACKGROUND_HEIGHT
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)

        canvas.clipPath(roundedPath(width.toFloat(), height.toFloat(), BACKGROUND_RADIUS))

        // Blurred cover: shrunk to a few pixels then stretched back
        val tiny = Bitmap.createScaledBitmap(artwork, BLUR_SIZE, BLUR_SIZE, true)
        val side = max(width, height)
        val blurred = Bitmap.createScaledBitmap(tiny, side, side, true)
        canvas.drawBitmap(blurred, 0f, (height - side) / 2f, null)

        // Its colors, darker on the right side where the buttons are
        val palette = Palette.from(artwork).generate()
        val vibrant = palette.vibrantSwatch?.rgb
            ?: palette.dominantSwatch?.rgb
            ?: DEFAULT_COLOR
        val dark = palette.darkVibrantSwatch?.rgb
            ?: palette.darkMutedSwatch?.rgb
            ?: ColorUtils.blendARGB(vibrant, Color.BLACK, 0.6f)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    ColorUtils.setAlphaComponent(darken(vibrant, 0.35f), 0xB0),
                    ColorUtils.setAlphaComponent(darken(dark, 0.55f), 0xE6),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

        // A light shade so white text always reads
        canvas.drawColor(ColorUtils.setAlphaComponent(Color.BLACK, 0x26))

        tiny.recycle()
        blurred.recycle()
        return result
    }

    /**
     * The cover with rounded corners.
     */
    fun artwork(artwork: Bitmap): Bitmap {
        val size = ARTWORK_SIZE
        val result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.clipPath(roundedPath(size.toFloat(), size.toFloat(), ARTWORK_RADIUS))

        // Center crop
        val scale = max(size.toFloat() / artwork.width, size.toFloat() / artwork.height)
        val scaledWidth = artwork.width * scale
        val scaledHeight = artwork.height * scale
        val left = (size - scaledWidth) / 2f
        val top = (size - scaledHeight) / 2f
        canvas.drawBitmap(
            artwork,
            null,
            RectF(left, top, left + scaledWidth, top + scaledHeight),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
        )
        return result
    }

    private fun roundedPath(width: Float, height: Float, radius: Float) = Path().apply {
        addRoundRect(RectF(0f, 0f, width, height), radius, radius, Path.Direction.CW)
    }

    private fun darken(color: Int, amount: Float) =
        ColorUtils.blendARGB(color, Color.BLACK, amount)

    private const val BLUR_SIZE = 10
    private const val DEFAULT_COLOR = 0xFFFF8A65.toInt()
}
