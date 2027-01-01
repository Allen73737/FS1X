package dev.fs1x.companion

import android.content.Context
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

fun millis(t: LocalDateTime): Long = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
fun local(at: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault())
fun dayName(day: Int, style: TextStyle = TextStyle.SHORT): String = DayOfWeek.of(day).getDisplayName(style, Locale.getDefault())

/* Timetable */
/** A class that comes round every week. [day] is 1 for Monday, times are minutes after midnight. */
data class Lesson(val id: Long, val name: String, val day: Int, val from: Int, val to: Int, val place: String = "")
object Lessons {
    /** Every start in the coming week, soonest first. */
    fun starts(all: List<Lesson>, now: LocalDateTime): List<Pair<Lesson, LocalDateTime>> = (0L..7L).flatMap { n -> val d = now.toLocalDate().plusDays(n); all.filter { it.day == d.dayOfWeek.value }.map { it to d.atTime(it.from / 60, it.from % 60) } }.filter { it.second > now && it.second <= now.plusDays(7) }.sortedBy { it.second }
    /** The next class whose warning, [lead] minutes early, is still to come. */
    fun due(all: List<Lesson>, now: LocalDateTime, lead: Int) = starts(all, now.plusMinutes(lead.toLong())).firstOrNull()
    fun now(all: List<Lesson>, now: LocalDateTime) = all.firstOrNull { it.day == now.dayOfWeek.value && now.hour * 60 + now.minute in it.from until it.to }
    fun set(c: Context) {
        val lead = Store.lessonLead; val x = if (lead > 0) due(Store.lessons, LocalDateTime.now(), lead) else null
        Store.lessonDue = x?.let { millis(it.second) } ?: 0L
        if (x == null) Alarms.cancel(c, Alarms.LESSON_ID) else Alarms.at(c, Alarms.LESSON_ID, Store.lessonDue - lead * 60_000L)
    }
    fun ring(c: Context) {
        val due = Store.lessonDue; set(c)
        // A warning that comes long after the class began helps nobody.
        if (due == 0L || System.currentTimeMillis() > due + 5 * 60_000) return
        val t = local(due); val l = Store.lessons.filter { it.day == t.dayOfWeek.value && it.from == t.hour * 60 + t.minute }; if (l.isEmpty()) return
        Wrist.send(c, l.joinToString(" and ") { it.name }, "Starts at ${clock(due)}" + l.map { it.place }.filter { it.isNotEmpty() }.let { if (it.isEmpty()) "." else ", ${it.joinToString(" and ")}." }, Alarms.LESSON_ID)
    }
}
@Composable fun TimetableTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var now by remember { mutableStateOf(LocalDateTime.now()) }; LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(15_000) } }
    var day by rememberSaveable { mutableIntStateOf(LocalDateTime.now().dayOfWeek.value) }; var adding by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }; var place by rememberSaveable { mutableStateOf("") }; var from by rememberSaveable { mutableIntStateOf(9 * 60) }; var to by rememberSaveable { mutableIntStateOf(10 * 60) }; var on by rememberSaveable { mutableStateOf(listOf<Int>()) }
    val running = Lessons.now(Store.lessons, now); val next = Lessons.starts(Store.lessons, now).firstOrNull()
    Page("Timetable", if (running != null) "Now: ${running.name}" else next?.let { (l, t) -> "Next: ${l.name}, ${if (t.toLocalDate() == now.toLocalDate()) "today" else dayName(l.day, TextStyle.FULL)} at ${minuteText(l.from)}" } ?: "Your week of classes", back) {
        Wrap { (1..7).forEach { d -> Choice(dayName(d), d == day) { day = d } } }
        val mine = Store.lessons.filter { it.day == day }.sortedBy { it.from }
        if (mine.isEmpty()) Small("Nothing on ${dayName(day, TextStyle.FULL)}.")
        mine.forEach { l -> key(l.id) { val live = l == running; Tile { Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(l.name, style = MaterialTheme.typography.titleLarge, color = if (live) Cream else androidx.compose.ui.graphics.Color.White); Small("${minuteText(l.from)} to ${minuteText(l.to)}" + if (l.place.isEmpty()) "" else ", ${l.place}")
                if (live) Small("${l.to - now.hour * 60 - now.minute} min left", Cream)
            }
            IconButton({ Store.removeLesson(l) }) { Glyph("bin", "Delete ${l.name}") }
        } } } }
        if (!adding) Go("Add a class") { on = listOf(day); adding = true } else Tile {
            Head("New class"); Input(name, "Name") { name = it.take(30) }; Input(place, "Room, if you like") { place = it.take(30) }
            Wrap { (1..7).forEach { d -> Choice(dayName(d), d in on) { on = if (d in on) on - d else on + d } } }
            Wrap { Quiet("From ${minuteText(from)}") { c.pickTime(from) { val long = to - from; from = it; to = (it + long.coerceAtLeast(5)).coerceAtMost(1439) } }; Quiet("Until ${minuteText(to)}") { c.pickTime(to) { to = it } } }
            if (to <= from) Small("It has to end after it starts.", Cream)
            Wrap { Go("Save", name.isNotBlank() && on.isNotEmpty() && to > from) { Store.addLessons(name, place, on, from, to); name = ""; val long = to - from; from = to.coerceAtMost(1439 - 5); to = (from + long).coerceAtMost(1439); adding = false }; Quiet("Cancel") { adding = false } }
        }
        Tile {
            Head("Tell me before each class"); Wrap { listOf(0, 5, 10, 15, 30).forEach { m -> Choice(if (m == 0) "Off" else "$m min", Store.lessonLead == m) { if (m > 0 && !Wrist.allowed(c) && !Store.direct) c.toast("Allow notifications for FS1 X first, in Settings"); Store.warnLessons(m) } } }
            Small("Your classes are also part of the morning summary.")
        }
    }
}

/* Flashcards */
/** One card. Knowing it moves it up a [box], and higher boxes wait longer before the card comes back. [due] is a day counted from 1970. */
data class Card(val id: Long, val deck: String, val front: String, val back: String, val box: Int = 0, val due: Long = 0) {
    fun answer(knew: Boolean, today: Long): Card { val b = if (knew) (box + 1).coerceAtMost(Cards.GAPS.lastIndex) else 0; return copy(box = b, due = today + Cards.GAPS[b]) }
}
object Cards {
    val GAPS = listOf(0, 1, 3, 7, 16, 35)
    /** One of the cards known least well, those that are due first. */
    fun ask(all: List<Card>, today: Long): Card? = (all.filter { it.due <= today }.ifEmpty { all }).let { l -> l.filter { it.box == l.minOf { c -> c.box } }.randomOrNull() }
    /** One card a line, "question = answer". Lines without both sides are left out. */
    fun lines(text: String): List<Pair<String, String>> = text.lines().mapNotNull { l -> val i = l.indexOf('='); if (i < 0) null else clean(l.substring(0, i), l.substring(i + 1)) }
    fun read(j: JSONObject?): List<Pair<String, String>> { val a = j?.optJSONArray("cards") ?: return emptyList(); return (0 until minOf(a.length(), 40)).mapNotNull { i -> a.optJSONObject(i)?.let { clean(it.optString("q"), it.optString("a")) } } }
    private fun clean(q: String, a: String) = if (q.isBlank() || a.isBlank()) null else q.trim().take(300) to a.trim().take(500)
}
@Composable fun CardsTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val today = Store.day(); var deck by rememberSaveable { mutableStateOf("") }; val queue = remember { mutableStateListOf<Long>() }; var known by remember { mutableIntStateOf(0) }; var size by remember { mutableIntStateOf(0) }; var asked by remember { mutableIntStateOf(0) }
    val card = queue.firstOrNull()?.let { id -> Store.cards.firstOrNull { it.id == id } }
    androidx.activity.compose.BackHandler(queue.isNotEmpty() || deck.isNotEmpty()) { if (queue.isNotEmpty()) queue.clear() else deck = "" }
    if (card != null) {
        // Fresh for every card, so the next one never starts out showing its answer.
        var open by remember(asked) { mutableStateOf(false) }; val spin = remember(asked) { Animatable(0f) }; val turn = spin.value; LaunchedEffect(asked, open) { spin.animateTo(if (open) 180f else 0f, spring(.7f, 140f)) }
        Page(card.deck, "$known of $size known", { Round("close", "End review") { queue.clear() } }) {
            Box(Modifier.fillMaxWidth().height(380.dp).graphicsLayer { rotationY = turn; cameraDistance = 14 * density }.press(RoundedCornerShape(38.dp), Panel) { open = !open }, Alignment.Center) {
                val far = turn > 90
                Column(Modifier.graphicsLayer { if (far) rotationY = 180f }.padding(26.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) { Small(if (far) "Answer" else "Question"); Text(if (far) card.back else card.front, fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight(300), textAlign = TextAlign.Center) }
            }
            if (!open) Go("Show the answer") { open = true } else Wrap {
                Go("I knew it") { Store.setCard(card.answer(true, today)); known++; asked++; queue.removeAt(0) }
                Quiet("Not yet") { Store.setCard(card.answer(false, today)); asked++; queue.removeAt(0); queue.add(card.id) }
            }
            Small("Cards you know come back after ${Cards.GAPS.drop(1).joinToString(", ")} days. The others come round again now.")
        }
        return
    }
    fun review(l: List<Card>) { queue.clear(); queue.addAll(l.shuffled().sortedBy { it.box }.take(30).map { it.id }); size = queue.size; known = 0; asked++ }
    if (deck.isEmpty()) {
        var name by rememberSaveable { mutableStateOf("") }; val due = Store.cards.filter { it.due <= today }
        Page("Flashcards", if (due.isEmpty()) "Nothing due today" else if (due.size == 1) "1 card due" else "${due.size} cards due", back) {
            if (size > 0 && known == size) Tile { Head("Well done"); Small(if (size == 1) "You knew the card by the end." else "You knew all $size cards by the end.") }
            if (due.isNotEmpty()) Go("Review ${if (due.size > 30) "30 cards" else "everything due"}") { review(due) }
            Store.cards.groupBy { it.deck }.toSortedMap().forEach { (d, l) -> key(d) { Tile(onClick = { size = 0; deck = d }) { Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(d, style = MaterialTheme.typography.titleLarge); Small("${l.size} ${if (l.size == 1) "card" else "cards"}, ${l.count { it.due <= today }} due") }; Ring(l.sumOf { it.box } / (l.size * 5f), Modifier.size(58.dp), 6.dp) { Glyph("spark", null, 20.dp, Cream) }
            } } } }
            Tile { Head(if (Store.cards.isEmpty()) "Start a deck" else "New deck"); Input(name, "Such as Biology or French words") { name = it.take(30) }; Go("Make deck", name.isNotBlank()) { size = 0; deck = name.trim(); name = "" } }
        }
    } else {
        var front by rememberSaveable { mutableStateOf("") }; var behind by rememberSaveable { mutableStateOf("") }; var many by rememberSaveable { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; val mine = Store.cards.filter { it.deck == deck }; val due = mine.filter { it.due <= today }
        Page(deck, "${mine.size} ${if (mine.size == 1) "card" else "cards"}", { Round("back", "All decks") { deck = "" } }) {
            if (size > 0 && known == size) Tile { Head("Well done"); Small(if (size == 1) "You knew the card by the end." else "You knew all $size cards by the end.") }
            if (mine.isNotEmpty()) Wrap { if (due.isNotEmpty()) Go("Review ${due.size} due") { review(due) }; Quiet("Practise all") { review(mine) } }
            Tile { Head("Add a card"); Input(front, "Question") { front = it.take(300) }; Input(behind, "Answer", lines = 2) { behind = it.take(500) }; Go("Add", front.isNotBlank() && behind.isNotBlank()) { Store.addCards(deck, listOf(front.trim() to behind.trim())); front = ""; behind = "" } }
            Tile {
                Head("Add many at once"); Input(many, "One a line: question = answer", lines = 4) { many = it.take(12_000) }; val found = Cards.lines(many)
                Wrap {
                    Go(if (found.isEmpty()) "Add cards" else "Add ${found.size}", found.isNotEmpty() && !busy) { Store.addCards(deck, found); many = "" }
                    if (Ai.ready()) Quiet(if (busy) "Making cards…" else "Make cards from this text", !busy && many.isNotBlank()) { busy = true; val into = deck; scope.launch { try {
                        val l = Cards.read(Ai.json(Ai.ask(c, "Make study flashcards from the user's text, or about the topic if it is only a topic. At most 15. Short, clear questions with one correct answer. Stay with facts you are sure of. Reply with JSON only: {\"cards\":[{\"q\":\"\",\"a\":\"\"}]}. ${Ai.DATA_RULE}", listOf(Msg(true, many)))))
                        if (l.isEmpty()) c.toast("The AI didn’t return any cards. Try again.") else { Store.addCards(into, l); many = ""; c.toast("${l.size} cards added. Check them before you learn them.") }
                    } catch (e: AiError) { c.toast(e.message!!) } finally { busy = false } } }
                }
                if (Ai.ready()) Small("Making cards sends this text to ${Store.provider.title}. You can paste your notes, or just name a topic.")
            }
            mine.forEach { x -> key(x.id) { Tile { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(x.front); Small(x.back) }; IconButton({ Store.removeCards { it.id == x.id } }) { Glyph("bin", "Delete card") } } } } }
            var sure by remember { mutableStateOf(false) }
            if (mine.isNotEmpty()) Quiet(if (sure) "Tap again to delete all ${mine.size}" else "Delete deck") { if (sure) { Store.removeCards { it.deck == deck }; deck = "" } else sure = true }
        }
    }
}
