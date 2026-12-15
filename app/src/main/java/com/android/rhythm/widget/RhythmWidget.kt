package com.android.rhythm.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.widget.RemoteViews
import com.android.rhythm.R
import com.android.rhythm.Rhythm
import com.android.rhythm.data.model.Song
import com.android.rhythm.ui.MainActivity

/**
 * Home screen widget: cover, song, artist and previous / play-pause / next.
 *
 * The playback service sends it what's playing ([update]); its buttons go through the app's
 * player connection, which starts the playback service if needed.
 */
open class RhythmWidget : AppWidgetProvider() {
    /**
     * A song suggested under the player of the large widget.
     */
    data class Suggestion(
        val song: Song,
        /** Its place in the queue, null when it isn't queued (then tapping plays it) */
        val queueIndex: Int?,
        val thumbnail: Bitmap? = null,
    )

    /**
     * What the widgets show.
     */
    data class Content(
        val title: String? = null,
        val artist: String? = null,
        /** Rounded cover */
        val artwork: Bitmap? = null,
        /** Cover blurred and tinted ([WidgetArt.background]) */
        val background: Bitmap? = null,
        val isPlaying: Boolean = false,
        /** Next songs, for the large widget */
        val suggestions: List<Suggestion> = listOf(),
    )

    /** Whether this is the large widget, with suggestions */
    protected open val isLarge = false

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val content = lastContent.takeIf { it.title != null } ?: idleContent()
        appWidgetIds.forEach { id ->
            appWidgetManager.updateAppWidget(id, views(context, content, isLarge))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        when (intent.action) {
            ACTION_PLAY_PAUSE -> Rhythm.player.togglePlayPause()
            ACTION_NEXT -> Rhythm.player.next()
            ACTION_PREVIOUS -> Rhythm.player.previous()
            ACTION_SUGGESTION -> {
                val index = intent.getIntExtra(EXTRA_INDEX, -1)
                val suggestion = lastContent.suggestions.getOrNull(index)
                    ?: idleContent().suggestions.getOrNull(index)
                    ?: return
                when (val queueIndex = suggestion.queueIndex) {
                    // Similar songs follow it (autoplay)
                    null -> Rhythm.player.play(
                        listOf(suggestion.song),
                        source = context.getString(R.string.widget_suggestions),
                    )

                    else -> Rhythm.player.skipToQueueItem(queueIndex)
                }
            }
        }
    }

    companion object {
        private const val ACTION_PLAY_PAUSE = "com.android.rhythm.widget.PLAY_PAUSE"
        private const val ACTION_NEXT = "com.android.rhythm.widget.NEXT"
        private const val ACTION_PREVIOUS = "com.android.rhythm.widget.PREVIOUS"
        private const val ACTION_SUGGESTION = "com.android.rhythm.widget.SUGGESTION"
        private const val EXTRA_INDEX = "index"

        const val SUGGESTION_COUNT = 5

        @Volatile
        private var lastContent = Content()

        /**
         * Nothing playing: suggest the last songs played.
         */
        private fun idleContent() = Content(
            suggestions = Rhythm.library.library.value.history
                .take(SUGGESTION_COUNT)
                .map { Suggestion(it, null) },
        )

        /**
         * Show [content] on all the widgets.
         */
        fun update(context: Context, content: Content) {
            if (content == lastContent) {
                return
            }
            lastContent = content

            val manager = AppWidgetManager.getInstance(context)
            val shown = content.takeIf { it.title != null } ?: idleContent()

            listOf(
                RhythmWidget::class.java to false,
                RhythmWidgetLarge::class.java to true,
            ).forEach { (provider, large) ->
                val ids = manager.getAppWidgetIds(ComponentName(context, provider))
                if (ids.isNotEmpty()) {
                    val views = views(context, shown, large)
                    ids.forEach { manager.updateAppWidget(it, views) }
                }
            }
        }

        private fun views(context: Context, content: Content, large: Boolean) = RemoteViews(
            context.packageName,
            if (large) R.layout.widget_player_large else R.layout.widget_player,
        ).apply {
            val title = content.title
            setTextViewText(
                R.id.widget_title,
                title ?: context.getString(R.string.app_name),
            )
            setTextViewText(
                R.id.widget_artist,
                when (title) {
                    null -> context.getString(R.string.widget_idle)
                    else -> content.artist.orEmpty()
                },
            )

            when (val artwork = content.artwork) {
                null -> setImageViewResource(R.id.widget_artwork, R.drawable.ic_widget_artwork)
                else -> setImageViewBitmap(R.id.widget_artwork, artwork)
            }
            when (val background = content.background) {
                null -> setImageViewResource(
                    R.id.widget_background,
                    R.drawable.widget_background_default,
                )

                else -> setImageViewBitmap(R.id.widget_background, background)
            }
            setTextViewText(
                R.id.widget_label,
                context.getString(
                    when {
                        title == null -> R.string.widget_label
                        content.isPlaying -> R.string.now_playing
                        else -> R.string.widget_paused
                    }
                ),
            )

            setImageViewResource(
                R.id.widget_play_pause,
                if (content.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            )
            setContentDescription(
                R.id.widget_play_pause,
                context.getString(if (content.isPlaying) R.string.pause else R.string.play),
            )

            setOnClickPendingIntent(R.id.widget_play_pause, action(context, ACTION_PLAY_PAUSE))
            setOnClickPendingIntent(R.id.widget_next, action(context, ACTION_NEXT))
            setOnClickPendingIntent(R.id.widget_previous, action(context, ACTION_PREVIOUS))
            setOnClickPendingIntent(R.id.widget_player, openApp(context, title != null))

            if (large) {
                setSuggestions(context, content.suggestions)
            }
        }

        private fun RemoteViews.setSuggestions(context: Context, suggestions: List<Suggestion>) {
            setTextViewText(
                R.id.widget_suggestions_title,
                context.getString(
                    when (suggestions.firstOrNull()?.queueIndex) {
                        null -> R.string.widget_recent
                        else -> R.string.widget_suggestions
                    }
                ),
            )
            setViewVisibility(
                R.id.widget_suggestions_empty,
                if (suggestions.isEmpty()) View.VISIBLE else View.GONE,
            )

            SUGGESTION_ROWS.forEachIndexed { index, row ->
                val suggestion = suggestions.getOrNull(index)
                if (suggestion == null) {
                    setViewVisibility(row.root, View.GONE)
                    return@forEachIndexed
                }

                setViewVisibility(row.root, View.VISIBLE)
                setTextViewText(row.title, suggestion.song.title)
                setTextViewText(row.artist, suggestion.song.artist.orEmpty())
                when (val thumbnail = suggestion.thumbnail) {
                    null -> setImageViewResource(row.thumbnail, R.drawable.ic_widget_artwork)
                    else -> setImageViewBitmap(row.thumbnail, thumbnail)
                }
                setOnClickPendingIntent(
                    row.root,
                    PendingIntent.getBroadcast(
                        context,
                        REQUEST_SUGGESTION + index,
                        Intent(context, RhythmWidget::class.java)
                            .setAction(ACTION_SUGGESTION)
                            .putExtra(EXTRA_INDEX, index),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
        }

        private class Row(val root: Int, val thumbnail: Int, val title: Int, val artist: Int)

        private val SUGGESTION_ROWS = listOf(
            Row(R.id.widget_s1, R.id.widget_s1_thumbnail, R.id.widget_s1_title, R.id.widget_s1_artist),
            Row(R.id.widget_s2, R.id.widget_s2_thumbnail, R.id.widget_s2_title, R.id.widget_s2_artist),
            Row(R.id.widget_s3, R.id.widget_s3_thumbnail, R.id.widget_s3_title, R.id.widget_s3_artist),
            Row(R.id.widget_s4, R.id.widget_s4_thumbnail, R.id.widget_s4_title, R.id.widget_s4_artist),
            Row(R.id.widget_s5, R.id.widget_s5_thumbnail, R.id.widget_s5_title, R.id.widget_s5_artist),
        )

        private const val REQUEST_SUGGESTION = 100

        private fun openApp(context: Context, openPlayer: Boolean) = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .setAction(if (openPlayer) MainActivity.ACTION_OPEN_PLAYER else Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun action(context: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                action.hashCode(),
                Intent(context, RhythmWidget::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}

/**
 * The large widget: the player and the next songs under it.
 */
class RhythmWidgetLarge : RhythmWidget() {
    override val isLarge = true
}
