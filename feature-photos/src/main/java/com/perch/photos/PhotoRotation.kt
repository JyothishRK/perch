package com.perch.photos

import kotlin.random.Random

/**
 * Pure next/previous logic over photo indices [0, size). Shuffle draws from a shuffled "bag" so every
 * photo shows once per cycle and never twice in a row; previous/next replay a capped history.
 */
class PhotoRotation(size: Int, private val shuffle: Boolean, private val random: Random = Random.Default) {
    private val history = ArrayList<Int>()
    private var pos = -1
    private val bag = ArrayDeque<Int>()
    private var size = size

    /** Adds photos [size, newSize) without resetting history; in shuffle they join the current cycle. */
    fun grow(newSize: Int) {
        if (newSize <= size) return
        if (shuffle && bag.isNotEmpty()) {
            val mixed = (bag + (size until newSize)).shuffled(random)
            bag.clear()
            bag.addAll(mixed)
        }
        size = newSize
    }

    val current: Int? get() = history.getOrNull(pos)

    fun next(): Int? {
        if (size == 0) return null
        if (pos < history.lastIndex) return history[++pos]
        history.add(draw())
        pos++
        if (history.size > MAX_HISTORY) { history.removeAt(0); pos-- }
        return history[pos]
    }

    /** Steps back through history; stays on the oldest remembered photo at the start. */
    fun previous(): Int? {
        if (pos > 0) pos--
        return current
    }

    private fun draw(): Int {
        val last = history.lastOrNull()
        if (!shuffle) return ((last ?: -1) + 1) % size
        if (bag.isEmpty()) {
            bag.addAll((0 until size).shuffled(random))
            if (size > 1 && bag.first() == last) bag.addLast(bag.removeFirst())
        }
        return bag.removeFirst()
    }

    companion object { const val MAX_HISTORY = 50 }
}
