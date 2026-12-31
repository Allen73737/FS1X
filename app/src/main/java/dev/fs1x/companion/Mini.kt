package dev.fs1x.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** One part of a small app. Only these five kinds exist, so an app made by AI can never do anything else. */
data class Block(val kind: String, val label: String = "", val goal: Int = 0, val step: Int = 1, val unit: String = "", val min: Int = 5, val items: List<String> = emptyList(), val count: Int = 0, val ticked: Set<Int> = emptySet()) {
    fun json(): JSONObject = JSONObject().put("t", kind).put("label", label).put("goal", goal).put("step", step).put("unit", unit).put("min", min).put("items", JSONArray(items)).put("v", count).put("on", JSONArray(ticked.toList()))
}
data class MiniApp(val id: Long, val name: String, val blocks: List<Block>) {
    fun json(): JSONObject = JSONObject().put("id", id).put("name", name).put("blocks", JSONArray(blocks.map { it.json() }))
    fun with(i: Int, b: Block) = copy(blocks = blocks.mapIndexed { n, old -> if (n == i) b else old })
    fun fresh() = copy(blocks = blocks.map { it.copy(count = 0, ticked = emptySet()) })

    companion object {
        /** Every app from AI, a backup or storage passes through here. Null when nothing usable is left. */
        fun clean(j: JSONObject, id: Long = j.optLong("id")): MiniApp? {
            fun String.tidy(n: Int) = filter { it >= ' ' }.trim().take(n)
            val name = (j.opt("name") as? String).orEmpty().tidy(20).ifEmpty { return null }; val list = j.optJSONArray("blocks") ?: return null
            val blocks = (0 until minOf(list.length(), 5)).mapNotNull { list.optJSONObject(it) }.mapNotNull { b ->
                val label = (b.opt("label") as? String).orEmpty().tidy(80)
                val items = b.optJSONArray("items")?.let { a -> (0 until minOf(a.length(), 12)).mapNotNull { (a.opt(it) as? String)?.tidy(60)?.ifEmpty { null } } }.orEmpty()
                when (val t = b.optString("t")) {
                    "count" -> Block(t, label.ifEmpty { "Count" }, b.optInt("goal").coerceIn(0, 100_000), b.optInt("step", 1).coerceIn(1, 1000), (b.opt("unit") as? String).orEmpty().tidy(12), count = b.optInt("v").coerceIn(0, 1_000_000))
                    "check" -> if (items.isEmpty()) null else Block(t, label, items = items, ticked = b.optJSONArray("on")?.let { a -> (0 until a.length()).map { a.optInt(it, -1) }.filter { it in items.indices }.toSet() }.orEmpty())
                    "timer" -> Block(t, label.ifEmpty { "Timer" }, min = b.optInt("min", 5).coerceIn(1, 180))
                    "pick" -> if (items.size < 2) null else Block(t, label.ifEmpty { "Pick one" }, items = items)
                    "text" -> if (label.isEmpty()) null else Block(t, label)
                    else -> null
                }
            }
            return if (blocks.isEmpty()) null else MiniApp(id, name, blocks)
        }
        val READY: List<MiniApp> by lazy { listOf(
            MiniApp(0, "Packing", listOf(Block("check", "Before I leave", items = listOf("Keys", "Wallet", "Phone", "Watch charger", "Water")))),
            MiniApp(0, "Decide for me", listOf(Block("pick", "What should I do?", items = listOf("Go for a walk", "Call a friend", "Read ten pages", "Tidy one shelf", "Play a song", "Rest")))),
            MiniApp(0, "Study round", listOf(Block("timer", "Study", min = 25), Block("timer", "Break", min = 5), Block("count", "Rounds done", 4))),
            MiniApp(0, "Score", listOf(Block("count", "Us"), Block("count", "Them"))))
        }
        const val BRIEF = """You build small phone apps. Reply with ONE JSON object only, no other words:
{"name":"max 20 characters","blocks":[1 to 4 of {"t":"count","label":"","goal":0 or a number,"step":1,"unit":""}, {"t":"check","label":"","items":["short"]}, {"t":"timer","label":"","min":1-180}, {"t":"pick","label":"","items":["random choices"]}, {"t":"text","label":"a short line"}]}
Use only these block kinds. Choose the fewest blocks that do the job, with specific, useful words. Never build calorie, fasting, weight or medical dose targets."""
    }
}

@Composable fun MyAppsTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var open by rememberSaveable { mutableLongStateOf(0L) }; var ask by rememberSaveable { mutableStateOf("") }; var note by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    fun make(q: String) {
        if (q.isBlank() || busy) return
        if (!Ai.ready()) { note = "Add an AI key in Settings first. The ready-made apps below work without one."; return }
        busy = true; note = "Building…"
        scope.launch { note = try {
            val m = Ai.json(Ai.ask(c, MiniApp.BRIEF, listOf(Msg(true, q))))?.let { MiniApp.clean(it, 0) }
            if (m == null) "That didn’t come back as an app. Try describing it another way." else { open = Store.addMini(m.fresh()).id; ask = ""; "" }
        } catch (e: AiError) { e.message!! } finally { busy = false } }
    }
    val talk = rememberSpeech { make(it) }; val app = Store.minis.firstOrNull { it.id == open }
    if (app != null) { androidx.activity.compose.BackHandler { open = 0 }; MiniScreen(app) { open = 0 }; return }
    Page("My apps", "Describe a small app and AI builds it", back) {
        Input(ask, "An app that…", lines = 2) { ask = it }
        Wrap { Go(if (busy) "Building…" else "Build it", ask.isNotBlank() && !busy) { make(ask) }; Quiet("Say it", !busy) { talk() } }
        if (note.isNotEmpty()) Small(note, Cream)
        Store.minis.forEach { m -> Tile(onClick = { open = m.id }) { Text(m.name, style = MaterialTheme.typography.titleLarge); Small(m.blocks.filter { it.label.isNotEmpty() }.joinToString(", ") { it.label }) } }
        val left = MiniApp.READY.filter { r -> Store.minis.none { it.name == r.name } }
        if (left.isNotEmpty()) { Head("Ready made"); Wrap { left.forEach { r -> Quiet(r.name) { open = Store.addMini(r).id } } } }
    }
}

@Composable private fun MiniScreen(app: MiniApp, close: () -> Unit) {
    val c = LocalContext.current; var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (app.blocks.any { it.kind == "timer" }) LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }
    Page(app.name, action = { Round("back", "All my apps", close) }) {
        app.blocks.forEachIndexed { i, b ->
            fun set(n: Block) = Store.setMini(app.with(i, n))
            when (b.kind) {
                "text" -> Text(b.label, style = MaterialTheme.typography.titleLarge)
                "count" -> Tile {
                    Small(b.label)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f)) { Big("%,d".format(b.count) + if (b.unit.isEmpty()) "" else " ${b.unit}") }
                        Quiet("−${b.step}", b.count > 0) { set(b.copy(count = (b.count - b.step).coerceAtLeast(0))) }; Go("+${b.step}") { set(b.copy(count = (b.count + b.step).coerceAtMost(1_000_000))) }
                    }
                    if (b.goal > 0) { LinearProgressIndicator({ (b.count / b.goal.toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(10.dp).clip(CircleShape), color = Cream, trackColor = Field); Small(if (b.count >= b.goal) "Goal reached" else "Goal %,d".format(b.goal)) }
                }
                "check" -> Tile {
                    if (b.label.isNotEmpty()) Head(b.label)
                    b.items.forEachIndexed { n, t -> val on = n in b.ticked
                        Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox) { set(b.copy(ticked = if (on) b.ticked - n else b.ticked + n)) }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(30.dp).clip(CircleShape).background(if (on) Cream else Field), Alignment.Center) { if (on) Glyph("spark", size = 18.dp, tint = Deep) }
                            Text(t, Modifier.padding(start = 14.dp), color = if (on) Soft else androidx.compose.ui.graphics.Color.White, textDecoration = if (on) TextDecoration.LineThrough else null)
                        }
                    }
                    Small("${b.ticked.size} of ${b.items.size} done")
                }
                "timer" -> { val text = "${app.name}: ${b.label}"; val run = Store.reminders.firstOrNull { it.text == text }; Tile {
                    Small(b.label); val left = if (run == null) b.min * 60L else ((run.at - now) / 1000).coerceAtLeast(0); Big("%d:%02d".format(left / 60, left % 60))
                    if (run == null) Go("Start") { if (!Wrist.allowed(c)) c.toast("Allow notifications in Settings, or the timer can’t tell you it’s done"); Store.addReminder(text, System.currentTimeMillis() + b.min * 60_000L) } else Quiet("Cancel") { Store.removeReminder(run.id) }
                } }
                "pick" -> { var got by rememberSaveable(app.id, i) { mutableStateOf("") }; Tile { Small(b.label); Text(got.ifEmpty { "Ready when you are" }, style = MaterialTheme.typography.headlineMedium); Go(if (got.isEmpty()) "Choose" else "Again") { got = b.items.filter { it != got }.random() } } }
            }
        }
        Wrap { if (app.blocks.any { it.count > 0 || it.ticked.isNotEmpty() }) Quiet("Start over") { Store.setMini(app.fresh()) }; Quiet("Delete app") { close(); Store.removeMini(app) } }
    }
}
