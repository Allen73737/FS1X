package dev.fs1x.companion

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as Ink
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val LONG_DAY = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy")
private fun dayOf(at: Long) = local(at).toLocalDate().toEpochDay()

/* Practice */
private val PARTS = linkedMapOf("Job interview" to "a fair but demanding job interviewer", "Viva" to "a university examiner holding an oral exam", "Language chat" to "a friendly native speaker who keeps sentences short and gently corrects mistakes", "Hard talk" to "the other person in a difficult but civil conversation")
@Composable fun PracticeTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var part by rememberSaveable { mutableStateOf(PARTS.keys.first()) }; var topic by rememberSaveable { mutableStateOf("") }; var line by rememberSaveable { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var on by remember { mutableStateOf(false) }; var verdict by remember { mutableStateOf("") }; var wrong by remember { mutableStateOf("") }
    val talk = remember { mutableStateListOf<Msg>() }; val hear = rememberSpeech { line = it }
    fun turn(mine: String?) {
        busy = true; wrong = ""; if (mine != null) talk.add(Msg(true, mine))
        scope.launch { try { talk.add(Msg(false, Ai.ask(c, "You play ${PARTS[part]}. The subject is: ${topic.ifBlank { "your choice" }}. Stay in the role, say at most 40 words and ask one thing at a time. ${Ai.DATA_RULE}", listOf(Msg(true, "Please begin.")) + talk))) } catch (e: AiError) { wrong = e.message!!; if (mine != null) { talk.removeAt(talk.lastIndex); line = mine } } finally { busy = false } }
    }
    Page("Practice", "Rehearse out loud, then hear how it went", back) {
        if (!Ai.ready()) { Tile { Head("Needs an AI"); Small("Add a key and a model in Settings first.") }; return@Page }
        if (!on) Tile {
            Wrap { PARTS.keys.forEach { p -> Choice(p, p == part) { part = p } } }; Input(topic, when (part) { "Job interview" -> "Which job?"; "Viva" -> "Which subject?"; "Language chat" -> "Which language, and how well do you speak it?"; else -> "Who is it, and what about?" }, lines = 2) { topic = it.take(400) }
            Go("Begin", topic.isNotBlank()) { talk.clear(); verdict = ""; on = true; turn(null) }; Small("What you say goes to ${Store.provider.title}. FS1 X doesn’t keep it.")
        }
        talk.forEach { m -> Tile { Small(if (m.mine) "You" else part, if (m.mine) Soft else Aqua); Text(m.text) } }
        if (wrong.isNotEmpty()) Small(wrong, Coral)
        if (on) Tile {
            Input(line, if (busy) "Wait for the answer…" else "Your answer", lines = 2) { line = it.take(2000) }
            Wrap { Go(if (busy) "Thinking…" else if (talk.isEmpty()) "Try again" else "Answer", !busy && (line.isNotBlank() || talk.isEmpty())) { if (talk.isEmpty()) turn(null) else { val l = line.trim(); line = ""; turn(l) } }; Quiet("Speak") { hear() }
                Quiet("Finish", !busy) { on = false; if (talk.any { it.mine }) { busy = true; scope.launch { verdict = try { Ai.ask(c, "You coach the user after a practice ${part.lowercase()}. In at most 90 plain words: two things that went well, two things to improve, and one better way to say something they said. Be honest and kind. ${Ai.DATA_RULE}", listOf(Msg(true, talk.joinToString("\n") { (if (it.mine) "User: " else "Partner: ") + it.text }))) } catch (e: AiError) { e.message!! } finally { busy = false } } } } }
        }
        if (verdict.isNotEmpty()) { Head("How it went"); Result(verdict, "Practice") }
    }
}

/* Promises */
/** Finds sentences such as "I'll send it tomorrow". This happens on the phone, without AI. */
object Promises {
    private val SAID = Regex("\\b(?:i(?:['’]ll| will| shall|['’]m going to| am going to| promise(?: to)?)|let me|remind me to|i (?:have|need) to)\\s+(?!(?:be|not|never|know|see|think)\\b)[a-z]{2,}", RegexOption.IGNORE_CASE)
    fun find(text: String): List<String> = text.split(Regex("(?<=[.!?])\\s+|\\n")).map { it.trim() }.filter { it.length in 8..200 && !it.endsWith("?") && SAID.containsMatchIn(it) }
    /** When to be reminded: the day that was named, otherwise tomorrow morning. */
    fun due(text: String, now: LocalDateTime): LocalDateTime {
        val t = text.lowercase(); fun has(w: String) = Regex("\\b$w\\b").containsMatchIn(t)
        val day = DayOfWeek.entries.firstOrNull { has(it.name.lowercase()) }
        return when {
            has("tonight") || has("this evening") -> now.toLocalDate().atTime(20, 0).let { if (it > now) it else now.plusHours(1) }
            has("today") || has("later") -> now.plusHours(3)
            day != null -> now.toLocalDate().plusDays(((day.value - now.dayOfWeek.value + 6) % 7 + 1).toLong()).atTime(9, 0)
            has("next week") -> now.toLocalDate().plusDays(7).atTime(9, 0)
            else -> now.toLocalDate().plusDays(1).atTime(9, 0)
        }
    }
    fun key(text: String) = text.hashCode().toString()
    /** Everything found in what FS1 X already keeps, with where it came from, without what was dealt with. */
    fun waiting(): List<Pair<String, String>> = (Store.notes.flatMap { n -> find(n.text).map { it to "From your notes" } } + Store.journal.flatMap { e -> find(e.text).map { it to "From your journal" } } + Store.summaries.flatMap { s -> find(s.text).map { it to "${s.who} in ${s.app}" } }).distinctBy { it.first }.filter { key(it.first) !in Store.settled }
}
@Composable fun PromisesTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var text by rememberSaveable { mutableStateOf("") }
    val all = Promises.waiting()
    Page("Promises", "Things said that still need doing", back) {
        Tile { Input(text, "Paste or type a message", lines = 2) { text = it.take(2000) }; val here = Promises.find(text)
            if (text.isNotBlank() && here.isEmpty()) Small("No promise found. FS1 X looks for words like “I’ll send it tomorrow”.")
            here.forEach { s -> val at = millis(Promises.due(s, LocalDateTime.now())); Text(s); Go("Remind me ${dayClock(at)}") { Store.addReminder(s, at); text = ""; c.toast("Reminder set") } } }
        all.forEach { (s, from) -> key(s) { Tile { Small(from); Text(s, style = MaterialTheme.typography.titleLarge); val at = millis(Promises.due(s, LocalDateTime.now()))
            Wrap { Go("Remind me ${dayClock(at)}") { Store.addReminder(s, at); Store.settle(Promises.key(s)); c.toast("Reminder set") }; Quiet("Not needed") { Store.settle(Promises.key(s)) } } } } }
        if (all.isEmpty()) Small("FS1 X also looks through your notes, journal and message summaries. Nothing is waiting there. It all stays on this phone.")
    }
}

/* People */
/** Someone the owner wants to remember things about. Each fact has the day it was written, counted from 1970. */
data class Person(val id: Long, val name: String, val facts: List<Pair<Long, String>> = emptyList())
@Composable fun PeopleTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var open by rememberSaveable { mutableLongStateOf(0L) }; var name by rememberSaveable { mutableStateOf("") }; var fact by rememberSaveable { mutableStateOf("") }; var sure by remember { mutableStateOf(false) }; val who = Store.people.firstOrNull { it.id == open }
    androidx.activity.compose.BackHandler(who != null) { open = 0 }
    Page(who?.name ?: "People", if (who == null) "What you last talked about, before you meet again" else null, back) {
        if (who == null) {
            Tile { Input(name, "Name") { name = it.take(40) }; Go("Add person", name.isNotBlank() && Store.people.none { it.name.equals(name.trim(), true) }) { open = Store.addPerson(name); name = "" } }
            Store.people.sortedByDescending { it.facts.firstOrNull()?.first ?: 0 }.forEach { p -> key(p.id) { Tile(onClick = { open = p.id }) { Text(p.name, style = MaterialTheme.typography.titleLarge); Small(p.facts.firstOrNull()?.second ?: "Nothing written yet") } } }
            Small("Only what you write yourself. It stays on this phone.")
        } else {
            Tile { Input(fact, "What did you talk about?", lines = 2) { fact = it.take(400) }; Go("Save", fact.isNotBlank()) { Store.setPerson(who.copy(facts = (listOf(Store.day() to fact.trim()) + who.facts).take(200))); fact = "" } }
            who.facts.forEachIndexed { i, (d, t) -> Tile { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(t); Small(away(d - Store.day()).replace(" to go", "")) }; IconButton({ Store.setPerson(who.copy(facts = who.facts.filterIndexed { n, _ -> n != i })) }) { Glyph("bin", "Delete") } } } }
            Wrap { Quiet("All people") { open = 0 }; if (who.facts.isNotEmpty()) Quiet("To wrist") { c.toWrist(who.name, who.facts.take(3).joinToString(". ") { it.second }) }; Quiet(if (sure) "Tap again to delete" else "Delete person") { if (sure) { Store.removePerson(who); open = 0; sure = false } else sure = true } }
        }
    }
}

/* Look back */
object Past {
    /** Everything FS1 X recorded on [day], as the app it came from and a line of text. */
    fun of(day: Long): List<Hit> = buildList {
        val name = LocalDate.ofEpochDay(day).toString()
        Store.days[name]?.let { add(Hit("Trends", "%,d steps".format(it))) }; Store.focusDays[name]?.let { add(Hit("Focus", "$it minutes of focus")) }
        Store.workouts.filter { dayOf(it.since) == day }.forEach { add(Hit("Workout", "${it.kind}, ${maxOf(1, it.seconds / 60)} min, ${clock(it.since)}")) }
        Store.habits.filter { day in it.done }.forEach { add(Hit("Habits", it.name)) }
        Store.journal.filter { it.day == day }.forEach { add(Hit("Journal", MOODS[it.mood - 1] + if (it.text.isEmpty()) "" else ". ${it.text}")) }
        Store.spends.filter { it.day == day }.forEach { add(Hit("Money", "${Money.show(it.amount)}, ${it.note.ifEmpty { it.kind }}")) }
        Store.people.forEach { p -> p.facts.filter { it.first == day }.forEach { add(Hit("People", "${p.name}: ${it.second}")) } }
        Store.notes.filter { dayOf(it.id) == day }.forEach { add(Hit("Notes", it.text.take(200))) }
        Store.summaries.filter { dayOf(it.at) == day }.forEach { add(Hit("Messages", "${it.who}: ${it.text}")) }
        Store.events.filter { it.day == day }.forEach { add(Hit("Countdowns", it.name)) }
    }
}
@Composable fun PastTool(back: @Composable () -> Unit) {
    val today = Store.day(); var day by rememberSaveable { mutableLongStateOf(today - 1) }; val found = Past.of(day)
    Page("Look back", "One day, as FS1 X recorded it", back) {
        Tile {
            Row(verticalAlignment = Alignment.CenterVertically) { IconButton({ day-- }) { Glyph("back", "Day before") }; Text(LocalDate.ofEpochDay(day).format(LONG_DAY), Modifier.weight(1f), textAlign = TextAlign.Center); if (day < today) TextButton({ day++ }) { Text("Later") } else Spacer(Modifier.width(48.dp)) }
            Wrap { listOf("Yesterday" to 1L, "A week ago" to 7L, "30 days ago" to 30L, "A year ago" to 365L).forEach { (t, n) -> Choice(t, day == today - n) { day = today - n } } }
        }
        if (found.isEmpty()) Tile { Head("Nothing recorded"); Small("Steps, focus, workouts, habits, journal, spending and notes from that day would show here.") }
        found.groupBy { it.app }.forEach { (app, l) -> Tile { Small(app, Aqua); l.forEach { Text(it.text) } } }
    }
}

/* Missions */
/** One tap that starts several things. [sound] is empty for silence. */
data class Mission(val id: Long, val name: String, val minutes: Int, val silence: Boolean, val sound: String = "")
object Missions {
    val READY = listOf(Mission(1, "Study", 45, true, "Rain"), Mission(2, "Quick task", 15, true), Mission(3, "Read", 30, true), Mission(4, "Wind down", 20, true, "Waves"))
    fun start(c: Context, m: Mission) { Focus.start(c, m.minutes, m.silence); if (m.sound in Noise.KINDS) Sounds.play(c, m.sound, m.minutes); Wrist.send(c, m.name, "Started. ${m.minutes} minutes, until ${clock(Store.focusEnds)}.") }
    fun stop(c: Context) { Focus.stop(c); Sounds.stop(c) }
}
@Composable fun MissionsTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var name by rememberSaveable { mutableStateOf("") }; var minutes by rememberSaveable { mutableIntStateOf(30) }; var quiet by rememberSaveable { mutableStateOf(true) }; var sound by rememberSaveable { mutableStateOf("") }; var making by rememberSaveable { mutableStateOf(false) }; var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    Page("Missions", "One tap to get going", back) {
        if (Store.focusEnds > now) Tile { val left = (Store.focusEnds - now) / 1000; Small("Running now"); Big("%d:%02d".format(left / 60, left % 60)); Quiet("Stop") { Missions.stop(c) } }
        (Missions.READY + Store.missions).forEach { m -> key(m.id) { Tile {
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(m.name, style = MaterialTheme.typography.titleLarge); Small(listOfNotNull("${m.minutes} min", if (m.silence) "quiet phone" else null, m.sound.ifEmpty { null }?.let { "${it.lowercase()} sound" }).joinToString(", ")) }
                if (m.id > 9) IconButton({ Store.removeMission(m) }) { Glyph("bin", "Delete ${m.name}") }; Go("Start") { Missions.start(c, m) } } } } }
        if (!Focus.canSilence(c)) Small("To quiet the phone, allow Do Not Disturb for FS1 X in Focus.")
        if (!making) Quiet("Make your own") { making = true } else Tile {
            Input(name, "Name") { name = it.take(24) }; Wrap { listOf(10, 20, 30, 45, 60, 90).forEach { n -> Choice("$n min", n == minutes) { minutes = n } } }; Toggle("Quiet the phone", null, quiet) { quiet = it }
            Small("Sound"); Wrap { Choice("None", sound.isEmpty()) { sound = "" }; Noise.KINDS.forEach { k -> Choice(k, k == sound) { sound = k } } }
            Wrap { Go("Save", name.isNotBlank()) { Store.addMission(name, minutes, quiet, sound); name = ""; making = false }; Quiet("Close") { making = false } }
        }
    }
}

/* Quests */
/** Points for things that were really recorded in the last 90 days. */
object Quests {
    fun points(today: Long, steps: Map<String, Int>, focus: Map<String, Int>, workouts: List<Workout>, habits: List<Habit>, journal: List<Entry>): Int {
        val span = today - 89..today; fun recent(k: String) = LocalDate.parse(k).toEpochDay() in span
        return steps.filterKeys(::recent).values.sumOf { it / 100 } + focus.filterKeys(::recent).values.sum() + workouts.filter { dayOf(it.since) in span }.sumOf { 20 + it.seconds / 60 } + habits.sumOf { h -> h.done.count { it in span } } * 15 + journal.count { it.day in span } * 15
    }
    /** The level, the points inside it and the points it takes. Each level takes 50 more than the one before. */
    fun level(points: Int): Triple<Int, Int, Int> { var n = 1; var left = points; while (left >= 50 + 50 * n) { left -= 50 + 50 * n; n++ }; return Triple(n, left, 50 + 50 * n) }
    /** Today's five goals and how far along each one is. */
    fun today(): List<Triple<String, Int, Int>> { val d = Store.day(); val name = LocalDate.ofEpochDay(d).toString(); return listOf(
        Triple("Reach your step goal", Store.days[name] ?: 0, Store.goal), Triple("Focus for 25 minutes", Store.focusDays[name] ?: 0, 25), Triple("Finish a workout", Store.workouts.count { dayOf(it.since) == d }, 1),
        Triple("Finish a habit", Store.habits.count { d in it.done }, 1), Triple("Write in your journal", Store.journal.count { it.day == d }, 1)) }
}
@Composable fun QuestsTool(back: @Composable () -> Unit) {
    val (level, into, need) = Quests.level(Quests.points(Store.day(), Store.days, Store.focusDays, Store.workouts, Store.habits, Store.journal)); val now = Quests.today(); val done = now.count { it.second >= it.third }
    Page("Quests", "Your real day, as a game", back) {
        Tile { Small("Level"); Big("$level"); Bar(into / need.toFloat()); Small("${need - into} points to level ${level + 1}") }
        Head(if (done == now.size) "All done today" else "Today, $done of ${now.size}")
        now.forEach { (t, n, goal) -> Tile { Row(verticalAlignment = Alignment.CenterVertically) { Text(t, Modifier.weight(1f)); if (n >= goal) Glyph("check", "Done", tint = Aqua) else if (goal > 1) Small("%,d of %,d".format(n, goal)) }; if (goal > 1) Bar(n / goal.toFloat()) } }
        Small("100 steps or a minute of focus is 1 point. A habit or journal day is 15. A workout is 20, and 1 more for each minute. Points count for 90 days.")
    }
}

/* Prompter */
object Prompt {
    /** Short cards that end where a sentence ends, when they can. */
    fun cards(text: String, most: Int = 110): List<String> = buildList {
        var now = ""
        for (s in text.trim().split(Regex("(?<=[.!?])\\s+|\\n+")).filter { it.isNotBlank() }) {
            if (now.isNotEmpty() && now.length + s.length + 1 > most) { add(now); now = "" }
            for (w in s.trim().split(Regex("\\s+"))) { if (now.isNotEmpty() && now.length + w.length + 1 > most) { add(now); now = "" }; now = if (now.isEmpty()) w else "$now $w" }
        }
        if (now.isNotEmpty()) add(now)
    }
    fun seconds(card: String, pace: Int) = maxOf(3, card.split(' ').size * 60 / pace)
}
@Composable fun PrompterTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var text by rememberSaveable { mutableStateOf("") }; var pace by rememberSaveable { mutableIntStateOf(130) }; var wrist by rememberSaveable { mutableStateOf(false) }; var at by rememberSaveable { mutableIntStateOf(-1) }; var on by remember { mutableStateOf(false) }; val cards = remember(text) { Prompt.cards(text) }; val view = LocalView.current; val tick = rememberTick()
    LaunchedEffect(at, on) { if (!on || at !in cards.indices) return@LaunchedEffect; if (wrist) WatchLink.notify(c, "${at + 1} of ${cards.size}", cards[at]); delay(Prompt.seconds(cards[at], pace).let { if (wrist) maxOf(it, 8) else it } * 1000L); tick(); if (at < cards.lastIndex) at++ else on = false }
    DisposableEffect(on) { view.keepScreenOn = on; onDispose { view.keepScreenOn = false } }
    Page("Prompter", "Your speech, one card at a time", back) {
        if (at < 0) {
            Tile { Input(text, "Your speech", lines = 6) { text = it.take(20_000) }; Small("Speed"); Wrap { listOf("Slow" to 100, "Normal" to 130, "Fast" to 160).forEach { (t, n) -> Choice(t, n == pace) { pace = n } } }
                if (Store.direct) Toggle("Also on the watch", "Each card stays at least 8 seconds, because the watch needs time to show it.", wrist) { wrist = it } else Small("To see the cards on your watch, turn on Messages to watch in Settings.")
                if (cards.isNotEmpty()) Small("${cards.size} ${if (cards.size == 1) "card" else "cards"}, about ${maxOf(1, cards.sumOf { Prompt.seconds(it, pace) } / 60)} min"); Go("Start", cards.isNotEmpty()) { at = 0; on = true } }
        } else if (at in cards.indices) {
            Small("${at + 1} of ${cards.size}"); Bar((at + 1) / cards.size.toFloat()); Text(cards[at], fontSize = 38.sp, lineHeight = 46.sp, fontWeight = FontWeight(400)); cards.getOrNull(at + 1)?.let { Small(it) }
            Wrap { Go(if (on) "Pause" else "Go on") { on = !on }; Quiet("Back", at > 0) { at-- }; Quiet("Next", at < cards.lastIndex) { at++ }; Quiet("Finish") { on = false; at = -1 } }
        } else Quiet("Start again") { at = -1 }
    }
}

/* Way out */
/** A message to yourself at a chosen time, as a polite reason to leave. */
@Composable fun WayOutTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var who by rememberSaveable { mutableStateOf("Home") }; var say by rememberSaveable { mutableStateOf("Can you call me when you see this?") }; var until by remember { mutableLongStateOf(Store.wayOutAt) }; val waiting = until > System.currentTimeMillis()
    Page("Way out", "A message to yourself when you want to leave", back) {
        if (waiting) Tile { Head("Coming at ${clock(until)}"); Small("It reaches your phone, and your watch when Messages to watch is on."); Quiet("Cancel") { Alarms.cancel(c, Alarms.WAY_OUT_ID); Store.wayOut("", "", 0); until = 0 } }
        else Tile { Input(who, "From") { who = it.take(30) }; Input(say, "Message") { say = it.take(120) }; Small("When"); Wrap { listOf(1, 5, 10, 20, 30).forEach { m -> Quiet("$m min", who.isNotBlank() && say.isNotBlank()) { if (!Wrist.allowed(c) && !Store.direct) c.toast("Allow notifications for FS1 X first, in Settings") else { until = System.currentTimeMillis() + m * 60_000L; Store.wayOut(who, say, until); Alarms.at(c, Alarms.WAY_OUT_ID, until) } } } } }
        Small("Nobody else gets this message. In real danger, call your emergency number instead.")
    }
}

/* Year in light */
object YearArt {
    /** How active a day was, from 0 to 1, or null when nothing was recorded. */
    fun part(steps: Int?, goal: Int, focus: Int?, moved: Int): Float? = if (steps == null && focus == null && moved == 0) null else (.6f * (steps ?: 0) / goal + .25f * (focus ?: 0) / 60f + .25f * moved / 30f).coerceIn(.06f, 1f)
    fun days(year: Int): List<Pair<Float?, Int?>> {
        val first = LocalDate.of(year, 1, 1); val moved = Store.workouts.groupBy { dayOf(it.since) }.mapValues { (_, l) -> l.sumOf { it.seconds } / 60 }; val mood = Store.journal.associate { it.day to it.mood }
        return (0 until first.lengthOfYear()).map { first.plusDays(it.toLong()) }.map { d -> part(Store.days[d.toString()], Store.goal, Store.focusDays[d.toString()], moved[d.toEpochDay()] ?: 0) to mood[d.toEpochDay()] }
    }
    /** One ray for each day, starting at the top. Longer is more active and the colour follows the mood. */
    fun draw(c: android.graphics.Canvas, size: Float, days: List<Pair<Float?, Int?>>, colours: List<Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }; val m = size / 2; val inner = size * .17f; val room = size * .3f
        days.forEachIndexed { i, (part, mood) ->
            val a = 2 * PI * i / days.size - PI / 2; val x = cos(a).toFloat(); val y = sin(a).toFloat()
            if (part == null && mood == null) { p.color = 0x40FFFFFF; c.drawCircle(m + x * inner, m + y * inner, size / 700, p); return@forEachIndexed }
            p.color = colours[when (mood) { null, 3 -> 1; 1, 2 -> 0; else -> 2 }]; val far = inner + room * (part ?: .06f)
            p.alpha = 60; p.strokeWidth = size / 130; c.drawLine(m + x * inner, m + y * inner, m + x * far, m + y * far, p); p.alpha = 255; p.strokeWidth = size / 420; c.drawLine(m + x * inner, m + y * inner, m + x * far, m + y * far, p)
        }
    }
}
@Composable fun YearTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val now = LocalDate.now().year; var year by rememberSaveable { mutableIntStateOf(now) }; val days = YearArt.days(year); val n = days.count { it.first != null || it.second != null }; val colours = Store.face.colors.map { Face.argb(it) }
    Page("Year in light", "Every recorded day is one ray", back) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton({ year-- }) { Glyph("back", "Year before") }; Text("$year", Modifier.weight(1f), textAlign = TextAlign.Center); if (year < now) TextButton({ year++ }) { Text("Later") } else Spacer(Modifier.width(48.dp)) }
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "$n recorded days in $year" }) { drawIntoCanvas { YearArt.draw(it.nativeCanvas, min(size.width, size.height), days, colours) } }
        Small(if (n == 0) "Nothing recorded in $year yet. Steps, focus, workouts and your journal each add light." else "$n ${if (n == 1) "day" else "days"} so far. Longer rays were more active. Colours follow the mood in your journal. FS1 X keeps steps and focus for 90 recorded days, so share a picture now and then to keep it.")
        if (n > 0) Go("Share picture") { scope.launch { try {
            val file = withContext(Dispatchers.IO) { File(c.cacheDir, "shared/year.png").also { f -> f.parentFile!!.mkdirs(); val b = Bitmap.createBitmap(1600, 1600, Bitmap.Config.ARGB_8888); android.graphics.Canvas(b).run { drawColor(Ink.BLACK); YearArt.draw(this, 1600f, days, colours) }; f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; b.recycle() } }
            val u = FileProvider.getUriForFile(c, "dev.fs1x.companion.files", file); c.open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).apply { clipData = android.content.ClipData.newRawUri(null, u) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share"))
        } catch (e: java.io.IOException) { c.toast("Couldn’t save the picture") } } }
    }
}
