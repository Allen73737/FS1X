package dev.fs1x.companion

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.RemoteViews
import java.time.LocalDate

/** FS1 X on the phone's home screen: the time, the watch battery and today's steps over the chosen design's light. */
class HomeWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { ids.forEach { m.updateAppWidget(it, view(c)) } }

    companion object {
        fun refresh(c: Context) {
            val m = AppWidgetManager.getInstance(c) ?: return; val me = ComponentName(c, HomeWidget::class.java)
            if (m.getAppWidgetIds(me).isNotEmpty()) m.updateAppWidget(me, view(c))
        }
        /** Fills a wide space with the light of a design that was made for the watch. */
        private fun paint(c: Canvas, f: Face, t: Float, w: Float, h: Float, detail: Int) {
            c.drawColor(Face.argb(f.bg)); val k = maxOf(w / FaceArt.W * 1.15f, h / FaceArt.H * .72f)
            c.save(); c.translate(w / 2 - 205 * k, h / 2 - 251 * k); c.scale(k, k); FaceArt.light(c, f.copy(lx = 50f, ly = 50f), t, detail); c.restore()
        }
        private fun view(c: Context) = RemoteViews(c.packageName, R.layout.home_widget).apply {
            val light = Bitmap.createBitmap(480, 240, Bitmap.Config.ARGB_8888); paint(Canvas(light), Store.face.copy(glow = Store.face.glow * .7f), 4.2f, 480f, 240f, 90)
            setImageViewBitmap(R.id.light, light)
            // Yesterday's steps are not today's, so they are left out.
            setTextViewText(R.id.steps, (Store.days[LocalDate.now().toString()]?.let { "%,d".format(it) } ?: "--") + " steps")
            setTextViewText(R.id.battery, "Watch " + (Store.battery?.let { "$it%, ${dayClock(Store.batteryAt)}" } ?: "not read yet"))
            setOnClickPendingIntent(R.id.whole, PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        }
    }
}
