package dev.fs1x.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

/* Workout */
private fun span(s: Int) = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
private fun sameDay(a: Long, b: Long): Boolean { val f = SimpleDateFormat("yyyyMMdd", Locale.US); return f.format(Date(a)) == f.format(Date(b)) }
/** Steps so far in the running workout, or null when the watch hasn't been read twice within one day. */
private fun stepsIn(w: Workout): Int? { val seen = WatchLink.today?.steps; return if (w.steps != null && seen != null && seen >= w.steps && sameDay(w.since, WatchLink.todayAt)) seen - w.steps else null }
fun startWorkout(kind: String) { Store.train(Workout(kind, System.currentTimeMillis())); if (WatchLink.state == Link.Ready) WatchLink.askBattery() }
fun finishWorkout(): Workout? { val w = Store.workout ?: return null; return Workout(w.kind, w.since, ((System.currentTimeMillis() - w.since) / 1000).coerceAtLeast(0).toInt(), stepsIn(w)).also(Store::saveWorkout) }
val WORKOUTS = listOf("Walk", "Run", "Cycle", "Gym", "Yoga", "Sport")
@Composable fun WorkoutTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var kind by rememberSaveable { mutableStateOf("Walk") }; var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val w = Store.workout; val seen = WatchLink.today?.steps
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000 - now % 1000) } }
    // The first reading after the start is where counting begins.
    LaunchedEffect(WatchLink.todayAt, w?.since) { if (w != null && w.steps == null && seen != null && WatchLink.todayAt >= w.since) Store.train(w.copy(steps = seen)) }
    // The watch starts again from zero at midnight, so steps count only within one day.
    val done = w?.let(::stepsIn)
    Page("Workout", if (w == null) "Timed here, with steps from your watch" else w.kind, back) {
        if (w == null) {
            Wrap { WORKOUTS.forEach { k -> Choice(k, k == kind) { kind = k } } }
            if (WatchLink.state != Link.Ready) Small("Your watch isn’t connected, so this will only time you. Connect on Home first to count steps.")
            Go("Start $kind") { startWorkout(kind) }
            if (Store.workouts.isEmpty()) Small("Your workouts will be listed here.")
            Store.workouts.forEach { x -> Tile { Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("${x.kind}, ${span(x.seconds)}", style = MaterialTheme.typography.titleLarge); Small(dayClock(x.since) + (x.steps?.let { ", %,d steps".format(it) } ?: "")) }
                IconButton({ Store.removeWorkout(x) }) { Glyph("bin", "Delete workout") }
            } } }
        } else {
            val s = ((now - w.since) / 1000).coerceAtLeast(0).toInt()
            Box(Modifier.fillMaxWidth().height(300.dp), Alignment.Center) {
                LivingLight("Ring", 1f, .5f, 2.2f, .8f)
                Rolling(span(s), TextStyle(color = androidx.compose.ui.graphics.Color.White, fontSize = if (s >= 3600) 46.sp else 62.sp, fontWeight = FontWeight(250), fontFeatureSettings = "tnum", fontFamily = MaterialTheme.typography.bodyLarge.fontFamily))
            }
            Tile { Small("Steps"); Big(done?.let { "%,d".format(it) } ?: "--"); Small(if (done != null) "Up to ${clock(WatchLink.todayAt)}, when FS1 X last read the watch" else "Waiting for two readings from your watch")
                Quiet("Read the watch now", WatchLink.state == Link.Ready && WatchLink.faceSent == null) { WatchLink.askBattery() } }
            Wrap { Go("Finish") { finishWorkout(); c.toast("Workout saved") }; Quiet("Discard") { Store.train(null) } }
            Small("The clock keeps counting if you leave the app.")
        }
    }
}

/* Habits */
@Composable fun HabitsTool(back: @Composable () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }; var goal by rememberSaveable { mutableIntStateOf(1) }; var day by remember { mutableLongStateOf(Store.day()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); day = Store.day() } }
    Page("Habits", "Small things, counted each day", back) {
        Store.habits.forEach { saved -> val h = saved.on(day); Tile {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ring(h.count / h.goal.toFloat(), Modifier.size(88.dp)) { Text("${h.count}", fontSize = 26.sp, fontWeight = FontWeight(300)) }
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) { Text(h.name, style = MaterialTheme.typography.titleLarge); Small(if (h.count >= h.goal) "Done for today" else "${h.goal - h.count} to go"); if (h.run > 1) Small("${h.run} days in a row", Cream) }
                Round("plus", "Add one to ${h.name}") { Store.count(h, 1) }
            }
            // Four weeks, oldest first. Days before the habit began simply stay dark.
            Row(Modifier.fillMaxWidth().semantics(true) { contentDescription = "Done on ${h.done.count { it > day - 28 }} of the last 28 days" }, Arrangement.spacedBy(3.dp)) { (27L downTo 0L).forEach { n -> Box(Modifier.weight(1f).height(18.dp).clip(RoundedCornerShape(5.dp)).background(if (day - n in h.done) Cream else Field)) } }
            Row { TextButton({ Store.count(h, -1) }, enabled = h.count > 0) { Text("Take one off") }; Spacer(Modifier.weight(1f)); IconButton({ Store.removeHabit(h) }) { Glyph("bin", "Delete ${h.name}") } }
        } }
        Tile {
            Head(if (Store.habits.isEmpty()) "Start your first habit" else "Another habit")
            Wrap { listOf("Water" to 8, "Reading" to 1, "Stretch" to 2, "Medicine" to 1).filter { s -> Store.habits.none { it.name == s.first } }.forEach { (n, g) -> Quiet(n) { name = n; goal = g } } }
            Input(name, "Habit") { name = it.take(24) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text(if (goal == 1) "Once a day" else "$goal times a day", Modifier.weight(1f)); TextButton({ goal-- }, enabled = goal > 1) { Text("Fewer") }; TextButton({ goal++ }, enabled = goal < 30) { Text("More") } }
            Go("Add habit", name.isNotBlank()) { Store.addHabit(name, goal); name = ""; goal = 1 }
        }
    }
}

/* World clock */
private fun city(id: String) = id.substringAfterLast('/').replace('_', ' ')
@Composable fun WorldClock(now: Long) {
    var find by rememberSaveable { mutableStateOf("") }; val all = remember { TimeZone.getAvailableIDs().filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") }.sortedBy(::city) }
    Tile {
        Head("World clock")
        Store.zones.forEach { id ->
            val z = TimeZone.getTimeZone(id); val gap = (z.getOffset(now) - TimeZone.getDefault().getOffset(now)) / 60_000; val m = kotlin.math.abs(gap)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(city(id), style = MaterialTheme.typography.titleLarge); Small(if (gap == 0) "Same time as here" else "${m / 60} h" + (if (m % 60 > 0) " ${m % 60} min" else "") + if (gap > 0) " ahead" else " behind") }
                Text(SimpleDateFormat("EEE h:mm a", Locale.getDefault()).apply { timeZone = z }.format(Date(now))); IconButton({ Store.zone(id) }) { Glyph("bin", "Remove ${city(id)}") }
            }
        }
        Input(find, "Find a city") { find = it }
        if (find.length > 1) {
            val hits = all.filter { it !in Store.zones && city(it).contains(find.trim(), true) }.take(6)
            if (hits.isEmpty()) Small("No city by that name. Try the nearest large city.")
            Wrap { hits.forEach { id -> Quiet(city(id)) { Store.zone(id); find = "" } } }
        }
    }
}
