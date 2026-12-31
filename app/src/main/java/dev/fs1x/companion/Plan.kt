package dev.fs1x.companion

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/* Lists */
@Composable fun ListsTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var list by rememberSaveable { mutableStateOf("To do") }; var text by rememberSaveable { mutableStateOf("") }; var naming by rememberSaveable { mutableStateOf(false) }; var name by rememberSaveable { mutableStateOf("") }
    val talk = rememberSpeech { Store.addTask(list, it) }
    val names = (listOf("To do", "Shopping") + Store.tasks.map { it.list } + list).distinct(); val mine = Store.tasks.filter { it.list == list }; val open = mine.filter { !it.done }; val done = mine.filter { it.done }
    Page("Lists", if (mine.isEmpty()) "Tick things off as you go" else "${done.size} of ${mine.size} done", back) {
        Wrap { names.forEach { n -> Choice(n, n == list) { list = n } }; Quiet("New list") { naming = !naming } }
        if (naming) Tile { Input(name, "Name of the list") { name = it.take(20) }; Go("Make list", name.isNotBlank()) { list = name.trim(); name = ""; naming = false } }
        Input(text, "Add to $list") { text = it }
        Wrap { Go("Add", text.isNotBlank()) { Store.addTask(list, text); text = "" }; Quiet("Speak it") { talk() } }
        if (mine.isEmpty()) Small("This list is empty.") else Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Field)) { Box(Modifier.fillMaxWidth(done.size / mine.size.toFloat()).fillMaxHeight().background(Brush.horizontalGradient(listOf(Aqua, Cream, Coral)))) }
        (open + done).forEach { t -> key(t.id) { Tile { Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).toggleable(t.done, role = Role.Checkbox) { Store.tick(t) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(if (t.done) Cream else Field), Alignment.Center) { if (t.done) Glyph("spark", null, 18.dp, Deep) }
                Text(t.text, Modifier.padding(start = 14.dp), color = if (t.done) Soft else Color.White, textDecoration = if (t.done) TextDecoration.LineThrough else null)
            }
            IconButton({ Store.removeTasks { it.id == t.id } }) { Glyph("bin", "Delete ${t.text}") }
        } } } }
        Wrap { if (open.isNotEmpty()) Quiet("To wrist") { c.toWrist(list, open.joinToString(", ") { it.text }) }; if (open.isNotEmpty()) Quiet("Share") { c.share(open.joinToString("\n") { "- ${it.text}" }) }; if (done.isNotEmpty()) Quiet("Clear finished") { Store.removeTasks { it.list == list && it.done } } }
    }
}

/* Countdowns */
fun away(days: Long) = when { days == 0L -> "Today"; days == 1L -> "Tomorrow"; days > 1 -> "$days days to go"; days == -1L -> "Yesterday"; else -> "${-days} days ago" }
@Composable fun CountdownsTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var name by rememberSaveable { mutableStateOf("") }; var yearly by rememberSaveable { mutableStateOf(false) }; val today = Store.day(); val format = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
    Page("Countdowns", "Exams, birthdays, trips", back) {
        Store.events.sortedWith(compareBy({ it.next(today) < today }, { kotlin.math.abs(it.next(today) - today) })).forEach { e -> val day = e.next(today); val left = day - today; key(e.id) { Tile { Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(if (left < 0) null else 1f - (left / 100f).coerceIn(0f, 1f), Modifier.size(84.dp)) { Text(if (left in 0..999) "$left" else "--", fontSize = 24.sp, fontWeight = FontWeight(300)) }
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) { Text(e.name, style = MaterialTheme.typography.titleLarge); Text(away(left), color = Cream); Small(LocalDate.ofEpochDay(day).format(format) + if (e.yearly) ", every year" else "") }
            IconButton({ Store.removeEvent(e) }) { Glyph("bin", "Delete ${e.name}") }
        } } } }
        Tile {
            Head(if (Store.events.isEmpty()) "Add your first" else "Another one"); Input(name, "What is it?") { name = it.take(40) }; Toggle("Every year", "For birthdays and anniversaries.", yearly) { yearly = it }
            Go("Pick the day", name.isNotBlank()) { val n = LocalDate.now(); DatePickerDialog(c, { _, y, m, d -> Store.addEvent(name, LocalDate.of(y, m + 1, d).toEpochDay(), yearly); name = "" }, n.year, n.monthValue - 1, n.dayOfMonth).show() }
        }
    }
}

/* Journal */
val MOODS = listOf("Rough", "Low", "Okay", "Good", "Great")
/** How many days in a row have an entry, ending today or yesterday. */
fun streak(days: Set<Long>, today: Long): Int { var d = if (today in days) today else today - 1; var n = 0; while (d in days) { n++; d-- }; return n }
@Composable fun JournalTool(back: @Composable () -> Unit) {
    val today = Store.day(); val now = Store.journal.firstOrNull { it.day == today }; var mood by rememberSaveable(now?.mood) { mutableIntStateOf(now?.mood ?: 0) }; var text by rememberSaveable(now?.text) { mutableStateOf(now?.text ?: "") }
    val run = streak(Store.journal.map { it.day }.toSet(), today); val format = DateTimeFormatter.ofPattern("EEE d MMM")
    Page("Journal", if (run > 1) "$run days in a row" else "One line a day, kept on this phone", back) {
        Tile {
            Head("How is today?"); Wrap { MOODS.forEachIndexed { i, m -> Choice(m, mood == i + 1) { mood = i + 1 } } }
            Input(text, "One line about it", lines = 2) { text = it.take(400) }
            Go(if (now == null) "Save today" else "Update today", mood > 0) { Store.write(Entry(today, mood, text.trim())) }
        }
        if (Store.journal.isNotEmpty()) Tile {
            Head("Last two weeks")
            Row(Modifier.fillMaxWidth().height(96.dp), Arrangement.spacedBy(5.dp), Alignment.Bottom) { (13 downTo 0).forEach { n ->
                val e = Store.journal.firstOrNull { it.day == today - n }; val date = LocalDate.ofEpochDay(today - n)
                Box(Modifier.weight(1f).fillMaxHeight(if (e == null) .06f else e.mood / 5f).clip(RoundedCornerShape(8.dp)).background(if (e == null) Brush.verticalGradient(listOf(Field, Field)) else Brush.verticalGradient(listOf(Cream, if (e.mood > 2) Aqua else Coral))).semantics { contentDescription = "${date.format(format)}, ${e?.let { MOODS[it.mood - 1] } ?: "no entry"}" })
            } }
        }
        Store.journal.filter { it.day != today }.take(60).forEach { e -> Tile { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(MOODS[e.mood - 1], color = Cream); if (e.text.isNotEmpty()) Text(e.text); Small(LocalDate.ofEpochDay(e.day).format(format)) }; IconButton({ Store.removeEntry(e) }) { Glyph("bin", "Delete this day") } } } }
    }
}
