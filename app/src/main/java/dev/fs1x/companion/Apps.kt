package dev.fs1x.companion

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

/** An app opens as a circle growing out of its own icon, and closes back into it. */
private class Opening(private val part: Float, private val from: Offset) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val far = hypot(max(from.x, size.width - from.x), max(from.y, size.height - from.y)); val r = far * part
        return Outline.Generic(Path().apply { addOval(Rect(from, max(r, .5f))) })
    }
}
private class AppIcon(val name: String, val icon: String)
private val DAY = listOf(AppIcon("Notes", "pen"), AppIcon("Reminders", "bell"), AppIcon("Lists", "check"), AppIcon("Timetable", "table"), AppIcon("Countdowns", "flag"), AppIcon("Journal", "book"), AppIcon("Money", "coin"), AppIcon("Weather", "cloud"), AppIcon("Briefing", "cal"), AppIcon("Promises", "send"), AppIcon("People", "face"), AppIcon("Look back", "prev"))
private val GROUPS = listOf("Your day" to DAY,
    "Your assistant" to listOf(AppIcon("About me", "face"), AppIcon("Routines", "again"), AppIcon("Plan my day", "cal")),
    "Your phone and watch" to listOf(AppIcon("Phone apps", "grid"), AppIcon("Inbox", "bell"), AppIcon("Controls", "set"), AppIcon("Screen time", "time"), AppIcon("Watch settings", "watch2"), AppIcon("Live apps", "bolt")),
    "Move and rest" to listOf(AppIcon("Workout", "run"), AppIcon("Intervals", "again"), AppIcon("Trends", "step"), AppIcon("Habits", "rings"), AppIcon("Nudges", "drop"), AppIcon("Weekly report", "chart"), AppIcon("Focus", "moon"), AppIcon("Coach", "spark"), AppIcon("Missions", "bolt"), AppIcon("Quests", "flag"), AppIcon("Year in light", "sun"), AppIcon("Breathe", "wave"), AppIcon("Sounds", "vol")),
    "Learn and play" to listOf(AppIcon("Flashcards", "cards"), AppIcon("Translator", "globe"), AppIcon("AI Eyes", "eye"), AppIcon("My apps", "grid"), AppIcon("Watch faces", "watch2"), AppIcon("Merge", "plus"), AppIcon("Practice", "mic"), AppIcon("Prompter", "play")),
    "Tools" to listOf(AppIcon("Clock", "time"), AppIcon("Calculator", "calc"), AppIcon("Converter", "swap"), AppIcon("Compass", "compass"), AppIcon("Decide", "dice"), AppIcon("Music", "note"), AppIcon("Search", "search"), AppIcon("Way out", "phone")))
val APP_NAMES = GROUPS.flatMap { it.second }.map { it.name }

@Composable fun AppsScreen(assistant: () -> Unit) {
    var open by rememberSaveable { mutableStateOf("") }; var shown by rememberSaveable { mutableStateOf("") }; val part = remember { Animatable(if (open.isEmpty()) 0f else 1f) }
    val places = remember { HashMap<String, Offset>() }; var root by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(open) {
        if (open.isNotEmpty()) { shown = open; part.animateTo(1f, spring(.95f, 150f)) } else if (shown.isNotEmpty()) { part.animateTo(0f, tween(330, easing = FastOutSlowInEasing)); shown = "" }
    }
    val covered by remember { derivedStateOf { part.value >= .999f } }
    LaunchedEffect(Route.app) { if (Route.app.isNotEmpty()) { if (Route.app in APP_NAMES) open = Route.app; Route.app = "" } }
    BackHandler(open.isNotEmpty()) { open = "" }
    Box(Modifier.fillMaxSize().onGloballyPositioned { root = it.boundsInRoot().topLeft }) {
        // The launcher sinks back while an app is open.
        Box(Modifier.graphicsLayer { val s = 1f - .12f * part.value.coerceIn(0f, 1f); scaleX = s; scaleY = s; alpha = 1f - part.value.coerceIn(0f, 1f) }) {
            if (open.isEmpty() || !covered) Page("Apps") {
                GROUPS.forEach { (title, apps) -> Box(Modifier.arrive().padding(top = 10.dp, bottom = 4.dp)) { Head(title) }; apps.chunked(3).forEach { row -> Row(Modifier.fillMaxWidth().arrive().padding(bottom = 10.dp)) { row.forEach { e ->
                    val ai = e.name == "AI Eyes" || e.name == "Briefing"
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.onGloballyPositioned { places[e.name] = it.boundsInRoot().center }.press(CircleShape, Color(0xFF1A1E20)) { if (open.isEmpty()) open = e.name }.size(84.dp)
                            .then(if (ai) Modifier.background(Brush.linearGradient(listOf(Aqua, Cream, Coral))) else Modifier), Alignment.Center) { Glyph(e.icon, e.name, 36.dp, if (ai) Deep else Cream) }
                        Text(e.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    }
                }; repeat(3 - row.size) { Spacer(Modifier.weight(1f)) } } } }
            }
        }
        if (shown.isNotEmpty()) {
            val from = places[shown]?.minus(root) ?: Offset(540f, 1200f)
            Box(Modifier.fillMaxSize().graphicsLayer { clip = true; shape = if (part.value >= .999f) RectangleShape else Opening(part.value.coerceAtLeast(0f), from) }.background(Night)) {
                val back: @Composable () -> Unit = { Round("close", "Close") { open = "" } }
                when (shown) {
                    "Notes" -> NotesTool(back, assistant); "Reminders" -> RemindersTool(back); "Focus" -> FocusTool(back); "Briefing" -> BriefingTool(back); "Translator" -> TranslateTool(back); "AI Eyes" -> EyesTool(back)
                    "Clock" -> ClockTool(back); "Music" -> MusicTool(back); "Breathe" -> BreatheTool(back); "Trends" -> TrendsTool(back); "Workout" -> WorkoutTool(back); "Habits" -> HabitsTool(back); "My apps" -> MyAppsTool(back); "Calculator" -> CalcTool(back); "Watch faces" -> FacesTool(back); "Weather" -> WeatherTool(back)
                    "Lists" -> ListsTool(back); "Countdowns" -> CountdownsTool(back); "Journal" -> JournalTool(back); "Timetable" -> TimetableTool(back); "Flashcards" -> CardsTool(back); "Money" -> MoneyTool(back); "Nudges" -> NudgesTool(back); "Weekly report" -> ReportTool(back); "Sounds" -> SoundsTool(back); "Merge" -> MergeTool(back)
                    "Intervals" -> IntervalsTool(back); "Compass" -> CompassTool(back); "Converter" -> ConvertTool(back); "Decide" -> DecideTool(back); "Search" -> SearchTool(back); "Promises" -> PromisesTool(back); "People" -> PeopleTool(back); "Look back" -> PastTool(back)
                    "Coach" -> CoachTool(back); "Missions" -> MissionsTool(back); "Quests" -> QuestsTool(back); "Year in light" -> YearTool(back); "Practice" -> PracticeTool(back); "Prompter" -> PrompterTool(back); "Way out" -> WayOutTool(back)
                    "Phone apps" -> PhoneAppsTool(back); "Inbox" -> InboxTool(back); "Controls" -> ControlsTool(back); "Screen time" -> ScreenTimeTool(back); "Watch settings" -> WatchSettingsTool(back); "Live apps" -> LiveTool(back); "About me" -> AboutMeTool(back); "Routines" -> RoutinesTool(back); "Plan my day" -> PlanDayTool(back)
                }
            }
        }
    }
}

/* Clock */
object Stopwatch {
    var since by mutableLongStateOf(0L); private set
    var kept by mutableLongStateOf(0L); private set
    val laps = mutableStateListOf<Long>()
    val running get() = since > 0
    fun time() = kept + if (running) SystemClock.elapsedRealtime() - since else 0
    fun flip() { if (running) { kept = time(); since = 0 } else since = SystemClock.elapsedRealtime() }
    fun lap() { laps.add(0, time()) }
    fun reset() { since = 0; kept = 0; laps.clear() }
    fun text(ms: Long) = "%d:%02d.%d".format(ms / 60000, ms / 1000 % 60, ms / 100 % 10)
}
private const val TIMER = "Timer finished"
@Composable fun ClockTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var min by rememberSaveable { mutableIntStateOf(5) }; var now by remember { mutableLongStateOf(System.currentTimeMillis()) }; var watch by remember { mutableLongStateOf(Stopwatch.time()) }
    val timer = Store.reminders.firstOrNull { it.text == TIMER }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); watch = Stopwatch.time(); delay(if (Stopwatch.running) 50 else 250) } }
    Page("Clock", action = back) {
        Tile {
            Head("Stopwatch")
            Text(Stopwatch.text(watch), style = TextStyle(fontSize = 66.sp, fontWeight = FontWeight(250), fontFeatureSettings = "tnum"), color = Color.White, fontFamily = MaterialTheme.typography.bodyLarge.fontFamily)
            Wrap { Go(if (Stopwatch.running) "Stop" else "Start") { Stopwatch.flip() }; if (Stopwatch.running) Quiet("Lap") { Stopwatch.lap() } else if (watch > 0) Quiet("Reset") { Stopwatch.reset(); watch = 0 } }
            Stopwatch.laps.take(20).forEachIndexed { i, l -> Row { Text("Lap ${Stopwatch.laps.size - i}", Modifier.weight(1f), color = Soft); Text(Stopwatch.text(l)) } }
        }
        Tile {
            Head("Timer")
            if (timer == null) {
                Big("$min min"); Slider(min.toFloat(), { min = it.roundToInt() }, valueRange = 1f..120f, modifier = Modifier.semantics { contentDescription = "Minutes" }, colors = SliderDefaults.colors(inactiveTrackColor = Field))
                Wrap { listOf(1, 3, 5, 10, 30).forEach { m -> Choice("$m", min == m) { min = m } } }
                Go("Start timer") { if (!Wrist.allowed(c)) c.toast("Allow notifications in Settings, or the timer can’t tell you it’s done"); Store.addReminder(TIMER, System.currentTimeMillis() + min * 60_000L) }
            } else {
                val left = ((timer.at - now) / 1000).coerceAtLeast(0)
                Rolling("%d:%02d".format(left / 60, left % 60), MaterialTheme.typography.headlineLarge.merge(TextStyle(fontSize = 66.sp, lineHeight = 72.sp, fontWeight = FontWeight(250), fontFeatureSettings = "tnum")))
                Small("Ends at ${clock(timer.at)}. It also runs when FS1 X is closed."); Quiet("Cancel timer") { Store.removeReminder(timer.id) }
            }
        }
        WorldClock(now)
        if (!Alarms.exact(c)) Small("Android may finish the timer a few minutes late unless you allow exact alarms. You can do that in Reminders.")
    }
}

/* Breathe */
@Composable fun BreatheTool(back: @Composable () -> Unit) {
    var on by rememberSaveable { mutableStateOf(false) }; var inward by remember { mutableStateOf(true) }; var rounds by remember { mutableIntStateOf(0) }; val size = remember { Animatable(.55f) }; val tick = rememberTick(); val view = LocalView.current
    LaunchedEffect(on) {
        if (!on) { size.animateTo(.55f, tween(700)); return@LaunchedEffect }
        rounds = 0
        // Timed with delay as well, so it still paces you when animations are turned off.
        while (true) {
            inward = true; tick(); var began = SystemClock.elapsedRealtime(); size.animateTo(1.15f, tween(4000, easing = FastOutSlowInEasing)); delay((4000 - (SystemClock.elapsedRealtime() - began)).coerceAtLeast(0))
            inward = false; tick(); began = SystemClock.elapsedRealtime(); size.animateTo(.55f, tween(6000, easing = FastOutSlowInEasing)); delay((6000 - (SystemClock.elapsedRealtime() - began)).coerceAtLeast(0)); rounds++
        }
    }
    DisposableEffect(on) { view.keepScreenOn = on; onDispose { view.keepScreenOn = false } }
    Page("Breathe", "In for 4 seconds, out for 6", back) {
        Box(Modifier.fillMaxWidth().height(400.dp), Alignment.Center) {
            val t = rememberTime()
            Canvas(Modifier.fillMaxSize()) { val k = this.size.width / FaceArt.W; drawIntoCanvas { n -> val g = n.nativeCanvas; g.save(); g.translate(this.size.width / 2 - 205 * k, this.size.height / 2 - 251 * k); g.scale(k, k); FaceArt.light(g, Store.face.copy(shape = "Bloom", lines = 28, glow = 1f, thick = 1.6f, amp = 1f, speed = 1f, size = size.value, lx = 50f, ly = 50f), t.value, 72); g.restore() } }
            Text(if (!on) "Ready" else if (inward) "In" else "Out", fontSize = 40.sp, fontWeight = FontWeight(300))
        }
        if (on) Small(if (rounds == 1) "1 breath done" else "$rounds breaths done")
        Go(if (on) "Stop" else "Start") { on = !on }
    }
}

/* Music */
private fun player(c: Context): MediaController? = try {
    val all = c.getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(c, MessageListener::class.java))
    all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: all.firstOrNull()
} catch (e: SecurityException) { null }
@Composable fun MusicTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var now by remember { mutableStateOf<MediaController?>(null) }; var title by remember { mutableStateOf("") }; var by by remember { mutableStateOf("") }; var playing by remember { mutableStateOf(false) }; var part by remember { mutableFloatStateOf(0f) }; var access by remember { mutableStateOf(true) }
    fun look() {
        access = c.packageName in NotificationManagerCompat.getEnabledListenerPackages(c); val m = if (access) player(c) else null; now = m; val d = m?.metadata; val s = m?.playbackState
        title = d?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(); by = d?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(); playing = s?.state == PlaybackState.STATE_PLAYING
        val long = d?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val at = if (s == null) 0L else s.position + if (playing) ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong() else 0L
        part = if (long > 0) (at.toFloat() / long).coerceIn(0f, 1f) else 0f
    }
    LaunchedEffect(Unit) { while (true) { look(); delay(500) } }
    Page("Music", "Controls whatever is playing on this phone", back) {
        if (!access) Tile { Head("One permission needed"); Small("Android lets FS1 X see the player only with notification access."); Go("Open notification access") { c.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
        else if (now == null) Tile { Head("Nothing is playing"); Small("Start music or a podcast in any app, then come back.") }
        else {
            Box(Modifier.fillMaxWidth().height(250.dp)) { LivingLight("Knot", 1f, .5f, if (playing) 2.4f else .15f, .62f) }
            Text(title.ifEmpty { "Unknown title" }, style = MaterialTheme.typography.headlineMedium, maxLines = 2); if (by.isNotEmpty()) Text(by, color = Soft, maxLines = 1)
            Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Field)) { Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(Brush.horizontalGradient(listOf(Aqua, Cream, Coral)))) }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                Box(Modifier.press(CircleShape, Panel) { now?.transportControls?.skipToPrevious() }.size(72.dp), Alignment.Center) { Glyph("prev", "Previous", 32.dp) }
                Box(Modifier.press(CircleShape, Cream) { now?.transportControls?.let { if (playing) it.pause() else it.play() } }.size(96.dp), Alignment.Center) { Glyph(if (playing) "pause" else "play", if (playing) "Pause" else "Play", 42.dp, Deep) }
                Box(Modifier.press(CircleShape, Panel) { now?.transportControls?.skipToNext() }.size(72.dp), Alignment.Center) { Glyph("next", "Next", 32.dp) }
            }
        }
    }
}

/* Trends */
@Composable fun TrendsTool(back: @Composable () -> Unit) {
    val key = SimpleDateFormat("yyyy-MM-dd", Locale.US); val name = SimpleDateFormat("EEE", Locale.getDefault())
    val days = (6 downTo 0).map { n -> Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -n) }.time }.map { name.format(it) to Store.days[key.format(it)] }; val known = days.mapNotNull { it.second }
    Page("Trends", "Steps read from your watch, last 7 days", back) {
        if (known.isEmpty()) Tile { Head("No days saved yet"); Small("Each time FS1 X reads your watch, it saves that day’s steps here. Connect on the Home screen to start.") }
        else {
            val top = max(known.max(), Store.goal)
            Tile {
                Row(Modifier.fillMaxWidth().height(220.dp), Arrangement.spacedBy(8.dp)) { days.forEachIndexed { i, (d, steps) ->
                    val h = remember { Animatable(0f) }; LaunchedEffect(steps, top) { delay(60L * i); h.animateTo((steps ?: 0) / top.toFloat(), spring(.6f, 120f)) }
                    Column(Modifier.weight(1f).fillMaxHeight().semantics(true) { contentDescription = "$d, ${steps?.let { "$it steps" } ?: "not read"}" }, Arrangement.Bottom, Alignment.CenterHorizontally) {
                        Text(steps?.let { if (it >= 1000) "%.1fk".format(it / 1000f) else "$it" } ?: "--", fontSize = 13.sp, color = Soft, maxLines = 1)
                        Box(Modifier.fillMaxWidth().weight(1f).padding(vertical = 6.dp), Alignment.BottomCenter) { Box(Modifier.fillMaxWidth().fillMaxHeight(h.value.coerceIn(0f, 1f)).heightIn(min = 6.dp).clip(RoundedCornerShape(12.dp)).background(if (steps == null) SolidColor(Field) else Brush.verticalGradient(if (steps >= Store.goal) listOf(Coral, Cream) else listOf(Aqua, Color(0xFF363D40))))) }
                        Text(d, fontSize = 13.sp, maxLines = 1)
                    }
                } }
            }
            Tile { Big("%,d".format(known.average().roundToInt())); Small("Average over ${known.size} ${if (known.size == 1) "day" else "days"} with a reading. A day only counts up to the last time FS1 X read the watch.") }
            val best = Store.days.maxByOrNull { it.value }; val hit = Store.days.count { it.value >= Store.goal }
            if (best != null) Tile { Small("Best day"); Big("%,d".format(best.value)); Small("${SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(key.parse(best.key)!!)}. You reached your goal of %,d on $hit of ${Store.days.size} saved ${if (Store.days.size == 1) "day" else "days"}.".format(Store.goal)) }
            BatteryTile()
            val week = Store.workouts.filter { it.since > System.currentTimeMillis() - 7 * 86_400_000L }; if (week.isNotEmpty()) Tile { Small("Workouts, last 7 days"); Big("${week.size}"); Small("${week.sumOf { it.seconds } / 60} minutes in total") }
        }
    }
}

/* Calculator */
object Sum {
    /** Works out + − × ÷, brackets, percent and decimals. Null if it isn't a complete sum. */
    fun of(text: String): Double? {
        val s = text.replace(" ", ""); var i = 0
        class Bad : Exception()
        fun sum(): Double {
            fun one(): Double {
                if (i >= s.length) throw Bad()
                if (s[i] == '−' || s[i] == '-') { i++; return -one() }
                var v: Double
                if (s[i] == '(') { i++; v = sum(); if (i >= s.length || s[i] != ')') throw Bad(); i++ }
                else { val a = i; while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++; v = s.substring(a, i).toDoubleOrNull() ?: throw Bad() }
                while (i < s.length && s[i] == '%') { v /= 100; i++ }
                return v
            }
            fun product(): Double { var v = one(); while (i < s.length && s[i] in "×÷*/") { val times = s[i++] in "×*"; val w = one(); v = if (times) v * w else v / w }; return v }
            var v = product(); while (i < s.length && s[i] in "+−-") { val plus = s[i++] == '+'; val w = product(); v = if (plus) v + w else v - w }; return v
        }
        return try { sum().takeIf { i == s.length && it.isFinite() } } catch (e: Bad) { null }
    }
    fun show(v: Double): String = java.math.BigDecimal(v).round(java.math.MathContext(12)).stripTrailingZeros().let { if (it.signum() == 0) "0" else if (abs(v) in 1e-6..1e12) it.toPlainString() else it.toString() }.replace('-', '−')
}
@Composable fun CalcTool(back: @Composable () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }; val sum = Sum.of(text)
    fun tap(k: String) { text = when (k) { "C" -> ""; "⌫" -> text.dropLast(1); "=" -> sum?.let(Sum::show) ?: text; "( )" -> text + if (text.count { it == '(' } > text.count { it == ')' } && (text.lastOrNull()?.let { it.isDigit() || it in ")%" } == true)) ")" else "("; else -> (text + k).take(60) } }
    Page("Calculator", action = back) {
        Column(Modifier.fillMaxWidth().heightIn(min = 120.dp), Arrangement.Bottom, Alignment.End) { Text(text.ifEmpty { "0" }, fontSize = 48.sp, lineHeight = 52.sp, fontWeight = FontWeight(250), textAlign = TextAlign.End); Text(if (sum != null && text.any { it in "+−×÷%" }) Sum.show(sum) else " ", fontSize = 26.sp, color = Soft) }
        listOf("C ( ) % ÷", "7 8 9 ×", "4 5 6 −", "1 2 3 +", "0 . ⌫ =").forEach { line -> Row(Modifier.arrive(), Arrangement.spacedBy(10.dp)) {
            line.replace("( )", "()").split(" ").map { if (it == "()") "( )" else it }.forEach { k ->
                val op = k in listOf("÷", "×", "−", "+", "="); Box(Modifier.weight(1f).press(RoundedCornerShape(34.dp), if (op) Cream else Panel) { tap(k) }.height(68.dp).semantics { if (k == "⌫") contentDescription = "Delete last" else if (k == "C") contentDescription = "Clear" }, Alignment.Center) { Text(k, fontSize = 27.sp, color = if (op) Deep else Color.White) }
            }
        } }
    }
}

/* Watch faces */
@Composable fun FacesTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val all = remember(Store.faces.size) { (Face.MOVING + Store.faces + Face.PRESETS).distinctBy { it.name } }
    val pages = rememberPagerState(all.indexOfFirst { it.name == Store.face.name }.coerceAtLeast(0)) { all.size }; val f = all[pages.currentPage.coerceIn(all.indices)]
    Column(Modifier.fillMaxSize().padding(top = 14.dp).navigationBarsPadding().padding(bottom = 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Watch faces", style = MaterialTheme.typography.headlineMedium); Small("For your watch. Swipe to choose.") }; back() }
        HorizontalPager(pages, Modifier.weight(1f).fillMaxWidth().padding(vertical = 14.dp), contentPadding = PaddingValues(horizontal = 64.dp), pageSpacing = 14.dp) { n ->
            Box(Modifier.fillMaxSize().graphicsLayer { val d = abs(pages.currentPage - n + pages.currentPageOffsetFraction).coerceIn(0f, 1f); val s = 1f - .16f * d; scaleX = s; scaleY = s; alpha = 1f - .5f * d }.semantics { contentDescription = "${all[n].name} watch face" }, Alignment.Center) {
                WatchFace(all[n], Modifier.fillMaxWidth(), moving = n == pages.currentPage)
            }
        }
        Text(f.name, style = MaterialTheme.typography.titleLarge); Spacer(Modifier.height(10.dp))
        Go("Open in Studio") { Store.pickFace(f); c.toast("${f.name} is ready in Studio. Send it to your watch from there.") }
    }
}
