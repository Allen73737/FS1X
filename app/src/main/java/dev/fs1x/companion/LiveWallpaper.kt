package dev.fs1x.companion

import android.graphics.Canvas
import android.os.PowerManager
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceHolder
import kotlin.math.max

/** The chosen design's light, moving on the phone's own home or lock screen. It draws only while it can be seen. */
class LiveWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = Light()

    private inner class Light : Engine(), Choreographer.FrameCallback {
        private var seen = false; private var last = 0L; private var drawn = 0L; private var phase = 3f; private var stir = 0f; private var slide = .5f
        private val power = getSystemService(PowerManager::class.java)

        override fun onCreate(h: SurfaceHolder) { super.onCreate(h); setTouchEventsEnabled(true); setOffsetNotificationsEnabled(true) }
        override fun onVisibilityChanged(v: Boolean) { seen = v; last = 0L; Choreographer.getInstance().removeFrameCallback(this); if (v) Choreographer.getInstance().postFrameCallback(this) }
        override fun onSurfaceDestroyed(h: SurfaceHolder) { seen = false; Choreographer.getInstance().removeFrameCallback(this); super.onSurfaceDestroyed(h) }
        override fun onSurfaceRedrawNeeded(h: SurfaceHolder) { frame(h) }
        override fun onTouchEvent(e: MotionEvent) { if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_MOVE) stir = 1f }
        override fun onOffsetsChanged(x: Float, y: Float, sx: Float, sy: Float, px: Int, py: Int) { slide = x }

        override fun doFrame(t: Long) {
            if (!seen) return
            Choreographer.getInstance().postFrameCallback(this)
            // About 30 pictures a second, or 12 when battery saver is on.
            if (t - drawn < if (power.isPowerSaveMode) 80_000_000L else 30_000_000L) return
            drawn = t
            if (last != 0L) { val d = ((t - last) / 1e9f).coerceAtMost(.1f); phase += d * (1 + stir * 5); stir = max(0f, stir - d * .7f) }
            last = t; frame(surfaceHolder)
        }
        private fun frame(h: SurfaceHolder) {
            val c = try { h.lockHardwareCanvas() } catch (e: IllegalStateException) { null } ?: return
            try { val w = c.width.toFloat(); c.save(); c.translate((.5f - slide) * w * .12f, 0f); paint(c, Store.wall, phase, w, c.height.toFloat(), 60); c.restore() } finally { h.unlockCanvasAndPost(c) }
        }
    }

    companion object {
        /** Fills a tall screen with a design that was made for the watch. */
        fun paint(c: Canvas, f: Face, t: Float, w: Float, h: Float, detail: Int) {
            c.drawColor(Face.argb(f.bg)); val k = max(w / FaceArt.W * 1.15f, h / FaceArt.H * .72f)
            c.save(); c.translate(w / 2 - 205 * k, h / 2 - 251 * k); c.scale(k, k); FaceArt.light(c, f.copy(lx = 50f, ly = 50f), t, detail); c.restore()
        }
    }
}
