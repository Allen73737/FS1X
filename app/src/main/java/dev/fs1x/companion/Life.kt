package dev.fs1x.companion

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/* Money */
/** Something paid for. [amount] is in hundredths, so sums are always exact. */
data class Spend(val id: Long, val day: Long, val amount: Long, val kind: String, val note: String = "")
object Money {
    val KINDS = listOf("Food", "Travel", "Shopping", "Bills", "Study", "Fun", "Health", "Other")
    private val WORDS = mapOf("Food" to "lunch dinner breakfast tea coffee snack snacks food groceries biryani pizza juice milk", "Travel" to "bus auto taxi cab train petrol fuel metro ticket fare", "Shopping" to "clothes shirt shoes shopping", "Bills" to "rent recharge electricity internet bill bills", "Study" to "book books pen fees course exam stationery", "Fun" to "movie game cinema party", "Health" to "medicine doctor gym")
    fun kind(text: String) = text.lowercase().split(Regex("\\W+")).let { w -> WORDS.entries.firstOrNull { (_, l) -> l.split(' ').any { it in w } }?.key ?: "Other" }
    /** Hundredths from what was typed, or null when it isn't an amount above zero. */
    fun read(text: String): Long? = text.trim().replace(",", "").toBigDecimalOrNull()?.setScale(2, RoundingMode.HALF_UP)?.takeIf { it > BigDecimal.ZERO && it < BigDecimal(100_000_000) }?.movePointRight(2)?.toLong()
    fun show(n: Long, sign: String = Store.sign): String = (if (n < 0) "−" else "") + sign + NumberFormat.getIntegerInstance().format(abs(n) / 100) + if (abs(n) % 100 == 0L) "" else ".%02d".format(abs(n) % 100)
    fun month(all: List<Spend>, m: YearMonth) = all.filter { YearMonth.from(LocalDate.ofEpochDay(it.day)) == m }
    /** Opens in any spreadsheet. A note can't start a formula there. */
    fun csv(all: List<Spend>) = "Date,Amount,Kind,Note\n" + all.joinToString("\n") { s -> "${LocalDate.ofEpochDay(s.day)},${BigDecimal(s.amount).movePointLeft(2)},${s.kind},\"${s.note.let { if (it.firstOrNull() in listOf('=', '+', '-', '@')) "'$it" else it }.replace("\"", "\"\"")}\"" }
}
@Composable fun MoneyTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var text by rememberSaveable { mutableStateOf("") }; var kind by rememberSaveable { mutableStateOf("Food") }; var note by rememberSaveable { mutableStateOf("") }; var ago by rememberSaveable { mutableIntStateOf(0) }; var limit by rememberSaveable { mutableStateOf("") }; var setting by rememberSaveable { mutableStateOf(false) }
    val month = YearMonth.now().minusMonths(ago.toLong()); val mine = Money.month(Store.spends, month).sortedByDescending { it.id }; val sum = mine.sumOf { it.amount }; val amount = Money.read(text); val left = Store.budget - sum
    Page("Money", "What you spend, kept on this phone", back) {
        Tile {
            Row(verticalAlignment = Alignment.CenterVertically) { IconButton({ ago++ }) { Glyph("back", "Month before") }; Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center); if (ago > 0) TextButton({ ago-- }) { Text("Later") } else Spacer(Modifier.width(48.dp)) }
            Big(Money.show(sum))
            if (Store.budget > 0) { Bar(sum / Store.budget.toFloat()); Small(if (left >= 0) "${Money.show(left)} left of ${Money.show(Store.budget)}" else "${Money.show(-left)} over your limit of ${Money.show(Store.budget)}", if (left >= 0) Soft else Coral)
                if (ago == 0 && left > 0) { val days = month.lengthOfMonth() - LocalDate.now().dayOfMonth + 1; Small("That is ${Money.show(left / days / 100 * 100)} a day until the month ends") } }
        }
        if (ago == 0) Tile {
            Head("Add spending"); Input(text, "Amount in ${Store.sign}") { text = it.take(12) }; Wrap { Money.KINDS.forEach { k -> Choice(k, k == kind) { kind = k } } }; Input(note, "What for, if you like") { note = it.take(60) }
            Go("Add", amount != null) { Store.spend(amount!!, kind, note); text = ""; note = "" }
        }
        if (mine.isNotEmpty()) Tile { Head("Where it went"); mine.groupBy { it.kind }.mapValues { (_, l) -> l.sumOf { it.amount } }.entries.sortedByDescending { it.value }.forEach { (k, v) -> Row { Text(k, Modifier.weight(1f)); Text(Money.show(v)) }; Bar(v / sum.toFloat()) } }
        mine.take(100).forEach { s -> key(s.id) { Tile { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(Money.show(s.amount), style = MaterialTheme.typography.titleLarge); Small(listOf(s.note.ifEmpty { s.kind }, LocalDate.ofEpochDay(s.day).format(DateTimeFormatter.ofPattern("EEE d MMM"))).joinToString(", ")) }; IconButton({ Store.removeSpend(s) }) { Glyph("bin", "Delete") } } } } }
        if (!setting) Wrap { Quiet("Limit and currency") { setting = true }; if (mine.isNotEmpty()) Quiet("Share as a table") { c.share(Money.csv(mine)) } } else Tile {
            Head("Limit for a month"); Input(limit, if (Store.budget > 0) "Now ${Money.show(Store.budget)}" else "Amount") { limit = it.take(12) }
            Wrap { Go("Save limit", Money.read(limit) != null) { Store.limit(Money.read(limit)!!); limit = ""; setting = false }; if (Store.budget > 0) Quiet("No limit") { Store.limit(0); setting = false }; Quiet("Close") { setting = false } }
            Wrap { listOf("₹", "$", "€", "£").forEach { s -> Choice(s, Store.sign == s) { Store.currency(s) } } }; Small("Changing the sign doesn’t convert amounts you already saved.")
        }
    }
}
@Composable fun Bar(part: Float) = Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Field)) { Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(Brush.horizontalGradient(listOf(Aqua, Cream, Coral)))) }

/* Nudges */
/** A small message that repeats through the day, every [every] minutes between two times. */
data class Nudge(val id: Int, val text: String, val every: Int, val from: Int, val to: Int, val on: Boolean = true)
object Nudges {
    /** Kept clear of the other alarms: reminders start at 100. */
    val IDS = 10..29
    /** A nudge with this text asks a question from the owner's cards. */
    const val CARD = "A flashcard question"
    fun next(n: Nudge, now: LocalDateTime): LocalDateTime {
        for (m in n.from..n.to step n.every) now.toLocalDate().atTime(m / 60, m % 60).let { if (it > now) return it }
        return now.toLocalDate().plusDays(1).atTime(n.from / 60, n.from % 60)
    }
    fun set(c: Context, n: Nudge) = if (n.on) Alarms.at(c, n.id, millis(next(n, LocalDateTime.now()))) else Alarms.cancel(c, n.id)
    fun ring(c: Context, id: Int) {
        val n = Store.nudges.firstOrNull { it.id == id && it.on } ?: return; set(c, n); val now = LocalDateTime.now().let { it.hour * 60 + it.minute }
        // Android can hold an alarm back while the phone sleeps. One from the evening shouldn't ring at night.
        if (now !in n.from..n.to + 5) return
        if (n.text != CARD) Wrist.send(c, "Nudge", n.text, id) else Cards.ask(Store.cards, Store.day())?.let { Wrist.send(c, it.deck, "${it.front}  The answer is in Flashcards.", id) }
    }
}
private fun every(m: Int) = if (m < 60) "$m minutes" else if (m == 60) "hour" else if (m % 60 == 0) "${m / 60} hours" else "${m / 60} h ${m % 60} min"
@Composable fun NudgesTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var text by rememberSaveable { mutableStateOf("") }; var gap by rememberSaveable { mutableIntStateOf(120) }; var from by rememberSaveable { mutableIntStateOf(9 * 60) }; var to by rememberSaveable { mutableIntStateOf(21 * 60) }
    Page("Nudges", "Small messages through the day", back) {
        Store.nudges.forEach { n -> key(n.id) { Tile { Toggle(n.text, "Every ${every(n.every)}, ${minuteText(n.from)} to ${minuteText(n.to)}", n.on) { Store.setNudge(n.copy(on = it)) }
            Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { if (n.on) Small("Next ${dayClock(millis(Nudges.next(n, LocalDateTime.now())))}") }; IconButton({ Store.removeNudge(n) }) { Glyph("bin", "Delete ${n.text}") } } } } }
        if (Store.nudges.size < Nudges.IDS.count()) Tile {
            Head(if (Store.nudges.isEmpty()) "Add your first" else "Another one"); Wrap { listOf("Drink some water", "Stand up and stretch", "Rest your eyes", "Sit up straight", Nudges.CARD).filter { t -> Store.nudges.none { it.text == t } }.forEach { t -> Quiet(t) { text = t } } }
            Input(text, "Message") { text = it.take(80) }; Wrap { listOf(30, 60, 90, 120, 180).forEach { m -> Choice("Every ${every(m)}", gap == m) { gap = m } } }
            Wrap { Quiet("From ${minuteText(from)}") { c.pickTime(from) { from = it } }; Quiet("Until ${minuteText(to)}") { c.pickTime(to) { to = it } } }; if (to <= from) Small("The end has to be later than the start.", Cream)
            Go("Add nudge", text.isNotBlank() && to > from) { if (!Wrist.allowed(c) && !Store.direct) c.toast("Allow notifications for FS1 X first, in Settings"); Store.addNudge(text, gap, from, to); text = "" }
        }
        if (!Alarms.exact(c)) Small("Android may be some minutes late unless you allow exact alarms. You can do that in Reminders.")
        Small("They go to your phone, and to your watch when Messages to watch is on.")
    }
}

/* Weekly report */
/** Seven days of what was really recorded. An empty list or a zero means nothing was recorded. */
data class Week(val steps: List<Int>, val workouts: Int, val moved: Int, val focus: Int, val moods: List<Int>, val spent: Long)
object Report {
    fun week(end: Long, days: Map<String, Int>, workouts: List<Workout>, focus: Map<String, Int>, journal: List<Entry>, spends: List<Spend>): Week {
        val span = end - 6..end; val names = span.map { LocalDate.ofEpochDay(it).toString() }; val w = workouts.filter { local(it.since).toLocalDate().toEpochDay() in span }
        return Week(names.mapNotNull { days[it] }, w.size, w.sumOf { it.seconds } / 60, names.sumOf { focus[it] ?: 0 }, journal.filter { it.day in span }.map { it.mood }, spends.filter { it.day in span }.sumOf { it.amount })
    }
    /** How this week compares with the last, or null when there is nothing to compare with. */
    fun change(now: Double, old: Double): String? { if (old <= 0 || now <= 0) return null; val p = ((now / old - 1) * 100).roundToInt(); return if (abs(p) < 3) "About the same as the week before" else "${abs(p)}% ${if (p > 0) "more" else "less"} than the week before" }
    /** Title, value and an optional comparison, only for what was recorded. */
    fun lines(w: Week, old: Week, sign: String = Store.sign): List<Triple<String, String, String?>> = buildList {
        if (w.steps.isNotEmpty()) add(Triple("Steps a day", "%,d".format(w.steps.average().roundToInt()), if (w.steps.size < 4 || old.steps.size < 4) "From ${w.steps.size} of 7 days" else change(w.steps.average(), old.steps.average())))
        if (w.workouts > 0) add(Triple("Workouts", "${w.workouts}, ${w.moved} min", change(w.moved.toDouble(), old.moved.toDouble())))
        if (w.focus > 0) add(Triple("Focus", if (w.focus < 60) "${w.focus} min" else "${w.focus / 60} h ${w.focus % 60} min", change(w.focus.toDouble(), old.focus.toDouble())))
        if (w.moods.isNotEmpty()) add(Triple("Mood", MOODS[(w.moods.average().roundToInt() - 1).coerceIn(0, 4)], "Average of ${w.moods.size} ${if (w.moods.size == 1) "day" else "days"}"))
        if (w.spent > 0) add(Triple("Spent", Money.show(w.spent, sign), change(w.spent.toDouble(), old.spent.toDouble())))
    }
}
@Composable fun ReportTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var out by rememberSaveable { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; val today = Store.day()
    fun week(end: Long) = Report.week(end, Store.days, Store.workouts, Store.focusDays, Store.journal, Store.spends)
    val lines = Report.lines(week(today), week(today - 7)); val best = Store.habits.map { it.on(today) }.maxByOrNull { it.run }?.takeIf { it.run > 1 }
    val plain = (lines.map { (t, v, n) -> "$t: $v" + (n?.let { " (${it.replaceFirstChar(Char::lowercase)})" } ?: "") } + listOfNotNull(best?.let { "${it.name}: ${it.run} days in a row" })).joinToString("\n")
    Page("Weekly report", "The last 7 days, only what FS1 X recorded", back) {
        if (plain.isEmpty()) Tile { Head("Nothing to report yet"); Small("Read your watch, finish a workout, use Focus, write in your journal or add spending. It all adds up here.") }
        lines.forEach { (t, v, n) -> Tile { Small(t); Big(v); if (n != null) Small(n, Cream) } }
        best?.let { Tile { Small("Longest habit"); Text("${it.name}, ${it.run} days in a row", fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight(300)) } }
        if (plain.isNotEmpty()) {
            Wrap { Go("Share") { c.share("My week\n$plain") }; Quiet("To wrist") { c.toWrist("Your week", plain.replace("\n", ". ")) }; if (Ai.ready()) Quiet(if (busy) "Thinking…" else "Ask for ideas", !busy) { busy = true; scope.launch { out = try { Ai.ask(c, "The user shares a week of their own numbers. In at most 60 plain words, name one thing that went well and suggest one small, realistic step for next week. No medical advice, no judging. Use only the numbers given. ${Ai.DATA_RULE}", listOf(Msg(true, plain))) } catch (e: AiError) { e.message!! } finally { busy = false } } } }
            if (Ai.ready()) Small("Asking for ideas sends the numbers above to ${Store.provider.title}, but nothing you wrote in your journal.")
        }
        if (out.isNotEmpty()) Result(out, "Your week")
    }
}
