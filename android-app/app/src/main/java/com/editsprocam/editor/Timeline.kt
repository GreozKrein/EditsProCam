package com.editsprocam.editor

import com.editsprocam.data.ClipEntity

enum class Aspect(val label: String, val ratio: Float) {
    R916("9:16", 9f / 16f), R34("3:4", 3f / 4f), R11("1:1", 1f), R169("16:9", 16f / 9f)
}

/** One piece on the timeline: a trimmed window of a recorded take. */
data class TClip(
    val uid: Long,
    val clip: ClipEntity,
    val startMs: Long,
    val endMs: Long,
    val volume: Float = 1f,
    val speed: Float = 1f,
) {
    /** Duration on the timeline after speed change. */
    val effMs: Float get() = (endMs - startMs) / speed
}

/** Maps a global timeline position to (clip index, position inside the clipped item). */
fun locate(list: List<TClip>, globalMs: Float): Pair<Int, Long> {
    var acc = 0f
    list.forEachIndexed { i, c ->
        if (globalMs < acc + c.effMs || i == list.lastIndex) {
            return i to ((globalMs - acc).coerceAtLeast(0f) * c.speed).toLong().coerceAtMost(c.endMs - c.startMs)
        }
        acc += c.effMs
    }
    return 0 to 0L
}

fun totalMs(list: List<TClip>): Float = list.sumOf { it.effMs.toDouble() }.toFloat()
