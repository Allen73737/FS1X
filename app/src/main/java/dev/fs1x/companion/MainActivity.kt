package dev.fs1x.companion

import android.content.*
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.*

class MainActivity : ComponentActivity() {
    private var voice: TextToSpeech? = null
    private var voiceReady = false
    /** What happens when the phone has finished speaking. */
    private var after: (() -> Unit)? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        voice = TextToSpeech(applicationContext) { voiceReady = it == TextToSpeech.SUCCESS }
        voice?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(id: String?) { }
            override fun onDone(id: String?) { runOnUiThread { val f = after; after = null; if (lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED) f?.invoke() } }
            @Deprecated("Android still asks for it") override fun onError(id: String?) { after = null }
        })
        if (b == null) take(intent)
        Route.shortcuts(this)
        setContent { Look { Shell() } }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); take(i) }
    /** Text shared from another app, or the part of FS1 X a shortcut opens. */
    private fun take(i: Intent?) {
        if (i == null || i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (i.hasCategory(Intent.CATEGORY_HOME)) Route.app = "Home"
        if (i.action == Intent.ACTION_ASSIST) Route.app = "Assistant"
        // Text picked in another app, from the menu Android shows above it.
        if (i.action == Intent.ACTION_PROCESS_TEXT) i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim()?.take(6000)?.let { Route.shared = it }
        if (i.action == Intent.ACTION_SEND) i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()?.take(6000)?.let { Route.shared = it }
        i.getStringExtra("open")?.let { Route.app = it }
    }
    /** Joins the watch again when the owner turns Bluetooth back on. */
    private val radio = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.getIntExtra(android.bluetooth.BluetoothAdapter.EXTRA_STATE, 0) == android.bluetooth.BluetoothAdapter.STATE_ON) WatchLink.shown(c, true) } }
    /** As the home screen, FS1 X can be open twice: once behind the Home button and once from its icon. The watch is let go only when neither is on the screen. */
    private companion object { var visible = 0 }
    override fun onStart() { super.onStart(); visible++; PhoneHome.look(this); CoroutineScope(Dispatchers.Main).launch { PhoneApps.load(applicationContext) }; Gate.back(this); WatchLink.shown(this, true); registerReceiver(radio, IntentFilter(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED)) }
    override fun onStop() { unregisterReceiver(radio); if (--visible == 0) WatchLink.shown(this, false); if (Gate.open && !isChangingConfigurations) Gate.away(); super.onStop() }
    fun speak(t: String, then: (() -> Unit)? = null) { after = then; if (voiceReady) voice?.speak(t.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_FLUSH, null, "fs1x") else toast("Spoken replies aren’t available on this phone") }
    override fun onDestroy() { voice?.shutdown(); if (isFinishing && visible == 0) WatchLink.close(); super.onDestroy() }
}

fun Context.toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
fun Context.speak(t: String, then: (() -> Unit)? = null) { (this as? MainActivity)?.speak(t, then) }
fun Context.open(i: Intent) = try { startActivity(i) } catch (e: Exception) { toast("Your phone can’t open that screen") }
fun Context.share(t: String) = open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Share"))
fun Context.toWrist(title: String, t: String) = toast(if (Store.direct) { WatchLink.notify(this, title, t); "Sending to your watch" } else if (Wrist.send(this, title, t)) "Sent as a phone notification. Your watch shows it if Fastrack passes it on." else "Allow notifications for FS1 X first, in Settings")

private val TABS = listOf("Home" to "face", "Messages" to "bell", "Assistant" to "spark", "Apps" to "grid", "Studio" to "brush")
private const val SETTINGS = 5

@Composable fun Shell() {
    var tab by rememberSaveable { mutableIntStateOf(0) }; var settings by rememberSaveable { mutableStateOf(false) }
    val screen = if (settings) SETTINGS else tab; val kept = rememberSaveableStateHolder()
    // The light opens once when the app starts.
    var woke by rememberSaveable { mutableStateOf(false) }; LaunchedEffect(Unit) { woke = true }
    // Decided once, so the first battery reading doesn't close the welcome half way.
    var greet by rememberSaveable { mutableStateOf(!Store.welcomed) }
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val working = Chat.busy || WatchLink.state == Link.Connecting || WatchLink.faceSent != null
    LaunchedEffect(Route.app) { when (Route.app) { "" -> {}; "Home" -> { settings = false; tab = 0; Route.app = "" }; "Assistant" -> { settings = false; tab = 2; Route.app = "" }; "Messages" -> { settings = false; tab = 1; Route.app = "" }; else -> { settings = false; tab = 3 } } }
    BackHandler(PhoneHome.chosen) { } // there is nothing behind a home screen
    BackHandler(settings || tab != 0) { if (settings) settings = false else tab = 0 }
    // A locked app also keeps its words from screen readers.
    Box(Modifier.fillMaxSize().background(Night)) {
        LivingLight(
            when (screen) { 0 -> Store.face.shape; 1 -> "Veil"; 2 -> "Bloom"; 3 -> "Galaxy"; 4 -> "Aurora"; else -> "Column" },
            if (!woke) 0f else when (screen) { 0 -> 1f; 2 -> if (Chat.messages.isEmpty()) .6f else .35f; 4 -> .15f; else -> .42f },
            when (screen) { 0 -> .46f; 2 -> .34f; 3 -> .6f; else -> .5f }, if (working) 4f else 1f, if (!woke) .2f else if (screen == 0) .5f else 1f)
        AnimatedContent(screen, Modifier.fillMaxSize().then(if (Store.locked && !Gate.open) Modifier.clearAndSetSemantics { } else Modifier).statusBarsPadding().imePadding(), transitionSpec = {
            val d = if (targetState > initialState) 1 else -1
            (fadeIn(tween(280, 80)) + scaleIn(spring(.78f, 300f), .88f) + slideInHorizontally(spring(.82f, 300f)) { it / 4 * d }) togetherWith
                (fadeOut(tween(170)) + scaleOut(tween(260), .92f) + slideOutHorizontally(tween(260)) { -it / 5 * d }) using SizeTransform(false)
        }, label = "screen") { s ->
            kept.SaveableStateProvider(s) {
                when (s) { 0 -> HomeScreen({ settings = true }) { tab = it }; 1 -> MessagesScreen { settings = true }; 2 -> AssistantScreen(); 3 -> AppsScreen { tab = 2 }; 4 -> StudioScreen(); else -> SettingsScreen { settings = false } }
            }
        }
        AnimatedVisibility(!typing, Modifier.align(Alignment.BottomCenter), slideInVertically(spring(.7f, 300f)) { it } + fadeIn(), slideOutVertically { it } + fadeOut()) {
            Dock(if (settings) -1 else tab) { tab = it; settings = false }
        }
        val shut = Store.locked && !Gate.open
        val window = (LocalContext.current as? android.app.Activity)?.window; LaunchedEffect(Store.locked) { window?.setFlags(if (Store.locked) android.view.WindowManager.LayoutParams.FLAG_SECURE else 0, android.view.WindowManager.LayoutParams.FLAG_SECURE) }
        if (greet) Welcome { Store.welcome(); greet = false }
        if (Route.shared.isNotEmpty() && !shut) SharedText()
        if (shut) LockScreen()
    }
}

/** The bar at the bottom. The chosen screen opens up into a pill with its name. */
@Composable private fun Dock(now: Int, pick: (Int) -> Unit) = Row(Modifier.navigationBarsPadding().padding(bottom = 12.dp).clip(RoundedCornerShape(34.dp)).background(Color(0xFF1D2123)).padding(7.dp), Arrangement.Start, Alignment.CenterVertically) {
    TABS.forEachIndexed { i, (name, icon) ->
        val on = i == now; val fill by animateColorAsState(if (on) Cream else Color(0xFF1D2123), label = "fill"); val ink by animateColorAsState(if (on) Deep else Soft, label = "ink")
        Row(Modifier.press(RoundedCornerShape(27.dp), fill, kind = Role.Tab) { pick(i) }.semantics { selected = on; if (!on) contentDescription = name }.height(54.dp).padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(icon, size = 26.dp, tint = ink)
            AnimatedVisibility(on, enter = expandHorizontally(spring(.7f, 400f)) + fadeIn(tween(200, 90)), exit = shrinkHorizontally(spring(1f, 500f)) + fadeOut(tween(90))) { Text(name, Modifier.padding(start = 8.dp, end = 3.dp), color = Deep, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/** Uses the phone's own speech screen, so FS1 X never needs microphone access. */
@Composable fun rememberSpeech(got: (String) -> Unit): () -> Unit {
    val c = LocalContext.current; val latest by rememberUpdatedState(got)
    val l = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { latest(it) } }
    return { try { l.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)) } catch (e: ActivityNotFoundException) { c.toast("No speech app found. Use the mic on your keyboard.") } }
}

/** Seconds since this appeared; stands still when the phone's animations are turned off. */
@Composable fun rememberTime(run: Boolean = true): State<Float> {
    val c = LocalContext.current; val t = remember { mutableFloatStateOf(3f) }
    LaunchedEffect(run) {
        if (!run || still(c)) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { if (last != 0L) t.floatValue += ((it - last) / 1e9f).coerceAtMost(.05f); last = it }
    }
    return t
}
@Composable fun live(): () -> Live {
    val c = LocalContext.current
    val next = remember(Store.useCalendar) { (if (Store.useCalendar) Agenda.today(c) else emptyList()).firstOrNull()?.let { clock(it.first) + " " + it.second.take(16) } ?: "No events" }
    return { Live(Calendar.getInstance(), next, Store.battery, Store.weatherNow.first, WatchLink.today?.steps, WatchLink.today?.heartRate, Store.goal) }
}
@Composable fun WatchFace(f: Face, modifier: Modifier, moving: Boolean = false) {
    val t = rememberTime(moving); val now = live()
    Canvas(modifier.aspectRatio(FaceArt.W / FaceArt.H).clip(RoundedCornerShape(percent = 21)).semantics { contentDescription = "Watch face ${f.name}" }) {
        val time = if (moving) t.value else 3f
        scale(size.width / FaceArt.W, size.height / FaceArt.H, Offset.Zero) { drawIntoCanvas { FaceArt.draw(it.nativeCanvas, f, time, now(), if (moving) 72 else 28) } }
    }
}
