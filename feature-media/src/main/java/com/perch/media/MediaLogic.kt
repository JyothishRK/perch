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

/** BUFFERING, CONNECTING and skipping are still "playing" from the user's point of view; only PAUSED/STOPPED/NONE/ERROR are not. */
fun isActiveState(state: Int?): Boolean = when (state) {
    PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING,
    PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING,
    PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS, PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM,
    -> true
    else -> false
}

fun canSkipNext(actions: Long) = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L
fun canSkipPrevious(actions: Long) = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L

/** Pause when active and the session allows it (pause or toggle); otherwise play. */
fun shouldPause(active: Boolean, actions: Long): Boolean =
    active && (actions == 0L || actions and (PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE) != 0L)

fun volumeFraction(current: Int, max: Int): Float = if (max <= 0) 0f else (current.toFloat() / max).coerceIn(0f, 1f)
fun volumeSteps(fraction: Float, max: Int): Int = Math.round(fraction.coerceIn(0f, 1f) * max)

/** Longest edge to keep for album art; the screen shows it at about 400 dp. */
fun artScale(w: Int, h: Int, maxEdge: Int = 1024): Float = maxOf(w, h).let { if (it <= maxEdge) 1f else maxEdge.toFloat() / it }
