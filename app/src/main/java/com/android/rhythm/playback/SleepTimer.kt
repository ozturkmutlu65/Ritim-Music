package com.android.rhythm.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Stops the music after a while, or at the end of the current song. The playback service
 * does the stopping; this only holds what the user chose.
 */
object SleepTimer {
    sealed interface State {
        data object Off : State

        /** Pause at [endAtMs] ([SystemClock.elapsedRealtime] time) */
        data class Until(val endAtMs: Long) : State {
            val remainingMs: Long
                get() = (endAtMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        }

        /** Pause when the current song ends */
        data object EndOfSong : State
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state.asStateFlow()

    fun start(minutes: Int) {
        _state.value = State.Until(SystemClock.elapsedRealtime() + minutes * 60_000L)
    }

    fun startEndOfSong() {
        _state.value = State.EndOfSong
    }

    fun cancel() {
        _state.value = State.Off
    }
}
