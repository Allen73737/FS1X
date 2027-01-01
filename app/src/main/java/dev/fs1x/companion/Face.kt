package dev.fs1x.companion

import android.content.Context
import android.graphics.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

data class Widget(val k: String, val x: Float, val y: Float, val s: Float = 22f, val text: String = "", val c: String = "Text", val w: Int = 400, val i: Boolean = true)

/** The same design format as design/prototype.html, so designs can be copied between the two. */
data class Face(
    val name: String = "Ribbon", val shape: String = "Ribbon", val lines: Int = 30, val thick: Float = 1.5f, val speed: Float = 1f, val amp: Float = 1f,
    val size: Float = 1f, val glow: Float = 1f, val lx: Float = 50f, val ly: Float = 67f, val colors: List<String> = PALETTES.getValue("Lagoon"), val bg: String = "#000000",
    val clock: String = "Digital", val font: String = "Clean", val weight: Int = 250, val cs: Float = 134f, val cx: Float = 50f, val cy: Float = 26f,
    val ink: String = "#ffffff", val mink: String = "", val mweight: Int = 0, val ms: Float = 1f, val track: Float = 0f, val lead: Float = .86f, val shift: Float = 0f,
    val stretch: Float = 1f, val tilt: Float = 0f, val slant: Float = 0f, val fill: String = "Solid", val ow: Float = 2.5f, val op: Float = 1f, val tglow: Float = 0f,
    val sep: String = "Colon", val nums: String = "Western", val lz: Boolean = false, val cas: String = "lower", val ticks: String = "Lines", val hands: String = "Round",
    val sech: Boolean = true, val w: List<Widget> = listOf(Widget("date", 50f, 43f, 25f), Widget("battery", 50f, 89f)),
    /** The name of a picture kept by [FaceArt], or empty. [dim] is how much darker it is made. */
    val photo: String = "", val dim: Float = .35f
) {
    fun json(): JSONObject = JSONObject().apply {
        put("name", name); put("shape", shape); put("lines", lines); put("thick", thick.d()); put("speed", speed.d()); put("amp", amp.d()); put("size", size.d()); put("glow", glow.d())
        put("lx", lx.d()); put("ly", ly.d()); put("colors", JSONArray(colors)); put("bg", bg); put("clock", clock); put("font", font); put("weight", weight); put("cs", cs.d()); put("cx", cx.d()); put("cy", cy.d())
        put("ink", ink); put("mink", mink); put("mweight", mweight); put("ms", ms.d()); put("track", track.d()); put("lead", lead.d()); put("shift", shift.d()); put("stretch", stretch.d())
        put("tilt", tilt.d()); put("slant", slant.d()); put("fill", fill); put("ow", ow.d()); put("op", op.d()); put("tglow", tglow.d()); put("sep", sep); put("nums", nums); put("lz", lz); put("cas", cas)
        put("ticks", ticks); put("hands", hands); put("sech", sech)
        put("w", JSONArray(w.map { JSONObject().put("k", it.k).put("x", it.x.d()).put("y", it.y.d()).put("s", it.s.d()).put("text", it.text).put("c", it.c).put("w", it.w).put("i", it.i) }))
        if (photo.isNotEmpty()) { put("photo", photo); put("dim", dim.d()) }
    }

    /** Same look with far fewer lit pixels. */
    fun alwaysOn() = copy(name = "Always-on", lines = min(3, lines), thick = 1f, glow = 1.3f, speed = .12f, bg = "#000000", tglow = 0f, photo = "",
        fill = if (fill == "Solid" && weight <= 300) "Solid" else "Outline", ow = 1.4f, hands = "Hairline", sech = false, w = w.take(2))

    companion object {
        private fun Float.d() = (this * 1000).roundToInt() / 1000.0
        val PALETTES = linkedMapOf(
            "Lagoon" to listOf("#5fd4e0", "#ffe9d6", "#ff7e6b"), "Rose" to listOf("#ffb3c7", "#fff0ee", "#c93a5e"), "Glacier" to listOf("#4f8dff", "#e8f8ff", "#7fe0ff"),
            "Meadow" to listOf("#d8f06a", "#f6ffe0", "#23a36b"), "Pearl" to listOf("#8f979b", "#ffffff", "#c9ced1"), "Ember" to listOf("#ff5a36", "#ffd1a1", "#8c1f3d"),
            "Mint" to listOf("#8ef0d0", "#f1fffb", "#2a8f9e"), "Dusk" to listOf("#f59ab5", "#ffd9a8", "#4d6fd6"), "Citrus" to listOf("#ffe14d", "#fffbe0", "#ff8a3c"), "Ocean" to listOf("#1fb6c9", "#c8fff4", "#2457c5"))
        val SHAPES = listOf("Ribbon", "Ring", "Column", "Burst", "Dunes", "Helix", "Bloom", "Tunnel", "Aurora", "Galaxy", "Knot", "Veil", "Ripple", "Atom", "Heart", "Flame")
        val CLOCKS = listOf("Digital", "Stack", "Split", "Analog", "Hybrid", "Words")
        val FONTS = listOf("Clean", "Serif", "Mono", "Round", "Wide") // bundled with the app
        private val MORE_FONTS = listOf("Classic", "Couture", "Soft", "Elegant", "Grotesk", "Modern", "Art", "Tall", "Poster", "Block", "Tech", "Space", "Motor", "Dots", "Neon", "Hand")
        val FILLS = listOf("Solid", "Gradient", "Outline", "Window")
        val SEPS = linkedMapOf("Colon" to ":", "Dot" to "·", "Bar" to "|", "Space" to " ", "None" to "")
        val NUMS = listOf("Western", "Devanagari"); val CASES = listOf("lower", "Title", "UPPER")
        val TICKS = listOf("Lines", "Dots", "Numbers", "Quarters", "None"); val HANDS = listOf("Round", "Sharp", "Hollow", "Hairline")
        val WIDGETS = linkedMapOf("date" to "Date", "weekday" to "Weekday", "day" to "Day number", "month" to "Month", "next" to "Next event", "steps" to "Steps", "goal" to "Step goal", "battery" to "Watch battery",
            "heart" to "Heart", "weather" to "Weather", "secs" to "Seconds", "ampm" to "AM or PM", "line" to "Line", "text" to "Text")
        val INKS = listOf("Text", "Light", "Middle", "Accent")
        private val HEX = Regex("#[0-9a-fA-F]{6}")
        private val PHOTO = Regex("[0-9]{1,15}")
        fun isHex(s: String) = HEX.matches(s)

        /** Every value from storage, a paste or AI passes through here, so nothing unsafe reaches the drawing code. */
        fun clean(q: JSONObject, b: Face = Face()): Face {
            fun n(k: String, lo: Float, hi: Float, d: Float): Float { val v = q.optDouble(k, Double.NaN); return if (v.isFinite()) v.toFloat().coerceIn(lo, hi) else d }
            fun one(k: String, l: Collection<String>, d: String) = q.opt(k).let { if (it is String && it in l) it else d }
            fun hex(v: Any?, d: String) = if (v is String && isHex(v)) v.lowercase() else d
            fun bool(k: String, d: Boolean) = q.opt(k) as? Boolean ?: d
            fun name() = ((q.opt("name") as? String)?.trim()?.take(18) ?: b.name).ifEmpty { "My face" }
            val cols = q.optJSONArray("colors")
            val list = q.optJSONArray("w")
            return Face(name(), one("shape", SHAPES, b.shape), n("lines", 0f, 44f, b.lines.toFloat()).roundToInt(), n("thick", .5f, 6f, b.thick), n("speed", 0f, 3f, b.speed), n("amp", .1f, 2.5f, b.amp),
                n("size", .3f, 1.6f, b.size), n("glow", 0f, 1.4f, b.glow), n("lx", 0f, 100f, b.lx), n("ly", 0f, 100f, b.ly), (0..2).map { hex(cols?.opt(it), b.colors[it]) }, dark(hex(q.opt("bg"), b.bg)),
                one("clock", CLOCKS, b.clock), one("font", FONTS + MORE_FONTS, b.font), n("weight", 100f, 900f, b.weight.toFloat()).roundToInt(), n("cs", 36f, 330f, b.cs), n("cx", 8f, 92f, b.cx), n("cy", 8f, 92f, b.cy),
                hex(q.opt("ink"), b.ink), if (q.opt("mink") == "") "" else hex(q.opt("mink"), b.mink), if (q.optInt("mweight", -1) == 0) 0 else n("mweight", 100f, 900f, b.mweight.toFloat()).roundToInt(),
                n("ms", .25f, 1.6f, b.ms), n("track", -.15f, .4f, b.track), n("lead", .55f, 1.5f, b.lead), n("shift", -.6f, .6f, b.shift), n("stretch", .6f, 1.6f, b.stretch), n("tilt", -45f, 45f, b.tilt), n("slant", -20f, 20f, b.slant),
                one("fill", FILLS, b.fill), n("ow", .5f, 8f, b.ow), n("op", .15f, 1f, b.op), n("tglow", 0f, 1f, b.tglow), one("sep", SEPS.keys, b.sep), one("nums", NUMS, b.nums), bool("lz", b.lz), one("cas", CASES, b.cas),
                one("ticks", TICKS, b.ticks), one("hands", HANDS, b.hands), bool("sech", b.sech),
                if (list == null) b.w else (0 until min(list.length(), 8)).mapNotNull { list.optJSONObject(it) }.filter { it.optString("k") in WIDGETS }.map { z ->
                    fun zn(k: String, lo: Float, hi: Float, d: Float): Float { val v = z.optDouble(k, Double.NaN); return if (v.isFinite()) v.toFloat().coerceIn(lo, hi) else d }
                    Widget(z.getString("k"), zn("x", 8f, 92f, 50f), zn("y", 6f, 94f, 50f), zn("s", 16f, 90f, 22f), (z.opt("text") as? String).orEmpty().take(24), z.optString("c").takeIf { it in INKS } ?: "Text", zn("w", 100f, 900f, 400f).roundToInt(), z.opt("i") != false)
                }, (q.opt("photo") as? String)?.takeIf { it.isEmpty() || PHOTO.matches(it) } ?: b.photo, n("dim", 0f, .85f, b.dim))
        }
        fun rgb(h: String): IntArray = intArrayOf(h.substring(1, 3).toInt(16), h.substring(3, 5).toInt(16), h.substring(5, 7).toInt(16))
        fun argb(h: String): Int = rgb(h).let { (255 shl 24) or (it[0] shl 16) or (it[1] shl 8) or it[2] }
        private fun dark(h: String): String { val c = rgb(h); val l = c[0] * .3 + c[1] * .6 + c[2] * .1; return if (l <= 46) h else "#" + c.joinToString("") { "%02x".format((it * 46 / l).roundToInt()) } }

        private fun f(name: String, pal: String = "Lagoon") = Face(name = name, colors = PALETTES.getValue(pal))
        private fun w(k: String, x: Int, y: Int, s: Int = 22) = Widget(k, x.toFloat(), y.toFloat(), s.toFloat())
        /** Shapes that are at their best while moving. */
        val MOVING: List<Face> by lazy { listOf(
            f("Knot").copy(shape = "Knot", ly = 50f, cs = 84f, cy = 50f, w = emptyList()),
            f("Galaxy", "Dusk").copy(shape = "Galaxy", ly = 50f, lines = 33, cs = 96f, weight = 400, cy = 24f, w = listOf(w("date", 50, 90, 22))),
            f("Aurora", "Mint").copy(shape = "Aurora", ly = 50f, lines = 36, speed = 1.2f, cy = 76f, w = listOf(w("date", 50, 91, 22))),
            f("Veil", "Rose").copy(shape = "Veil", ly = 62f, lines = 34, font = "Serif", cy = 26f, w = listOf(w("date", 50, 43, 24))),
            f("Pond", "Ocean").copy(shape = "Ripple", ly = 66f, lines = 26, cy = 22f, w = listOf(w("date", 50, 38, 23))),
            f("Atom", "Glacier").copy(shape = "Atom", ly = 63f, size = .88f, lines = 24, cy = 20f, cs = 118f, w = emptyList()),
            f("Heartbeat", "Rose").copy(shape = "Heart", ly = 64f, size = .86f, lines = 24, cy = 18f, cs = 112f, w = emptyList()),
            f("Flame", "Ember").copy(shape = "Flame", ly = 56f, lines = 30, speed = 1.2f, cy = 19f, cs = 116f, w = emptyList())
        ) }
        val PRESETS: List<Face> by lazy { MOVING + listOf(
            f("Ribbon"),
            f("Orbit").copy(shape = "Ring", ly = 50f, clock = "Analog", cy = 50f, w = listOf(w("date", 50, 92, 20))),
            f("Tall").copy(shape = "Column", ly = 50f, clock = "Stack", cs = 246f, weight = 350, cy = 50f, w = emptyList()),
            f("Lotus", "Rose").copy(shape = "Bloom", ly = 50f, size = 1.12f, font = "Serif", cs = 104f, cy = 50f, w = listOf(w("date", 50, 91, 21))),
            f("Dunes", "Ember").copy(shape = "Dunes", ly = 58f, amp = 1.2f, cy = 21f, cs = 120f, w = listOf(w("weather", 50, 90, 24))),
            f("Helix", "Mint").copy(shape = "Helix", lx = 74f, ly = 50f, clock = "Stack", cx = 31f, cy = 42f, cs = 158f, w = listOf(w("date", 33, 80, 21))),
            f("Tunnel", "Glacier").copy(shape = "Tunnel", ly = 50f, font = "Mono", weight = 300, cs = 86f, cy = 50f, w = emptyList()),
            f("Nova", "Citrus").copy(shape = "Burst", lines = 40, ly = 50f, cs = 96f, weight = 500, cy = 50f, w = listOf(w("battery", 50, 91))),
            f("Spoken", "Dusk").copy(clock = "Words", font = "Serif", cs = 76f, cy = 32f, ly = 78f, w = listOf(w("date", 50, 92, 20))),
            f("Tide", "Ocean").copy(shape = "Dunes", bg = "#03141c", ly = 72f, amp = 1.6f, speed = .6f, font = "Round", weight = 300, cy = 24f, cs = 122f, w = listOf(w("date", 50, 41, 23))),
            f("Pulse", "Ember").copy(shape = "Ring", ly = 50f, size = .95f, speed = 1.8f, font = "Wide", cs = 58f, weight = 300, cy = 46f, w = listOf(w("date", 50, 60, 24))),
            f("Silk", "Pearl").copy(shape = "Column", lx = 78f, ly = 50f, lines = 40, thick = 1f, font = "Serif", cs = 120f, cx = 39f, cy = 78f, w = listOf(w("date", 33, 92, 20))),
            f("Meadow", "Meadow").copy(shape = "Helix", amp = 1.5f, ly = 50f, clock = "Analog", cy = 50f, lines = 22, w = emptyList()),
            f("Bold", "Citrus").copy(thick = 3f, lines = 16, ly = 78f, clock = "Stack", font = "Wide", weight = 600, cs = 148f, cy = 37f, w = emptyList()),
            f("Quiet", "Pearl").copy(shape = "Ring", lines = 12, thick = 1f, ly = 50f, size = 1.05f, speed = .4f, glow = .6f, cs = 88f, weight = 200, cy = 50f, w = emptyList()),
            f("Aperture", "Ember").copy(clock = "Stack", font = "Clean", weight = 900, cs = 300f, lead = .84f, cy = 50f, fill = "Window", shape = "Dunes", lines = 44, glow = 1.4f, thick = 5.5f, amp = 1.5f, ly = 50f, w = emptyList()),
            f("Sunset", "Dusk").copy(clock = "Stack", weight = 800, cs = 260f, lead = .84f, cy = 50f, fill = "Gradient", lines = 0, w = emptyList()),
            f("Hollow").copy(clock = "Stack", weight = 700, cs = 206f, lead = .9f, cy = 50f, fill = "Outline", ow = 3f, mink = "#ff7e6b", shape = "Ring", ly = 50f, size = 1.15f, lines = 18, w = emptyList()),
            f("Devanagari", "Ember").copy(nums = "Devanagari", cs = 134f, weight = 300, cy = 44f, shape = "Bloom", ly = 44f, size = 1.1f, glow = .7f, w = listOf(w("date", 50, 90))),
            f("Split").copy(clock = "Split", weight = 600, mweight = 300, cs = 230f, ms = .46f, cy = 36f, mink = "#5fd4e0", ly = 76f, w = listOf(w("next", 50, 90))),
            f("Meridian").copy(clock = "Hybrid", shape = "Ring", lines = 26, ly = 50f, cy = 50f, hands = "Sharp", w = listOf(w("date", 50, 28))),
            f("Captain", "Ocean").copy(clock = "Analog", ticks = "Numbers", hands = "Sharp", shape = "Ripple", lines = 20, glow = .6f, ly = 50f, cy = 50f, w = listOf(w("date", 50, 70))),
            f("Duet", "Rose").copy(clock = "Hybrid", shape = "Bloom", lines = 24, ly = 50f, cy = 50f, hands = "Hollow", ticks = "Dots", w = emptyList()),
            f("Comet", "Dusk").copy(clock = "Analog", ticks = "Quarters", hands = "Round", shape = "Galaxy", lines = 30, ly = 50f, cy = 50f, mink = "#ffd9a8", w = emptyList()),
            f("Railway", "Glacier").copy(clock = "Analog", ticks = "Numbers", hands = "Sharp", shape = "Ring", lines = 8, ly = 50f, size = .62f, glow = .45f, cy = 50f, w = emptyList())
        ) }

        fun surprise(r: Random = Random()): List<String> {
            fun x(h: Float, s: Float, l: Float): String {
                fun c(n: Int): Int { val k = (n + h / 30) % 12; return (255 * (l - s * min(l, 1 - l) * max(-1f, min(min(k - 3, 9 - k), 1f)))).roundToInt() }
                return "#%02x%02x%02x".format(c(0), c(8), c(4))
            }
            val h = r.nextFloat() * 360
            return listOf(x(h, .85f, .62f), x((h + 40) % 360, .9f, .9f), x((h + 90 + r.nextFloat() * 120) % 360, .8f, .58f))
        }

        fun brief(now: Face) = """You design watch faces for a 410x502 screen. Reply with ONE JSON object only, no other words.
Fields: name (max 18 characters), shape (${SHAPES.joinToString("|")}), lines 0-44, thick 0.5-6, speed 0-3, amp 0.1-2.5, size 0.3-1.6, glow 0-1.4, lx and ly light centre 0-100, colors [3 vivid #rrggbb that glow on black], bg very dark #rrggbb, clock (${CLOCKS.joinToString("|")}), font (${FONTS.joinToString("|")}), weight 100-900, mweight minutes weight or 0 for same, ms minutes scale 0.25-1.6 (Split uses about 0.46), mink minutes colour or "", track -0.15 to 0.4, lead 0.55-1.5, shift -0.6 to 0.6, stretch 0.6-1.6, tilt -45 to 45, slant -20 to 20, fill (${FILLS.joinToString("|")}; Window shows light only through big heavy digits, use 24+ lines and thick 3+), ow 0.5-8, tglow 0-1, sep (${SEPS.keys.joinToString("|")}), nums (${NUMS.joinToString("|")}), lz true or false, cas (${CASES.joinToString("|")}), ticks (${TICKS.joinToString("|")}), hands (${HANDS.joinToString("|")}), sech true or false, cs clock size (Digital 60-134, Stack 140-300, Split 150-250, Words 50-90, Analog 80-134; Wide needs about 60% of that), cx and cy clock centre percent, ink #rrggbb, w widgets (max 4) [{"k":"${WIDGETS.keys.joinToString("|")}","x":8-92,"y":6-94,"s":16-90,"w":100-900,"c":"${INKS.joinToString("|")}","text":"only for k text"}].
For a new face give every field and a fresh name, make colour, shape and type express the request, and keep the clock and widgets from overlapping. For a change, give only the fields that change.
Current face: ${now.json()}"""
    }
}

/** Real values for widgets. Unknown readings show as "--", never as invented numbers. */
class Live(val time: Calendar = Calendar.getInstance(), val next: String = "No events", val battery: Int? = null, val weather: String = "", val steps: Int? = null, val heart: Int? = null, val goal: Int = 0)

object FaceArt {
    const val W = 410f; const val H = 502f
    private lateinit var app: Context
    private val HOURS = listOf("twelve", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven")
    private val types = HashMap<String, Typeface>()
    fun init(c: Context) { app = c.applicationContext }

    private val photos by lazy { android.util.LruCache<String, Bitmap>(6) }
    private fun photoFile(id: String) = java.io.File(app.filesDir, "faces/$id.png")
    /** Keeps a copy of a picture, cut to the shape of the watch screen. Gives its name, or null when it can't be read. Nothing leaves the phone. */
    fun keepPhoto(u: android.net.Uri): String? = try {
        val b = if (android.os.Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, u)) { d, i, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val k = max(W / i.size.width, H / i.size.height); if (k < 1) d.setTargetSize(ceil(i.size.width * k).toInt(), ceil(i.size.height * k).toInt())
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; app.contentResolver.openInputStream(u).use { BitmapFactory.decodeStream(it, null, o) }
            o.inSampleSize = max(1, min(o.outWidth / W.toInt(), o.outHeight / H.toInt())); o.inJustDecodeBounds = false; app.contentResolver.openInputStream(u).use { BitmapFactory.decodeStream(it, null, o) }!!
        }
        val k = max(W / b.width, H / b.height); val out = Bitmap.createBitmap(W.toInt(), H.toInt(), Bitmap.Config.ARGB_8888)
        Canvas(out).run { drawColor(Color.BLACK); translate((W - b.width * k) / 2, (H - b.height * k) / 2); scale(k, k); drawBitmap(b, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG)) }; b.recycle()
        val id = "${System.currentTimeMillis()}"; photoFile(id).run { parentFile!!.mkdirs(); outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) } }; photos.put(id, out); id
    } catch (e: Exception) { null }
    /** Removes the copies that no design uses any more. */
    fun tidyPhotos(used: Set<String>) { java.io.File(app.filesDir, "faces").listFiles()?.filter { it.name.removeSuffix(".png") !in used }?.forEach { it.delete() }; photos.evictAll() }
    private fun photo(c: Canvas, q: Face) {
        if (q.photo.isEmpty()) return
        val b = photos[q.photo] ?: photoFile(q.photo).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.also { photos.put(q.photo, it) } ?: return
        c.drawBitmap(b, null, RectF(0f, 0f, W, H), Paint(Paint.FILTER_BITMAP_FLAG)); c.drawColor((Face.argb(q.bg) and 0xFFFFFF) or ((q.dim * 255).roundToInt() shl 24))
    }

    private fun file(font: String) = when (font) { "Serif", "Classic", "Couture", "Elegant" -> "instrument_serif"; "Mono", "Tech", "Dots" -> "jetbrains_mono"; "Round", "Soft", "Hand" -> "nunito"; "Wide", "Space", "Motor", "Neon" -> "unbounded"; else -> "outfit" }
    private fun type(font: String, weight: Int): Typeface {
        val f = file(font); val w = (weight / 50f).roundToInt() * 50
        return synchronized(types) { types.getOrPut("$f$w") { Typeface.Builder(app.assets, "fonts/$f.ttf").apply { if (f != "instrument_serif") setFontVariationSettings("'wght' $w") }.build() ?: Typeface.DEFAULT } }
    }

    fun draw(c: Canvas, q: Face, t: Float, live: Live, detail: Int = 72) {
        c.drawColor(Face.argb(q.bg)); photo(c, q)
        if (q.fill == "Window" && q.clock != "Analog" && q.clock != "Hybrid") {
            val all = c.saveLayer(0f, 0f, W, H, null)
            light(c, q, t, detail)
            val cut = c.saveLayer(0f, 0f, W, H, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
            clock(c, q.copy(ink = "#ffffff", mink = "", fill = "Solid", op = 1f, tglow = 0f), live)
            c.restoreToCount(cut); c.restoreToCount(all)
        } else { light(c, q, t, detail); clock(c, q, live) }
        q.w.forEach { widget(c, q, it, live) }
    }

    private fun gradient(q: Face, x0: Float = 20f, y0: Float = 60f, x1: Float = 390f, y1: Float = 440f) =
        LinearGradient(x0, y0, x1, y1, q.colors.map(Face::argb).toIntArray(), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)

    /** Where line [u] of a shape is at [s] along its length. The first eight are line for line the formulas from the prototype. */
    fun point(shape: String, s: Float, u: Float, i: Int, t: Float, a: Float, z: Float, out: FloatArray) {
        val full = (PI * 2).toFloat(); val r = s * full; val x: Float; val y: Float
        when (shape) {
            "Ribbon", "Column" -> {
                val f = (sin(s * 3.1f + t * .5f + u * 1.4f) * 58 + sin(s * 6.3f - t * .33f + u * 3) * 20 + (u - .5f) * 120 * sin(s * 2.6f + t * .24f)) * a
                if (shape == "Column") { x = 205 + f * 1.5f; y = s * 542 - 20 } else { x = s * 450 - 20; y = 251 + f }
            }
            "Dunes" -> { x = s * 450 - 20; y = 66 + u * 370 + (sin(s * 5 + u * 6 + t * .5f) * 26 + sin(s * 11 - t * .4f + u * 9) * 10) * a }
            "Helix" -> { val h = s * 7 + t * .8f + (i % 2) * PI.toFloat(); x = 205 + (sin(h) * 88 + (u - .5f) * 70 * cos(h)) * a; y = s * 542 - 20 }
            "Burst" -> { val b = u * full + sin(t * .3f + s * 2.2f) * .4f * a; val d = (26 + s * 215) * z; x = 205 + cos(b) * d; y = 251 + sin(b) * d }
            "Aurora" -> { x = u * 470 - 30 + (sin(s * 3 + u * 5 + t * .5f) * 34 + sin(s * 7 - t * .35f + u * 11) * 12) * a; y = 40 + s * (300 + 90 * sin(u * 9 + t * .4f)) * z + 20 * sin(u * 6 + t * .3f) }
            "Galaxy" -> { val b = (i % 3) * full / 3 + u * 1.5f + s * 4.4f * a + t * .22f; val d = (10 + s.pow(.8f) * 225) * z; x = 205 + cos(b) * d; y = 251 + sin(b) * d * .8f }
            "Knot" -> { val d = (118 + (26 + u * 46) * cos(r * 3 + t * .5f + u * 1.2f) * a) * z; val b = r * 2 + t * .12f; x = 205 + cos(b) * d; y = 251 + sin(b) * d }
            "Ripple" -> { val d = (16 + u * 200) * z + sin(u * 15 - t * 1.3f) * 9 * a; x = 205 + cos(r) * d; y = 251 + sin(r) * d * .5f + sin(u * 9 - t * 1.3f) * 8 * a }
            "Atom" -> {
                val b = (i % 3) * PI.toFloat() / 3 + t * .16f; val px = cos(r) * (176 + (u - .5f) * 34 * a) * z; val py = sin(r) * (56 + (u - .5f) * 60 * a * sin(t * .5f + (i % 3) * 2.1f)) * z
                x = 205 + px * cos(b) - py * sin(b); y = 251 + px * sin(b) + py * cos(b)
            }
            "Heart" -> { val d = (3.2f + u * 8.6f) * z * (1 + .07f * a * sin(t * 1.7f - u * 2.4f)); x = 205 + 16 * sin(r).pow(3) * d; y = 251 - (13 * cos(r) - 5 * cos(2 * r) - 2 * cos(3 * r) - cos(4 * r)) * d }
            "Flame" -> { x = 205 + (u - .5f) * 210 * sin(PI.toFloat() * (.2f + .8f * s)) * z + sin(s * 6 - t * 1.5f + u * 3) * 34 * s * a; y = 440 - s * (120 + 185 * sin(u * PI.toFloat())) * z }
            "Veil" -> { x = s * 450 - 20; y = 251 + (sin(s * 4.2f + t * .45f) * 70 + (u - .5f) * 250 * sin(s * PI.toFloat()) * sin(s * 3.3f - t * .3f + u * 2.2f) + sin(s * 9 + t * .6f + u * 5) * 8) * a }
            else -> {
                val d = when (shape) {
                    "Ring" -> 150 + ((u - .5f) * 46 * sin(r * 2 + t * .7f) + sin(r * 3 - t * .9f + u * 2) * 9) * a
                    "Bloom" -> (36 + u * 135) * (.78f + .24f * a * sin(r * 6 + t * .4f + u * 2.2f))
                    else -> (24 + u * 190) * (1 + .06f * a * sin(t + u * 8)) / (cos(r).pow(4) + sin(r).pow(4)).pow(.25f)
                }
                val b = if (shape == "Tunnel") r + u * .7f * a + t * .1f else r
                x = 205 + cos(b) * d * z; y = 251 + sin(b) * d * z
            }
        }
        out[0] = x; out[1] = y
    }

    /** Draws the light. While [mix] is below 1 it is part way from the shape [from] to the design's own. */
    fun light(c: Canvas, q: Face, time: Float, detail: Int = 72, from: String = q.shape, mix: Float = 1f) {
        if (q.lines == 0 || q.glow <= 0f) return
        val t = time * q.speed; val ox = (q.lx - 50) * 4.1f; val oy = (q.ly - 50) * 5.02f; val change = mix < 1f && from != q.shape
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = q.thick; strokeJoin = Paint.Join.ROUND; shader = gradient(q); xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
        val path = Path(); val at = FloatArray(2); val old = FloatArray(2)
        // The knot winds twice round, so it needs more steps to look smooth.
        val steps = if (q.shape == "Knot" || (change && from == "Knot")) detail * 2 else detail
        for (i in 0 until q.lines) {
            val u = if (q.lines > 1) i / (q.lines - 1f) else .5f
            p.alpha = ((q.glow * (.1f + .62f * sin(u * 2.6f + .3f).pow(2))).coerceIn(0f, 1f) * 255).roundToInt()
            path.rewind()
            for (j in 0..steps) {
                val s = j / steps.toFloat(); point(q.shape, s, u, i, t, q.amp, q.size, at)
                if (change) { point(from, s, u, i, t, q.amp, q.size, old); at[0] = old[0] + (at[0] - old[0]) * mix; at[1] = old[1] + (at[1] - old[1]) * mix }
                if (j == 0) path.moveTo(at[0] + ox, at[1] + oy) else path.lineTo(at[0] + ox, at[1] + oy)
            }
            c.drawPath(path, p)
        }
    }

    private fun ink(q: Face, size: Float, weight: Int, colour: Int, font: String = q.font) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = type(font, weight); textSize = size; color = colour; textAlign = Paint.Align.CENTER; letterSpacing = q.track; textScaleX = q.stretch; textSkewX = -tan(Math.toRadians(q.slant.toDouble())).toFloat()
        fontFeatureSettings = "'tnum','lnum'"
    }
    private fun style(p: Paint, q: Face, x: Float, y: Float) {
        when (q.fill) {
            "Outline" -> { p.style = Paint.Style.STROKE; p.strokeWidth = q.ow; p.strokeJoin = Paint.Join.ROUND }
            "Gradient" -> p.shader = gradient(q, x - p.textSize * .7f, y - p.textSize * .5f, x + p.textSize * .7f, y + p.textSize * .5f)
            else -> if (q.tglow > 0) p.setShadowLayer(p.textSize * .16f * q.tglow + .1f, 0f, 0f, p.color)
        }
        p.alpha = (q.op * 255).roundToInt()
    }
    private fun text(c: Canvas, s: String, x: Float, y: Float, p: Paint) {
        val b = Rect(); p.getTextBounds("0", 0, 1, b); c.drawText(s, x, y + b.height() / 2f, p)
    }

    fun words(minute: Int): String {
        val ones = "twelve one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(" ")
        val tens = listOf("", "", "twenty", "thirty", "forty", "fifty")
        return when { minute == 0 -> "o’clock"; minute < 10 -> "oh " + ones[minute]; minute < 20 -> ones[minute]; minute % 10 == 0 -> tens[minute / 10]; else -> tens[minute / 10] + "\n" + ones[minute % 10] }
    }
    private fun numerals(s: String, q: Face) = if (q.nums == "Devanagari") s.map { if (it in '0'..'9') '०' + (it - '0') else it }.joinToString("") else s

    private fun clock(c: Canvas, q: Face, live: Live) {
        val x = q.cx * 4.1f; val y = q.cy * 5.02f
        c.save(); c.rotate(q.tilt, x, y)
        val h12 = live.time.get(Calendar.HOUR_OF_DAY) % 12; val hour = if (h12 == 0) 12 else h12; val minute = live.time.get(Calendar.MINUTE)
        val hs = numerals(if (q.lz) "%02d".format(hour) else "$hour", q); val msT = numerals("%02d".format(minute), q)
        val hi = Face.argb(q.ink); val mi = Face.argb(q.mink.ifEmpty { q.ink }); val mw = if (q.mweight == 0) q.weight else q.mweight
        val hp = ink(q, q.cs, q.weight, hi); val mp = ink(q, q.cs * q.ms, mw, mi)
        when (q.clock) {
            "Analog" -> analog(c, q, live, x, y)
            "Hybrid" -> { text(c, numerals("%02d".format(live.time.get(Calendar.HOUR_OF_DAY)), q) + ":" + msT, x, y + 110, ink(q, 46f, q.weight, hi)); analog(c, q, live, x, y) }
            "Stack" -> {
                val gap = q.cs * q.lead / 2
                style(hp, q, x, y - gap); style(mp, q, x, y + gap)
                text(c, hs, x, y - gap, hp); text(c, msT, x + q.shift * q.cs, y + gap, mp)
            }
            "Words" -> {
                val lines = (listOf(HOURS[hour % 12]) + words(minute).split("\n"))
                    .map { s -> when (q.cas) { "UPPER" -> s.uppercase(); "Title" -> s.split(" ").joinToString(" ") { it.replaceFirstChar(Char::uppercase) }; else -> s } }
                val step = q.cs * q.lead
                lines.forEachIndexed { i, s ->
                    val p = ink(q, q.cs, if (i == 0) q.weight else mw, if (i == 0) hi else mi); val ly = y + (i - (lines.size - 1) / 2f) * step
                    style(p, q, x, ly); text(c, s, x, ly, p)
                }
            }
            else -> {
                hp.textAlign = Paint.Align.LEFT; mp.textAlign = Paint.Align.LEFT
                val sep = if (q.clock == "Split") "" else Face.SEPS.getValue(q.sep)
                val pad = if (q.clock == "Split") q.cs * .06f else 0f
                val a = hp.measureText(hs); val b = if (sep.isEmpty()) 0f else hp.measureText(sep); val m = mp.measureText(msT)
                var left = x - (a + b + pad + m) / 2
                style(hp, q, x, y); style(mp, q, x, y)
                text(c, hs, left, y, hp); left += a
                if (sep.isNotEmpty()) { text(c, sep, left, y, hp); left += b }
                val box = Rect(); hp.getTextBounds("0", 0, 1, box); val small = Rect(); mp.getTextBounds("0", 0, 1, small)
                text(c, msT, left + pad, if (q.clock == "Split") y - (box.height() - small.height()) / 2f else y, mp)
            }
        }
        c.restore()
    }

    /** The ring of marks round a dial. [edge] says how far out it is at each angle. */
    private fun marks(c: Canvas, q: Face, x: Float, y: Float, edge: (Double) -> Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Face.argb(q.ink); strokeCap = Paint.Cap.ROUND; alpha = (q.op * 255).roundToInt() }
        if (q.ticks == "Numbers") { val np = ink(q, edge(PI / 2) * .17f, q.weight.coerceAtLeast(300), Face.argb(q.ink)); for (n in 1..12) { val a = n * PI / 6; val r = edge(a); text(c, numerals("$n", q), x + (sin(a) * r * .92).toFloat(), y - (cos(a) * r * .92).toFloat(), np) } }
        else if (q.ticks != "None") for (n in 0 until 60) {
            val big = n % 5 == 0
            if ((q.ticks == "Quarters" && n % 15 != 0) || (q.ticks == "Dots" && !big)) continue
            val a = n * PI / 30; val r = edge(a); val sx = sin(a).toFloat(); val cy = -cos(a).toFloat()
            if (q.ticks == "Dots") c.drawCircle(x + sx * r, y + cy * r, 4f, p)
            else { p.strokeWidth = if (big) 3f else 1.2f; val inr = r - if (big) 18 else 9; c.drawLine(x + sx * inr, y + cy * inr, x + sx * r, y + cy * r, p) }
        }
    }
    private fun analog(c: Canvas, q: Face, live: Live, x: Float, y: Float) {
        val r = 176f * q.cs / 134f; marks(c, q, x, y) { r }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Face.argb(q.ink); strokeCap = Paint.Cap.ROUND; alpha = (q.op * 255).roundToInt() }
        val s = live.time.get(Calendar.SECOND) + live.time.get(Calendar.MILLISECOND) / 1000f; val m = live.time.get(Calendar.MINUTE) + s / 60; val h = live.time.get(Calendar.HOUR) + m / 60
        fun hand(deg: Float, len: Float, wide: Float, colour: Int) {
            c.save(); c.rotate(deg, x, y); p.color = colour; p.alpha = (q.op * 255).roundToInt()
            when (q.hands) {
                "Sharp" -> c.drawPath(Path().apply { moveTo(x - wide * .7f, y + 14); lineTo(x, y - len); lineTo(x + wide * .7f, y + 14); close() }, p)
                "Hollow" -> { p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; c.drawRoundRect(x - wide * .8f, y - len, x + wide * .8f, y - 8, wide, wide, p); p.style = Paint.Style.FILL }
                else -> { p.strokeWidth = if (q.hands == "Hairline") 2f else wide; c.drawLine(x, y, x, y - len, p) }
            }
            c.restore()
        }
        hand(h * 30, r * .54f, 11f, Face.argb(q.ink)); hand(m * 6, r * .82f, 8f, Face.argb(q.mink.ifEmpty { q.ink }))
        if (q.sech) { p.strokeWidth = 2.5f; p.color = Face.argb(q.colors[2]); c.save(); c.rotate(s * 6, x, y); c.drawLine(x, y + 22, x, y - r * .9f, p); c.restore() }
        p.color = Face.argb(q.ink); c.drawCircle(x, y, 7f, p)
    }

    fun value(w: Widget, live: Live): String {
        fun d(f: String) = SimpleDateFormat(f, Locale.ENGLISH).apply { timeZone = live.time.timeZone }.format(live.time.time)
        return when (w.k) {
            "date" -> d("EEE d MMM"); "weekday" -> d("EEEE"); "day" -> d("d"); "month" -> d("MMMM"); "next" -> live.next
            "steps" -> (live.steps?.let { "%,d".format(it) } ?: "--") + " steps"; "goal" -> (live.steps?.takeIf { live.goal > 0 }?.let { "${it * 100L / live.goal}" } ?: "--") + "%"; "heart" -> (live.heart?.toString() ?: "--") + " bpm"; "battery" -> (live.battery?.toString() ?: "--") + "%"; "weather" -> live.weather.ifEmpty { "--°" }
            "secs" -> d("ss"); "ampm" -> d("a"); "text" -> w.text.ifEmpty { "Hello" }; else -> ""
        }
    }
    private fun widget(c: Canvas, q: Face, w: Widget, live: Live) {
        val colour = when (w.c) { "Light" -> q.colors[0]; "Middle" -> q.colors[1]; "Accent" -> q.colors[2]; else -> q.ink }
        val x = w.x * 4.1f; val y = w.y * 5.02f
        val p = ink(q.copy(track = 0f, stretch = 1f, slant = 0f), w.s, w.w, Face.argb(colour))
        if (w.k == "line") { p.strokeWidth = 2f; c.drawLine(x - w.s * 2, y, x + w.s * 2, y, p) } else text(c, value(w, live), x, y, p)
    }

    fun bitmap(q: Face, live: Live, scale: Float = 1f, detail: Int = 72): Bitmap =
        Bitmap.createBitmap((W * scale).toInt(), (H * scale).toInt(), Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.scale(scale, scale); draw(c, q, 3f, live, detail) }

    /** Only the parts that never change. Fastrack draws the live time and date on top. */
    fun background(q: Face, t: Float = 4.2f, spread: Matrix? = null): Bitmap = Bitmap.createBitmap(W.toInt(), H.toInt(), Bitmap.Config.ARGB_8888).also {
        val c = Canvas(it); c.drawColor(Face.argb(q.bg)); photo(c, q); c.save(); spread?.let(c::concat); light(c, q, t, 120); c.restore()
        q.w.filter { w -> w.k == "text" || w.k == "line" }.forEach { w -> widget(c, q, w, Live()) }
    }

    /** Stretches the light so it reaches the edges of the watch screen. Light that already does is left alone. */
    private fun spread(q: Face): Matrix {
        val b = Bitmap.createBitmap(103, 126, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.BLACK); c.scale(.25f, .25f)
        for (k in 0..5) light(c, q, 4.2f + k * .5f, 60)
        val px = IntArray(103 * 126); b.getPixels(px, 0, 103, 0, 0, 103, 126); b.recycle()
        val on = px.indices.filter { max(px[it] shr 16 and 255, max(px[it] shr 8 and 255, px[it] and 255)) > 50 }; val m = Matrix(); if (on.isEmpty()) return m
        val l = on.minOf { it % 103 } * 4f; val r = (on.maxOf { it % 103 } + 1) * 4f; val t = on.minOf { it / 103 } * 4f; val u = (on.maxOf { it / 103 } + 1) * 4f
        m.postTranslate(-(l + r) / 2, -(t + u) / 2); m.postScale((398 / (r - l)).coerceIn(1f, 1.7f), (486 / (u - t)).coerceIn(1f, 1.7f)); m.postTranslate(205f, 251f)
        return m
    }

    /** One hand as the watch wants it: upright on black, which the watch leaves out. */
    private fun hand(q: Face, len: Int, tail: Int, wide: Float, colour: Int, cap: Int?): FaceFile.Hand {
        val w = 24; val h = len + tail; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val x = w / 2f; val y = len.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour; strokeCap = Paint.Cap.ROUND }; val top = wide / 2 + 1
        when (q.hands) {
            "Sharp" -> c.drawPath(Path().apply { moveTo(x - wide * .7f, h - 1f); lineTo(x, 1f); lineTo(x + wide * .7f, h - 1f); close() }, p)
            "Hollow" -> { p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; val o = min(wide * .8f, 9f); c.drawRoundRect(x - o, 3f, x + o, y - 8, o, o, p); p.style = Paint.Style.FILL }
            else -> { p.strokeWidth = if (q.hands == "Hairline") min(wide, 3f) else wide; c.drawLine(x, top, x, h - top, p) }
        }
        if (cap != null) { p.color = cap; c.drawCircle(x, y, 8f, p) }
        val px = pic(b).rgb; b.recycle()
        // Half-clear dots become solid or nothing. The watch smooths the edges itself. Pure black would be see-through.
        for (i in px.indices) px[i] = if (px[i] ushr 24 < 128 || i % w == 0 || i % w == w - 1) 0xFF shl 24 else (px[i] or (0xFF shl 24)).let { if (FaceFile.to565(it) == 0) 0xFF080808.toInt() else it }
        return FaceFile.Hand(FaceFile.Pic(w, h, px), len)
    }

    /** The design as a real watch face, with its numbers drawn in the design's own type and colour. The biggest numbers that fit are used. */
    fun forWatch(q: Face, time: Calendar, want: WatchBuild): FaceFile.Design {
        require(q.photo.isEmpty() || want.look == WatchLook.Still) { "A photo can't move" }
        val size = WatchBuild.NUMBERS[want.numbers] ?: 1f; val sizes = if (want.look == WatchLook.Moving) listOf(.72f, .6f) else listOf(1f, .85f, .7f, .6f)
        for (k in sizes.map { min(it, size) }.distinct()) forWatch(q, time, want, WatchPlan.of(q, k))?.let { return it }
        throw IllegalArgumentException("The design is too big")
    }
    private fun forWatch(q: Face, time: Calendar, want: WatchBuild, plan: WatchPlan): FaceFile.Design? {
        val bg = Face.argb(q.bg); val flat = q.copy(tglow = 0f, op = 1f, track = 0f); val edge = if (want.fill) spread(q) else null
        fun width(p: Paint, all: List<String>) = all.maxOf { val b = Rect(); p.getTextBounds(it, 0, it.length, b); b.width() } + 2
        fun cells(size: Float, make: (Float) -> Paint, all: List<String>, like: String, w: Int, h: Int): List<FaceFile.Pic> {
            val b = Rect(); fun height(p: Paint) = b.also { p.getTextBounds(like, 0, like.length, it) }.height()
            var s = size; var p = make(s); while (s > 10f && (width(p, all) > w || height(p) + 4 > h)) { s -= 1f; p = make(s) }
            height(p); return all.map { t ->
                val m = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(m); c.drawColor(bg); c.drawText(t, w / 2f, h / 2f - b.exactCenterY(), p); pic(m)
            }
        }
        fun blank(n: Int, w: Int, h: Int) = List(n) { FaceFile.Pic(w, h, IntArray(w * h) { bg }) }
        val signs = (0..9).map { "$it" } + listOf(":", "-", ".", "/"); val days = listOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT")
        val small = { s: Float -> ink(flat.copy(stretch = 1f, slant = 0f), s, 400, Face.argb(q.ink)) }
        // The shading runs across one digit, because each digit is its own small picture.
        val signPics = if (!plan.timed) blank(14, plan.digitW, plan.digitH) else cells(plan.digitH * 1.5f, { ink(flat, it, q.weight, Face.argb(q.ink)).also { p -> style(p, flat, plan.digitW / 2f, plan.digitH / 2f) } }, signs.map { numerals(it, q) }, numerals("0", q), plan.digitW, plan.digitH)
        val dayPics = if (plan.dated) cells(24f, small, days, "S", plan.dayW, plan.dayH) else blank(7, plan.dayW, plan.dayH)
        val smallPics = if (plan.dated) cells(24f, small, signs.take(10), "0", plan.smallW, plan.smallH) else blank(10, plan.smallW, plan.smallH)
        val ink = Face.argb(q.ink); val hands = if (!plan.hands) emptyList() else {
            val far = if (want.fill) 1f else .86f; val third = Face.argb(q.colors[2])
            fun l(n: Int) = (n * far).roundToInt()
            listOf(hand(q, l(112), 14, 11f, ink, null), hand(q, l(172), 14, 8f, Face.argb(q.mink.ifEmpty { q.ink }), if (q.sech) null else ink)) + if (q.sech) listOf(hand(q.copy(hands = "Round"), l(188), 30, 3f, third, third)) else emptyList()
        }
        // Digits are solid boxes on the watch, so the light fades out behind them.
        val fade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg; maskFilter = BlurMaskFilter(16f, BlurMaskFilter.Blur.NORMAL) }; val solid = Paint().apply { color = bg }
        // Marks follow the shape of the screen when the face fills it, and a circle when it doesn't.
        val rim = { a: Double -> if (want.fill) (1 / ((abs(sin(a)) / 197).pow(6) + (abs(cos(a)) / 243).pow(6)).pow(1 / 6.0)).toFloat() else 168f }
        // On black the marks stay sharp on the background, and the light moves over them. Moving pictures are half as sharp.
        val apart = plan.hands && want.look == WatchLook.Moving && FaceFile.to565(bg) == 0
        fun scene(t: Float) = background(q, t, edge).also { b -> Canvas(b).run {
            if (plan.hands && !apart) marks(this, q, 205f, 251f, rim)
            plan.boxes.map { RectF(it.x.toFloat(), it.y.toFloat(), (it.x + it.w).toFloat(), (it.y + it.h).toFloat()) }.forEach { r -> drawRoundRect(RectF(r).apply { inset(-10f, -10f) }, 18f, 18f, fade); drawRect(r, solid) }
        } }
        val at = (time.timeInMillis / 1000).toInt(); val empty = FaceFile.Pic(FaceFile.PREVIEW_W, FaceFile.PREVIEW_H, IntArray(FaceFile.PREVIEW_W * FaceFile.PREVIEW_H))
        val plain = if (apart) { val b = Bitmap.createBitmap(FaceFile.W, FaceFile.H, Bitmap.Config.ARGB_8888); Canvas(b).run { drawColor(bg); marks(this, q, 205f, 251f, rim) }; pic(b).also { b.recycle() } } else blank(1, FaceFile.W, FaceFile.H)[0]
        val fixed = listOf(empty) + signPics + dayPics + dayPics + smallPics + hands.map { it.pic }
        val room = FaceFile.room(fixed, plain) - 4 * hands.size
        val frames = if (want.look == WatchLook.Moving) frames(room, bg, WatchBuild.PACES[want.pace] ?: .07f, ::scene) ?: return null else emptyList()
        // A still picture is stored whole when there is room, compactly when there isn't.
        val whole = room + FaceFile.weigh(plain) >= FaceFile.W * FaceFile.H * 2
        val back = when { frames.isNotEmpty() -> plain; whole -> pic(scene(4.2f)); else -> (0..2).firstNotNullOfOrNull { n -> (if (n == 0) pic(scene(4.2f)) else soft(scene(4.2f), n, bg)).takeIf { FaceFile.weigh(it) <= room + FaceFile.weigh(plain) } } ?: return null }
        // A photo is always stored whole. When there is no room for that, smaller numbers are tried.
        if (q.photo.isNotEmpty() && !whole) return null
        fun design(preview: FaceFile.Pic) = FaceFile.Design(preview, back, signPics, dayPics + dayPics, smallPics, plan.spots, at, frames, hands, !whole || frames.isNotEmpty())
        return design(pic(Bitmap.createScaledBitmap(shown(design(empty), time), FaceFile.PREVIEW_W, FaceFile.PREVIEW_H, true)))
    }

    /**
     * As many pictures of the moving light as the watch has room for. The light eases to one side and the watch plays it back again.
     * [step] is how far the light moves between pictures. Small steps look smoother, because the watch shows only five pictures a second.
     * They are drawn at half width, and at half height too when a design is very bright.
     */
    private fun frames(room: Int, bg: Int, step: Float, scene: (Float) -> Bitmap): List<FaceFile.Pic>? {
        for (tall in 1..2) {
            var n = FaceFile.MOST_FRAMES; var tooMany = n + 1; var best: List<FaceFile.Pic>? = null
            while (n >= 8 && n < tooMany) {
                val made = List(n) { soft(scene(4.2f + (n - 1) * step * (1 - cos(PI.toFloat() * it / (n - 1)))), tall, bg) }
                val size = FaceFile.weight(made)
                if (size <= room) { best = made; n++; continue }
                tooMany = n; n = min(n - 1, (n.toLong() * room / size).toInt()); if (best != null) break
            }
            if (best != null) return best
        }
        return null
    }
    /** Joins every 2 by [tall] dots into one colour. Dots that are almost background become background, which takes no room. */
    private fun soft(b: Bitmap, tall: Int, bg: Int): FaceFile.Pic {
        val px = pic(b).rgb; val w = b.width; val out = IntArray(px.size); b.recycle()
        for (y in 0 until px.size / w step tall) for (x in 0 until w step 2) {
            var r = 0; var g = 0; var l = 0
            for (j in 0 until tall) for (i in 0..1) { val c = px[(y + j) * w + x + i]; r += c shr 16 and 255; g += c shr 8 and 255; l += c and 255 }
            val n = 2 * tall; r /= n; g /= n; l /= n
            val near = max(abs(r - (bg shr 16 and 255)), max(abs(g - (bg shr 8 and 255)), abs(l - (bg and 255)))) < 10
            val c = if (near) bg else (255 shl 24) or (r shl 16) or (g shl 8) or l
            for (j in 0 until tall) for (i in 0..1) out[(y + j) * w + x + i] = c
        }
        return FaceFile.Pic(w, px.size / w, out)
    }
    /** What the watch should show at [t]. */
    fun shown(d: FaceFile.Design, t: Calendar, step: Int = 0) = picture(FaceFile.compose(d, t.get(Calendar.HOUR_OF_DAY), t.get(Calendar.MINUTE), t.get(Calendar.DAY_OF_WEEK) - 1, t.get(Calendar.DAY_OF_MONTH), step, t.get(Calendar.SECOND)))
    private fun pic(b: Bitmap) = FaceFile.Pic(b.width, b.height, IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) })
    private fun picture(p: FaceFile.Pic): Bitmap = Bitmap.createBitmap(p.rgb, p.w, p.h, Bitmap.Config.ARGB_8888)

    /** Makes the packed file and reads it back. Drawing the result with [shown] shows what the file really holds. */
    fun watchFile(q: Face, time: Calendar, want: WatchBuild): Pair<ByteArray, FaceFile.Design> {
        val file = FaceFile.pack(FaceFile.build(forWatch(q, time, want)))
        return file to FaceFile.read(FaceFile.unpack(file))
    }

    /** Share of the screen that is lit, for the always-on limit. */
    fun lit(q: Face, live: Live): Float {
        val b = bitmap(q, live, .5f, 40); val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return px.sumOf { max(max(it shr 16 and 255, it shr 8 and 255), it and 255) / 255.0 }.toFloat() / px.size * 100
    }
}
