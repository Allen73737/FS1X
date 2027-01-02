package dev.fs1x.companion

import android.Manifest
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*

/** The phone's own light. It needs no permission. */
object Torch {
    var on by mutableStateOf(false); private set
    private var watching = false
    fun flip(c: Context): Boolean = try {
        val m = c.applicationContext.getSystemService(CameraManager::class.java)
        val id = m.cameraIdList.first { m.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        if (!watching) { watching = true; m.registerTorchCallback(object : CameraManager.TorchCallback() { override fun onTorchModeChanged(x: String, lit: Boolean) { if (x == id) on = lit } }, Handler(Looper.getMainLooper())) }
        m.setTorchMode(id, !on); on = !on; true
    } catch (e: Exception) { false }
}

@Composable private fun Clock() {
    val c = LocalContext.current; var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { now = Date(); delay(1000 - System.currentTimeMillis() % 1000) } }
    val time = SimpleDateFormat(if (DateFormat.is24HourFormat(c)) "H:mm" else "h:mm", Locale.getDefault()).format(now)
    // Sized from the screen, so the time always fits on one line.
    val size = with(LocalDensity.current) { (LocalConfiguration.current.screenWidthDp * .3f).coerceAtMost(140f).dp.toSp() }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Rolling(time, MaterialTheme.typography.headlineLarge.merge(TextStyle(fontSize = size, lineHeight = size * 1.05f, fontWeight = FontWeight(250), letterSpacing = size * -.03f, fontFeatureSettings = "tnum")))
        Text(SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(now), style = MaterialTheme.typography.titleLarge)
    }
}

val HOME_CARDS = listOf("Phone apps", "Right now", "Classes", "Habits", "Steps", "Heart, oxygen, sleep", "Weather", "Coming up", "Countdowns", "Lists")
@Composable fun HomeScreen(settings: () -> Unit, go: (Int) -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope()
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) WatchLink.connect(c) else c.toast("FS1 X needs Nearby devices to reach your watch") }
    fun connect() { if (Build.VERSION.SDK_INT >= 31) allow.launch(Manifest.permission.BLUETOOTH_CONNECT) else WatchLink.connect(c) }
    var city by remember { mutableStateOf(Store.city) }; var editCity by remember { mutableStateOf(false) }; var loading by remember { mutableStateOf(false) }
    fun weather(name: String, quiet: Boolean = false) { if (name.isBlank() || loading) return; loading = true; scope.launch { try { val n = name.trim(); Store.setWeather(n, Weather.load(n, Store.place.takeIf { n == Store.city })); editCity = false } catch (e: AiError) { if (!quiet) c.toast(e.message!!) } finally { loading = false } } }
    LaunchedEffect(Unit) { if (Store.city.isNotEmpty() && System.currentTimeMillis() - Store.weatherAt > 20 * 60_000) weather(Store.city, quiet = true) }
    val events = remember(Store.useCalendar) { if (Store.useCalendar) Agenda.today(c) else emptyList() }
    val ready = WatchLink.state == Link.Ready; val scroll = rememberScrollState(); val cascade = remember { Cascade() }
    val half = Modifier.fillMaxHeight()

    CompositionLocalProvider(LocalCascade provides cascade) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 18.dp).padding(top = 14.dp).navigationBarsPadding().padding(bottom = 150.dp), Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("FS1 X", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); Round("search", "Search") { Route.app = "Search" }; Spacer(Modifier.width(8.dp)); Round("set", "Settings", settings) }
            // The light flows in the space under the time. The clock drifts slower than the cards and fades as they rise over it.
            Box(Modifier.fillMaxWidth().height(410.dp).padding(top = 18.dp).graphicsLayer { translationY = scroll.value * .45f; alpha = 1f - (scroll.value / 700f).coerceIn(0f, 1f); val s = 1f - (scroll.value / 3200f).coerceIn(0f, .18f); scaleX = s; scaleY = s }, Alignment.TopCenter) { Clock() }
            if ("Phone apps" !in Store.hidden) PinnedApps()
            if ("Right now" !in Store.hidden) NowStack(events)

            Tile {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ring(Store.battery?.div(100f), Modifier.size(104.dp)) { Text(Store.battery?.let { "$it%" } ?: "--", fontSize = 28.sp, fontWeight = FontWeight(300)) }
                    Column(Modifier.weight(1f).padding(start = 18.dp), Arrangement.spacedBy(2.dp)) {
                        Text(WatchLink.status, style = MaterialTheme.typography.titleLarge)
                        Small(if (Store.batteryAt > 0) "Battery read ${dayClock(Store.batteryAt)}" else "Battery not read yet")
                        Power.hoursLeft(Store.levels)?.let { Small("About ${Power.text(it)} left, going by your readings", Cream) }
                    }
                }
                Wrap { when (WatchLink.state) {
                    Link.Off -> Go("Connect", onClick = ::connect)
                    Link.Connecting -> Quiet("Cancel") { WatchLink.disconnect() }
                    Link.Ready -> { Go("Refresh", WatchLink.faceSent == null) { WatchLink.askBattery() }; Quiet("Disconnect", WatchLink.faceSent == null) { WatchLink.disconnect() } }
                } }
                if (WatchLink.state == Link.Off) Small("If it doesn’t connect, close and reopen Fastrack Smart World, then try again. When Fastrack isn’t running, the watch may end the connection after about a minute.")
                WatchLink.faceSent?.let { Small("Sending a face, ${(it * 100).toInt()}%") }
            }

            Row(Modifier.fillMaxWidth().arrive().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                Tog("find", "Find watch", false, Modifier.weight(1f).then(half), ready && WatchLink.faceSent == null) { c.toast(if (WatchLink.find()) "Asked your watch to call out" else "Couldn’t reach the watch. Try again.") }
                Tog("bell", "Messages to watch", Store.direct, Modifier.weight(1f).then(half)) { Store.direct(!Store.direct) }
                Tog("torch", "Torch", Torch.on, Modifier.weight(1f).then(half)) { if (!Torch.flip(c)) c.toast("The torch isn’t available right now") }
            }

            AnimatedVisibility(Store.focusEnds > 0) {
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }; LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
                val left = ((Store.focusEnds - now) / 1000).coerceAtLeast(0)
                Tile { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Small("Focus"); Rolling("%d:%02d".format(left / 60, left % 60), TextStyle(fontSize = 46.sp, fontWeight = FontWeight(250), fontFeatureSettings = "tnum")) }; Quiet("Stop") { Focus.stop(c) } } }
            }

            if (Store.lessons.isNotEmpty() && "Classes" !in Store.hidden) {
                var now by remember { mutableStateOf(java.time.LocalDateTime.now()) }; LaunchedEffect(Unit) { while (true) { now = java.time.LocalDateTime.now(); delay(15_000) } }
                val on = Lessons.now(Store.lessons, now); val next = Lessons.starts(Store.lessons, now).firstOrNull()?.takeIf { it.second.toLocalDate() == now.toLocalDate() }?.first
                if (on != null || next != null) Tile(onClick = { Route.app = "Timetable" }) { on?.let { Head(it.name); Small("Now, until ${minuteText(it.to)}" + if (it.place.isEmpty()) "" else ", ${it.place}", Cream) }; next?.let { if (on == null) Head(it.name); Small((if (on == null) "At ${minuteText(it.from)}" else "Then ${it.name} at ${minuteText(it.from)}") + if (it.place.isEmpty()) "" else ", ${it.place}") } }
            }
            Store.workout?.let { w -> Tile(onClick = { go(3) }) { Head("${w.kind} in progress"); Small("Started at ${clock(w.since)}. Open Workout in Apps to finish it.") } }
            if (Store.habits.isNotEmpty() && "Habits" !in Store.hidden) Tile { Head("Habits"); Store.habits.forEach { saved -> val h = saved.on(Store.day())
                Row(verticalAlignment = Alignment.CenterVertically) { Ring(h.count / h.goal.toFloat(), Modifier.size(50.dp), 5.dp) { if (h.count >= h.goal) Glyph("spark", "Done", 20.dp, Cream) }; Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(h.name); Small("${h.count} of ${h.goal}") }; Round("plus", "Add one to ${h.name}") { Store.count(h, 1) } } } }

            val r = WatchLink.today; val steps = r?.steps
            if ("Steps" !in Store.hidden) Tile {
                Text("Steps", color = Soft); Big(steps?.let { "%,d".format(it) } ?: "--")
                val part by animateFloatAsState(((steps ?: 0) / Store.goal.toFloat()).coerceIn(0f, 1f), spring(.7f, 50f), label = "steps")
                Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Field)) { Box(Modifier.fillMaxWidth(part).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(Brush.horizontalGradient(listOf(Aqua, Cream, Coral)))) }
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Small("Goal %,d".format(Store.goal)) }; TextButton({ Store.aim(Store.goal - 1000) }) { Text("Lower") }; TextButton({ Store.aim(Store.goal + 1000) }) { Text("Raise") } }
                Small(if (r == null) WatchLink.todayNote else "Read ${dayClock(WatchLink.todayAt)}")
            }
            if ("Heart, oxygen, sleep" !in Store.hidden) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Tile(Modifier.weight(1f)) { Glyph("heart", tint = Coral); Text("Heart", color = Soft); Text(r?.heartRate?.toString() ?: "--", fontSize = 30.sp, fontWeight = FontWeight(300)) }
                Tile(Modifier.weight(1f)) { Glyph("air", tint = Aqua); Text("Oxygen", color = Soft); Text(r?.oxygen?.let { "$it%" } ?: "--", fontSize = 30.sp, fontWeight = FontWeight(300)) }
                Tile(Modifier.weight(1f)) { Glyph("moon", tint = Cream); Text("Sleep", color = Soft); Text(r?.sleepMinutes?.let { "${it / 60}h ${it % 60}" } ?: "--", fontSize = 24.sp, lineHeight = 38.sp, fontWeight = FontWeight(300), maxLines = 1, softWrap = false) }
            }
            if (r != null && "Heart, oxygen, sleep" !in Store.hidden) Small("Heart, oxygen and sleep haven’t been compared with the watch’s own screen yet. Don’t rely on them for your health.")

            if ("Weather" !in Store.hidden) Tile {
                if (Store.weatherNow.first.isNotEmpty() && !editCity) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Big(Store.weather.first) }; Glyph(Store.sky?.let { Weather.icon(it.code) } ?: "cloud", size = 44.dp, tint = Aqua) }; Small(Store.weather.second); Small("Read at ${clock(Store.weatherAt)}"); Wrap { Go("Forecast") { Route.app = "Weather" }; Quiet("Change city") { editCity = true } } }
                else if (Store.city.isNotEmpty() && !editCity) { Head("Weather"); Small(if (loading) "Loading the weather for ${Store.city}…" else "Couldn’t update the weather for ${Store.city}."); Wrap { Go("Try again", !loading) { weather(Store.city) }; Quiet("Change city") { editCity = true } } }
                else { Head("Weather"); Input(city, "Your city") { city = it }; Small("Only the city is sent, to Open-Meteo."); Go(if (loading) "Loading…" else "Show weather", !loading) { weather(city) } }
            }
            if ((events.isNotEmpty() || Store.reminders.isNotEmpty()) && "Coming up" !in Store.hidden) Tile { Head("Coming up"); events.take(4).forEach { Text("${clock(it.first)}  ${it.second}") }; Store.reminders.take(4).forEach { Text("${dayClock(it.at)}  ${it.text}") } }
            val today = Store.day(); val soon = Store.events.map { it to it.next(today) - today }.filter { it.second in 0..30 }.sortedBy { it.second }.take(3); val open = Store.tasks.filter { !it.done }
            if (soon.isNotEmpty() && "Countdowns" !in Store.hidden) Tile(onClick = { Route.app = "Countdowns" }) { Head("Countdowns"); soon.forEach { (e, n) -> Row { Text(e.name, Modifier.weight(1f)); Text(away(n), color = Cream) } } }
            if (open.isNotEmpty() && "Lists" !in Store.hidden) Tile(onClick = { Route.app = "Lists" }) { Head(if (open.size == 1) "One thing to do" else "${open.size} things to do"); open.take(4).forEach { Text(it.text) } }
            if (!Ai.ready()) Tile(onClick = settings) { Head("Set up AI"); Small("Add your own key to use summaries, the assistant, translation and AI faces.") }
            if (!Store.summariesOn) Tile(onClick = { go(1) }) { Head("Set up message summaries"); Small("Choose which apps FS1 X may read.") }
        }
    }
}
