package com.android.ritim.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.android.ritim.R
import com.android.ritim.Ritim
import com.android.ritim.ui.MainActivity

/**
 * Home screen widget: cover, song, artist and previous / play-pause / next.
 *
 * The playback service sends it what's playing ([update]); its buttons go through the app's
 * player connection, which starts the playback service if needed.
 */
class RitimWidget : AppWidgetProvider() {
    /**
     * What the widget shows.
     */
    data class Content(
        val title: String? = null,
        val artist: String? = null,
        /** Rounded cover */
        val artwork: Bitmap? = null,
        /** Cover blurred and tinted ([WidgetArt.background]) */
        val background: Bitmap? = null,
        val isPlaying: Boolean = false,
    )

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { id ->
            appWidgetManager.updateAppWidget(id, views(context, lastContent))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        when (intent.action) {
            ACTION_PLAY_PAUSE -> Ritim.player.togglePlayPause()
            ACTION_NEXT -> Ritim.player.next()
            ACTION_PREVIOUS -> Ritim.player.previous()
        }
    }

    companion object {
        private const val ACTION_PLAY_PAUSE = "com.android.ritim.widget.PLAY_PAUSE"
        private const val ACTION_NEXT = "com.android.ritim.widget.NEXT"
        private const val ACTION_PREVIOUS = "com.android.ritim.widget.PREVIOUS"

        @Volatile
        private var lastContent = Content()

        /**
         * Show [content] on all the widgets.
         */
        fun update(context: Context, content: Content) {
            if (content == lastContent) {
                return
            }
            lastContent = content

            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RitimWidget::class.java))
            if (ids.isEmpty()) {
                return
            }
            val views = views(context, content)
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun views(context: Context, content: Content) =
            RemoteViews(context.packageName, R.layout.widget_player).apply {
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
                setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(
                        context,
                        0,
                        Intent(context, MainActivity::class.java)
                            .setAction(
                                when (title) {
                                    null -> Intent.ACTION_MAIN
                                    else -> MainActivity.ACTION_OPEN_PLAYER
                                }
                            )
                            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }

        private fun action(context: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                action.hashCode(),
                Intent(context, RitimWidget::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
