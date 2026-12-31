package dev.fs1x.companion

import kotlin.math.roundToInt

/** How a design is laid out on the watch. */
enum class WatchLook(val title: String, val about: String) {
    Tested("Tested", "The layout already seen on your watch: one row of numbers near the top."),
    Own("My layout", "Bigger numbers, placed and stacked like your design. This layout hasn’t been seen on the watch yet."),
    Moving("Moving", "Two small lights turn on the watch. The right one moves every second, the left one every ten. This hasn’t been tried on the watch yet.")
}

/**
 * Sizes and places for the pictures of a watch face. All of them together never hold more pixels than the face the watch is known to accept.
 * [spots] are hours, colon, minutes, weekday, then the day or the turning lights.
 */
class WatchPlan(val digitW: Int, val digitH: Int, val dayW: Int, val dayH: Int, val smallW: Int, val smallH: Int, val spots: List<FaceFile.Spot>, val boxes: List<Box>, val dated: Boolean) {
    data class Box(val x: Int, val y: Int, val w: Int, val h: Int) { fun hits(o: Box) = x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h }
    val pixels get() = 14 * digitW * digitH + 14 * dayW * dayH + 10 * smallW * smallH

    companion object {
        /** Room for these pictures in the accepted face, once its preview and background are taken off. */
        const val ROOM = 64020
        private const val EDGE = 24
        fun of(q: Face, look: WatchLook): WatchPlan {
            if (look == WatchLook.Tested) return WatchPlan(40, 60, 70, 26, 19, 26, listOf(FaceFile.Spot(100, 45), FaceFile.Spot(188, 45), FaceFile.Spot(233, 45), FaceFile.Spot(120, 129), FaceFile.Spot(253, 129)), listOf(Box(100, 45, 213, 60), Box(120, 129, 171, 26)), true)
            fun place(cx: Float, cy: Float, w: Int, h: Int) = Box((cx * 4.1f - w / 2f).roundToInt().coerceIn(EDGE, FaceFile.W - EDGE - w), (cy * 5.02f - h / 2f).roundToInt().coerceIn(EDGE, FaceFile.H - EDGE - h), w, h)
            /** Moves [b] just under the clock when they would overlap, or above it when there is no room below. */
            fun clear(b: Box, clock: Box): Box {
                if (!b.hits(Box(clock.x, clock.y - 8, clock.w, clock.h + 16))) return b
                val under = clock.y + clock.h + 12
                return if (under + b.h <= FaceFile.H - EDGE) b.copy(y = under) else b.copy(y = clock.y - 12 - b.h)
            }
            val moving = look == WatchLook.Moving; val date = q.w.firstOrNull { it.k in listOf("date", "weekday", "day") }.takeIf { !moving }
            val (dw, dh) = if (moving) 40 to 60 else if (date != null) 46 to 65 else 56 to 79
            val stack = q.clock == "Stack" || q.clock == "Split"
            val clock = if (stack) place(q.cx, q.cy, dw * 2, dh * 2 + 8) else place(q.cx, q.cy, dw * 5, dh)
            val hours = FaceFile.Spot(clock.x, clock.y); val minutes = if (stack) FaceFile.Spot(clock.x, clock.y + dh + 8) else FaceFile.Spot(clock.x + dw * 3, clock.y)
            // The minutes are drawn after the colon, so in a stack the colon hides behind them.
            val colon = if (stack) minutes else FaceFile.Spot(clock.x + dw * 2, clock.y)
            if (moving) { val b = clear(place(q.lx, q.ly, 108, 54), clock); return WatchPlan(dw, dh, 8, 8, 54, 54, listOf(hours, colon, minutes, FaceFile.Spot(0, 0), FaceFile.Spot(b.x, b.y)), listOf(clock, b), false) }
            // Without a date the weekday and day are tiny blanks in the rounded corner, because the watch expects five layers.
            if (date == null) return WatchPlan(dw, dh, 8, 8, 8, 8, listOf(hours, colon, minutes, FaceFile.Spot(0, 0), FaceFile.Spot(8, 0)), listOf(clock), false)
            val b = clear(place(date.x, date.y, 100, 22), clock)
            return WatchPlan(dw, dh, 60, 22, 16, 22, listOf(hours, colon, minutes, FaceFile.Spot(b.x, b.y), FaceFile.Spot(b.x + 68, b.y)), listOf(clock, b), true)
        }
    }
}
