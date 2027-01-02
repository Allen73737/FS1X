package dev.fs1x.companion

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File
import java.util.*

/* Messages */
@Composable fun MessagesScreen(settings: () -> Unit) {
    val c = LocalContext.current; var picking by rememberSaveable { mutableStateOf(false) }
    var access by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { while (true) { access = c.packageName in NotificationManagerCompat.getEnabledListenerPackages(c); delay(1500) } }
    if (picking) { BackHandler { picking = false }; AppPicker({ it in Store.apps }, Store::toggleApp) { picking = false }; return }
    Page("Messages", "Long messages, shortened for your wrist") {
        Tile {
            Toggle("Summarise messages", "The text of long messages from the apps you choose is sent to ${Store.provider.title}. Messages that mention codes or passwords are skipped.", Store.summariesOn) { Store.summaries(it) }
            Toggle("Send messages straight to my watch", "From the apps you choose, without Fastrack. Messages that mention codes or passwords are skipped. If a message shows twice, turn that app off in Fastrack.", Store.direct) { Store.direct(it) }
            if (Store.direct && WatchLink.noticeNote.isNotEmpty()) Small(WatchLink.noticeNote)
            if (!Store.direct) Toggle("Send summaries to my wrist", "As a notification that Fastrack can pass on. In Fastrack’s notification settings, turn on FS1 X.", Store.toWrist) { Store.wrist(it) }
            Wrap { Go("Choose apps (${Store.apps.size})") { picking = true }; Quiet("Send a test") { c.toWrist("FS1 X test", "If you can read this on your watch, summaries will work.") } }
        }
        if (Store.direct) WristRulesTile()
        if (!access) Tile { Head("One permission needed"); Small("Allow notification access for FS1 X. If Android says it is restricted, open the app’s info page, tap the three dots and choose Allow restricted settings."); Go("Open notification access") { c.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
        if (!Ai.ready()) Tile(onClick = settings) { Head("AI isn’t set up"); Small("Short messages still appear here. Long ones need an AI key.") }
        if (Store.summaries.isEmpty()) Small("Nothing yet. New messages from your chosen apps will appear here.")
        Store.summaries.forEach { s -> Tile { Row { Text(s.who.ifEmpty { s.app }, Modifier.weight(1f), fontWeight = FontWeight.Medium); Small(clock(s.at)) }; Text(s.text); Small(s.app) } }
        if (Store.summaries.isNotEmpty()) Quiet("Clear summaries") { Store.clearSummaries() }
    }
}
@Composable fun AppPicker(on: (String) -> Boolean, flip: (String) -> Unit, done: () -> Unit) {
    val c = LocalContext.current; var find by remember { mutableStateOf("") }
    var all by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    LaunchedEffect(Unit) { all = withContext(Dispatchers.IO) { val pm = c.packageManager
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }.filter { it.first != c.packageName }.sortedBy { it.second.lowercase() } } }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 14.dp), Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Round("back", "Back", done); Text("Choose apps", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.headlineMedium) }
        Input(find, "Find an app") { find = it }
        LazyColumn(contentPadding = PaddingValues(bottom = 150.dp)) { items(all.filter { it.second.contains(find, true) }, { it.first }) { (p, n) -> Toggle(n, null, on(p)) { flip(p) } } }
    }
}

/* Assistant */
/** The bullet or numbered lines of an answer, without their marks. */
fun points(text: String) = text.lines().mapNotNull { Regex("^\\s*(?:[-*•]|\\d{1,2}[.)])\\s+(.+)$").find(it)?.groupValues?.get(1)?.replace("**", "")?.trim() }.filter { it.isNotEmpty() }.take(30)
@Composable fun AssistantScreen() {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val list = rememberLazyListState(); var text by rememberSaveable { mutableStateOf("") }
    // Hands-free: the answer is spoken, then the phone listens again. Saying nothing, "stop" or "thanks" ends it.
    var hands by rememberSaveable { mutableStateOf(false) }; val again = remember { arrayOf({}) }
    DisposableEffect(Unit) { onDispose { again[0] = {} } }
    fun send(q: String, heard: Boolean = false) {
        if (q.isBlank() || Chat.busy) return
        if (heard && hands && Regex("(?:stop|thanks|thank you|that is all|that's all|bye)[.!]?", RegexOption.IGNORE_CASE).matches(q.trim())) { hands = false; return }
        text = ""; scope.launch { Chat.send(c, q)?.let { if (hands && heard) c.speak(it) { again[0]() } else if (Store.spoken) c.speak(it) } }
    }
    val talk = rememberSpeech { send(it, true) }; SideEffect { again[0] = talk }
    LaunchedEffect(Chat.messages.size, Chat.busy) { if (Chat.messages.isNotEmpty()) list.animateScrollToItem(Chat.messages.size) }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 14.dp).aboveDock()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Assistant", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
            if (Chat.messages.isNotEmpty()) TextButton({ Chat.messages.clear() }) { Text("Clear") }
        }
        Wrap { Choice("Hands-free", hands) { hands = !hands; if (hands) talk() }; if (Provider.entries.count { Ai.ready(it) } > 1) Choice("Council", Chat.council) { Chat.council = !Chat.council } }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
            if (Chat.messages.isEmpty()) item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Box(Modifier.fillMaxWidth().height(330.dp), Alignment.Center) { Text("What do you need?", fontSize = 30.sp, fontWeight = FontWeight(500)) }
                listOf("Remind me to drink water in 30 minutes", "Note: my project idea", "Start a walk", "How does my day look?", "Plan my evening").forEach { q -> Quiet(q) { send(q) } } } }
            itemsIndexed(Chat.messages) { i, m ->
                val k = remember { androidx.compose.animation.core.Animatable(if (i == Chat.messages.lastIndex) 0f else 1f) }; LaunchedEffect(Unit) { k.animateTo(1f, androidx.compose.animation.core.spring(.62f, 260f)) }
                Box(Modifier.fillMaxWidth().graphicsLayer { val s = .7f + .3f * k.value; scaleX = s; scaleY = s; alpha = k.value.coerceIn(0f, 1f); transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (m.mine) 1f else 0f, 1f) }, if (m.mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Column(Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(28.dp)).background(if (m.mine) Cream else Panel).padding(16.dp, 12.dp)) {
                        if (m.from.isNotEmpty() && m.from != "error") Small(m.from)
                        SelectionContainer { Text(m.text, color = if (m.mine) Deep else if (m.from == "error") MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.White) }
                        if (!m.mine && m.from != "error" && m.from != "FS1 X") Row { TextButton({ c.toWrist("Assistant", m.text) }) { Text("To wrist") }; TextButton({ Store.addNote(m.text); c.toast("Saved to notes") }) { Text("Save") }; TextButton({ c.speak(m.text) }) { Text("Speak") }; val found = remember(m.text) { points(m.text) }; if (found.size > 1) TextButton({ found.forEach { Store.addTask("To do", it) }; c.toast("${found.size} things added to To do") }) { Text("To list") } }
                        Offers(m.offers)
                    }
                }
            }
            if (Chat.busy) item { Small("Thinking…") }
        }
        Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Input(text, "Ask FS1 X", Modifier.weight(1f)) { text = it }
            if (text.isBlank()) Quiet("Talk", !Chat.busy) { talk() } else Box(Modifier.press(androidx.compose.foundation.shape.CircleShape, if (Chat.busy) Field else Cream, !Chat.busy) { send(text) }.size(54.dp), Alignment.Center) { Glyph("send", "Send", 26.dp, Deep) }
        }
    }
}

/* Tools */
@Composable fun NotesTool(back: @Composable () -> Unit, assistant: () -> Unit) {
    val c = LocalContext.current; var text by rememberSaveable { mutableStateOf("") }; val talk = rememberSpeech { Store.addNote(it) }
    fun ask(q: String) { if (!Store.useNotes) { c.toast("Turn on “Let the assistant read my notes” first"); return }; assistant(); CoroutineScope(Dispatchers.Main).launch { Chat.send(c, q) } }
    Page("Notes", action = back) {
        Input(text, "A thought to keep", lines = 2) { text = it }
        Wrap { Go("Save", text.isNotBlank()) { Store.addNote(text); text = "" }; Quiet("Speak it") { talk() } }
        Tile { Toggle("Let the assistant read my notes", "Your notes are then sent to ${Store.provider.title} with each question.", Store.useNotes) { Store.notesInChat(it) }
            if (Store.notes.isNotEmpty()) Wrap { Quiet("Quiz me") { ask("Ask me one short quiz question based on my saved notes. Don’t give the answer until I reply.") }; Quiet("Find promises") { ask("Look through my saved notes and list anything I said I would do, with dates if there are any.") } } }
        if (Store.notes.isEmpty()) Small("No notes yet.")
        Store.notes.forEach { n -> key(n.id) { var edit by rememberSaveable(n.id) { mutableStateOf<String?>(null) }; val now = edit
            if (now != null) Tile { Input(now, "Your note", lines = 3) { edit = it }; Wrap { Go("Save", now.isNotBlank()) { Store.setNote(n, now); edit = null }; Quiet("Cancel") { edit = null } } }
            else Tile { SelectionContainer { Text(n.text) }; Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Small(dayClock(n.id)) }; TextButton({ edit = n.text }) { Text("Edit") }; TextButton({ c.toWrist("Note", n.text) }) { Text("To wrist") }; IconButton({ Store.removeNote(n) }) { Glyph("bin", "Delete note") } } } } }
    }
}
@Composable fun RemindersTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var text by rememberSaveable { mutableStateOf("") }; var daily by rememberSaveable { mutableStateOf(false) }; var days by rememberSaveable { mutableStateOf(listOf<Int>()) }
    fun add(at: Long) { if (!Wrist.allowed(c)) c.toast("Allow notifications in Settings, or the reminder can’t appear"); Store.addReminder(text, at, daily, if (daily) days.toSet() else emptySet()); text = "" }
    Page("Reminders", action = back) {
        Input(text, "Remind me to") { text = it }
        Tile { Toggle("Repeat", "At the same time, until you delete it.", daily) { daily = it }; if (daily) { Wrap { (1..7).forEach { d -> Choice(dayName(d), d in days) { days = if (d in days) days - d else days + d } } }; Small(daysText(days.toSet())) } }
        Wrap {
            listOf(10 to "10 min", 30 to "30 min", 60 to "1 hour").forEach { (m, n) -> Go(n, text.isNotBlank()) { add(System.currentTimeMillis() + m * 60_000L) } }
            Quiet("Pick a time", text.isNotBlank()) { val n = Calendar.getInstance(); TimePickerDialog(c, { _, h, m -> val t = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0) }; if (t.timeInMillis <= System.currentTimeMillis()) t.add(Calendar.DAY_OF_YEAR, 1); add(t.timeInMillis) }, n.get(Calendar.HOUR_OF_DAY), n.get(Calendar.MINUTE), DateFormat.is24HourFormat(c)).show() }
        }
        if (!Alarms.exact(c)) Tile { Small("Android may deliver reminders a few minutes late unless you allow exact alarms."); if (Build.VERSION.SDK_INT >= 31) Quiet("Allow exact alarms") { c.open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + c.packageName))) } }
        if (Store.reminders.isEmpty()) Small("No reminders set.")
        Store.reminders.forEach { r -> Tile { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(r.text); Small(if (r.daily) "${daysText(r.days)}, ${clock(r.at)}" else dayClock(r.at)) }; IconButton({ Store.removeReminder(r.id) }) { Glyph("bin", "Delete reminder") } } } }
    }
}
@Composable fun FocusTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var min by rememberSaveable { mutableIntStateOf(25) }; var quiet by rememberSaveable { mutableStateOf(false) }
    Page("Focus", action = back) {
        if (Store.focusEnds > 0) {
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }; LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
            val left = ((Store.focusEnds - now) / 1000).coerceAtLeast(0)
            Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), Alignment.Center) { Ring(left * 1000f / (Store.focusEnds - Store.focusFrom).coerceAtLeast(1), Modifier.size(270.dp), 14.dp) { Text("%d:%02d".format(left / 60, left % 60), fontSize = 68.sp, fontWeight = FontWeight(250)) } }
            Small("It ends at ${clock(Store.focusEnds)}."); Go("Stop now") { Focus.stop(c) }
        }
        else {
            Wrap { listOf(15, 25, 45, 60, 90).forEach { m -> Choice("$m min", min == m) { min = m } } }
            Tile { Toggle("Silence my phone", "Uses Do Not Disturb, then turns it off again at the end.", quiet) { if (it && !Focus.canSilence(c)) { c.toast("Allow FS1 X to use Do Not Disturb, then come back"); c.open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) } else quiet = it } }
            Go("Start $min minutes") { Focus.start(c, min, quiet) }
            val done = (0L..6L).sumOf { Store.focusDays[java.time.LocalDate.now().minusDays(it).toString()] ?: 0 }; if (done > 0) Small("${if (done == 1) "1 minute" else "$done minutes"} of focus in the last 7 days.")
        }
    }
}
@Composable fun BriefingTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var out by rememberSaveable { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Store.calendarInChat(it) }
    val plain = (Agenda.today(c).takeIf { Store.useCalendar }.orEmpty().map { "${clock(it.first)} ${it.second}" } + Store.reminders.filter { it.at < System.currentTimeMillis() + 86_400_000 }.map { "${clock(it.at)} ${it.text}" } + listOfNotNull(Store.weatherNow.second.ifEmpty { null })).joinToString("\n")
    Page("Briefing", action = back) {
        Tile { Toggle("Use my calendar", "Shown on this phone. It is sent to ${Store.provider.title} only when you ask the AI.", Store.useCalendar) { if (it && !Agenda.allowed(c)) allow.launch(Manifest.permission.READ_CALENDAR) else Store.calendarInChat(it) } }
        Tile { Head("Next up"); Text(plain.ifEmpty { "Nothing planned. Add reminders, your calendar or your city to fill this in." }) }
        Go(if (busy) "Writing…" else "Write my briefing", !busy && plain.isNotEmpty()) { busy = true; scope.launch { out = try { Ai.ask(c, "Write a friendly daily briefing for a smartwatch in at most 45 words. Point out clashes or tight gaps. Use only the facts given. ${Ai.DATA_RULE}", listOf(Msg(true, "Now ${dayClock(System.currentTimeMillis())}\n$plain"))) } catch (e: AiError) { e.message!! } finally { busy = false } } }
        if (out.isNotEmpty()) Result(out, "Briefing")
    }
}
@Composable fun Result(t: String, title: String) { val c = LocalContext.current; Tile { SelectionContainer { Text(t, style = MaterialTheme.typography.titleLarge) }; Wrap { Quiet("To wrist") { c.toWrist(title, t) }; Quiet("Speak") { c.speak(t) }; Quiet("Save") { Store.addNote(t); c.toast("Saved to notes") } } } }
@Composable fun TranslateTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var text by rememberSaveable { mutableStateOf("") }; var to by rememberSaveable { mutableStateOf("Hindi") }; var out by rememberSaveable { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    fun run(q: String) { if (q.isBlank() || busy) return; busy = true; scope.launch { out = try { Ai.ask(c, "Translate the user's text into $to. Reply with the translation only. ${Ai.DATA_RULE}", listOf(Msg(true, q))) } catch (e: AiError) { e.message!! } finally { busy = false } } }
    val talk = rememberSpeech { text = it; run(it) }
    Page("Translator", action = back) {
        Wrap { listOf("Hindi", "English", "Malayalam", "Tamil", "Spanish", "French", "Japanese").forEach { l -> Choice(l, to == l) { to = l } } }
        Input(to, "Translate into") { to = it.take(30) }
        Input(text, "Words to translate", lines = 2) { text = it }
        Wrap { Go(if (busy) "Translating…" else "Translate", !busy && text.isNotBlank() && to.isNotBlank()) { run(text) }; Quiet("Speak", !busy) { talk() } }
        if (out.isNotEmpty()) Result(out, "In $to")
    }
}
@Composable fun EyesTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var pic by remember { mutableStateOf<Bitmap?>(null) }; var q by rememberSaveable { mutableStateOf("What is this?") }; var out by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val file = remember { File(c.cacheDir, "shared/eyes.jpg") }
    fun load(u: Uri) = scope.launch { pic = withContext(Dispatchers.IO) { try { if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, u)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val m = maxOf(i.size.width, i.size.height); if (m > 1280) d.setTargetSize(maxOf(1, i.size.width * 1280 / m), maxOf(1, i.size.height * 1280 / m)) }
        else c.contentResolver.openInputStream(u).use { s -> android.graphics.BitmapFactory.decodeStream(s, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) } } catch (e: Exception) { null } finally { file.delete() } }; out = ""; if (pic == null) c.toast("Couldn’t open that picture") }
    val shoot = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { if (it) load(Uri.fromFile(file)) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(::load) }
    Page("AI Eyes", "The photo is sent to ${Store.provider.title}. Choose a model that can see pictures.", action = back) {
        Wrap { Go("Take a photo") { try { file.parentFile!!.mkdirs(); shoot.launch(FileProvider.getUriForFile(c, "dev.fs1x.companion.files", file)) } catch (e: Exception) { c.toast("No camera app found") } }; Quiet("Choose a photo") { choose.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
        pic?.let { b ->
            Image(b.asImageBitmap(), "Your photo", Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(26.dp)))
            Input(q, "Your question") { q = it }
            Go(if (busy) "Looking…" else "Ask", !busy && q.isNotBlank()) { busy = true; scope.launch { out = try { Ai.ask(c, "Answer questions about the picture in at most 40 plain words. Say so if you are unsure. Do not identify people from their faces. ${Ai.DATA_RULE}", listOf(Msg(true, q)), b) } catch (e: AiError) { e.message!! } finally { busy = false } } }
        }
        if (out.isNotEmpty()) Result(out, "AI Eyes")
    }
}

/* Settings */
@Composable fun SettingsScreen(back: () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val p = Store.provider
    var key by remember(p) { mutableStateOf("") }; var models by remember(p) { mutableStateOf(emptyList<String>()) }; var find by remember(p) { mutableStateOf("") }; var note by remember(p) { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var wipe by remember { mutableStateOf(false) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun work(f: suspend () -> String) { busy = true; note = "Working…"; scope.launch { note = try { f() } catch (e: AiError) { e.message!! } finally { busy = false } } }
    fun load() = work { models = Ai.models(c, p); "Found ${models.size} models. Choose one below." }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u -> if (u != null) scope.launch {
        val text = Store.backup(); val ok = withContext(Dispatchers.IO) { try { c.contentResolver.openOutputStream(u)!!.use { it.write(text.toByteArray()) }; true } catch (e: Exception) { false } }
        c.toast(if (ok) "Backup saved" else "Couldn’t save the backup there")
    } }
    var found by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) scope.launch {
        found = withContext(Dispatchers.IO) { try { c.contentResolver.openInputStream(u)!!.use { s -> val o = java.io.ByteArrayOutputStream(); val b = ByteArray(8192); while (o.size() < 5_000_000) { val n = s.read(b); if (n < 0) break; o.write(b, 0, n) }; o.toString("UTF-8") } } catch (e: Exception) { null } }
        if (found == null) c.toast("Couldn’t open that file")
    } }
    Page("Settings", action = { Round("close", "Close settings", back) }) {
        Tile {
            Head("AI provider")
            Wrap { Provider.entries.forEach { x -> Choice(x.title, p == x) { Store.pickProvider(x) } } }
            Small(if (Store.hasKey(p)) "Your ${p.title} key is saved, encrypted on this phone." else "Get your own key from ${p.title}, then paste it here. It is encrypted and stays on this phone.")
            OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text(if (Store.hasKey(p)) "Replace key" else "API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(18.dp))
            Wrap {
                Go("Save key", key.isNotBlank() && !busy) { Store.setKey(p, key); key = ""; load() }
                Quiet("Get a key") { c.open(Intent(Intent.ACTION_VIEW, Uri.parse(p.keyPage))) }
                if (Store.hasKey(p)) { Quiet("Choose model", !busy) { load() }; Quiet("Remove key") { Store.setKey(p, ""); note = "Key removed" } }
            }
            if (Store.model(p).isNotEmpty()) { Text("Model: ${Store.model(p)}"); if (Ai.ready(p)) Quiet("Test it", !busy) { work { "It works: " + Ai.ask(c, "Reply in at most eight words.", listOf(Msg(true, "Say hello to FS1 X")), p = p) } } }
            if (note.isNotEmpty()) Small(note, Cream)
            if (models.isNotEmpty()) { Input(find, "Find a model") { find = it }; models.filter { it.contains(find, true) }.take(25).forEach { m -> Text(m, Modifier.fillMaxWidth().clickable { Store.setModel(p, m); models = emptyList(); note = "Using $m" }.padding(vertical = 12.dp)) } }
        }
        Tile { Head("Assistant"); Toggle("Speak replies aloud", null, Store.spoken) { Store.speakReplies(it) }; Toggle("Let it read my notes", "Sent to your AI provider with each question.", Store.useNotes) { Store.notesInChat(it) }; Small("What it knows about you and your day is under Apps, About me.") }
        Tile {
            Head("Morning summary"); Toggle("Send one each morning", "Your calendar, reminders, countdowns and the weather. It is put together on this phone, without AI.", Store.morningOn) { if (it && !Wrist.allowed(c) && !Store.direct) c.toast("Allow notifications for FS1 X first"); Store.morning(it) }
            if (Store.morningOn) Wrap { Quiet("At ${minuteText(Store.morningAt)}") { c.pickTime(Store.morningAt) { Store.morning(true, it) } }; Quiet("Try it now") { scope.launch { Morning.ring(c) } } }
        }
        Tile {
            Head("Quiet hours"); Toggle("No messages on my wrist", "Summaries are still kept in Messages. Reminders you set yourself still arrive.", Store.quietOn) { Store.quiet(it) }
            if (Store.quietOn) { Wrap { Quiet("From ${minuteText(Store.quietFrom)}") { c.pickTime(Store.quietFrom) { Store.quiet(true, from = it) } }; Quiet("Until ${minuteText(Store.quietTo)}") { c.pickTime(Store.quietTo) { Store.quiet(true, to = it) } } }; Small("This only covers messages FS1 X sends. Fastrack has its own setting.") }
        }
        SystemTile()
        Tile { Head("Home screen"); Small("Choose which cards you see. Some appear only when there is something to show."); Wrap { HOME_CARDS.forEach { h -> val on = h !in Store.hidden; Choice(h, on) { Store.show(h, !on) } } } }
        Tile { Head("Privacy"); Toggle("Lock FS1 X", "Asks for your phone’s fingerprint, PIN or pattern when you open FS1 X, and hides it in the list of recent apps. Notifications and the widget still show.", Store.locked) { if (it && !Gate.possible(c)) c.toast("Set a screen lock on your phone first") else Store.lock(it) } }
        Tile { Head("Phone permissions"); Wrap {
            Quiet("Notifications") { if (Build.VERSION.SDK_INT >= 33 && !Wrist.allowed(c)) notify.launch(Manifest.permission.POST_NOTIFICATIONS) else c.open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)) }
            Quiet("Notification access") { c.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            Quiet("App info") { c.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName))) } } }
        Tile { Head("Watch log"); Small("FS1 X can ask your watch for its battery, today’s readings and its settings, set its clock, ask it to call out, show a message on it, and send it a face you choose. It changes nothing else on the watch."); SelectionContainer { Text(WatchLink.log.takeLast(12).joinToString("\n").ifEmpty { "Nothing yet" }, style = MaterialTheme.typography.bodySmall) }; if (WatchLink.log.isNotEmpty()) Quiet("Share log") { c.share("FS1 X ${c.packageManager.getPackageInfo(c.packageName, 0).versionName}, Android ${Build.VERSION.RELEASE}\n" + WatchLink.log.joinToString("\n")) } }
        Tile { Head("Your data"); Small("Notes, summaries, faces and keys stay on this phone and are left out of phone backups. A backup file holds your notes, what the assistant knows about you, routines, reminders, lists, countdowns, journal, timetable, flashcards, spending, nudges, faces, habits, workouts, small apps, steps and copies of the watch’s settings, but not your messages or AI keys. Anyone with the file can read it.")
            Wrap { Go("Save a backup") { save.launch("FS1X backup.json") }; Quiet("Restore a backup") { pick.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) } }; Quiet("Delete everything") { wipe = true } }
    }
    found?.let { text -> AlertDialog({ found = null }, { TextButton({ found = null; c.toast(if (Store.restore(text)) "Backup restored" else "That isn’t a complete FS1 X backup. Nothing was changed.") }) { Text("Restore") } }, dismissButton = { TextButton({ found = null }) { Text("Cancel") } }, title = { Text("Restore this backup?") }, text = { Text("It replaces your current notes, reminders, lists, countdowns, journal, timetable, flashcards, spending, nudges, faces, habits, workouts, small apps and step history.") }) }
    if (wipe) AlertDialog({ wipe = false }, { TextButton({ Store.wipe(); wipe = false; c.toast("Everything deleted") }) { Text("Delete") } }, dismissButton = { TextButton({ wipe = false }) { Text("Keep") } }, title = { Text("Delete everything?") }, text = { Text("This removes your notes, reminders, lists, countdowns, journal, timetable, flashcards, spending, nudges, summaries, saved faces, habits, workouts, small apps, step history and AI keys. It can’t be undone.") })
}
