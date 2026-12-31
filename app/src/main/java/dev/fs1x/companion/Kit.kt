package dev.fs1x.companion

import android.hardware.*
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.Surface
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.*

/* Intervals */
/** Where an interval session is after [sec] seconds: the round from 1, if it is work, and the seconds left. Null once it is over. There is no rest after the last round. */
data class Beat(val round: Int, val work: Boolean, val left: Int)
fun beat(sec: Int, work: Int, rest: Int, rounds: Int): Beat? {
    if (sec >= rounds * (work + rest) - rest) return null
    val round = sec / (work + rest); val into = sec % (work + rest)
    return if (into < work) Beat(round + 1, true, work - into) else Beat(round + 1, false, work + rest - into)
}
@Composable fun IntervalsTool(back: @Composable () -> Unit) {
    var work by rememberSaveable { mutableIntStateOf(30) }; var rest by rememberSaveable { mutableIntStateOf(15) }; var rounds by rememberSaveable { mutableIntStateOf(8) }; var since by rememberSaveable { mutableLongStateOf(0L) }; var sec by remember { mutableIntStateOf(0) }; var sound by rememberSaveable { mutableStateOf(true) }
    val view = LocalView.current; val on = since > 0; val now = if (on) beat(sec, work, rest, rounds) else null; var finished by rememberSaveable { mutableStateOf(false) }
    val tone = remember { try { ToneGenerator(AudioManager.STREAM_MUSIC, 80) } catch (e: RuntimeException) { null } }; DisposableEffect(Unit) { onDispose { tone?.release() } }
    fun cue(long: Boolean) { if (sound) tone?.startTone(if (long) ToneGenerator.TONE_PROP_BEEP2 else ToneGenerator.TONE_PROP_BEEP, if (long) 420 else 120); view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    LaunchedEffect(since) {
        if (since == 0L) return@LaunchedEffect
        var last: Beat? = null
        while (true) {
            sec = ((SystemClock.elapsedRealtime() - since) / 1000).toInt(); val b = beat(sec, work, rest, rounds)
            if (b == null) { cue(true); finished = true; since = 0; break }
            if (last == null || b.round != last.round || b.work != last.work) cue(true) else if (b.left <= 3 && b.left != last.left) cue(false)
            last = b; delay(100)
        }
    }
    DisposableEffect(on) { view.keepScreenOn = on; onDispose { view.keepScreenOn = false } }
    Page("Intervals", if (on) "Round ${now?.round ?: rounds} of $rounds" else "Work and rest, timed for you", back) {
        if (on && now != null) {
            Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), Alignment.Center) { Ring(now.left / (if (now.work) work else rest).toFloat(), Modifier.size(280.dp), 16.dp) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(if (now.work) "Work" else "Rest", color = if (now.work) Coral else Aqua, style = MaterialTheme.typography.titleLarge); Rolling("${now.left}", TextStyle(color = Color.White, fontSize = 96.sp, fontWeight = FontWeight(250), fontFeatureSettings = "tnum", fontFamily = MaterialTheme.typography.bodyLarge.fontFamily)) } } }
            Go("Stop") { since = 0; finished = false }; Small("Keep this screen open. The sounds stop if you leave it.")
        } else {
            if (finished) Tile { Head("Session finished"); Small("$rounds rounds done.") }
            Wrap { listOf(Triple("Quick", 20 to 10, 8), Triple("Steady", 40 to 20, 10), Triple("Stretch", 30 to 5, 12)).forEach { (n, t, r) -> Choice(n, work == t.first && rest == t.second && rounds == r) { work = t.first; rest = t.second; rounds = r } } }
            Tile {
                @Composable fun line(name: String, v: Int, lo: Int, hi: Int, by: Int, unit: String, set: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) { Text("$name, $v$unit", Modifier.weight(1f)); TextButton({ set(v - by) }, enabled = v - by >= lo) { Text("Less") }; TextButton({ set(v + by) }, enabled = v + by <= hi) { Text("More") } }
                line("Work", work, 5, 600, 5, " s") { work = it }; line("Rest", rest, 0, 300, 5, " s") { rest = it }; line("Rounds", rounds, 1, 50, 1, "") { rounds = it }
                val all = rounds * (work + rest) - rest; Small("%d:%02d in total".format(all / 60, all % 60)); Toggle("Sounds", null, sound) { sound = it }
            }
            Go("Start") { finished = false; sec = 0; since = SystemClock.elapsedRealtime() }
        }
    }
}

/* Compass and level */
private val WINDS = listOf("North", "North-east", "East", "South-east", "South", "South-west", "West", "North-west")
fun wind(degrees: Float) = WINDS[((degrees % 360 + 360) % 360 / 45f).roundToInt() % 8]
@Composable fun CompassTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val view = LocalView.current; var level by rememberSaveable { mutableStateOf(false) }; var turn by remember { mutableFloatStateOf(0f) }; var way by remember { mutableIntStateOf(-1) }; var tiltX by remember { mutableFloatStateOf(0f) }; var tiltY by remember { mutableFloatStateOf(0f) }; var sure by remember { mutableIntStateOf(3) }
    val m = remember { c.getSystemService(SensorManager::class.java) }; val north = remember { m.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) }; val down = remember { m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    DisposableEffect(level) {
        val l = object : SensorEventListener {
            val r = FloatArray(9); val q = FloatArray(9); val a = FloatArray(3)
            override fun onAccuracyChanged(s: Sensor, n: Int) { sure = n }
            override fun onSensorChanged(e: SensorEvent) {
                if (level) { val g = max(1f, sqrt(e.values.take(3).sumOf { (it * it).toDouble() }).toFloat()); tiltX += (Math.toDegrees(asin((e.values[0] / g).coerceIn(-1f, 1f)).toDouble()).toFloat() - tiltX) * .15f; tiltY += (Math.toDegrees(asin((e.values[1] / g).coerceIn(-1f, 1f)).toDouble()).toFloat() - tiltY) * .15f; return }
                SensorManager.getRotationMatrixFromVector(r, e.values)
                val (x, y) = when (view.display?.rotation) { Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X; Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y; Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X; else -> SensorManager.AXIS_X to SensorManager.AXIS_Y }
                SensorManager.remapCoordinateSystem(r, x, y, q); SensorManager.getOrientation(q, a)
                // Turns the short way round, so passing north never spins the dial.
                val to = Math.toDegrees(a[0].toDouble()).toFloat(); turn += ((to - turn) % 360 + 540) % 360 - 180; way = ((to.roundToInt() % 360) + 360) % 360
            }
        }
        (if (level) down else north)?.let { m.registerListener(l, it, SensorManager.SENSOR_DELAY_UI) }; onDispose { m.unregisterListener(l) }
    }
    Page(if (level) "Level" else "Compass", "Uses this phone’s own sensors", back) {
        Wrap { Choice("Compass", !level) { level = false }; Choice("Level", level) { level = true } }
        if ((if (level) down else north) == null) { Tile { Head("Not on this phone"); Small("This phone has no sensor for that.") }; return@Page }
        if (level) {
            val flat = abs(tiltX) < 1 && abs(tiltY) < 1; val tick = rememberTick(); LaunchedEffect(flat) { if (flat) tick() }
            Box(Modifier.fillMaxWidth().height(340.dp), Alignment.Center) {
                Canvas(Modifier.size(300.dp).semantics { contentDescription = if (flat) "Level" else "Not level" }) { val r = size.width / 2; drawCircle(Field, r); drawCircle(if (flat) Cream else Soft, r * .24f, style = Stroke(3.dp.toPx())); val d = Offset(tiltX, -tiltY) * (r / 30f); val far = hypot(d.x, d.y); val k = if (far > r * .78f) r * .78f / far else 1f; drawCircle(if (flat) Cream else Coral, r * .2f, center + d * k) }
            }
            Text(if (flat) "Level" else "%.0f° across, %.0f° along".format(abs(tiltX), abs(tiltY)), style = MaterialTheme.typography.titleLarge); Small("Lay the phone flat on its back.")
        } else {
            Box(Modifier.fillMaxWidth().height(340.dp), Alignment.Center) {
                val red = Coral; val light = Cream
                Canvas(Modifier.size(310.dp)) {
                    val r = size.width / 2
                    rotate(-turn) { for (d in 0 until 360 step 6) rotate(d.toFloat()) { val main = d % 90 == 0; drawLine(if (d == 0) red else if (main) light else Color(0xFF59636A), Offset(r, 2.dp.toPx()), Offset(r, (if (main) 30 else if (d % 30 == 0) 20 else 11).dp.toPx()), (if (main) 5 else 2).dp.toPx(), StrokeCap.Round) } }
                    drawLine(Color.White, Offset(r, 38.dp.toPx()), Offset(r, 62.dp.toPx()), 4.dp.toPx(), StrokeCap.Round)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(if (way < 0) "--" else "$way°", fontSize = 76.sp, lineHeight = 80.sp, fontWeight = FontWeight(250)); Text(if (way < 0) "Finding north" else wind(way.toFloat()), color = Soft) }
            }
            Small("Shows magnetic north, marked in colour. Metal and magnets nearby can push it off."); if (sure <= SensorManager.SENSOR_STATUS_ACCURACY_LOW) Text("It isn’t sure right now. Move the phone in a figure of eight.", color = Cream)
        }
    }
}

/* Converter */
object Units {
    class U(val name: String, val by: Double, val plus: Double = 0.0)
    /** Each unit as a multiple of the first one. Temperature also has a shift. */
    val ALL: Map<String, List<U>> = linkedMapOf(
        "Length" to listOf(U("m", 1.0), U("km", 1000.0), U("cm", .01), U("mm", .001), U("mile", 1609.344), U("yard", .9144), U("foot", .3048), U("inch", .0254)),
        "Weight" to listOf(U("kg", 1.0), U("g", .001), U("tonne", 1000.0), U("pound", .45359237), U("ounce", .028349523125), U("tola", .0116638038)),
        "Heat" to listOf(U("°C", 1.0), U("°F", 5 / 9.0, -32.0), U("K", 1.0, -273.15)),
        "Volume" to listOf(U("litre", 1.0), U("ml", .001), U("cup", .24), U("tablespoon", .015), U("teaspoon", .005), U("US gallon", 3.785411784)),
        "Area" to listOf(U("m²", 1.0), U("km²", 1e6), U("sq ft", .09290304), U("acre", 4046.8564224), U("hectare", 1e4), U("cent", 40.468564224)),
        "Speed" to listOf(U("km/h", 1.0), U("m/s", 3.6), U("mph", 1.609344), U("knot", 1.852)),
        "Data" to listOf(U("MB", 1.0), U("GB", 1000.0), U("TB", 1e6), U("KB", .001), U("MiB", 1.048576), U("GiB", 1073.741824)))
    private val SAID = mapOf("m" to "metre metres meter meters", "km" to "kilometre kilometres kilometer kilometers kms", "cm" to "centimetre centimetres centimeter centimeters", "mm" to "millimetre millimetres millimeter millimeters", "mile" to "miles", "yard" to "yards", "foot" to "feet ft", "inch" to "inches in",
        "kg" to "kilo kilos kilogram kilograms kgs", "g" to "gram grams", "tonne" to "tonnes ton tons", "pound" to "pounds lb lbs", "ounce" to "ounces oz", "tola" to "tolas", "°C" to "celsius c", "°F" to "fahrenheit f", "K" to "kelvin",
        "litre" to "litres liter liters l", "ml" to "millilitre millilitres milliliter milliliters", "cup" to "cups", "tablespoon" to "tablespoons tbsp", "teaspoon" to "teaspoons tsp", "US gallon" to "gallon gallons", "acre" to "acres", "hectare" to "hectares", "cent" to "cents", "km/h" to "kmph kph", "knot" to "knots")
    /** The unit someone means, with its kind. */
    fun named(text: String): Pair<String, U>? {
        val q = text.trim().removePrefix("degrees ").lowercase()
        for ((k, l) in ALL) for (u in l) if (u.name.lowercase() == q || q in SAID[u.name].orEmpty().split(' ')) return k to u
        return null
    }
    fun turn(v: Double, a: U, b: U) = (v + a.plus) * a.by / b.by - b.plus
    fun show(v: Double): String = Sum.show(java.math.BigDecimal(v).round(java.math.MathContext(7)).toDouble())
}
@Composable fun ConvertTool(back: @Composable () -> Unit) {
    var kind by rememberSaveable { mutableStateOf("Length") }; var from by rememberSaveable { mutableIntStateOf(0) }; var text by rememberSaveable { mutableStateOf("1") }; val all = Units.ALL.getValue(kind); val v = text.trim().replace(',', '.').replace('−', '-').toDoubleOrNull()?.takeIf { it.isFinite() }
    Page("Converter", action = back) {
        Wrap { Units.ALL.keys.forEach { k -> Choice(k, k == kind) { kind = k; from = 0 } } }
        Input(text, "How many ${all[from].name}") { text = it.take(16) }
        Wrap { all.forEachIndexed { i, u -> Choice(u.name, i == from) { from = i } } }
        if (v == null) Small("Type a number.") else all.forEachIndexed { i, u -> if (i != from) Tile { Row(verticalAlignment = Alignment.CenterVertically) { Text(Units.show(Units.turn(v, all[from], u)), Modifier.weight(1f), fontSize = 30.sp, fontWeight = FontWeight(300)); Text(u.name, color = Soft) } } }
    }
}

/* Decide */
@Composable fun DecideTool(back: @Composable () -> Unit) {
    var said by rememberSaveable { mutableStateOf("") }; var count by remember { mutableIntStateOf(0) }; var text by rememberSaveable { mutableStateOf("") }; val pop = remember { Animatable(1f) }; val tick = rememberTick()
    val picks = text.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
    LaunchedEffect(count) { if (count > 0) { pop.snapTo(.4f); pop.animateTo(1f, spring(.4f, 320f)); tick() } }
    fun say(t: String) { said = t; count++ }
    Page("Decide", "Let chance choose", back) {
        Box(Modifier.fillMaxWidth().height(230.dp), Alignment.Center) { Text(said.ifEmpty { "Ready" }, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = (1 - pop.value) * 24 }, fontSize = if (said.length > 12) 40.sp else 76.sp, lineHeight = if (said.length > 12) 46.sp else 82.sp, fontWeight = FontWeight(300), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        Wrap { Go("Flip a coin") { say(if ((0..1).random() == 0) "Heads" else "Tails") }; Go("Roll a dice") { say("${(1..6).random()}") }; Quiet("Two dice") { val a = (1..6).random(); val b = (1..6).random(); say("$a + $b = ${a + b}") }; Quiet("1 to 100") { say("${(1..100).random()}") } }
        Tile { Head("Pick one for me"); Input(text, "Choices, with commas between", lines = 2) { text = it }; Go("Pick", picks.size > 1) { say(picks.random()) } }
    }
}
