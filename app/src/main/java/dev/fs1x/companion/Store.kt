package dev.fs1x.companion

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject

data class Note(val id: Long, val text: String)
data class Reminder(val id: Int, val text: String, val at: Long)
data class Summary(val app: String, val who: String, val text: String, val at: Long)

/** Everything FS1 X remembers. It stays on this phone and is left out of backups. */
object Store {
    private lateinit var p: SharedPreferences
    private lateinit var app: Context

    val notes = mutableStateListOf<Note>()
    val reminders = mutableStateListOf<Reminder>()
    val summaries = mutableStateListOf<Summary>()
    val faces = mutableStateListOf<Face>()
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
    /** Steps by day (yyyy-MM-dd), only as read from the watch. */
    var days by mutableStateOf(mapOf<String, Int>()); private set
    var goal by mutableIntStateOf(8000); private set
    /** The design used for the moving phone wallpaper. */
    var wall by mutableStateOf(Face()); private set
    var useNotes by mutableStateOf(false); private set
    var useCalendar by mutableStateOf(false); private set
    var spoken by mutableStateOf(false); private set
    var city by mutableStateOf(""); private set
    var weather by mutableStateOf("" to ""); private set
    var focusEnds by mutableLongStateOf(0L); private set
    var focusSilenced by mutableStateOf(false); private set

    fun init(c: Context) {
        app = c.applicationContext; p = app.getSharedPreferences("store", Context.MODE_PRIVATE); read()
    }
    private fun read() {
        notes.fill("notes") { Note(it.getLong("id"), it.getString("text")) }
        reminders.fill("reminders") { Reminder(it.getInt("id"), it.getString("text"), it.getLong("at")) }
        summaries.fill("summaries") { Summary(it.getString("app"), it.getString("who"), it.getString("text"), it.getLong("at")) }
        faces.fill("faces") { Face.clean(it) }
        apps = p.getStringSet("apps", emptySet())!!.toSet()
        faceProved = p.getBoolean("faceProved", false)
        battery = p.getInt("battery", -1).takeIf { it >= 0 }; batteryAt = p.getLong("batteryAt", 0)
        face = try { Face.clean(JSONObject(p.getString("face", "{}")!!)) } catch (e: Exception) { Face() }
        wall = try { Face.clean(JSONObject(p.getString("wall", "{}")!!)) } catch (e: Exception) { Face() }
        goal = p.getInt("goal", 8000)
        days = try { JSONObject(p.getString("days", "{}")!!).let { j -> j.keys().asSequence().associateWith { j.getInt(it) } } } catch (e: Exception) { emptyMap() }
        provider = Provider.entries.firstOrNull { it.name == p.getString("provider", "") } ?: Provider.Gemini
        models = Provider.entries.associateWith { p.getString("model_" + it.name, "")!! }
        keys = Provider.entries.filter { Vault.has(app, it) }.toSet()
        summariesOn = p.getBoolean("summariesOn", false); toWrist = p.getBoolean("toWrist", true); direct = p.getBoolean("direct", false)
        useNotes = p.getBoolean("useNotes", false); useCalendar = p.getBoolean("useCalendar", false); spoken = p.getBoolean("spoken", false)
        city = p.getString("city", "")!!; weather = p.getString("temp", "")!! to p.getString("sky", "")!!
        focusEnds = p.getLong("focusEnds", 0); focusSilenced = p.getBoolean("focusSilenced", false)
    }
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
    fun setBattery(pc: Int, at: Long) { battery = pc; batteryAt = at; p.edit().putInt("battery", pc).putLong("batteryAt", at).apply() }
    fun aim(n: Int) { goal = n.coerceIn(1000, 50_000); p.edit().putInt("goal", goal).apply() }
    fun pickWall(f: Face) { wall = f; p.edit().putString("wall", f.json().toString()).apply() }
    /** Keeps the highest reading of a day, for the last 90 days with one. */
    fun addDay(day: String, steps: Int) { days = (days + (day to maxOf(steps, days[day] ?: 0))).toSortedMap().entries.toList().takeLast(90).associate { it.key to it.value }; p.edit().putString("days", JSONObject(days).toString()).apply() }
    fun pickFace(f: Face) { face = f; p.edit().putString("face", f.json().toString()).apply() }
    fun saveFace(f: Face) { faces.removeAll { it.name == f.name }; faces.add(0, f); while (faces.size > 40) faces.removeAt(faces.lastIndex); put("faces", faces.map { it.json() }) }
    fun deleteFace(f: Face) { faces.removeAll { it.name == f.name }; put("faces", faces.map { it.json() }) }
    fun addNote(t: String) { if (t.isNotBlank()) { notes.add(0, Note(System.currentTimeMillis(), t.trim())); saveNotes() } }
    fun removeNote(n: Note) { notes.remove(n); saveNotes() }
    private fun saveNotes() = put("notes", notes.map { JSONObject().put("id", it.id).put("text", it.text) })
    fun addReminder(t: String, at: Long): Reminder {
        val r = Reminder((reminders.maxOfOrNull { it.id } ?: 99) + 1, t.trim(), at)
        reminders.add(r); reminders.sortBy { it.at }; saveReminders(); Alarms.set(app, r); return r
    }
    fun removeReminder(id: Int) { reminders.removeAll { it.id == id }; saveReminders(); Alarms.cancel(app, id) }
    private fun saveReminders() = put("reminders", reminders.map { JSONObject().put("id", it.id).put("text", it.text).put("at", it.at) })
    fun addSummary(s: Summary) { summaries.add(0, s); while (summaries.size > 60) summaries.removeAt(summaries.lastIndex); saveSummaries() }
    fun clearSummaries() { summaries.clear(); saveSummaries() }
    private fun saveSummaries() = put("summaries", summaries.map { JSONObject().put("app", it.app).put("who", it.who).put("text", it.text).put("at", it.at) })
    fun toggleApp(pkg: String) { apps = if (pkg in apps) apps - pkg else apps + pkg; p.edit().putStringSet("apps", apps).apply() }
    private fun flag(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()
    fun summaries(v: Boolean) { summariesOn = v; flag("summariesOn", v) }
    fun wrist(v: Boolean) { toWrist = v; flag("toWrist", v) }
    fun direct(v: Boolean) { direct = v; flag("direct", v) }
    fun notesInChat(v: Boolean) { useNotes = v; flag("useNotes", v) }
    fun calendarInChat(v: Boolean) { useCalendar = v; flag("useCalendar", v) }
    fun speakReplies(v: Boolean) { spoken = v; flag("spoken", v) }
    fun setWeather(c: String, w: Pair<String, String>) { city = c; weather = w; p.edit().putString("city", c).putString("temp", w.first).putString("sky", w.second).apply() }
    fun focus(ends: Long, silenced: Boolean) { focusEnds = ends; focusSilenced = silenced; p.edit().putLong("focusEnds", ends).putBoolean("focusSilenced", silenced).apply() }
    fun wipe() {
        reminders.toList().forEach { Alarms.cancel(app, it.id) }; Focus.stop(app)
        p.edit().clear().apply(); Vault.clear(app); Chat.messages.clear(); read()
    }
}
