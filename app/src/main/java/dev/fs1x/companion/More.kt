package dev.fs1x.companion

import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import java.util.Calendar
import kotlin.math.roundToInt

/** Where another screen, a shortcut or another app asks FS1 X to go. */
object Route {
    var app by mutableStateOf("")
    var shared by mutableStateOf("")
    /** What shows when the FS1 X icon is held down. */
    fun shortcuts(c: Context) {
        val m = c.getSystemService(ShortcutManager::class.java) ?: return
        fun icon(name: String): Icon { val b = Bitmap.createBitmap(216, 216, Bitmap.Config.ARGB_8888); Canvas(b).apply { drawColor(0xFF0B0D0E.toInt()); translate(66f, 66f); scale(3.5f, 3.5f)
            drawPath(outline(name).asAndroidPath(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF3E3C3.toInt(); style = Paint.Style.STROKE; strokeWidth = 1.7f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }) }; return Icon.createWithAdaptiveBitmap(b) }
        try {
            m.dynamicShortcuts = listOf("Notes" to "pen", "Assistant" to "spark", "Lists" to "check", "Weather" to "cloud").mapIndexed { i, (n, g) ->
                ShortcutInfo.Builder(c, n).setShortLabel(n).setRank(i).setIcon(icon(g)).setIntent(Intent(c, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("open", n)).build() }
        } catch (e: RuntimeException) { } // the launcher may refuse; the app works the same without them
    }
}

/* Times of day, in minutes after midnight */
fun within(now: Int, from: Int, to: Int) = if (from <= to) now in from until to else now >= from || now < to
fun nextAt(minute: Int, now: Calendar): Long = (now.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, minute / 60); set(Calendar.MINUTE, minute % 60); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); if (timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
fun minuteText(m: Int) = clock(nextAt(m, Calendar.getInstance()))
fun Context.pickTime(now: Int, got: (Int) -> Unit) = TimePickerDialog(this, { _, h, m -> got(h * 60 + m) }, now / 60, now % 60, DateFormat.is24HourFormat(this)).show()

/** One message each morning with what the day holds, made on the phone without AI. */
object Morning {
    fun set(c: Context) { if (Store.morningOn) Alarms.at(c, Alarms.MORNING_ID, nextAt(Store.morningAt, Calendar.getInstance())) else Alarms.cancel(c, Alarms.MORNING_ID) }
    /** The most useful parts come first, because the watch shows only the start of a long message. */
    fun text(sky: String?, plans: List<String>, days: List<String>, open: Int): String = buildList {
        if (sky != null) add(sky)
        if (plans.isEmpty()) add("Nothing planned") else add(plans.take(4).joinToString(", "))
        addAll(days.take(2)); if (open > 0) add(if (open == 1) "1 thing on your lists" else "$open things on your lists")
    }.joinToString(". ") + "."
    suspend fun ring(c: Context) {
        refresh(); Wrist.send(c, "Good morning", day(c), Alarms.MORNING_ID)
    }
    private suspend fun refresh() {
        val old = System.currentTimeMillis() - Store.weatherAt > 3_600_000
        // A slow connection must not hold up the message, so the wait is short and the loading may finish later.
        if (Store.city.isNotEmpty() && old) { val load = CoroutineScope(Dispatchers.Main).async { try { val n = Store.city; Store.setWeather(n, Weather.load(n, Store.place)) } catch (e: AiError) { } }; withTimeoutOrNull(6000) { load.await() } }
    }
    /** What the rest of today holds. */
    fun day(c: Context): String {
        val end = nextAt(0, Calendar.getInstance()); val today = Store.day()
        val plans = ((if (Store.useCalendar) Agenda.today(c) else emptyList()) + Store.reminders.filter { it.at < end }.map { it.at to it.text } + Lessons.starts(Store.lessons, java.time.LocalDateTime.now()).map { (l, t) -> millis(t) to l.name }.filter { it.first < end }).sortedBy { it.first }.map { "${clock(it.first)} ${it.second.take(30)}" }
        val days = Store.events.map { it to it.next(today) - today }.filter { it.second in 0..7 }.sortedBy { it.second }.map { (e, n) -> "${e.name}: ${away(n).lowercase()}" }
        val sky = Store.sky?.takeIf { Store.weatherNow.first.isNotEmpty() }?.let { s -> "${s.temp} ${Weather.sky(s.code).lowercase()}" + (s.days.firstOrNull()?.let { ", up to ${it.high}°" } ?: "") + if ((s.days.firstOrNull()?.rain ?: 0) >= 50) ", rain likely" else "" }
        return text(sky, plans, days, Store.tasks.count { !it.done })
    }
}

/* Watch battery */
data class Level(val at: Long, val percent: Int)
object Power {
    /** Hours left after the newest reading, from how fast it fell since it was last charged. Null until there is enough to go on. */
    fun hoursLeft(all: List<Level>): Double? {
        val end = all.lastOrNull() ?: return null; var i = all.lastIndex; while (i > 0 && all[i - 1].percent >= all[i].percent) i--
        val fell = all[i].percent - end.percent; val hours = (end.at - all[i].at) / 3_600_000.0
        return if (fell < 5 || hours < 6) null else end.percent * hours / fell
    }
    fun text(hours: Double) = if (hours < 36) hours.roundToInt().coerceAtLeast(1).let { if (it == 1) "1 hour" else "$it hours" } else "${(hours / 24).roundToInt()} days"
}
@Composable fun BatteryTile() {
    val now = System.currentTimeMillis(); val span = 7 * 86_400_000L; val seen = Store.levels.filter { now - it.at < span }; if (seen.size < 2) return
    Tile {
        Head("Watch battery, last 7 days"); val line = Cream
        Canvas(Modifier.fillMaxWidth().height(130.dp).semantics { contentDescription = "From ${seen.first().percent}% to ${seen.last().percent}%, lowest ${seen.minOf { it.percent }}%" }) {
            fun at(l: Level) = Offset(size.width * (1 - (now - l.at) / span.toFloat()), size.height * (1 - l.percent / 100f))
            for (k in 0..4) drawLine(Field, Offset(0f, size.height * k / 4), Offset(size.width, size.height * k / 4), 1.dp.toPx())
            seen.zipWithNext { a, b -> drawLine(line, at(a), at(b), 3.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round) }; drawCircle(Coral, 6.dp.toPx(), at(seen.last()))
        }
        Small(Power.hoursLeft(seen)?.let { "About ${Power.text(it)} left after the last reading. This is an estimate." } ?: "FS1 X needs a longer run between charges before it can estimate how long is left.")
    }
}

/* Search */
data class Hit(val app: String, val text: String)
object Finder {
    /** Every word must appear somewhere in the text. */
    fun has(text: String, words: List<String>) = words.all { text.contains(it, true) }
    fun words(q: String) = q.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    fun all(q: String): List<Hit> {
        val w = words(q); if (w.isEmpty()) return emptyList()
        return (APP_NAMES.filter { it != "Search" }.map { Hit(it, "Open $it") } + Store.notes.map { Hit("Notes", it.text) } + Store.reminders.map { Hit("Reminders", it.text) } + Store.tasks.map { Hit("Lists", "${it.text}, on ${it.list}") } +
            Store.events.map { Hit("Countdowns", it.name) } + Store.journal.map { Hit("Journal", it.text) } + Store.habits.map { Hit("Habits", it.name) } + Store.minis.map { Hit("My apps", it.name) } + Store.lessons.map { Hit("Timetable", "${it.name}, ${dayName(it.day)} ${minuteText(it.from)}") } + Store.cards.map { Hit("Flashcards", it.front) } + Store.spends.filter { it.note.isNotEmpty() }.map { Hit("Money", "${it.note}, ${Money.show(it.amount)}") } + Store.nudges.map { Hit("Nudges", it.text) } + Store.people.flatMap { p -> listOf(Hit("People", p.name)) + p.facts.map { Hit("People", "${p.name}: ${it.second}") } } + Store.missions.map { Hit("Missions", it.name) } + Store.faces.map { Hit("Watch faces", it.name) } + Store.summaries.map { Hit("Messages", "${it.who}: ${it.text}") }).filter { has(it.text, w) }.take(40)
    }
}
@Composable fun SearchTool(back: @Composable () -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }; val hits = remember(q) { Finder.all(q) }
    Page("Search", "FS1 X and your phone’s apps, on this phone only", back) {
        Input(q, "What are you looking for?") { q = it.take(80) }
        val apps = if (q.isBlank()) emptyList() else PhoneApps.all.filter { Finder.has(it.name, Finder.words(q)) }.take(4)
        if (apps.isNotEmpty()) Tile { Head("On your phone"); Row(Modifier.fillMaxWidth()) { apps.forEach { key(it.pkg, it.cls) { PhoneAppIcon(it, Modifier.weight(1f)) } }; repeat(4 - apps.size) { Spacer(Modifier.weight(1f)) } } }
        if (q.isNotBlank() && hits.isEmpty() && apps.isEmpty()) Small("Nothing found. Try fewer words.")
        hits.forEachIndexed { i, h -> key(i, h) { Tile(onClick = { Route.app = h.app }) { Text(h.text, maxLines = 3, overflow = TextOverflow.Ellipsis); Small(h.app) } } }
    }
}

/* Text from another app */
@Composable fun SharedText() {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val text = Route.shared; var short by remember(text) { mutableStateOf("") }; var busy by remember(text) { mutableStateOf(false) }; val best = short.ifEmpty { text }
    fun close() { Route.shared = "" }
    val k = remember { Animatable(0f) }; LaunchedEffect(Unit) { k.animateTo(1f, spring(.8f, 300f)) }
    BackHandler { close() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .72f * k.value.coerceIn(0f, 1f))).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close") { close() }, Alignment.BottomCenter) {
        Column(Modifier.graphicsLayer { translationY = 400.dp.toPx() * (1 - k.value) }.fillMaxWidth().clip(RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp)).background(Panel).clickable(remember { MutableInteractionSource() }, null) { }.navigationBarsPadding().padding(24.dp), Arrangement.spacedBy(14.dp)) {
            Text(if (short.isEmpty()) "Shared with FS1 X" else "In short", style = MaterialTheme.typography.headlineMedium)
            Text(best, Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()))
            Wrap {
                Go("Save as note") { Store.addNote(best); c.toast("Saved to notes"); close() }; Quiet("Send to watch") { c.toWrist("Shared", best); close() }; Quiet("Add to list") { Store.addTask("To do", best.replace('\n', ' ')); c.toast("Added to To do"); close() }
                if (short.isEmpty() && MessageRules.long(text) && Ai.ready()) Quiet(if (busy) "Shortening…" else "Shorten", !busy) {
                    if (MessageRules.private(text)) c.toast("This mentions a code or password, so FS1 X won’t send it to AI")
                    else { busy = true; scope.launch { try { short = Ai.ask(c, "Shorten this text for a smartwatch to at most 40 plain words. Keep names, times and places. Do not add anything. ${Ai.DATA_RULE}", listOf(Msg(true, "Text:\n$text"))) } catch (e: AiError) { c.toast(e.message!!) } finally { busy = false } } }
                }
                Quiet("Close") { close() }
            }
            if (short.isEmpty() && MessageRules.long(text) && Ai.ready()) Small("Shorten sends this text to ${Store.provider.title}.")
        }
    }
}

/* First start */
private class Step(val shape: String, val title: String, val text: String, val button: String)
private val STEPS = listOf(
    Step("Ribbon", "Your watch, your way", "FS1 X reads your Revoltt FS1 Pro, sends messages to it and makes faces for it. What you save stays on this phone unless you send it to an AI.", "Begin"),
    Step("Ring", "Meet your watch", "Android calls this permission Nearby devices. FS1 X uses it only to reach your watch over Bluetooth.", "Connect my watch"),
    Step("Bloom", "Let it speak up", "Notifications carry your reminders, timers and morning summary.", "Allow notifications"),
    Step("Galaxy", "Ready", "The assistant and summaries need an AI key of your own, which you can add in Settings. Everything else works now.", "Start"))
@Composable fun Welcome(done: () -> Unit) {
    val c = LocalContext.current; var at by rememberSaveable { mutableIntStateOf(0) }; val s = STEPS[at]
    fun on() { if (at == STEPS.lastIndex) done() else at++ }
    val near = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) WatchLink.connect(c); on() }; val tell = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { on() }
    BackHandler(at > 0) { at-- }
    Box(Modifier.fillMaxSize().background(Night).clickable(remember { MutableInteractionSource() }, null) { }) {
        LivingLight(s.shape, 1f, .36f, 1.6f, .8f)
        Column(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(28.dp), Arrangement.spacedBy(16.dp)) {
            AnimatedContent(s, transitionSpec = { (fadeIn(tween(320, 120)) + slideInVertically(spring(.8f, 260f)) { it / 3 }) togetherWith fadeOut(tween(160)) using SizeTransform(false) }, label = "step") { x ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(x.title, fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight(300)); Text(x.text, color = Soft, style = MaterialTheme.typography.titleLarge) }
            }
            Row(Modifier.semantics(true) { contentDescription = "Step ${at + 1} of ${STEPS.size}" }.padding(vertical = 6.dp), Arrangement.spacedBy(8.dp)) { STEPS.indices.forEach { i -> val w by animateDpAsState(if (i == at) 34.dp else 10.dp, label = "dot"); Box(Modifier.size(w, 10.dp).clip(CircleShape).background(if (i == at) Cream else Field)) } }
            Wrap {
                Go(s.button) { when (at) {
                    1 -> if (Build.VERSION.SDK_INT >= 31) near.launch(android.Manifest.permission.BLUETOOTH_CONNECT) else { WatchLink.connect(c); on() }
                    2 -> if (Build.VERSION.SDK_INT >= 33) tell.launch(android.Manifest.permission.POST_NOTIFICATIONS) else on()
                    else -> on()
                } }
                if (at in 1..2) Quiet("Not now") { on() }
            }
        }
    }
}
