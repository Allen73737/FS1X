package dev.fs1x.companion

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/* One idea, from design/prototype.html: a single light lives behind the whole app and changes shape for every screen. */

val Night = Color.Black; val Deep = Color(0xFF0B0D0E); val Panel = Color(0xFF16191B); val Field = Color(0xFF23292C); val Soft = Color(0xFFB4BBBE)

/** Lifts a dark colour until text on it, or in it, can be read. */
private fun readable(c: Color, least: Float): Color { var x = c; var n = 0; while (x.luminance() < least && n++ < 20) x = lerp(x, Color.White, .12f); return x }
private val tones by derivedStateOf { Store.face.colors.map { Color(Face.argb(it)) } }
/** The app wears the colours of the chosen face. */
val Aqua: Color get() = readable(tones[0], .25f)
val Cream: Color get() = readable(tones[1], .5f)
val Coral: Color get() = readable(tones[2], .25f)

@OptIn(ExperimentalTextApi::class)
@Composable fun Look(content: @Composable () -> Unit) {
    val c = LocalContext.current
    val outfit = remember { FontFamily(listOf(250, 300, 400, 500, 600).map { Font("fonts/outfit.ttf", c.assets, FontWeight(it), FontStyle.Normal, FontVariation.Settings(FontVariation.weight(it))) }) }
    val d = Typography()
    fun TextStyle.o() = copy(fontFamily = outfit)
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Cream, onPrimary = Deep, secondary = Coral, onSecondary = Deep, background = Night, onBackground = Color.White, surface = Night, onSurface = Color.White,
            surfaceVariant = Panel, onSurfaceVariant = Soft, surfaceContainer = Panel, surfaceContainerHigh = Panel, surfaceContainerHighest = Field, secondaryContainer = Cream, onSecondaryContainer = Deep, outline = Color(0xFF59636A), error = Color(0xFFFFB4A6)),
        typography = Typography(headlineLarge = d.headlineLarge.o(), headlineMedium = d.headlineMedium.o().copy(fontSize = 36.sp, lineHeight = 40.sp, fontWeight = FontWeight(300)), titleLarge = d.titleLarge.o(), titleMedium = d.titleMedium.o().copy(fontSize = 18.sp), titleSmall = d.titleSmall.o(),
            bodyLarge = d.bodyLarge.o(), bodyMedium = d.bodyMedium.o().copy(fontSize = 15.sp), bodySmall = d.bodySmall.o().copy(fontSize = 14.sp), labelLarge = d.labelLarge.o().copy(fontSize = 16.sp), labelMedium = d.labelMedium.o(), labelSmall = d.labelSmall.o())
    ) { Surface(color = Night, contentColor = Color.White, modifier = Modifier.fillMaxSize()) { content() } }
}

/* Icons, drawn with the same strokes as the prototype */
private val PATHS = mapOf(
    "run" to "M13 5a1.5 1.5 0 1 0 3 0 1.5 1.5 0 0 0 -3 0M6 11l4 -3 4 1 -2 5 3 2v5M12 14l-3 2 -4 -1M14 10l2 2h3",
    "rings" to "M5 19V12M10 19V5M15 19V9M20 19v-5",
    "air" to "M3 9h11a2.5 2.5 0 1 0 -2.5 -2.5M3 13h15a2.5 2.5 0 1 1 -2.5 2.5M3 17h8a2 2 0 1 1 -2 2",
    "bell" to "M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 21h4",
    "watch2" to "M12 8v5M12 21a8 8 0 1 0 0 -16 8 8 0 0 0 0 16zM10 2h4M18.5 6.5l1.5 -1.5",
    "globe" to "M12 21a9 9 0 1 0 0 -18 9 9 0 0 0 0 18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3 -3 15 0 18",
    "calc" to "M6 3h12v18H6zM9 7h6M9 12h.01M12 12h.01M15 12h.01M9 16h.01M12 16h.01M15 16h.01",
    "find" to "M8 3h8v18H8zM3 9v6M21 9v6M11 18h2",
    "cam" to "M4 8h4l1.5 -2h5L16 8h4v11H4zM12 16.5a3 3 0 1 0 0 -6 3 3 0 0 0 0 6z",
    "phone" to "M6 4h3l2 5 -2 1.5a11 11 0 0 0 4.5 4.5L15 13l5 2v3a2 2 0 0 1 -2 2A14 14 0 0 1 4 6a2 2 0 0 1 2 -2z",
    "sos" to "M12 4l9 16H3zM12 10v4M12 17h.01",
    "grid" to "M5 5h5v5H5zM14 5h5v5h-5zM5 14h5v5H5zM16.5 14v5M14 16.5h5",
    "code" to "M4 5h16v14H4zM8 10l3 2.5L8 15M13 15h3",
    "step" to "M4 16l5 -5 4 3 7 -8M15 6h5v5",
    "bolt" to "M13 3L6 13h5l-1 8 7 -10h-5z",
    "spark" to "M12 3c1 6 3 8 9 9 -6 1 -8 3 -9 9 -1 -6 -3 -8 -9 -9 6 -1 8 -3 9 -9z",
    "heart" to "M12 20S4 15 4 9a4 4 0 0 1 8 -1 4 4 0 0 1 8 1c0 6 -8 11 -8 11z",
    "cloud" to "M7 18a4 4 0 0 1 -.5 -8A6 6 0 0 1 18 9.5a4.3 4.3 0 0 1 -.5 8.5z",
    "rain" to "M7 15a4 4 0 0 1 -.5 -8A6 6 0 0 1 18 6.5a4.3 4.3 0 0 1 -.5 8.5zM8 18l-1 3M12 18l-1 3M16 18l-1 3",
    "snow" to "M12 3v18M4.2 7.5l15.6 9M19.8 7.5l-15.6 9M9.5 4.5L12 7l2.5 -2.5M9.5 19.5L12 17l2.5 2.5",
    "note" to "M9 18V6l10 -2v12M9 18a2.5 2.5 0 1 1 -5 0 2.5 2.5 0 0 1 5 0zM19 16a2.5 2.5 0 1 1 -5 0 2.5 2.5 0 0 1 5 0z",
    "time" to "M12 8v5l3 2M12 21a8 8 0 1 0 0 -16 8 8 0 0 0 0 16zM9 2h6",
    "cal" to "M5 5h14v15H5zM5 10h14M9 3v4M15 3v4",
    "mic" to "M12 3a3 3 0 0 0 -3 3v5a3 3 0 0 0 6 0V6a3 3 0 0 0 -3 -3zM6 11a6 6 0 0 0 12 0M12 17v4",
    "face" to "M8 6V3h8v3M8 18v3h8v-3M7 6h10a1 1 0 0 1 1 1v10a1 1 0 0 1 -1 1H7a1 1 0 0 1 -1 -1V7a1 1 0 0 1 1 -1zM12 9v3h2",
    "set" to "M4 7h9M17 7h3M4 17h3M11 17h9M15 9.2a2.2 2.2 0 1 0 0 -4.4 2.2 2.2 0 0 0 0 4.4zM9 19.2a2.2 2.2 0 1 0 0 -4.4 2.2 2.2 0 0 0 0 4.4z",
    "bt" to "M7 8l10 8 -5 4V4l5 4 -10 8",
    "moon" to "M19 14A8 8 0 0 1 10 5a8 8 0 1 0 9 9z",
    "torch" to "M8 3h8v4l-2 3v11h-4V10L8 7zM8 7h8",
    "vol" to "M5 10v4h3l4 4V6L8 10zM16 9a4 4 0 0 1 0 6",
    "sun" to "M12 16a4 4 0 1 0 0 -8 4 4 0 0 0 0 8zM12 3v1M12 20v1M3 12h1M20 12h1M5.6 5.6l.7 .7M17.7 17.7l.7 .7M5.6 18.4l.7 -.7M17.7 6.3l.7 -.7",
    "brush" to "M4 20l1 -4L16 5l3 3L8 19zM14 7l3 3",
    "close" to "M6 6l12 12M18 6L6 18",
    "back" to "M15 5l-7 7 7 7",
    "bin" to "M5 7h14M10 7V4h4v3M7 7l1 13h8l1 -13M10.5 11v5M13.5 11v5",
    "wave" to "M3 9c3 -5 6 -5 9 0s6 5 9 0M3 15c3 -5 6 -5 9 0s6 5 9 0",
    "play" to "M8 5l11 7 -11 7z",
    "pause" to "M8 5v14M16 5v14",
    "next" to "M6 5l9 7 -9 7zM18 5v14",
    "prev" to "M18 5l-9 7 9 7zM6 5v14",
    "again" to "M19 12a7 7 0 1 1 -2 -5M18 3v4h-4",
    "send" to "M4 12l16 -8 -5 16 -3 -7zM12 13l8 -9",
    "eye" to "M2 12c4 -8 16 -8 20 0 -4 8 -16 8 -20 0zM12 15a3 3 0 1 0 0 -6 3 3 0 0 0 0 6z",
    "plus" to "M12 5v14M5 12h14",
    "lock" to "M6 11h12v9H6zM8 11V8a4 4 0 0 1 8 0v3",
    "check" to "M4 6l2 2 3 -3M4 14l2 2 3 -3M12 7h8M12 15h8",
    "flag" to "M6 21V4M6 5h11l-3 4 3 4H6",
    "book" to "M5 4h6a2 2 0 0 1 1 1 2 2 0 0 1 1 -1h6v14h-6a2 2 0 0 0 -1 1 2 2 0 0 0 -1 -1H5zM12 5v14",
    "compass" to "M12 21a9 9 0 1 0 0 -18 9 9 0 0 0 0 18zM15.5 8.5l-2 5 -5 2 2 -5z",
    "swap" to "M4 8h14l-4 -4M20 16H6l4 4",
    "dice" to "M5 5h14v14H5zM9 9h.01M15 9h.01M12 12h.01M9 15h.01M15 15h.01",
    "search" to "M11 18a7 7 0 1 0 0 -14 7 7 0 0 0 0 14zM16 16l4 4",
    "table" to "M4 5h16v14H4zM4 10h16M10 10v9M15 10v9",
    "cards" to "M9 4h11v13H9zM5 8v12h11",
    "coin" to "M7 5h10M7 9h10M7 5h3a4 4 0 0 1 0 8H7l7 6",
    "drop" to "M12 3c4 5 6 8 6 11a6 6 0 0 1 -12 0c0 -3 2 -6 6 -11z",
    "chart" to "M4 20h16M7 17v-5M12 17V6M17 17v-8",
    "pen" to "M5 4h14v16H5zM8 9h8M8 13h8M8 17h4",
)
fun outline(name: String): Path = PathParser().parsePathString(PATHS.getValue(name)).toPath()
private val drawn = HashMap<String, Path>()
@Composable fun Glyph(name: String, label: String? = null, size: Dp = 26.dp, tint: Color = LocalContentColor.current) {
    val path = remember(name) { drawn.getOrPut(name) { outline(name) } }
    Canvas(Modifier.size(size).then(if (label != null) Modifier.semantics { contentDescription = label; role = Role.Image } else Modifier)) {
        scale(this.size.width / 24f, this.size.height / 24f, Offset.Zero) { drawPath(path, tint, style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

/* Movement */
@Composable fun rememberTick(): () -> Unit { val v = LocalView.current; return remember(v) { { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) } } }

/** Gives under the finger and springs back, like the watch buttons. */
@Composable fun Modifier.press(shape: Shape, fill: Color, enabled: Boolean = true, kind: Role = Role.Button, onClick: () -> Unit): Modifier {
    val touch = remember { MutableInteractionSource() }; val down by touch.collectIsPressedAsState(); val tick = rememberTick()
    val k by animateFloatAsState(if (down) .93f else 1f, spring(.42f, 520f), label = "press")
    return graphicsLayer { scaleX = k; scaleY = k }.clip(shape).background(fill).clickable(touch, LocalIndication.current, enabled, role = kind) { tick(); onClick() }
}

/** Lets the first cards of a screen arrive one after another. Anything that appears later is simply there. */
class Cascade { private val born = SystemClock.uptimeMillis(); private var n = 0; fun wait(): Long = if (SystemClock.uptimeMillis() - born > 450) -1 else 45L * (n++).coerceAtMost(9) }
val LocalCascade = staticCompositionLocalOf<Cascade?> { null }

/** Springs in, then shrinks a little as it leaves the bottom of the screen, like a list on the watch. */
@Composable fun Modifier.arrive(): Modifier {
    val cascade = LocalCascade.current; val wait = remember { cascade?.wait() ?: -1L }
    val k = remember { Animatable(if (wait < 0) 1f else 0f) }; var top by remember { mutableFloatStateOf(0f) }; val screen = LocalView.current.height
    LaunchedEffect(Unit) { if (wait >= 0) { delay(wait); k.animateTo(1f, spring(.68f, 240f)) } }
    return onGloballyPositioned { top = it.positionInRoot().y }.graphicsLayer {
        val edge = if (screen == 0) 1f else ((screen - 84.dp.toPx() - top) / 130.dp.toPx()).coerceIn(0f, 1f)
        val s = (.86f + .14f * k.value) * (.86f + .14f * edge)
        scaleX = s; scaleY = s; alpha = k.value.coerceIn(0f, 1f) * (.25f + .75f * edge); translationY = (1 - k.value) * 60.dp.toPx(); transformOrigin = TransformOrigin(.5f, 0f)
    }
}

/** The light behind everything. [y] is where it sits, 0 at the top and 1 at the bottom. */
@Composable fun LivingLight(shape: String, level: Float, y: Float, energy: Float, size: Float = 1f, modifier: Modifier = Modifier.fillMaxSize()) {
    val c = LocalContext.current; val phase = remember { mutableFloatStateOf(3f) }
    var from by remember { mutableStateOf(shape) }; var to by remember { mutableStateOf(shape) }; val mix = remember { Animatable(1f) }
    LaunchedEffect(shape) { if (shape != to) { from = to; to = shape; mix.snapTo(0f) }; mix.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    val glow by animateFloatAsState(level, tween(700), label = "glow"); val at by animateFloatAsState(y, spring(.8f, 60f), label = "place"); val push = rememberUpdatedState(energy)
    val big by animateFloatAsState(size, spring(.6f, 90f), label = "size")
    LaunchedEffect(Unit) {
        if (still(c)) return@LaunchedEffect
        var last = 0L; var speed = 1f
        while (true) withFrameNanos { if (last != 0L) { val d = ((it - last) / 1e9f).coerceAtMost(.05f); speed += (push.value - speed) * d * 3; phase.floatValue += d * speed }; last = it }
    }
    Canvas(modifier) {
        val k = this.size.width / FaceArt.W * 1.12f; val f = Store.face
        drawIntoCanvas { n -> val g = n.nativeCanvas; g.save(); g.translate(this.size.width / 2 - 205 * k, this.size.height * at - 251 * k); g.scale(k, k)
            FaceArt.light(g, f.copy(shape = to, lines = 22, thick = 1.5f, glow = glow, amp = 1f, size = big, speed = 1f, lx = 50f, ly = 50f), phase.floatValue, 46, from, mix.value); g.restore() }
    }
}
fun still(c: android.content.Context) = android.provider.Settings.Global.getFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/** Each character rolls to its next value. */
@Composable fun Rolling(text: String, style: TextStyle, modifier: Modifier = Modifier) = Row(modifier.clearAndSetSemantics { contentDescription = text }) {
    text.forEachIndexed { i, ch -> key(text.length - i) {
        AnimatedContent(ch, transitionSpec = { (slideInVertically(spring(.62f, 220f)) { it * 7 / 10 } + fadeIn(tween(260))) togetherWith (slideOutVertically(tween(300)) { -it * 7 / 10 } + fadeOut(tween(200))) using SizeTransform(false) }, label = "digit") { Text("$it", style = style, maxLines = 1) }
    } }
}

/** An arc that sweeps to its value. A null value draws only the empty track. */
@Composable fun Ring(part: Float?, modifier: Modifier, wide: Dp = 9.dp, body: @Composable BoxScope.() -> Unit = {}) {
    val v by animateFloatAsState(part?.coerceIn(0f, 1f) ?: 0f, spring(.7f, 50f), label = "ring"); val cols = listOf(Aqua, Cream, Coral, Aqua)
    Box(modifier, Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = wide.toPx(); val s = Size(size.width - w, size.height - w); val o = Offset(w / 2, w / 2)
            drawArc(Field, 0f, 360f, false, o, s, style = Stroke(w))
            if (v > .002f) drawArc(Brush.sweepGradient(cols), -90f, 360f * v, false, o, s, style = Stroke(w, cap = StrokeCap.Round))
        }
        body()
    }
}

/* Shared pieces */
@Composable fun Modifier.aboveDock(): Modifier { val open = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0; return navigationBarsPadding().padding(bottom = if (open) 8.dp else 90.dp) }
@Composable fun Page(title: String, sub: String? = null, action: (@Composable () -> Unit)? = null, body: @Composable ColumnScope.() -> Unit) {
    val cascade = remember { Cascade() }
    CompositionLocalProvider(LocalCascade provides cascade) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(top = 14.dp).navigationBarsPadding().padding(bottom = 150.dp), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.arrive().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() }); if (sub != null) Text(sub, color = Soft, style = MaterialTheme.typography.bodyMedium) }
                action?.invoke()
            }
            body()
        }
    }
}
@Composable fun Tile(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, body: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().arrive(); val round = RoundedCornerShape(34.dp)
    Column((if (onClick != null) m.press(round, Panel, onClick = onClick) else m.clip(round).background(Panel)).animateContentSize(spring(.8f, 300f)).padding(20.dp), Arrangement.spacedBy(8.dp), content = body)
}
@Composable fun Small(t: String, color: Color = Soft) = Text(t, color = color, style = MaterialTheme.typography.bodyMedium)
@Composable fun Head(t: String) = Text(t, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
@Composable fun Big(t: String) = Text(t, fontSize = 46.sp, lineHeight = 50.sp, fontWeight = FontWeight(250))
@Composable private fun Pill(t: String, fill: Color, ink: Color, enabled: Boolean, onClick: () -> Unit) =
    Box(Modifier.press(RoundedCornerShape(26.dp), if (enabled) fill else Field, enabled, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 22.dp, vertical = 8.dp), Alignment.Center) { Text(t, color = if (enabled) ink else Color(0xFF8B9498), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }
@Composable fun Go(t: String, enabled: Boolean = true, onClick: () -> Unit) = Pill(t, Cream, Deep, enabled, onClick)
@Composable fun Quiet(t: String, enabled: Boolean = true, onClick: () -> Unit) = Pill(t, Color(0xFF2A3033), Color.White, enabled, onClick)
@Composable fun Round(icon: String, label: String, onClick: () -> Unit) = Box(Modifier.press(CircleShape, Panel, onClick = onClick).size(50.dp), Alignment.Center) { Glyph(icon, label, 24.dp) }
@Composable fun Toggle(title: String, sub: String?, on: Boolean, set: (Boolean) -> Unit) {
    val tick = rememberTick()
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) { tick(); set(it) }.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 14.dp)) { Text(title); if (sub != null) Small(sub) }
        val k by animateFloatAsState(if (on) 1f else 0f, spring(.55f, 380f), label = "switch"); val track by animateColorAsState(if (on) Coral else Color(0xFF363D40), label = "track")
        Canvas(Modifier.size(56.dp, 34.dp)) { drawRoundRect(track, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)); val r = size.height / 2; drawCircle(Color.White, r - 4.dp.toPx(), Offset(r + (size.width - 2 * r) * k, r)) }
    }
}
@Composable fun Input(value: String, label: String, modifier: Modifier = Modifier.fillMaxWidth(), lines: Int = 1, change: (String) -> Unit) = OutlinedTextField(value, change, modifier, label = { Text(label) }, minLines = lines, maxLines = maxOf(lines, 5), singleLine = lines == 1, shape = RoundedCornerShape(26.dp),
    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Panel, unfocusedContainerColor = Panel, unfocusedBorderColor = Color(0xFF363D40), focusedLabelColor = Cream, unfocusedLabelColor = Soft))
@OptIn(ExperimentalLayoutApi::class)
@Composable fun Wrap(body: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { body() }
@Composable fun Choice(t: String, on: Boolean, pick: () -> Unit) {
    val fill by animateColorAsState(if (on) Cream else Color(0xFF2A3033), label = "fill"); val ink by animateColorAsState(if (on) Deep else Color.White, label = "ink")
    Box(Modifier.press(RoundedCornerShape(24.dp), fill, onClick = pick).semantics { selected = on }.heightIn(min = 48.dp).padding(horizontal = 18.dp), Alignment.Center) { Text(t, color = ink, style = MaterialTheme.typography.labelLarge) }
}
/** A control like the ones on the watch: it fills with light when it is on. */
@Composable fun Tog(icon: String, label: String, on: Boolean, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val fill by animateColorAsState(if (on) Cream else Panel, label = "fill"); val ink by animateColorAsState(if (on) Deep else if (enabled) Color.White else Color(0xFF8B9498), label = "ink")
    Column(modifier.press(RoundedCornerShape(36.dp), fill, enabled, onClick = onClick).semantics { selected = on }.heightIn(min = 104.dp).padding(8.dp), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Glyph(icon, size = 30.dp, tint = ink); Text(label, color = ink, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, maxLines = 2)
    }
}
