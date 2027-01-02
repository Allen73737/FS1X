package dev.fs1x.companion

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Calendar

/* Steps the assistant can take */
/** Everything an AI answer may offer to do. Nothing outside this list is possible, and nothing runs until the owner agrees. */
sealed class Act {
    /** [days] is null for once. An empty set means every day. */
    data class Remind(val text: String, val at: Long, val days: Set<Int>? = null) : Act()
    data class AddTask(val list: String, val text: String) : Act()
    data class SaveNote(val text: String) : Act()
    data class Mark(val name: String, val day: Long, val yearly: Boolean) : Act()
    data class Track(val name: String, val goal: Int) : Act()
    data class StartFocus(val minutes: Int) : Act()
    data class Learn(val text: String) : Act()
    data class ToWrist(val text: String) : Act()
    /** These only open another app with everything filled in. The owner finishes there. */
    data class Message(val text: String) : Act()
    data class Call(val who: String) : Act()
    data class Go(val place: String) : Act()
    data class Wake(val minute: Int, val text: String) : Act()
    data class Plan(val title: String, val at: Long, val minutes: Int) : Act()
    data class Play(val what: String) : Act()
    data class Find(val what: String) : Act()

    val away get() = this is Message || this is Call || this is Go || this is Wake || this is Plan || this is Play || this is Find
    val label: String get() = when (this) {
        is Remind -> "Remind you: $text, ${if (days == null) dayClock(at) else "${daysText(days).lowercase()} at ${clock(at)}"}"
        is AddTask -> "Add to $list: $text"; is SaveNote -> "Save a note: $text"
        is Mark -> "Count down to $name, ${LocalDate.ofEpochDay(day)}"; is Track -> "Start the habit $name, ${if (goal == 1) "once" else "$goal times"} a day"
        is StartFocus -> "Focus for $minutes minutes"; is Learn -> "Remember about you: $text"; is ToWrist -> "Show on your watch: $text"
        is Message -> "Write a message: $text"; is Call -> "Call $who"; is Go -> "Directions to $place"; is Wake -> "Set an alarm for ${minuteText(minute)}"
        is Plan -> "Add to your calendar: $title, ${dayClock(at)}"; is Play -> "Play $what"; is Find -> "Search the web for $what"
    }

    /** Does it, and says what happened. */
    fun run(c: Context): String = when (this) {
        is Remind -> { val r = Store.addReminder(text, at, days != null, days.orEmpty()); "I’ll remind you: $text, ${dayClock(r.at)}." }
        is AddTask -> { Store.addTask(list, text); "Added to $list: $text." }
        is SaveNote -> { Store.addNote(text); "Saved to your notes." }
        is Mark -> { Store.addEvent(name, day, yearly); "$name is in your countdowns." }
        is Track -> if (Store.habits.any { it.name.equals(name, true) }) "You already have the habit $name." else { Store.addHabit(name, goal); "$name is in your habits." }
        is StartFocus -> { Focus.start(c, minutes, false); "Focus timer started for $minutes minutes." }
        is Learn -> if (MessageRules.private(text)) "I don’t keep codes or passwords." else { Store.learn(text); "I’ll remember that. You can see or delete it in About me." }
        is ToWrist -> if (Wrist.send(c, "FS1 X", text)) "Sent to your wrist." else "Allow notifications for FS1 X first, in Settings."
        is Message -> { c.share(text); "Choose the app and the person. You press send." }
        is Call -> Contacts.call(c, who)
        is Go -> { val i = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place))); try { c.startActivity(i) } catch (e: Exception) { c.open(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place)))) }; "Opening directions to $place." }
        is Wake -> { c.open(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, minute / 60).putExtra(AlarmClock.EXTRA_MINUTES, minute % 60).putExtra(AlarmClock.EXTRA_MESSAGE, text)); "Opening your clock app for ${minuteText(minute)}. Check that the alarm is on." }
        is Plan -> { c.open(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, title).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, at).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, at + minutes * 60_000L)); "Opening your calendar. Press save there." }
        is Play -> { c.open(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").putExtra(android.app.SearchManager.QUERY, what)); "Asking your music app for $what." }
        is Find -> { c.open(Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, what)); "Searching the web for $what." }
    }

    companion object {
        const val MOST = 8
        /** What the AI is told about the steps it may offer. */
        const val RULES = "You can offer steps. When the user wants something done, put each step on its own line after your answer, at most 8, exactly like this:\n" +
            "DO {\"do\":\"remind\",\"text\":\"Pack bag\",\"at\":\"2027-01-05T17:00\"}\n" +
            "Steps: remind (text, at, and days as numbers 1 Monday to 7 Sunday only if it repeats), task (list, text), note (text), countdown (name, date, yearly), habit (name, goal per day), focus (minutes), remember (text, a lasting fact about the user), watch (text), " +
            "message (text), call (who), directions (place), alarm (time as HH:MM, text), calendar (title, at, minutes), play (what), search (what).\n" +
            "Times are local. The user sees the steps as buttons and decides, so never say that one is already done. Offer none when the user only asks a question. Steps don’t count towards your word limit."

        /** Takes the offered steps out of an answer. Anything that isn't a whole, sensible step is left out. */
        fun split(answer: String, now: LocalDateTime = LocalDateTime.now()): Pair<String, List<Act>> {
            val (steps, words) = answer.lines().partition { LINE.containsMatchIn(it) }
            val acts = steps.mapNotNull { l -> Ai.json(l)?.let { read(it, now) } }.distinct().take(MOST)
            val text = words.filterNot { it.trim().startsWith("```") && steps.isNotEmpty() }.joinToString("\n").trim()
            return text.ifEmpty { if (acts.isEmpty()) "I couldn’t turn that into steps. Try saying it another way." else "Here is what I can do:" } to acts
        }
        private val LINE = Regex("^\\s*(?:[-*•]\\s*)?`?DO\\s*:?\\s*\\{")
        fun read(j: JSONObject, now: LocalDateTime): Act? = try {
            fun s(k: String, most: Int = 200) = j.optString(k).replace(Regex("\\s+"), " ").trim().take(most).also { require(it.isNotEmpty() && it != "null") }
            fun at() = LocalDateTime.parse(s("at").take(16)).also { require(it < now.plusYears(2)) }
            when (j.optString("do")) {
                "remind" -> {
                    val days = j.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.getInt(it).also { d -> require(d in 1..7) } }.toSet() }
                    val t = at(); if (days == null) require(t > now)
                    Remind(s("text"), if (days == null) millis(t) else Reminder(0, "", millis(t), true, days).let { if (it.at > millis(now)) it.fit().at else it.next(millis(now)) }, days)
                }
                "task" -> AddTask(j.optString("list").trim().take(20).ifEmpty { "To do" }.let { n -> if (n.lowercase() in listOf("to do", "to-do", "todo")) "To do" else n.replaceFirstChar(Char::uppercase) }, s("text"))
                "note" -> SaveNote(j.optString("text").trim().take(4000).also { require(it.isNotEmpty()) })
                "countdown" -> Mark(s("name", 40), LocalDate.parse(s("date").take(10)).also { require(it >= now.toLocalDate() || j.optBoolean("yearly")) }.toEpochDay(), j.optBoolean("yearly"))
                "habit" -> Track(s("name", 24), j.optInt("goal", 1).coerceIn(1, 30))
                "focus" -> StartFocus(j.getInt("minutes").also { require(it in 1..180) })
                "remember" -> Learn(s("text"))
                "watch" -> ToWrist(s("text", 160))
                "message" -> Message(j.optString("text").trim().take(2000).also { require(it.isNotEmpty()) })
                "call" -> Call(s("who", 40))
                "directions" -> Go(s("place", 120))
                "alarm" -> Wake(java.time.LocalTime.parse(s("time").take(5).padStart(5, '0')).let { it.hour * 60 + it.minute }, j.optString("text").trim().take(60))
                "calendar" -> Plan(s("title", 80), millis(at().also { require(it > now) }), j.optInt("minutes", 60).coerceIn(5, 1440))
                "play" -> Play(s("what", 80))
                "search" -> Find(s("what", 120))
                else -> null
            }
        } catch (e: Exception) { null }
    }
}
/** A step under an answer, and whether it was taken. */
class Offer(val act: Act) {
    var done by mutableStateOf(""); private set
    fun take(c: Context): String { if (done.isEmpty()) done = act.run(c); return done }
}
@Composable fun Offers(all: List<Offer>) {
    val c = LocalContext.current; if (all.isEmpty()) return
    Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
        all.forEach { o -> if (o.done.isEmpty()) Quiet(o.act.label) { o.take(c) } else Small(o.done, Cream) }
        val open = all.filter { it.done.isEmpty() && !it.act.away }; if (open.size > 1) Go("Do all ${open.size}") { open.forEach { it.take(c) } }
    }
}

/** Looks a name up on the phone only. It opens the dialler with the number and never starts a call itself. */
object Contacts {
    fun call(c: Context, who: String): String {
        if (Regex("[+\\d][\\d ()-]{2,}").matches(who)) { dial(c, who); return "Press the green button to call." }
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) { (c as? Activity)?.requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 7); return "I need your contacts to find the number. Allow that, then ask again. They stay on this phone." }
        val found = find(c, who); val same = found.filter { it.first.equals(who, true) }.ifEmpty { found }
        return when (same.size) {
            0 -> "I couldn’t find $who in your contacts."
            1 -> { dial(c, same[0].second); "Press the green button to call ${same[0].first}." }
            else -> "I found ${same.take(5).joinToString(", ") { it.first }}. Say the full name."
        }
    }
    private fun dial(c: Context, number: String) = c.open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    private fun find(c: Context, who: String): List<Pair<String, String>> = try {
        val p = ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI.buildUpon().appendPath(who).build()
        c.contentResolver.query(p, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC")?.use { q ->
            buildList { while (q.moveToNext() && size < 40) add((q.getString(0) ?: continue) to (q.getString(1) ?: continue)) } }.orEmpty().distinctBy { it.first }
    } catch (e: Exception) { emptyList() }
}

/* About me */
/** A lasting fact about the owner, written by them or kept with their agreement. */
data class Fact(val id: Long, val text: String)
@Composable fun AboutMeTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var text by rememberSaveable { mutableStateOf("") }
    Page("About me", "What your assistant knows about you", back) {
        Tile {
            Input(text, "Something worth knowing", lines = 2) { text = it.take(200) }
            Wrap { listOf("I study ", "I don’t eat ", "I wake up at ", "I prefer short answers").forEach { t -> Quiet(t.trim()) { text = t } } }
            Go("Remember this", text.isNotBlank() && Store.facts.size < 60) { if (MessageRules.private(text)) c.toast("Codes and passwords don’t belong here") else { Store.learn(text); text = "" } }
        }
        Store.facts.forEach { f -> key(f.id) { Tile { Row(verticalAlignment = Alignment.CenterVertically) { Text(f.text, Modifier.weight(1f)); IconButton({ Store.forget(f) }) { Glyph("bin", "Forget this") } } } } }
        Tile { Toggle("Let it know my day", "Lists, habits, countdowns, classes, steps, focus, this month’s spending and the weather are sent to your AI provider with each question.", Store.useDay) { Store.dayInChat(it) } }
        Small("Everything listed here is sent to ${Store.provider.title} with each question, so keep private things out. You can also say “remember about me that I run on Sundays”.")
    }
}
/** What the owner let the assistant know about their day. */
fun myDay(): String = buildString {
    val now = LocalDateTime.now(); val today = Store.day(); val key = now.toLocalDate().toString()
    fun part(name: String, l: List<String>) { if (l.isNotEmpty()) append("\n$name: " + l.joinToString("; ")) }
    part("Open on lists", Store.tasks.filter { !it.done }.take(30).map { "${it.text} (${it.list})" })
    part("Habits today", Store.habits.map { it.on(today) }.take(15).map { "${it.name} ${it.count} of ${it.goal}" })
    part("Countdowns", Store.events.map { it to it.next(today) - today }.filter { it.second in 0..60 }.sortedBy { it.second }.take(8).map { (e, n) -> "${e.name} in $n days" })
    part("Next classes", Lessons.starts(Store.lessons, now).take(6).map { (l, t) -> "${l.name} ${dayClock(millis(t))}" })
    Store.days[key]?.let { append("\nSteps at the last reading today: $it of ${Store.goal}") }
    Store.focusDays[key]?.let { append("\nFocus today: $it minutes") }
    if (Store.spends.isNotEmpty()) append("\nSpent this month: ${Money.show(Money.month(Store.spends, java.time.YearMonth.now()).sumOf { it.amount })}" + if (Store.budget > 0) " of ${Money.show(Store.budget)}" else "")
    if (Store.weatherNow.second.isNotEmpty()) append("\nWeather: ${Store.weather.first}, ${Store.weather.second}")
}

/* Routines */
/** A question FS1 X asks by itself at a set time. [days] empty means every day. */
data class Routine(val id: Int, val text: String, val minute: Int, val days: Set<Int> = emptySet(), val on: Boolean = true) {
    fun next(now: Calendar = Calendar.getInstance()): Long = Reminder(0, "", nextAt(minute, now), true, days).fit().at
}
object Routines {
    /** Alarm ids, kept clear of nudges (10 to 29) and the coach's messages (from 40). */
    val IDS = 30..39
    fun set(c: Context, r: Routine) = if (r.on) Alarms.at(c, r.id, r.next()) else Alarms.cancel(c, r.id)
    suspend fun ring(c: Context, id: Int) {
        val r = Store.routines.firstOrNull { it.id == id && it.on } ?: return; set(c, r)
        if (Store.hushed()) return
        Wrist.send(c, "FS1 X", answer(c, r.text), id)
    }
    /** Answers on the phone when that is enough, and asks the AI otherwise. It never takes a step by itself. */
    suspend fun answer(c: Context, text: String): String {
        Chat.look(c, text)?.let { return it }
        if (!Ai.ready()) return "“${text.take(60)}” needs an AI key. Add one in Settings."
        // Android gives an alarm little time, so a slow provider is not waited for.
        val ask = CoroutineScope(Dispatchers.Main).async { try { Act.split(Ai.ask(c, Chat.context(c, short = true, steps = false), listOf(Msg(true, text)))).first } catch (e: AiError) { e.message!! } }
        return withTimeoutOrNull(20_000) { ask.await() } ?: "${Store.provider.title} took too long to answer “${text.take(60)}”."
    }
}
@Composable fun RoutinesTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }; var at by rememberSaveable { mutableIntStateOf(20 * 60) }; var days by rememberSaveable { mutableStateOf(listOf<Int>()) }; var out by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    Page("Routines", "Questions FS1 X asks for you, on time", back) {
        Store.routines.forEach { r -> key(r.id) { Tile {
            Toggle(r.text, "${daysText(r.days)} at ${minuteText(r.minute)}", r.on) { Store.setRoutine(r.copy(on = it)) }
            Row(verticalAlignment = Alignment.CenterVertically) { TextButton({ busy = true; scope.launch { try { out = Routines.answer(c, r.text) } finally { busy = false } } }, enabled = !busy) { Text("Try it now") }; Spacer(Modifier.weight(1f)); IconButton({ Store.removeRoutine(r) }) { Glyph("bin", "Delete ${r.text}") } }
        } } }
        if (busy) Small("Thinking…"); if (out.isNotEmpty()) Result(out, "FS1 X")
        if (Store.routines.size < Routines.IDS.count()) Tile {
            Head(if (Store.routines.isEmpty()) "Add your first" else "Another one")
            Wrap { listOf("How does my day look?", "What did I miss?", "What should I get ready for tomorrow?", "Give me one small goal for today", "Teach me one new word").filter { t -> Store.routines.none { it.text == t } }.forEach { t -> Quiet(t) { text = t } } }
            Input(text, "Ask", lines = 2) { text = it.take(200) }
            Wrap { (1..7).forEach { d -> Choice(dayName(d), d in days) { days = if (d in days) days - d else days + d } } }; Small(daysText(days.toSet()))
            Wrap { Quiet("At ${minuteText(at)}") { c.pickTime(at) { at = it } }; Go("Add routine", text.isNotBlank()) { if (!Wrist.allowed(c) && !Store.direct) c.toast("Allow notifications for FS1 X first, in Settings"); Store.addRoutine(text, at, days.toSet()); text = "" } }
        }
        Small("The answer goes to your phone, and to your watch when Messages to watch is on. Quiet hours are kept. A routine only answers; it never changes anything. Questions FS1 X can’t answer itself go to your AI provider.")
    }
}

/* Plan my day */
/** A stretch of the day in minutes after midnight. [fixed] ones were there already. */
data class Slot(val from: Int, val to: Int, val text: String, val fixed: Boolean)
object DayPlan {
    const val REST = 10
    /** Puts each thing in the first gap that is long enough, with a short rest after it. Returns the day in order, and what didn't fit. */
    fun fit(fixed: List<Slot>, things: List<String>, minutes: Int, from: Int, until: Int): Pair<List<Slot>, List<String>> {
        val day = fixed.toMutableList(); val left = mutableListOf<String>()
        for (t in things) {
            var at = from
            while (true) { val hit = day.filter { at < it.to + (if (it.fixed) 0 else REST) && at + minutes > it.from - (if (it.fixed) 0 else REST) }.maxOfOrNull { it.to + if (it.fixed) 0 else REST } ?: break; at = hit }
            if (at + minutes <= until) day.add(Slot(at, at + minutes, t, false)) else left.add(t)
        }
        return day.sortedBy { it.from } to left
    }
}
@Composable fun PlanDayTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var picked by rememberSaveable { mutableStateOf(listOf<Long>()) }; var minutes by rememberSaveable { mutableIntStateOf(30) }; var until by rememberSaveable { mutableIntStateOf(22 * 60) }; var set by remember { mutableStateOf(false) }
    val now = LocalDateTime.now(); val start = (now.hour * 60 + now.minute + 5 + 4) / 5 * 5; val today = now.toLocalDate(); val open = Store.tasks.filter { !it.done }
    val calendar = remember(Store.useCalendar) { if (Store.useCalendar) Agenda.spans(c) else emptyList() }
    fun minute(at: Long) = local(at).let { if (it.toLocalDate() > today) 1439 else if (it.toLocalDate() < today) 0 else it.hour * 60 + it.minute }
    // Reminders this plan has set are part of it, not something to plan around.
    val mineText = open.filter { it.id in picked }.map { it.text }
    val fixed = calendar.map { (a, b, t) -> Slot(minute(a), minute(b), t, true) } + Store.lessons.filter { it.day == today.dayOfWeek.value && it.to > start }.map { Slot(it.from, it.to, it.name, true) } + Store.reminders.filter { local(it.at).toLocalDate() == today && it.text !in mineText }.map { Slot(minute(it.at), minute(it.at) + 5, it.text, true) }
    val (day, left) = DayPlan.fit(fixed, picked.mapNotNull { id -> open.firstOrNull { it.id == id }?.text }, minutes, start, until)
    Page("Plan my day", "Fits your list around what is already fixed", back) {
        Tile {
            Head("What do you want to get done?")
            if (open.isEmpty()) Small("Your lists are empty. Say “add call the bank to my to do list”, or open Lists.")
            Wrap { open.take(30).forEach { t -> Choice(t.text.take(40), t.id in picked) { set = false; picked = if (t.id in picked) picked - t.id else picked + t.id } } }
            Small("They are planned in the order you tap them.")
        }
        Tile { Head("Time for each"); Wrap { listOf(15, 30, 45, 60, 90).forEach { m -> Choice("$m min", m == minutes) { set = false; minutes = m } } }; Quiet("Stop at ${minuteText(until)}") { c.pickTime(until) { set = false; until = it } } }
        Tile {
            Head("The rest of today"); if (day.isEmpty()) Small("Nothing fixed. Tap something above.")
            day.forEach { b -> Row { Text(minuteText(b.from), Modifier.width(92.dp), color = if (b.fixed) Soft else Cream); Text(b.text, Modifier.weight(1f)) } }
            if (left.isNotEmpty()) Small("No room today for ${left.joinToString(", ")}.", Cream)
        }
        val mine = day.filter { !it.fixed }
        if (mine.isNotEmpty()) Wrap {
            Go(if (set) "Reminders set" else "Remind me at each start", !set) { mine.forEach { b -> Store.addReminder(b.text, millis(today.atTime(b.from / 60, b.from % 60))) }; set = true }
            Quiet("To wrist") { c.toWrist("My day", mine.joinToString("\n") { "${minuteText(it.from)} ${it.text}" }) }
        }
        if (!Store.useCalendar) Small("Turn on your calendar in Briefing to plan around it too.")
    }
}
