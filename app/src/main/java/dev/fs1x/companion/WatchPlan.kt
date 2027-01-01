package dev.fs1x.companion

import kotlin.math.roundToInt

enum class WatchLook(val title: String, val about: String) {
    Still("Still", "The light stands still. This uses the least battery and leaves room for the biggest numbers."),
    Moving("Moving", "The light itself moves. The watch plays at most five pictures a second, so it can’t be as smooth as this screen.")
}
/** What the owner chose for a watch file. */
data class WatchBuild(val look: WatchLook = WatchLook.Moving, val fill: Boolean = true, val numbers: String = "Large", val pace: String = "Smooth") {
    companion object {
        val NUMBERS = linkedMapOf("Large" to 1f, "Medium" to .8f, "Small" to .62f)
        /** How far the light moves between two pictures. */
        val PACES = linkedMapOf("Calm" to .045f, "Smooth" to .07f, "Lively" to .125f)
    }
}

/**
 * Sizes and places for the pictures of a watch face. [spots] are hours, colon, minutes, weekday, then the day.
 * A face with hands only keeps tiny blank numbers in the rounded corner, because the watch expects those layers.
 */
class WatchPlan(val digitW: Int, val digitH: Int, val dayW: Int, val dayH: Int, val smallW: Int, val smallH: Int, val spots: List<FaceFile.Spot>, val boxes: List<Box>, val dated: Boolean, val timed: Boolean, val hands: Boolean) {
    data class Box(val x: Int, val y: Int, val w: Int, val h: Int) { fun hits(o: Box) = x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h }
    val pixels get() = 14 * digitW * digitH + 14 * dayW * dayH + 10 * smallW * smallH

    companion object {
        /** Dots for these pictures that still leave about 45 KB for a compact background. */
        const val ROOM = 247_000
        private const val EDGE = 14
        /** [scale] makes the numbers smaller, to leave more room for the light. */
        fun of(q: Face, scale: Float = 1f): WatchPlan {
            fun place(cx: Float, cy: Float, w: Int, h: Int) = Box((cx * 4.1f - w / 2f).roundToInt().coerceIn(EDGE, FaceFile.W - EDGE - w), (cy * 5.02f - h / 2f).roundToInt().coerceIn(EDGE, FaceFile.H - EDGE - h), w, h)
            /** Moves [b] just under the clock when they would overlap, or above it when there is no room below. */
            fun clear(b: Box, clock: Box?): Box {
                if (clock == null || !b.hits(Box(clock.x, clock.y - 8, clock.w, clock.h + 16))) return b
                val under = clock.y + clock.h + 12
                return if (under + b.h <= FaceFile.H - EDGE) b.copy(y = under) else b.copy(y = clock.y - 12 - b.h)
            }
            val analog = q.clock == "Analog"; val hybrid = q.clock == "Hybrid"; val stack = q.clock == "Stack" || q.clock == "Split"
            val date = q.w.firstOrNull { it.k in listOf("date", "weekday", "day") }
            fun even(v: Float) = (v / 2).roundToInt() * 2
            val (dw, dh) = when { analog -> 8 to 8; hybrid -> 36 to 50; stack -> even(96 * scale) to even(134 * scale); else -> even(74 * scale) to even(104 * scale) }
            val clock = when { analog -> null; hybrid -> place(50f, 72f, dw * 5, dh); stack -> place(q.cx, q.cy, dw * 2, dh * 2 + 8); else -> place(q.cx, q.cy, dw * 5, dh) }
            val at = clock ?: Box(0, 0, 0, 0)
            val hours = FaceFile.Spot(at.x, at.y); val minutes = when { analog -> hours; stack -> FaceFile.Spot(at.x, at.y + dh + 8); else -> FaceFile.Spot(at.x + dw * 3, at.y) }
            // The minutes are drawn after the colon, so in a stack the colon hides behind them.
            val colon = if (stack || analog) minutes else FaceFile.Spot(at.x + dw * 2, at.y); val hands = analog || hybrid
            if (date == null) return WatchPlan(dw, dh, 8, 8, 8, 8, listOf(hours, colon, minutes, FaceFile.Spot(0, 0), FaceFile.Spot(8, 0)), listOfNotNull(clock), false, clock != null, hands)
            val b = if (hands) place(50f, if (hybrid) 28f else 70f, 100, 22) else clear(place(date.x, date.y, 100, 22), clock)
            return WatchPlan(dw, dh, 60, 22, 16, 22, listOf(hours, colon, minutes, FaceFile.Spot(b.x, b.y), FaceFile.Spot(b.x + 68, b.y)), listOfNotNull(clock, b), true, clock != null, hands)
        }
    }
}
