package dev.fs1x.companion

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Short messages to the wrist at the moment they help. Every one is off until the owner turns it on. */
enum class Tip(val title: String, val about: String) {
    Hour("Hourly chime", "On the hour, from 8 am to 9 pm"),
    Plans("Before plans", "10 minutes before something in your calendar"),
    Rain("Rain ahead", "Once a day, when rain is likely in the next 3 hours"),
    Steps("Steps to go", "At 6 pm, going by the last reading of the day"),
    Habits("Unfinished habits", "At 8 pm, what is still open"),
    Charge("Charge the watch", "At 9 pm, when it was last read below 35%"),
    Evening("Evening wrap-up", "At 9:30 pm, today in one line and what comes first tomorrow")
}
object Coach {
    const val LEAD = 10L
    /**
     * The next moment there may be something to say, and what to look at then. A stop each hour of the day is always included,
     * because plans and the forecast can change in between.
     */
    fun next(on: Set<Tip>, plans: List<LocalDateTime>, now: LocalDateTime): Pair<LocalDateTime, Set<Tip>>? {
        if (on.isEmpty()) return null
        val hour = now.truncatedTo(ChronoUnit.HOURS); val all = (1L..24L).map { hour.plusHours(it) }.flatMap { t -> buildList {
            if (t.hour in 5..21) add(t to Tip.Rain); if (t.hour in 8..21) add(t to Tip.Hour)
            when (t.hour) { 18 -> add(t to Tip.Steps); 20 -> add(t to Tip.Habits); 21 -> add(t to Tip.Charge) }
        } } + listOf(now.toLocalDate().atTime(21, 30), now.toLocalDate().plusDays(1).atTime(21, 30)).map { it to Tip.Evening } + plans.map { it.minusMinutes(LEAD) to Tip.Plans }
        val first = all.filter { it.first > now && (it.second in on || it.second == Tip.Rain) }.minOf { it.first }
        return first to all.filter { it.first == first && it.second in on }.map { it.second }.toSet()
    }
    private fun plans(c: Context) = if (Store.useCalendar) Agenda.today(c) else emptyList()
    fun set(c: Context) {
        val x = next(Store.tips, plans(c).map { local(it.first) }, LocalDateTime.now())
        Store.coachDue = x?.let { millis(it.first) } ?: 0L; Store.coachWhat = x?.second.orEmpty()
        if (x == null) Alarms.cancel(c, Alarms.COACH_ID) else Alarms.at(c, Alarms.COACH_ID, Store.coachDue)
    }
    suspend fun ring(c: Context) {
        val due = Store.coachDue; val what = Store.coachWhat; val now = System.currentTimeMillis(); val near = plans(c).filter { kotlin.math.abs(it.first - due - LEAD * 60_000) < 30_000 }; set(c)
        // Android can hold an alarm back. Old advice is worse than none.
        if (due == 0L || now - due > 10 * 60_000 || Store.hushed()) return
        val today = Store.day(); val name = java.time.LocalDate.ofEpochDay(today).toString()
        if (Tip.Rain in what && Store.city.isNotEmpty() && Store.rainTold != today) {
            if (now - Store.weatherAt > 3_600_000) { val load = CoroutineScope(Dispatchers.Main).async { try { val n = Store.city; Store.setWeather(n, Weather.load(n, Store.place)) } catch (e: AiError) { } }; withTimeoutOrNull(6000) { load.await() } }
            if (now - Store.weatherAt < 3_600_000) Store.sky?.hours?.take(3)?.firstOrNull { (it.rain ?: 0) >= 50 }?.let { Store.rainTold = today; say(c, Tip.Rain, "Rain is likely around ${it.at}, ${it.rain}%. Take something for it.") }
        }
        if (Tip.Plans in what) near.forEach { say(c, Tip.Plans, "${it.second.take(80)} at ${clock(it.first)}") }
        if (Tip.Hour in what) say(c, Tip.Hour, "It is ${clock(due)}.")
        if (Tip.Steps in what) Store.days[name]?.let { if (it < Store.goal) say(c, Tip.Steps, "%,d to go to your goal of %,d, going by the last reading.".format(Store.goal - it, Store.goal)) }
        if (Tip.Habits in what) Store.habits.map { it.on(today) }.filter { it.count < it.goal }.let { l -> if (l.isNotEmpty()) say(c, Tip.Habits, l.take(4).joinToString(", ") { it.name }) }
        if (Tip.Charge in what) Store.battery?.let { if (it < 35 && now - Store.batteryAt < 12 * 3_600_000L) say(c, Tip.Charge, "It was at $it% when last read. Charge it before tomorrow.") }
        if (Tip.Evening in what) say(c, Tip.Evening, evening(Store.days[name], Store.focusDays[name], Store.habits.count { today in it.done }, tomorrow()))
    }
    private fun tomorrow(): String? {
        val day = java.time.LocalDate.now().plusDays(1)
        return (Lessons.starts(Store.lessons, LocalDateTime.now()).map { (l, t) -> t to l.name } + Store.reminders.map { local(it.at) to it.text }).filter { it.first.toLocalDate() == day }.minByOrNull { it.first }?.let { "${it.second.take(40)} at ${clock(millis(it.first))}" }
    }
    fun evening(steps: Int?, focus: Int?, habits: Int, first: String?) = (listOfNotNull(steps?.let { "%,d steps".format(it) }, focus?.takeIf { it > 0 }?.let { "$it min of focus" }, if (habits > 0) "$habits ${if (habits == 1) "habit" else "habits"} done" else null).joinToString(", ").ifEmpty { "Nothing recorded today" }) + ". " + (first?.let { "Tomorrow starts with $it." } ?: "Nothing set for tomorrow.")
    private fun say(c: Context, t: Tip, text: String) { Wrist.send(c, t.title, text, 40 + t.ordinal) }
}
@Composable fun CoachTool(back: @Composable () -> Unit) {
    val c = LocalContext.current
    Page("Coach", "Small, well-timed messages on your wrist", back) {
        if (!Store.direct) Tile { Head("Straight to your watch"); Small("Turn on Messages to watch and FS1 X sends these itself. Otherwise they are phone notifications."); Go("Turn on") { Store.direct(true) } }
        Tile { Tip.entries.forEach { t -> Toggle(t.title, t.about, t in Store.tips) { on -> if (on && !Wrist.allowed(c) && !Store.direct) c.toast("Allow notifications for FS1 X first, in Settings"); Store.tip(t, on) } } }
        if (Tip.Plans in Store.tips && !Store.useCalendar) Small("Before plans needs your calendar. Allow it in Settings.", Cream)
        if (Tip.Rain in Store.tips && Store.city.isEmpty()) Small("Rain ahead needs your city. Choose it in Weather.", Cream)
        if (Store.tips.isNotEmpty() && !Alarms.exact(c)) Small("Android may be late unless you allow exact alarms. You can do that in Reminders.")
        Small("Quiet hours also keep these quiet. Each hour FS1 X looks once at your plans and the forecast, which uses a little battery.")
    }
}

/* Right now */
/** One thing worth seeing at this moment, and the app it opens. */
data class Hint(val icon: String, val title: String, val text: String, val app: String)
object Now {
    /** The most pressing first. Only things that are true right now are given. */
    fun hints(now: LocalDateTime, lessons: List<Lesson>, plans: List<Pair<LocalDateTime, String>>, rain: Hour?, battery: Int?, habits: List<Habit>, cards: Int, promises: Int, steps: Int?, goal: Int): List<Hint> = buildList {
        fun left(t: LocalDateTime) = ChronoUnit.MINUTES.between(now, t).let { if (it < 1) "now" else "in $it min" }
        (plans.map { Triple(it.first, it.second, "Reminders") } + Lessons.starts(lessons, now).map { (l, t) -> Triple(t, l.name + if (l.place.isEmpty()) "" else ", ${l.place}", "Timetable") }).filter { it.first >= now && it.first <= now.plusMinutes(60) }.sortedBy { it.first }.take(2).forEach { (t, name, app) -> add(Hint("cal", name, "Starts ${left(t)}", app)) }
        if (battery != null && battery <= 20) add(Hint("bolt", "Charge your watch", "It was at $battery% when last read", "Trends"))
        if (rain != null) add(Hint("rain", "Rain likely", "Around ${rain.at}, ${rain.rain}%", "Weather"))
        if (promises > 0) add(Hint("send", if (promises == 1) "A promise to keep" else "$promises promises to keep", "Turn it into a reminder", "Promises"))
        val open = habits.filter { it.count < it.goal }; if (now.hour >= 17 && open.isNotEmpty()) add(Hint("rings", if (open.size == 1) open[0].name else "${open.size} habits still open", "There is time today", "Habits"))
        if (steps != null && steps < goal && goal - steps <= goal / 4) add(Hint("step", "Nearly at your goal", "%,d steps to go".format(goal - steps), "Trends"))
        if (cards > 0) add(Hint("cards", if (cards == 1) "1 card to review" else "$cards cards to review", "A few minutes is enough", "Flashcards"))
        when (now.hour) { in 5..9 -> add(Hint("sun", "Good morning", "See your day in one look", "Briefing")); in 21..23 -> add(Hint("book", "How was today?", "One line in your journal", "Journal")) }
    }.take(6)
}
@Composable fun NowStack(plans: List<Pair<Long, String>>) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }; LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(20_000) } }
    val today = Store.day(); val name = now.toLocalDate().toString()
    val waiting = remember(Store.notes.size, Store.summaries.size, Store.journal.size, Store.settled) { Promises.waiting().size }
    val hints = Now.hints(now, Store.lessons, plans.map { local(it.first) to it.second } + Store.reminders.map { local(it.at) to it.text }, Store.sky?.takeIf { Store.weatherNow.first.isNotEmpty() }?.hours?.take(3)?.firstOrNull { (it.rain ?: 0) >= 50 },
        Store.battery?.takeIf { System.currentTimeMillis() - Store.batteryAt < 12 * 3_600_000L }, Store.habits.map { it.on(today) }, Store.cards.count { it.due <= today }, waiting, Store.days[name], Store.goal)
    if (hints.isEmpty()) return
    val pages = rememberPagerState { hints.size }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        HorizontalPager(pages, pageSpacing = 12.dp) { i -> hints.getOrNull(i)?.let { h -> Tile(onClick = { Route.app = h.app }) { Row(verticalAlignment = Alignment.CenterVertically) { Glyph(h.icon, size = 38.dp, tint = Aqua); Column(Modifier.weight(1f).padding(start = 16.dp)) { Text(h.title, style = MaterialTheme.typography.titleLarge, maxLines = 2); Small(h.text) } } } } }
        if (hints.size > 1) Box(Modifier.fillMaxWidth(), Alignment.Center) { Small("${pages.currentPage.coerceAtMost(hints.lastIndex) + 1} of ${hints.size}") }
    }
}
