package dev.fs1x.companion

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject

data class Note(val id: Long, val text: String)
/** [days] are the weekdays a repeating one rings on, 1 for Monday. Empty means every day. */
data class Reminder(val id: Int, val text: String, val at: Long, val daily: Boolean = false, val days: Set<Int> = emptySet()) {
    private fun suits(t: Long) = days.isEmpty() || local(t).dayOfWeek.value in days
    /** The same time on the next day that is still to come and that it rings on. */
    fun next(now: Long): Long = java.util.Calendar.getInstance().apply { timeInMillis = at; do add(java.util.Calendar.DAY_OF_YEAR, 1) while (timeInMillis <= now || !suits(timeInMillis)) }.timeInMillis
    /** Moves the first ring to a day it rings on. */
    fun fit() = if (!daily || suits(at)) this else copy(at = next(at))
}
fun daysText(days: Set<Int>) = when (days) { emptySet<Int>(), (1..7).toSet() -> "Every day"; (1..5).toSet() -> "Every weekday"; setOf(6, 7) -> "At weekends"; else -> days.sorted().joinToString(", ") { dayName(it) } }
/** Something counted each day. [streak] is the run of finished days before [day], and [done] the days its goal was reached. Days are counted from 1970. */
data class Habit(val id: Long, val name: String, val goal: Int, val day: Long, val count: Int = 0, val streak: Int = 0, val done: List<Long> = emptyList()) {
    /** Counts up or down on [today], and keeps in [done] whether the goal was reached. */
    fun step(by: Int, today: Long): Habit { val n = on(today); val c = (n.count + by).coerceIn(0, 999); return n.copy(count = c, done = (n.done - today + if (c >= goal) listOf(today) else emptyList()).takeLast(120)) }
    fun on(today: Long) = if (today == day) this else copy(day = today, count = 0, streak = if (today == day + 1 && count >= goal) streak + 1 else 0)
    val run get() = streak + if (count >= goal) 1 else 0
}
/** [steps] at the start while it runs, and steps taken once it is saved. Null when the watch wasn't read. */
data class Workout(val kind: String, val since: Long, val seconds: Int = 0, val steps: Int? = null)
/** One thing on a list. */
data class Task(val id: Long, val list: String, val text: String, val done: Boolean = false)
/** A day to look forward to, counted from 1970. A [yearly] one starts again after it has passed. */
data class Event(val id: Long, val name: String, val day: Long, val yearly: Boolean = false) {
    /** The date it falls on next, or its own date when it happens once. A 29 February counts as the 28th in short years. */
    fun next(today: Long): Long {
        if (!yearly || day >= today) return day
        val d = java.time.LocalDate.ofEpochDay(day); val t = java.time.LocalDate.ofEpochDay(today); val same = d.withYear(t.year)
        return (if (same.toEpochDay() >= today) same else d.withYear(t.year + 1)).toEpochDay()
    }
}
/** One line about a day, with a mood from 1 to 5. */
data class Entry(val day: Long, val mood: Int, val text: String)
data class Summary(val app: String, val who: String, val text: String, val at: Long)

/** Everything FS1 X remembers. It stays on this phone and is left out of backups. */
object Store {
    private lateinit var p: SharedPreferences
    private lateinit var app: Context

    val notes = mutableStateListOf<Note>()
    val reminders = mutableStateListOf<Reminder>()
    val summaries = mutableStateListOf<Summary>()
    val faces = mutableStateListOf<Face>()
    val habits = mutableStateListOf<Habit>()
    val workouts = mutableStateListOf<Workout>()
    val minis = mutableStateListOf<MiniApp>()
    val zones = mutableStateListOf<String>()
    val tasks = mutableStateListOf<Task>()
    val events = mutableStateListOf<Event>()
    val journal = mutableStateListOf<Entry>()
    val lessons = mutableStateListOf<Lesson>()
    val cards = mutableStateListOf<Card>()
    val spends = mutableStateListOf<Spend>()
    val nudges = mutableStateListOf<Nudge>()
    val people = mutableStateListOf<Person>()
    val missions = mutableStateListOf<Mission>()
    val facts = mutableStateListOf<Fact>()
    val routines = mutableStateListOf<Routine>()
    /** Copies of the watch's own settings, oldest first. */
    val points = mutableStateListOf<WatchPoint>()
    /** What the coach may say. */
    var tips by mutableStateOf(setOf<Tip>()); private set
    /** Promises the owner has dealt with. */
    var settled by mutableStateOf(setOf<String>()); private set
    /** The message to themselves that is on its way, and when it comes. 0 is none. */
    val wayOutAt get() = p.getLong("wayOutAt", 0)
    val wayOutFrom get() = p.getString("wayOutFrom", "")!!
    val wayOutText get() = p.getString("wayOutText", "")!!
    fun wayOut(from: String, text: String, at: Long) = p.edit().putString("wayOutFrom", from.trim()).putString("wayOutText", text.trim()).putLong("wayOutAt", at).apply()
    /** Minutes of finished focus by day (yyyy-MM-dd). */
    var focusDays by mutableStateOf(mapOf<String, Int>()); private set
    /** How many minutes before a class to warn. 0 is off. */
    var lessonLead by mutableIntStateOf(0); private set
    /** When the class the alarm is set for begins. */
    var lessonDue: Long get() = p.getLong("lessonDue", 0); set(v) { p.edit().putLong("lessonDue", v).apply() }
    /** Spending limit for a month in hundredths, 0 for none. */
    var budget by mutableLongStateOf(0L); private set
    var sign by mutableStateOf("₹"); private set
    /** The workout running now. It carries on if the app is closed. */
    var workout by mutableStateOf<Workout?>(null); private set
    var apps by mutableStateOf(setOf<String>()); private set
    var battery by mutableStateOf<Int?>(null); private set
    var batteryAt by mutableLongStateOf(0L); private set
    var face by mutableStateOf(Face()); private set
    var provider by mutableStateOf(Provider.Gemini); private set
    private var models by mutableStateOf(mapOf<Provider, String>())
    private var keys by mutableStateOf(setOf<Provider>())
    var summariesOn by mutableStateOf(false); private set
    var toWrist by mutableStateOf(true); private set
    /** Messages go from FS1 X to the watch over Bluetooth, without Fastrack. */
    var direct by mutableStateOf(false); private set
    /** Wrist rules: show calls, and the words that always or never reach the watch. */
    var calls by mutableStateOf(false); private set
    var alwaysWords by mutableStateOf(""); private set
    var neverWords by mutableStateOf(""); private set
    /** Apps whose ongoing notification is shown on the wrist as short cards. */
    var live by mutableStateOf(setOf<String>()); private set
    /** AI answers also go to the watch. */
    var wristAnswers by mutableStateOf(false); private set
    /** The owner connected and did not disconnect, so FS1 X joins the watch again when it is opened. */
    var keepLink = false; private set
    /** Steps by day (yyyy-MM-dd), only as read from the watch. */
    var days by mutableStateOf(mapOf<String, Int>()); private set
    var goal by mutableIntStateOf(8000); private set
    /** Watch battery readings, oldest first. */
    var levels by mutableStateOf(listOf<Level>()); private set
    var morningOn by mutableStateOf(false); private set
    /** Times of day are minutes after midnight. */
    var morningAt by mutableIntStateOf(7 * 60 + 30); private set
    var quietOn by mutableStateOf(false); private set
    var quietFrom by mutableIntStateOf(22 * 60); private set
    var quietTo by mutableIntStateOf(7 * 60); private set
    private var seen by mutableStateOf(false)
    /** The welcome is only for a phone that has nothing of FS1 X on it yet. */
    val welcomed get() = seen || batteryAt > 0 || notes.isNotEmpty() || keys.isNotEmpty()
    var useNotes by mutableStateOf(false); private set
    var useCalendar by mutableStateOf(false); private set
    var useDay by mutableStateOf(false); private set
    var spoken by mutableStateOf(false); private set
    var city by mutableStateOf(""); private set
    var weather by mutableStateOf("" to ""); private set
    var weatherAt by mutableStateOf(0L); private set
    var place: Place? = null; private set
    /** The last whole forecast. Check [weatherNow] before showing it. */
    var sky by mutableStateOf<Sky?>(null); private set
    /** Empty when the last weather is too old to pass off as the weather now. */
    val weatherNow get() = if (Weather.fresh(weatherAt, System.currentTimeMillis())) weather else "" to ""
    var focusEnds by mutableLongStateOf(0L); private set
    /** True when FS1 X asks for the phone's screen lock. */
    var locked by mutableStateOf(false); private set
    /** Phone apps the owner put on the Home screen, by package name. They belong to this phone, so a backup leaves them out. */
    var pinned by mutableStateOf(listOf<String>()); private set
    /** Cards the owner took off the Home screen. */
    var hidden by mutableStateOf(setOf<String>()); private set
    /** The number puzzle: its 16 fields, the points now and the most points ever. */
    var board = listOf<Int>(); private set
    var boardScore = 0; private set
    var best by mutableIntStateOf(0); private set
    var focusFrom by mutableLongStateOf(0L); private set
    var focusSilenced by mutableStateOf(false); private set

    fun init(c: Context) {
        app = c.applicationContext; p = app.getSharedPreferences("store", Context.MODE_PRIVATE); read()
    }
    private fun read() {
        notes.fill("notes") { Note(it.getLong("id"), it.getString("text")) }
        reminders.fill("reminders") { Reminder(it.getInt("id"), it.getString("text"), it.getLong("at"), it.optBoolean("daily"), it.optJSONArray("days")?.let { a -> (0 until a.length()).map { i -> a.getInt(i).also { d -> require(d in 1..7) } }.toSet() }.orEmpty()) }
        habits.fill("habits") { Habit(it.getLong("id"), it.getString("name"), it.getInt("goal").coerceIn(1, 30), it.getLong("day"), it.getInt("count"), it.getInt("streak"), it.optJSONArray("done")?.let { a -> (0 until a.length()).map(a::getLong) }.orEmpty()) }
        workouts.fill("workouts", ::workout); workout = try { p.getString("workout", null)?.let { workout(JSONObject(it)) } } catch (e: Exception) { null }
        minis.fill("minis") { MiniApp.clean(it)!! }; zones.fill("zones") { it.getString("id") }
        tasks.fill("tasks") { Task(it.getLong("id"), it.getString("list"), it.getString("text"), it.optBoolean("done")) }
        events.fill("events") { Event(it.getLong("id"), it.getString("name"), it.getLong("day"), it.optBoolean("yearly")) }
        journal.fill("journal") { Entry(it.getLong("day"), it.getInt("mood").coerceIn(1, 5), it.optString("text")) }
        lessons.fill("lessons") { Lesson(it.getLong("id"), it.getString("name"), it.getInt("day").coerceIn(1, 7), it.getInt("from").coerceIn(0, 1439), it.getInt("to").coerceIn(0, 1439), it.optString("place")) }
        cards.fill("cards") { Card(it.getLong("id"), it.getString("deck"), it.getString("front"), it.getString("back"), it.optInt("box").coerceIn(0, Cards.GAPS.lastIndex), it.optLong("due")) }
        spends.fill("spends") { Spend(it.getLong("id"), it.getLong("day"), it.getLong("amount"), it.getString("kind"), it.optString("note")) }
        nudges.fill("nudges") { Nudge(it.getInt("id").also { n -> require(n in Nudges.IDS) }, it.getString("text"), it.getInt("every").coerceIn(5, 1439), it.getInt("from").coerceIn(0, 1439), it.getInt("to").coerceIn(0, 1439), it.optBoolean("on", true)) }
        people.fill("people") { Person(it.getLong("id"), it.getString("name"), it.getJSONArray("facts").let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { f -> f.getLong(0) to f.getString(1) } } }) }
        missions.fill("missions") { Mission(it.getLong("id"), it.getString("name"), it.getInt("minutes").coerceIn(1, 180), it.optBoolean("silence"), it.optString("sound")) }
        facts.fill("facts") { Fact(it.getLong("id"), it.getString("text")) }
        routines.fill("routines") { Routine(it.getInt("id").also { n -> require(n in Routines.IDS) }, it.getString("text"), it.getInt("minute").coerceIn(0, 1439), it.getJSONArray("days").let { a -> (0 until a.length()).map { i -> a.getInt(i).also { d -> require(d in 1..7) } }.toSet() }, it.optBoolean("on", true)) }
        points.fill("points") { j -> WatchPoint(j.getLong("at"), j.getJSONObject("replies").let { r -> r.keys().asSequence().associate { it.toInt() to r.getString(it) } }) }
        tips = tipsIn("tips"); settled = p.getStringSet("settled", emptySet())!!.toSet()
        lessonLead = p.getInt("lessonLead", 0); budget = p.getLong("budget", 0); sign = p.getString("sign", "₹")!!
        pinned = p.getString("pinned", "")!!.split('\n').filter { it.isNotEmpty() }
        focusDays = numbers("focusDays"); locked = p.getBoolean("locked", false); hidden = p.getStringSet("hidden", emptySet())!!.toSet()
        board = p.getString("board", "")!!.split(',').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 16 }.orEmpty(); boardScore = if (board.isEmpty()) 0 else p.getInt("boardScore", 0); best = p.getInt("best", 0)
        summaries.fill("summaries") { Summary(it.getString("app"), it.getString("who"), it.getString("text"), it.getLong("at")) }
        faces.fill("faces") { Face.clean(it) }
        apps = p.getStringSet("apps", emptySet())!!.toSet()
        faceProved = p.getBoolean("faceProved", false)
        battery = p.getInt("battery", -1).takeIf { it >= 0 }; batteryAt = p.getLong("batteryAt", 0)
        face = try { Face.clean(JSONObject(p.getString("face", "{}")!!)) } catch (e: Exception) { Face() }
        goal = p.getInt("goal", 8000)
        levels = try { JSONArray(p.getString("levels", "[]")).let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { Level(it.getLong(0), it.getInt(1)) } } } } catch (e: Exception) { emptyList() }
        morningOn = p.getBoolean("morningOn", false); morningAt = p.getInt("morningAt", 7 * 60 + 30); seen = p.getBoolean("seen", false)
        quietOn = p.getBoolean("quietOn", false); quietFrom = p.getInt("quietFrom", 22 * 60); quietTo = p.getInt("quietTo", 7 * 60)
        days = numbers("days")
        provider = Provider.entries.firstOrNull { it.name == p.getString("provider", "") } ?: Provider.Gemini
        models = Provider.entries.associateWith { p.getString("model_" + it.name, "")!! }
        keys = Provider.entries.filter { Vault.has(app, it) }.toSet()
        summariesOn = p.getBoolean("summariesOn", false); toWrist = p.getBoolean("toWrist", true); direct = p.getBoolean("direct", false); keepLink = p.getBoolean("keepLink", false)
        live = p.getStringSet("live", emptySet())!!.toSet(); wristAnswers = p.getBoolean("wristAnswers", false)
        calls = p.getBoolean("calls", false); alwaysWords = p.getString("alwaysWords", "")!!; neverWords = p.getString("neverWords", "")!!
        useNotes = p.getBoolean("useNotes", false); useCalendar = p.getBoolean("useCalendar", false); useDay = p.getBoolean("useDay", false); spoken = p.getBoolean("spoken", false)
        city = p.getString("city", "")!!; weather = p.getString("temp", "")!! to p.getString("sky", "")!!; weatherAt = p.getLong("skyAt", 0)
        place = p.getString("place", "")!!.split("|").takeIf { it.size == 3 }?.let { l -> Place(l[2], l[0].toDoubleOrNull() ?: return@let null, l[1].toDoubleOrNull() ?: return@let null) }
        sky = place?.let { x -> try { Weather.read(p.getString("forecast", "")!!, x) } catch (e: Exception) { null } }
        focusEnds = p.getLong("focusEnds", 0); focusFrom = p.getLong("focusFrom", 0); focusSilenced = p.getBoolean("focusSilenced", false)
    }
    private fun numbers(key: String): Map<String, Int> = try { JSONObject(p.getString(key, "{}")!!).let { j -> j.keys().asSequence().associateWith { j.getInt(it) } } } catch (e: Exception) { emptyMap() }
    private fun <T> MutableList<T>.fill(key: String, make: (JSONObject) -> T) {
        clear()
        try { val a = JSONArray(p.getString(key, "[]")); for (i in 0 until a.length()) add(make(a.getJSONObject(i))) } catch (e: Exception) { }
    }
    private fun put(key: String, items: List<JSONObject>) = p.edit().putString(key, JSONArray(items).toString()).apply()

    fun model(x: Provider) = models[x].orEmpty()
    fun hasKey(x: Provider) = x in keys
    fun setKey(x: Provider, key: String) { Vault.save(app, x, key); keys = Provider.entries.filter { Vault.has(app, it) }.toSet() }
    fun setModel(x: Provider, m: String) { models = models + (x to m); p.edit().putString("model_" + x.name, m).apply() }
    fun pickProvider(x: Provider) { provider = x; p.edit().putString("provider", x.name).apply() }
    /** True once the watch has taken the test face, which unlocks sending designs. */
    var faceProved by mutableStateOf(false); private set
    fun proveFace() { faceProved = true; p.edit().putBoolean("faceProved", true).apply() }
    fun setBattery(pc: Int, at: Long) {
        // Said once, as the level passes 20%, and only on the phone, so it never gets in the way of talking to the watch.
        if (pc <= 20 && (battery ?: 0) > 20) Wrist.phone(app, "Watch battery low", "Your watch is at $pc%.", 4)
        battery = pc; batteryAt = at; p.edit().putInt("battery", pc).putLong("batteryAt", at).apply(); addLevel(Level(at, pc)); HomeWidget.refresh(app)
    }
    fun lock(on: Boolean) { locked = on; flag("locked", on) }
    fun pin(pkg: String) { pinned = if (pkg in pinned) pinned - pkg else pinned + pkg; p.edit().putString("pinned", pinned.joinToString("\n")).apply() }
    fun show(card: String, on: Boolean) { hidden = if (on) hidden - card else hidden + card; p.edit().putStringSet("hidden", hidden).apply() }
    fun keepBoard(b: List<Int>, score: Int) { board = b; boardScore = score; best = maxOf(best, score); p.edit().putString("board", b.joinToString(",")).putInt("boardScore", score).putInt("best", best).apply() }
    /** Keeps a reading when it changed or an hour has passed, for two weeks. */
    private fun addLevel(l: Level) {
        val last = levels.lastOrNull(); if (last != null && last.percent == l.percent && l.at - last.at < 3_600_000) return
        levels = (levels + l).filter { l.at - it.at < 14 * 86_400_000L }.takeLast(600)
        p.edit().putString("levels", JSONArray(levels.map { JSONArray(listOf(it.at, it.percent)) }).toString()).apply()
    }
    fun morning(on: Boolean, at: Int = morningAt) { morningOn = on; morningAt = at; p.edit().putBoolean("morningOn", on).putInt("morningAt", at).apply(); Morning.set(app) }
    fun quiet(on: Boolean, from: Int = quietFrom, to: Int = quietTo) { quietOn = on; quietFrom = from; quietTo = to; p.edit().putBoolean("quietOn", on).putInt("quietFrom", from).putInt("quietTo", to).apply() }
    /** True while messages should not reach the wrist. */
    fun hushed(): Boolean = quietOn && within(java.time.LocalTime.now().let { it.hour * 60 + it.minute }, quietFrom, quietTo)
    fun welcome() { seen = true; flag("seen", true) }
    fun aim(n: Int) { goal = n.coerceIn(1000, 50_000); p.edit().putInt("goal", goal).apply() }
    /** Keeps the highest reading of a day, for the last 90 days with one. */
    fun addDay(day: String, steps: Int) { days = (days + (day to maxOf(steps, days[day] ?: 0))).toSortedMap().entries.toList().takeLast(90).associate { it.key to it.value }; p.edit().putString("days", JSONObject(days).toString()).apply(); HomeWidget.refresh(app) }
    fun pickFace(f: Face) { face = f; p.edit().putString("face", f.json().toString()).apply() }
    fun saveFace(f: Face) { faces.removeAll { it.name == f.name }; faces.add(0, f); while (faces.size > 40) faces.removeAt(faces.lastIndex); put("faces", faces.map { it.json() }) }
    fun deleteFace(f: Face) { faces.removeAll { it.name == f.name }; put("faces", faces.map { it.json() }) }
    fun addNote(t: String) { if (t.isNotBlank()) { notes.add(0, Note(System.currentTimeMillis(), t.trim())); saveNotes() } }
    /** An emptied note is left as it was, so nothing is lost by accident. */
    fun setNote(n: Note, text: String) { val i = notes.indexOfFirst { it.id == n.id }; if (i >= 0 && text.isNotBlank()) { notes[i] = n.copy(text = text.trim()); saveNotes() } }
    fun removeNote(n: Note) { notes.remove(n); saveNotes() }
    private fun saveNotes() = put("notes", notes.map { JSONObject().put("id", it.id).put("text", it.text) })
    fun addReminder(t: String, at: Long, daily: Boolean = false, days: Set<Int> = emptySet()): Reminder {
        val r = Reminder((reminders.maxOfOrNull { it.id } ?: 99) + 1, t.trim(), at, daily, days).fit()
        reminders.add(r); reminders.sortBy { it.at }; saveReminders(); Alarms.set(app, r); return r
    }
    fun removeReminder(id: Int) { reminders.removeAll { it.id == id }; saveReminders(); Alarms.cancel(app, id) }
    /** Puts a daily reminder on its next day. */
    fun repeatReminder(r: Reminder) { val n = r.copy(at = r.next(System.currentTimeMillis())); reminders.removeAll { it.id == r.id }; reminders.add(n); reminders.sortBy { it.at }; saveReminders(); Alarms.set(app, n) }
    private fun saveReminders() = put("reminders", reminders.map { JSONObject().put("id", it.id).put("text", it.text).put("at", it.at).put("daily", it.daily).put("days", JSONArray(it.days.sorted())) })
    fun addSummary(s: Summary) { summaries.add(0, s); while (summaries.size > 60) summaries.removeAt(summaries.lastIndex); saveSummaries() }
    fun clearSummaries() { summaries.clear(); saveSummaries() }
    private fun saveSummaries() = put("summaries", summaries.map { JSONObject().put("app", it.app).put("who", it.who).put("text", it.text).put("at", it.at) })
    fun day(): Long = java.time.LocalDate.now().toEpochDay()
    fun addHabit(name: String, goal: Int) { habits.add(Habit(System.currentTimeMillis(), name.trim(), goal, day())); saveHabits() }
    fun count(h: Habit, by: Int) { val i = habits.indexOfFirst { it.id == h.id }; if (i < 0) return; habits[i] = habits[i].step(by, day()); saveHabits() }
    fun removeHabit(h: Habit) { habits.removeAll { it.id == h.id }; saveHabits() }
    private fun saveHabits() = put("habits", habits.map { JSONObject().put("id", it.id).put("name", it.name).put("goal", it.goal).put("day", it.day).put("count", it.count).put("streak", it.streak).put("done", JSONArray(it.done)) })
    private fun workout(j: JSONObject) = Workout(j.getString("kind"), j.getLong("since"), j.optInt("seconds"), if (j.has("steps")) j.getInt("steps") else null)
    private fun Workout.json() = JSONObject().put("kind", kind).put("since", since).put("seconds", seconds).also { if (steps != null) it.put("steps", steps) }
    fun train(w: Workout?) { workout = w; p.edit().putString("workout", w?.json()?.toString()).apply() }
    fun saveWorkout(w: Workout) { workouts.add(0, w); while (workouts.size > 100) workouts.removeAt(workouts.lastIndex); put("workouts", workouts.map { it.json() }); train(null) }
    fun removeWorkout(w: Workout) { workouts.remove(w); put("workouts", workouts.map { it.json() }) }
    fun addMini(m: MiniApp): MiniApp { val n = m.copy(id = System.currentTimeMillis()); minis.add(0, n); saveMinis(); return n }
    fun setMini(m: MiniApp) { val i = minis.indexOfFirst { it.id == m.id }; if (i >= 0) { minis[i] = m; saveMinis() } }
    fun removeMini(m: MiniApp) { minis.removeAll { it.id == m.id }; saveMinis() }
    private fun saveMinis() = put("minis", minis.map { it.json() })
    /** Ids come from the clock, but never twice the same, so two things added at once stay apart. */
    private fun fresh(used: List<Long>) = maxOf(System.currentTimeMillis(), (used.maxOrNull() ?: 0) + 1)
    fun addTask(list: String, text: String) { if (text.isNotBlank()) { tasks.add(Task(fresh(tasks.map { it.id }), list, text.trim().take(200))); saveTasks() } }
    fun tick(t: Task) { val i = tasks.indexOfFirst { it.id == t.id }; if (i >= 0) { tasks[i] = tasks[i].copy(done = !tasks[i].done); saveTasks() } }
    fun removeTasks(which: (Task) -> Boolean) { tasks.removeAll(which); saveTasks() }
    private fun saveTasks() = put("tasks", tasks.map { JSONObject().put("id", it.id).put("list", it.list).put("text", it.text).put("done", it.done) })
    fun addEvent(name: String, day: Long, yearly: Boolean) { events.add(Event(fresh(events.map { it.id }), name.trim().take(40), day, yearly)); saveEvents() }
    fun removeEvent(e: Event) { events.removeAll { it.id == e.id }; saveEvents() }
    private fun saveEvents() = put("events", events.map { JSONObject().put("id", it.id).put("name", it.name).put("day", it.day).put("yearly", it.yearly) })
    fun write(e: Entry) { journal.removeAll { it.day == e.day }; journal.add(e); journal.sortByDescending { it.day }; saveJournal() }
    fun removeEntry(e: Entry) { journal.removeAll { it.day == e.day }; saveJournal() }
    private fun saveJournal() = put("journal", journal.map { JSONObject().put("day", it.day).put("mood", it.mood).put("text", it.text) })
    fun addLessons(name: String, place: String, on: List<Int>, from: Int, to: Int) { on.distinct().forEach { d -> lessons.add(Lesson(fresh(lessons.map { it.id }), name.trim(), d, from, to, place.trim())) }; saveLessons() }
    fun removeLesson(l: Lesson) { lessons.removeAll { it.id == l.id }; saveLessons() }
    fun warnLessons(minutes: Int) { lessonLead = minutes; p.edit().putInt("lessonLead", minutes).apply(); Lessons.set(app) }
    private fun saveLessons() { put("lessons", lessons.map { JSONObject().put("id", it.id).put("name", it.name).put("day", it.day).put("from", it.from).put("to", it.to).put("place", it.place) }); Lessons.set(app) }
    fun addCards(deck: String, l: List<Pair<String, String>>) { var id = fresh(cards.map { it.id }); cards.addAll(l.map { (q, a) -> Card(id++, deck, q, a) }); saveCards() }
    fun setCard(x: Card) { val i = cards.indexOfFirst { it.id == x.id }; if (i >= 0) { cards[i] = x; saveCards() } }
    fun removeCards(which: (Card) -> Boolean) { cards.removeAll(which); saveCards() }
    private fun saveCards() = put("cards", cards.map { JSONObject().put("id", it.id).put("deck", it.deck).put("front", it.front).put("back", it.back).put("box", it.box).put("due", it.due) })
    fun spend(amount: Long, kind: String, note: String) { spends.add(Spend(fresh(spends.map { it.id }), day(), amount, kind, note.trim())); saveSpends() }
    fun removeSpend(s: Spend) { spends.removeAll { it.id == s.id }; saveSpends() }
    private fun saveSpends() = put("spends", spends.map { JSONObject().put("id", it.id).put("day", it.day).put("amount", it.amount).put("kind", it.kind).put("note", it.note) })
    fun limit(n: Long) { budget = n; p.edit().putLong("budget", n).apply() }
    fun currency(s: String) { sign = s; p.edit().putString("sign", s).apply() }
    fun addNudge(text: String, every: Int, from: Int, to: Int) { val id = Nudges.IDS.firstOrNull { i -> nudges.none { it.id == i } } ?: return; val n = Nudge(id, text.trim(), every, from, to); nudges.add(n); saveNudges(); Nudges.set(app, n) }
    fun setNudge(n: Nudge) { val i = nudges.indexOfFirst { it.id == n.id }; if (i >= 0) { nudges[i] = n; saveNudges(); Nudges.set(app, n) } }
    fun removeNudge(n: Nudge) { nudges.removeAll { it.id == n.id }; saveNudges(); Alarms.cancel(app, n.id) }
    private fun saveNudges() = put("nudges", nudges.map { JSONObject().put("id", it.id).put("text", it.text).put("every", it.every).put("from", it.from).put("to", it.to).put("on", it.on) })
    fun addPerson(name: String): Long { val id = fresh(people.map { it.id }); people.add(Person(id, name.trim())); savePeople(); return id }
    fun setPerson(x: Person) { val i = people.indexOfFirst { it.id == x.id }; if (i >= 0) { people[i] = x; savePeople() } }
    fun removePerson(x: Person) { people.removeAll { it.id == x.id }; savePeople() }
    private fun savePeople() = put("people", people.map { x -> JSONObject().put("id", x.id).put("name", x.name).put("facts", JSONArray(x.facts.map { JSONArray(listOf(it.first, it.second)) })) })
    fun addMission(name: String, minutes: Int, silence: Boolean, sound: String) { missions.add(Mission(fresh(missions.map { it.id }), name.trim(), minutes, silence, sound)); saveMissions() }
    fun removeMission(m: Mission) { missions.removeAll { it.id == m.id }; saveMissions() }
    private fun saveMissions() = put("missions", missions.map { JSONObject().put("id", it.id).put("name", it.name).put("minutes", it.minutes).put("silence", it.silence).put("sound", it.sound) })
    fun learn(text: String) { if (text.isNotBlank() && facts.none { it.text.equals(text.trim(), true) }) { facts.add(Fact(fresh(facts.map { it.id }), text.trim().take(200))); while (facts.size > 60) facts.removeAt(0); saveFacts() } }
    fun forget(f: Fact) { facts.removeAll { it.id == f.id }; saveFacts() }
    private fun saveFacts() = put("facts", facts.map { JSONObject().put("id", it.id).put("text", it.text) })
    fun addRoutine(text: String, minute: Int, days: Set<Int>) { val id = Routines.IDS.firstOrNull { i -> routines.none { it.id == i } } ?: return; val r = Routine(id, text.trim(), minute, days); routines.add(r); saveRoutines(); Routines.set(app, r) }
    fun setRoutine(r: Routine) { val i = routines.indexOfFirst { it.id == r.id }; if (i >= 0) { routines[i] = r; saveRoutines(); Routines.set(app, r) } }
    fun removeRoutine(r: Routine) { routines.removeAll { it.id == r.id }; saveRoutines(); Alarms.cancel(app, r.id) }
    private fun saveRoutines() = put("routines", routines.map { JSONObject().put("id", it.id).put("text", it.text).put("minute", it.minute).put("days", JSONArray(it.days.sorted())).put("on", it.on) })
    /** Keeps the first copy for good, and the newest five. The same settings again are not kept twice. */
    fun addPoint(w: WatchPoint) { if (points.lastOrNull()?.replies == w.replies) return; points.add(w); while (points.size > 6) points.removeAt(1); put("points", points.map { x -> JSONObject().put("at", x.at).put("replies", JSONObject(x.replies.mapKeys { it.key.toString() })) }) }
    fun tip(t: Tip, on: Boolean) { tips = if (on) tips + t else tips - t; p.edit().putStringSet("tips", tips.map { it.name }.toSet()).apply(); Coach.set(app) }
    /** When the coach looks next, and at what. */
    var coachDue: Long get() = p.getLong("coachDue", 0); set(v) { p.edit().putLong("coachDue", v).apply() }
    var coachWhat: Set<Tip> get() = tipsIn("coachWhat"); set(v) { p.edit().putStringSet("coachWhat", v.map { it.name }.toSet()).apply() }
    /** The day rain was last announced. */
    var rainTold: Long get() = p.getLong("rainTold", 0); set(v) { p.edit().putLong("rainTold", v).apply() }
    private fun tipsIn(key: String) = p.getStringSet(key, emptySet())!!.mapNotNull { n -> Tip.entries.firstOrNull { it.name == n } }.toSet()
    fun settle(key: String) { settled = settled + key; p.edit().putStringSet("settled", settled).apply() }
    fun zone(id: String) { if (!zones.remove(id)) zones.add(id); put("zones", zones.map { JSONObject().put("id", it) }) }
    fun toggleApp(pkg: String) { apps = if (pkg in apps) apps - pkg else apps + pkg; p.edit().putStringSet("apps", apps).apply() }
    private fun flag(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()
    fun summaries(v: Boolean) { summariesOn = v; flag("summariesOn", v) }
    fun wrist(v: Boolean) { toWrist = v; flag("toWrist", v) }
    fun keepLink(v: Boolean) { keepLink = v; flag("keepLink", v) }
    fun live(pkg: String) { live = if (pkg in live) live - pkg else live + pkg; p.edit().putStringSet("live", live).apply() }
    fun wristAnswers(v: Boolean) { wristAnswers = v; flag("wristAnswers", v) }
    fun calls(v: Boolean) { calls = v; flag("calls", v) }
    fun always(s: String) { alwaysWords = s.take(400); p.edit().putString("alwaysWords", alwaysWords).apply() }
    fun never(s: String) { neverWords = s.take(400); p.edit().putString("neverWords", neverWords).apply() }
    fun direct(v: Boolean) { direct = v; flag("direct", v) }
    fun notesInChat(v: Boolean) { useNotes = v; flag("useNotes", v) }
    fun calendarInChat(v: Boolean) { useCalendar = v; flag("useCalendar", v); Coach.set(app) }
    fun dayInChat(v: Boolean) { useDay = v; flag("useDay", v) }
    fun speakReplies(v: Boolean) { spoken = v; flag("spoken", v) }
    fun setWeather(c: String, w: Sky) {
        city = c; weather = w.temp to w.words; weatherAt = System.currentTimeMillis(); place = w.place; sky = w
        p.edit().putString("city", c).putString("temp", w.temp).putString("sky", w.words).putLong("skyAt", weatherAt).putString("place", "${w.place.lat}|${w.place.lon}|${w.place.name}").putString("forecast", w.raw).apply()
    }
    /** Starting keeps the time it began. Ending, with 0, adds the minutes that were really spent to today. */
    fun focus(ends: Long, silenced: Boolean) {
        val now = System.currentTimeMillis()
        if (ends == 0L && focusEnds > 0 && focusFrom > 0) { val done = ((minOf(now, focusEnds) - focusFrom) / 60_000).toInt(); if (done > 0) { val d = local(focusFrom).toLocalDate().toString(); focusDays = (focusDays + (d to (focusDays[d] ?: 0) + done)).toSortedMap().entries.toList().takeLast(120).associate { it.key to it.value }; p.edit().putString("focusDays", JSONObject(focusDays).toString()).apply() } }
        focusFrom = if (ends > 0) now else 0; focusEnds = ends; focusSilenced = silenced
        p.edit().putLong("focusFrom", focusFrom).putLong("focusEnds", ends).putBoolean("focusSilenced", silenced).apply()
    }
    private val LISTS = listOf("notes", "reminders", "faces", "habits", "workouts", "zones", "minis", "tasks", "events", "journal", "lessons", "cards", "spends", "nudges", "people", "missions", "points", "facts", "routines"); private val OLDER = listOf("minis", "tasks", "events", "journal", "lessons", "cards", "spends", "nudges", "people", "missions", "points", "facts", "routines"); private val OBJECTS = listOf("days", "face", "focusDays")
    /** Everything worth moving to another phone. Message summaries and AI keys are left out on purpose. */
    fun backup(): String = JSONObject().put("fs1x", 1).put("goal", goal).put("budget", budget).put("sign", sign).put("lessonLead", lessonLead).also { j ->
        LISTS.forEach { k -> j.put(k, JSONArray(p.getString(k, "[]"))) }; OBJECTS.forEach { k -> j.put(k, JSONObject(p.getString(k, "{}")!!)) }
    }.toString()
    /** Replaces what is here with a backup. If any part of it can't be read, everything stays as it was. */
    fun restore(text: String): Boolean {
        val j = try { JSONObject(text) } catch (e: Exception) { return false }
        if (j.optInt("fs1x") != 1) return false
        val lists = LISTS.associateWith { j.optJSONArray(it) ?: if (it in OLDER) JSONArray() else return false }; val objects = OBJECTS.associateWith { j.optJSONObject(it) ?: if (it == "focusDays") JSONObject() else return false }
        val old = backup(); val before = reminders.map { it.id } + nudges.map { it.id } + routines.map { it.id }
        fun write(l: Map<String, JSONArray>, o: Map<String, JSONObject>, g: Int) { p.edit().apply { l.forEach { (k, v) -> putString(k, v.toString()) }; o.forEach { (k, v) -> putString(k, v.toString()) }; putInt("goal", g.coerceIn(1000, 50_000)) }.apply(); read() }
        write(lists, objects, j.optInt("goal", 8000))
        val whole = listOf(notes, reminders, faces, habits, workouts, zones, minis, tasks, events, journal, lessons, cards, spends, nudges, people, missions, points, facts, routines).zip(LISTS).all { (now, k) -> now.size == lists.getValue(k).length() } && days.size == objects.getValue("days").length() && nudges.map { it.id }.distinct().size == nudges.size && routines.map { it.id }.distinct().size == routines.size
        if (!whole) { val o = JSONObject(old); write(LISTS.associateWith(o::getJSONArray), OBJECTS.associateWith(o::getJSONObject), o.getInt("goal")); return false }
        before.forEach { Alarms.cancel(app, it) }
        limit(j.optLong("budget").coerceAtLeast(0)); currency(j.optString("sign", "₹").take(3)); warnLessons(j.optInt("lessonLead").coerceIn(0, 60)); nudges.forEach { Nudges.set(app, it) }; routines.forEach { Routines.set(app, it) }
        // A reminder whose time has passed is not rung late: a daily one moves on, the rest go.
        val now = System.currentTimeMillis(); val next = reminders.mapNotNull { if (it.at > now) it else if (it.daily) it.copy(at = it.next(now)) else null }.sortedBy { it.at }
        reminders.clear(); reminders.addAll(next); saveReminders(); next.forEach { Alarms.set(app, it) }; HomeWidget.refresh(app); return true
    }
    fun wipe() {
        (reminders.map { it.id } + nudges.map { it.id } + routines.map { it.id }).forEach { Alarms.cancel(app, it) }; Alarms.cancel(app, Alarms.WAY_OUT_ID); Focus.stop(app)
        p.edit().clear().apply(); Vault.clear(app); FaceArt.tidyPhotos(emptySet()); Chat.messages.clear(); read(); Morning.set(app); Lessons.set(app); Coach.set(app); HomeWidget.refresh(app)
    }
}
