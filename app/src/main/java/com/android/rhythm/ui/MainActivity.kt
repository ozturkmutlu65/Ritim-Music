package com.android.rhythm.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.rhythm.Rhythm
import com.android.rhythm.ui.theme.RhythmTheme
import com.android.rhythm.ui.theme.isDark

class MainActivity : ComponentActivity() {
    /**
     * Set when opened from the media notification: show the player.
     */
    private var openPlayerRequest by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        Rhythm.player.connect()

        // Download progress shows in a notification (media controls don't need the permission)
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }

        if (savedInstanceState == null && intent?.action == ACTION_OPEN_PLAYER) {
            openPlayerRequest++
        }

        setContent {
            val settings by Rhythm.settings.values.collectAsStateWithLifecycle()
            val dark = settings.isDark()

            // Light or dark system bar icons to match the app theme, not the system one
            LaunchedEffect(dark) {
                val style = when (dark) {
                    true -> SystemBarStyle.dark(Color.TRANSPARENT)
                    false -> SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            RhythmTheme(settings) {
                RhythmApp(openPlayerRequest = openPlayerRequest)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_OPEN_PLAYER) {
            openPlayerRequest++
        }
    }

    override fun onStart() {
        super.onStart()
        Rhythm.player.connect()
    }

    companion object {
        const val ACTION_OPEN_PLAYER = "com.android.rhythm.action.OPEN_PLAYER"
    }
}
