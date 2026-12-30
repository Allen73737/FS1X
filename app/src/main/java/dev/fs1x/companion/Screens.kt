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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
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

/* Home */
@Composable fun HomeScreen(settings: () -> Unit, go: (Int) -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val t by rememberTime()
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) WatchLink.connect(c) else c.toast("FS1 X needs Nearby devices to reach your watch") }
    var city by remember { mutableStateOf(Store.city) }; var editCity by remember { mutableStateOf(false) }; var loading by remember { mutableStateOf(false) }
    fun weather(name: String) { if (name.isBlank() || loading) return; loading = true; scope.launch { try { Store.setWeather(name.trim(), Weather.load(name.trim())); editCity = false } catch (e: AiError) { c.toast(e.message!!) } finally { loading = false } } }
    LaunchedEffect(Unit) { if (Store.city.isNotEmpty()) weather(Store.city) }
    Page("FS1 X", action = { IconButton(settings) { Icon(Icons.Default.Settings, "Settings") } }) {
        Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(34.dp)).background(androidx.compose.ui.graphics.Color.Black)) {
            Canvas(Modifier.fillMaxSize()) {
                val k = size.width / FaceArt.W
                scale(k, k, androidx.compose.ui.geometry.Offset.Zero) { drawIntoCanvas { n -> n.nativeCanvas.save(); n.nativeCanvas.translate(0f, -60f); FaceArt.light(n.nativeCanvas, Store.face.copy(shape = "Ribbon", ly = 67f, lx = 50f, lines = 26, glow = 1f), t); n.nativeCanvas.restore() } }
            }
            Column(Modifier.padding(24.dp).fillMaxSize()) {
                Text("Watch battery", color = Soft)
                Text(Store.battery?.let { "$it%" } ?: "--", fontSize = 84.sp, fontWeight = FontWeight(250), lineHeight = 88.sp)
                Text(if (Store.batteryAt > 0) "Read ${dayClock(Store.batteryAt)}" else "Not read yet", color = Soft)
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (WatchLink.state) {
                        Link.Off -> Go("Connect") { if (Build.VERSION.SDK_INT >= 31) allow.launch(Manifest.permission.BLUETOOTH_CONNECT) else WatchLink.connect(c) }
                        Link.Connecting -> Quiet("Cancel") { WatchLink.disconnect() }
                        Link.Ready -> if (WatchLink.faceSent != null) Text("Sending a face") else { Go("Refresh") { WatchLink.askBattery() }; Quiet("Disconnect") { WatchLink.disconnect() } }
                    }
                }
            }
        }
        Text(WatchLink.status, style = MaterialTheme.typography.titleMedium)
        if (WatchLink.state == Link.Ready && WatchLink.faceSent == null) Quiet("Find my watch") { c.toast(if (WatchLink.find()) "Asked your watch to call out" else "Couldn’t reach the watch. Try again.") }
        if (WatchLink.state == Link.Off) Small("If it doesn’t connect, close and reopen Fastrack Smart World, then try again. When Fastrack isn’t running, the watch may end the connection after about a minute.")
        if (Store.focusEnds > 0) { var now by remember { mutableLongStateOf(System.currentTimeMillis()) }; LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
            val left = ((Store.focusEnds - now) / 1000).coerceAtLeast(0); Tile { Head("Focus: %d:%02d left".format(left / 60, left % 60)); Quiet("Stop") { Focus.stop(c) } } }
        Tile {
            if (Store.weather.first.isNotEmpty() && !editCity) { Text(Store.weather.first, fontSize = 42.sp, fontWeight = FontWeight(250)); Small(Store.weather.second); Quiet("Change city") { editCity = true } }
            else { Head("Weather"); Input(city, "Your city") { city = it }; Small("Only the city is sent, to Open-Meteo."); Go(if (loading) "Loading…" else "Show weather", !loading) { weather(city) } }
        }
        val events = if (Store.useCalendar) Agenda.today(c) else emptyList()
        if (events.isNotEmpty() || Store.reminders.isNotEmpty()) Tile { Head("Coming up"); events.take(4).forEach { Text("${clock(it.first)}  ${it.second}") }; Store.reminders.take(4).forEach { Text("${dayClock(it.at)}  ${it.text}") } }
        Tile {
            Head("Today on your watch")
            val r = WatchLink.today
            if (r == null) Small(WatchLink.todayNote) else {
                Text("%,d steps".format(r.steps), fontSize = 42.sp, fontWeight = FontWeight(250))
                Text("Heart rate: " + (r.heartRate?.let { "$it bpm" } ?: "no reading"))
                if (r.heartMin != null && r.heartMax != null) Small("Lowest ${r.heartMin}, highest ${r.heartMax}")
                Text("Blood oxygen: " + (r.oxygen?.let { "$it%" } ?: "no reading"))
                Text("Sleep: " + (r.sleepMinutes?.let { "${it / 60} h ${it % 60} min" } ?: "no reading"))
                Small("Read ${dayClock(WatchLink.todayAt)}. Calories ${r.calories}, distance ${r.distance}: units not confirmed yet.")
            }
        }
        if (!Ai.ready()) Tile(onClick = settings) { Head("Set up AI"); Small("Add your own key to use summaries, the assistant, translation and AI faces.") }
        if (!Store.summariesOn) Tile(onClick = { go(1) }) { Head("Set up message summaries"); Small("Choose which apps FS1 X may read.") }
    }
}

/* Messages */
@Composable fun MessagesScreen(settings: () -> Unit) {
    val c = LocalContext.current; var picking by rememberSaveable { mutableStateOf(false) }
    var access by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { while (true) { access = c.packageName in NotificationManagerCompat.getEnabledListenerPackages(c); delay(1500) } }
    if (picking) { BackHandler { picking = false }; AppPicker { picking = false }; return }
    Page("Messages", "Long messages, shortened for your wrist") {
        Tile {
            Toggle("Summarise messages", "The text of long messages from the apps you choose is sent to ${Store.provider.title}. Messages that mention codes or passwords are skipped.", Store.summariesOn) { Store.summaries(it) }
            Toggle("Send messages straight to my watch", "From the apps you choose, without Fastrack. Messages that mention codes or passwords are skipped. If a message shows twice, turn that app off in Fastrack.", Store.direct) { Store.direct(it) }
            if (Store.direct && WatchLink.noticeNote.isNotEmpty()) Small(WatchLink.noticeNote)
            if (!Store.direct) Toggle("Send summaries to my wrist", "As a notification that Fastrack can pass on. In Fastrack’s notification settings, turn on FS1 X.", Store.toWrist) { Store.wrist(it) }
            Wrap { Go("Choose apps (${Store.apps.size})") { picking = true }; Quiet("Send a test") { c.toWrist("FS1 X test", "If you can read this on your watch, summaries will work.") } }
        }
        if (!access) Tile { Head("One permission needed"); Small("Allow notification access for FS1 X. If Android says it is restricted, open the app’s info page, tap the three dots and choose Allow restricted settings."); Go("Open notification access") { c.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
        if (!Ai.ready()) Tile(onClick = settings) { Head("AI isn’t set up"); Small("Short messages still appear here. Long ones need an AI key.") }
        if (Store.summaries.isEmpty()) Small("Nothing yet. New messages from your chosen apps will appear here.")
        Store.summaries.forEach { s -> Tile { Row { Text(s.who.ifEmpty { s.app }, Modifier.weight(1f), fontWeight = FontWeight.Medium); Small(clock(s.at)) }; Text(s.text); Small(s.app) } }
        if (Store.summaries.isNotEmpty()) Quiet("Clear summaries") { Store.clearSummaries() }
    }
}
@Composable fun AppPicker(done: () -> Unit) {
    val c = LocalContext.current; var find by remember { mutableStateOf("") }
    var all by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    LaunchedEffect(Unit) { all = withContext(Dispatchers.IO) { val pm = c.packageManager
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }.filter { it.first != c.packageName }.sortedBy { it.second.lowercase() } } }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(done) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }; Text("Choose apps", style = MaterialTheme.typography.headlineMedium) }
        Input(find, "Find an app") { find = it }
        LazyColumn { items(all.filter { it.second.contains(find, true) }, { it.first }) { (p, n) -> Toggle(n, null, p in Store.apps) { Store.toggleApp(p) } } }
    }
}

/* Assistant */
@Composable fun AssistantScreen() {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val list = rememberLazyListState(); var text by rememberSaveable { mutableStateOf("") }
    fun send(q: String) { if (q.isBlank() || Chat.busy) return; text = ""; scope.launch { Chat.send(c, q)?.let { if (Store.spoken) c.speak(it) } } }
    val talk = rememberSpeech { send(it) }
    LaunchedEffect(Chat.messages.size, Chat.busy) { if (Chat.messages.isNotEmpty()) list.animateScrollToItem(Chat.messages.size) }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Assistant", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
            if (Provider.entries.count { Ai.ready(it) } > 1) Choice("Council", Chat.council) { Chat.council = !Chat.council }
            if (Chat.messages.isNotEmpty()) TextButton({ Chat.messages.clear() }) { Text("Clear") }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
            if (Chat.messages.isEmpty()) item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Small("Ask anything, or try:")
                listOf("Remind me to drink water in 30 minutes", "Note: my project idea", "Focus for 25 minutes", "Plan my evening").forEach { q -> Quiet(q) { send(q) } } } }
            items(Chat.messages) { m ->
                Box(Modifier.fillMaxWidth(), if (m.mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Column(Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(24.dp)).background(if (m.mine) Cream else Panel).padding(16.dp, 12.dp)) {
                        if (m.from.isNotEmpty() && m.from != "error") Small(m.from)
                        SelectionContainer { Text(m.text, color = if (m.mine) Deep else if (m.from == "error") MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.White) }
                        if (!m.mine && m.from != "error" && m.from != "FS1 X") Row { TextButton({ c.toWrist("Assistant", m.text) }) { Text("To wrist") }; TextButton({ Store.addNote(m.text); c.toast("Saved to notes") }) { Text("Save") }; TextButton({ c.speak(m.text) }) { Text("Speak") } }
                    }
                }
            }
            if (Chat.busy) item { Small("Thinking…") }
        }
        Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Input(text, "Ask FS1 X", Modifier.weight(1f)) { text = it }
            if (text.isBlank()) Quiet("Talk", !Chat.busy) { talk() } else FilledIconButton({ send(text) }, Modifier.size(52.dp), enabled = !Chat.busy) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
        }
    }
}

/* Tools */
@Composable fun ToolsScreen(assistant: () -> Unit) {
    var tool by rememberSaveable { mutableStateOf("") }
    BackHandler(tool.isNotEmpty()) { tool = "" }
    val back: @Composable () -> Unit = { IconButton({ tool = "" }) { Icon(Icons.Default.Close, "Close") } }
    when (tool) {
        "Notes" -> NotesTool(back, assistant); "Reminders" -> RemindersTool(back); "Focus" -> FocusTool(back); "Briefing" -> BriefingTool(back); "Translator" -> TranslateTool(back); "AI Eyes" -> EyesTool(back)
        else -> Page("Tools") {
            listOf("Notes" to "Your second brain. Save a thought, ask for it weeks later.", "Reminders" to "A buzz at the right time.", "Focus" to "A timer that can silence your phone.", "Briefing" to "Your day in a few lines.",
                "Translator" to "Speak, and read it in another language.", "AI Eyes" to "Ask about a photo.").forEach { (n, d) -> Tile(onClick = { tool = n }) { Head(n); Small(d) } }
        }
    }
}
@Composable fun NotesTool(back: @Composable () -> Unit, assistant: () -> Unit) {
    val c = LocalContext.current; var text by rememberSaveable { mutableStateOf("") }; val talk = rememberSpeech { Store.addNote(it) }
    fun ask(q: String) { if (!Store.useNotes) { c.toast("Turn on “Let the assistant read my notes” first"); return }; assistant(); CoroutineScope(Dispatchers.Main).launch { Chat.send(c, q) } }
    Page("Notes", action = back) {
        Input(text, "A thought to keep", lines = 2) { text = it }
        Wrap { Go("Save", text.isNotBlank()) { Store.addNote(text); text = "" }; Quiet("Speak it") { talk() } }
        Tile { Toggle("Let the assistant read my notes", "Your notes are then sent to ${Store.provider.title} with each question.", Store.useNotes) { Store.notesInChat(it) }
            if (Store.notes.isNotEmpty()) Wrap { Quiet("Quiz me") { ask("Ask me one short quiz question based on my saved notes. Don’t give the answer until I reply.") }; Quiet("Find promises") { ask("Look through my saved notes and list anything I said I would do, with dates if there are any.") } } }
        if (Store.notes.isEmpty()) Small("No notes yet.")
        Store.notes.forEach { n -> Tile { SelectionContainer { Text(n.text) }; Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Small(dayClock(n.id)) }; TextButton({ c.toWrist("Note", n.text) }) { Text("To wrist") }; IconButton({ Store.removeNote(n) }) { Icon(Icons.Default.Delete, "Delete note") } } } }
    }
}
@Composable fun RemindersTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var text by rememberSaveable { mutableStateOf("") }
    fun add(at: Long) { if (!Wrist.allowed(c)) c.toast("Allow notifications in Settings, or the reminder can’t appear"); Store.addReminder(text, at); text = "" }
    Page("Reminders", action = back) {
        Input(text, "Remind me to") { text = it }
        Wrap {
            listOf(10 to "10 min", 30 to "30 min", 60 to "1 hour").forEach { (m, n) -> Go(n, text.isNotBlank()) { add(System.currentTimeMillis() + m * 60_000L) } }
            Quiet("Pick a time", text.isNotBlank()) { val n = Calendar.getInstance(); TimePickerDialog(c, { _, h, m -> val t = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0) }; if (t.timeInMillis <= System.currentTimeMillis()) t.add(Calendar.DAY_OF_YEAR, 1); add(t.timeInMillis) }, n.get(Calendar.HOUR_OF_DAY), n.get(Calendar.MINUTE), DateFormat.is24HourFormat(c)).show() }
        }
        if (!Alarms.exact(c)) Tile { Small("Android may deliver reminders a few minutes late unless you allow exact alarms."); if (Build.VERSION.SDK_INT >= 31) Quiet("Allow exact alarms") { c.open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + c.packageName))) } }
        if (Store.reminders.isEmpty()) Small("No reminders set.")
        Store.reminders.forEach { r -> Tile { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(r.text); Small(dayClock(r.at)) }; IconButton({ Store.removeReminder(r.id) }) { Icon(Icons.Default.Delete, "Delete reminder") } } } }
    }
}
@Composable fun FocusTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var min by rememberSaveable { mutableIntStateOf(25) }; var quiet by rememberSaveable { mutableStateOf(false) }
    Page("Focus", action = back) {
        if (Store.focusEnds > 0) Tile { Head("Focus is running"); Small("It ends at ${clock(Store.focusEnds)}."); Go("Stop now") { Focus.stop(c) } }
        else {
            Wrap { listOf(15, 25, 45, 60, 90).forEach { m -> Choice("$m min", min == m) { min = m } } }
            Tile { Toggle("Silence my phone", "Uses Do Not Disturb, then turns it off again at the end.", quiet) { if (it && !Focus.canSilence(c)) { c.toast("Allow FS1 X to use Do Not Disturb, then come back"); c.open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) } else quiet = it } }
            Go("Start $min minutes") { Focus.start(c, min, quiet) }
        }
    }
}
@Composable fun BriefingTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var out by rememberSaveable { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Store.calendarInChat(it) }
    val plain = (Agenda.today(c).takeIf { Store.useCalendar }.orEmpty().map { "${clock(it.first)} ${it.second}" } + Store.reminders.filter { it.at < System.currentTimeMillis() + 86_400_000 }.map { "${clock(it.at)} ${it.text}" } + listOfNotNull(Store.weather.second.ifEmpty { null })).joinToString("\n")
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
    Page("Settings", action = { IconButton(back) { Icon(Icons.Default.Close, "Close settings") } }) {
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
        Tile { Head("Assistant"); Toggle("Speak replies aloud", null, Store.spoken) { Store.speakReplies(it) }; Toggle("Let it read my notes", "Sent to your AI provider with each question.", Store.useNotes) { Store.notesInChat(it) } }
        Tile { Head("Phone permissions"); Wrap {
            Quiet("Notifications") { if (Build.VERSION.SDK_INT >= 33 && !Wrist.allowed(c)) notify.launch(Manifest.permission.POST_NOTIFICATIONS) else c.open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)) }
            Quiet("Notification access") { c.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            Quiet("App info") { c.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName))) } } }
        Tile { Head("Watch log"); Small("FS1 X can ask your watch for its battery and today’s readings, ask it to call out, show a message on it, and send it a face you choose. It changes nothing else on the watch."); SelectionContainer { Text(WatchLink.log.takeLast(12).joinToString("\n").ifEmpty { "Nothing yet" }, style = MaterialTheme.typography.bodySmall) }; if (WatchLink.log.isNotEmpty()) Quiet("Share log") { c.share("FS1 X 1.0, Android ${Build.VERSION.RELEASE}\n" + WatchLink.log.joinToString("\n")) } }
        Tile { Head("Your data"); Small("Notes, summaries, faces and keys stay on this phone and are left out of backups."); Quiet("Delete everything") { wipe = true } }
    }
    if (wipe) AlertDialog({ wipe = false }, { TextButton({ Store.wipe(); wipe = false; c.toast("Everything deleted") }) { Text("Delete") } }, dismissButton = { TextButton({ wipe = false }) { Text("Keep") } }, title = { Text("Delete everything?") }, text = { Text("This removes your notes, reminders, summaries, saved faces and AI keys. It can’t be undone.") })
}
