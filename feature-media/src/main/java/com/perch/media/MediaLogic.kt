package com.perch.media

import android.media.session.PlaybackState

/** Playing session wins; otherwise the first one. Input is in MediaSessionManager order (most recently active first). */
fun <T> pickSession(sessions: List<T>, isPlaying: (T) -> Boolean): T? =
    sessions.firstOrNull(isPlaying) ?: sessions.firstOrNull()

/** Extrapolates playback position to [now] (same clock as [updateTime], elapsedRealtime). */
fun computePosition(position: Long, updateTime: Long, now: Long, speed: Float, playing: Boolean, duration: Long): Long {
    val base = if (position == PlaybackState.PLAYBACK_POSITION_UNKNOWN) 0L else position
    val p = if (playing) base + ((now - updateTime) * speed).toLong() else base
    return if (duration > 0) p.coerceIn(0L, duration) else p.coerceAtLeast(0L)
}

fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
