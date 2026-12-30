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
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.*

val Teal = Color(0xFF12494D); val Deep = Color(0xFF0B2325); val Panel = Color(0xFF0C3639); val Field = Color(0xFF0A2D30)
val Cream = Color(0xFFFFE9D6); val Coral = Color(0xFFFF7E6B); val Aqua = Color(0xFF5FD4E0); val Soft = Color(0xFFD3E8E7)

class MainActivity : ComponentActivity() {
    private var voice: TextToSpeech? = null
    private var voiceReady = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        voice = TextToSpeech(applicationContext) { voiceReady = it == TextToSpeech.SUCCESS }
        setContent { Look { Shell() } }
    }
    fun speak(t: String) { if (voiceReady) voice?.speak(t.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_FLUSH, null, "fs1x") else toast("Spoken replies aren’t available on this phone") }
    override fun onDestroy() { voice?.shutdown(); if (isFinishing) WatchLink.disconnect(); super.onDestroy() }
}

fun Context.toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
fun Context.speak(t: String) { (this as? MainActivity)?.speak(t) }
fun Context.open(i: Intent) = try { startActivity(i) } catch (e: Exception) { toast("Your phone can’t open that screen") }
fun Context.share(t: String) = open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Share"))
fun Context.toWrist(title: String, t: String) = toast(if (Store.direct) { WatchLink.notify(this, title, t); "Sending to your watch" } else if (Wrist.send(this, title, t)) "Sent as a phone notification. Your watch shows it if Fastrack passes it on." else "Allow notifications for FS1 X first, in Settings")

@OptIn(ExperimentalTextApi::class)
@Composable fun Look(content: @Composable () -> Unit) {
    val c = LocalContext.current
    val outfit = remember { FontFamily(listOf(250, 400, 500).map { Font("fonts/outfit.ttf", c.assets, FontWeight(it), FontStyle.Normal, FontVariation.Settings(FontVariation.weight(it))) }) }
    val d = Typography()
    fun TextStyle.o() = copy(fontFamily = outfit)
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Cream, onPrimary = Deep, secondary = Coral, onSecondary = Deep, background = Teal, onBackground = Color.White, surface = Teal, onSurface = Color.White,
            surfaceVariant = Panel, onSurfaceVariant = Soft, surfaceContainer = Deep, surfaceContainerHigh = Panel, surfaceContainerHighest = Field, secondaryContainer = Cream, onSecondaryContainer = Deep, outline = Color(0xFF6F9C9D), error = Color(0xFFFFB4A6)),
        typography = Typography(headlineLarge = d.headlineLarge.o(), headlineMedium = d.headlineMedium.o(), titleLarge = d.titleLarge.o(), titleMedium = d.titleMedium.o().copy(fontSize = 18.sp), titleSmall = d.titleSmall.o(),
            bodyLarge = d.bodyLarge.o(), bodyMedium = d.bodyMedium.o().copy(fontSize = 15.sp), bodySmall = d.bodySmall.o().copy(fontSize = 14.sp), labelLarge = d.labelLarge.o().copy(fontSize = 15.sp), labelMedium = d.labelMedium.o(), labelSmall = d.labelSmall.o())
    ) { Surface(color = Teal, contentColor = Color.White, modifier = Modifier.fillMaxSize()) { content() } }
}

@Composable fun Shell() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val tabs = listOf("Home" to Icons.Default.Home, "Messages" to Icons.Default.Email, "Assistant" to Icons.Default.Star, "Tools" to Icons.Default.Build, "Studio" to Icons.Default.Edit)
    BackHandler(settings || tab != 0) { if (settings) settings = false else tab = 0 }
    Scaffold(containerColor = Teal, bottomBar = {
        NavigationBar(containerColor = Deep) {
            tabs.forEachIndexed { i, (n, icon) -> NavigationBarItem(!settings && tab == i, { tab = i; settings = false }, { Icon(icon, null) }, label = { Text(n, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(indicatorColor = Cream, selectedIconColor = Deep, selectedTextColor = Cream, unselectedIconColor = Soft, unselectedTextColor = Soft)) }
        }
    }) { pad ->
        Box(Modifier.padding(pad).consumeWindowInsets(pad).imePadding().fillMaxSize()) {
            if (settings) SettingsScreen { settings = false }
            else when (tab) { 0 -> HomeScreen({ settings = true }) { tab = it }; 1 -> MessagesScreen { settings = true }; 2 -> AssistantScreen(); 3 -> ToolsScreen { tab = 2 }; else -> StudioScreen() }
        }
    }
}

/* Shared pieces */
@Composable fun Page(title: String, sub: String? = null, action: (@Composable () -> Unit)? = null, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(top = 12.dp, bottom = 28.dp), Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() }); if (sub != null) Text(sub, color = Soft, style = MaterialTheme.typography.bodyMedium) }
            action?.invoke()
        }
        body()
    }
}
@Composable fun Tile(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, body: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Panel)
    Column((if (onClick != null) m.clickable(onClick = onClick) else m).padding(18.dp), Arrangement.spacedBy(8.dp), content = body)
}
@Composable fun Small(t: String, color: Color = Soft) = Text(t, color = color, style = MaterialTheme.typography.bodyMedium)
@Composable fun Head(t: String) = Text(t, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
@Composable fun Go(t: String, enabled: Boolean = true, onClick: () -> Unit) = Button(onClick, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) { Text(t) }
@Composable fun Quiet(t: String, enabled: Boolean = true, onClick: () -> Unit) = FilledTonalButton(onClick, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp), colors = ButtonDefaults.filledTonalButtonColors(Color(0xFF1B565A), Color.White)) { Text(t) }
@Composable fun Toggle(title: String, sub: String?, on: Boolean, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clickable { set(!on) }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(title); if (sub != null) Small(sub) }
    Switch(on, set, colors = SwitchDefaults.colors(checkedTrackColor = Coral, checkedThumbColor = Color.White, uncheckedTrackColor = Field))
}
@Composable fun Input(value: String, label: String, modifier: Modifier = Modifier.fillMaxWidth(), lines: Int = 1, change: (String) -> Unit) = OutlinedTextField(value, change, modifier, label = { Text(label) }, minLines = lines, maxLines = maxOf(lines, 5), singleLine = lines == 1, shape = RoundedCornerShape(18.dp),
    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Field, unfocusedContainerColor = Field, unfocusedBorderColor = Color.Transparent, focusedLabelColor = Cream, unfocusedLabelColor = Soft))
@OptIn(ExperimentalLayoutApi::class)
@Composable fun Wrap(body: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { body() }
@Composable fun Choice(t: String, on: Boolean, pick: () -> Unit) = FilterChip(on, pick, { Text(t) }, Modifier.heightIn(min = 44.dp), shape = RoundedCornerShape(22.dp),
    colors = FilterChipDefaults.filterChipColors(containerColor = Color(0xFF1B565A), labelColor = Color.White, selectedContainerColor = Cream, selectedLabelColor = Deep), border = null)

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
        if (!run || android.provider.Settings.Global.getFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { if (last != 0L) t.floatValue += ((it - last) / 1e9f).coerceAtMost(.05f); last = it }
    }
    return t
}
@Composable fun live(): () -> Live {
    val c = LocalContext.current
    val next = remember(Store.useCalendar) { Agenda.today(c).firstOrNull()?.let { clock(it.first) + " " + it.second.take(16) } ?: "No events" }
    return { Live(Calendar.getInstance(), next, Store.battery, Store.weather.first, WatchLink.today?.steps, WatchLink.today?.heartRate) }
}
@Composable fun WatchFace(f: Face, modifier: Modifier, moving: Boolean = false) {
    val t by rememberTime(moving); val now = live()
    Canvas(modifier.aspectRatio(FaceArt.W / FaceArt.H).clip(RoundedCornerShape(percent = 21)).semantics { contentDescription = "Watch face ${f.name}" }) {
        val time = if (moving) t else 3f
        scale(size.width / FaceArt.W, size.height / FaceArt.H, androidx.compose.ui.geometry.Offset.Zero) { drawIntoCanvas { FaceArt.draw(it.nativeCanvas, f, time, now(), if (moving) 72 else 28) } }
    }
}
