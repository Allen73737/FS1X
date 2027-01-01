package dev.fs1x.companion

import android.content.*
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

@Composable fun StudioScreen() {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val f = Store.face; val now = live()
    var tab by rememberSaveable { mutableStateOf("Faces") }; var aod by rememberSaveable { mutableStateOf(false) }; var ask by rememberSaveable { mutableStateOf("") }; var note by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val undo = remember { mutableStateListOf<Face>() }; var changedAt by remember { mutableLongStateOf(0L) }
    // A drag on a slider counts as one step to undo.
    fun set(n: Face) { val t = System.currentTimeMillis(); if (t - changedAt > 700) { undo.add(f); if (undo.size > 40) undo.removeAt(0) }; changedAt = t; Store.pickFace(n) }
    fun design(q: String) { if (q.isBlank() || busy) return; busy = true; note = "Designing…"; scope.launch { note = try {
        val j = Ai.json(Ai.ask(c, Face.brief(f), listOf(Msg(true, q))))
        if (j == null) "That didn’t come back as a design. Try again." else { val n = Face.clean(j, f); changedAt = 0; undo.add(f); Store.pickFace(n); ask = ""; "Made ${n.name}. Save it if you like it." }
    } catch (e: AiError) { e.message!! } finally { busy = false } } }
    val talk = rememberSpeech { design(it) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) { busy = true; scope.launch {
        val id = withContext(Dispatchers.IO) { FaceArt.keepPhoto(u) }; busy = false
        if (id == null) note = "Couldn’t open that picture" else { val now = Store.face; changedAt = 0; undo.add(now); Store.pickFace(now.copy(name = if (now.photo.isEmpty()) "Photo ${(1..99).first { n -> Store.faces.none { it.name == "Photo $n" } || n == 99 }}" else now.name, photo = id, lines = if (now.photo.isEmpty()) 0 else now.lines)); note = "Photo added. Save it if you like it." }
    } } }

    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        // The watch bounces when another design is put on.
        val pop = remember { androidx.compose.animation.core.Animatable(1f) }; LaunchedEffect(f.name) { pop.snapTo(.84f); pop.animateTo(1f, androidx.compose.animation.core.spring(.42f, 260f)) }
        Box(Modifier.fillMaxWidth().graphicsLayer { scaleX = pop.value; scaleY = pop.value }, Alignment.Center) { Box(Modifier.clip(RoundedCornerShape21).background(Brush.linearGradient(listOf(Color(0xFF70777A), Color(0xFF2B2F31), Color(0xFF191C1D), Color(0xFF4B5153)))).padding(3.dp).clip(RoundedCornerShape21).background(Color(0xFF050606)).padding(6.dp)) { WatchFace(if (aod) f.alwaysOn() else f, Modifier.height(230.dp), true) } }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 8.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Choice("Always-on", aod) { aod = !aod }; Quiet("Undo", undo.isNotEmpty()) { Store.pickFace(undo.removeAt(undo.lastIndex)); changedAt = 0 }; Go("Save") { Store.saveFace(if (Face.PRESETS.any { it.name == f.name }) f.copy(name = ("My " + f.name).take(18)).also(Store::pickFace) else f); note = "Saved on this phone" } }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(top = 8.dp, bottom = 170.dp), Arrangement.spacedBy(10.dp)) {
            if (aod) { var lit by remember { mutableFloatStateOf(0f) }; LaunchedEffect(f) { delay(250); lit = withContext(Dispatchers.Default) { FaceArt.lit(f.alwaysOn(), now()) } }
                Small("${"%.1f".format(lit)}% of the screen is lit. " + if (lit > 15) "That is over 15%, the usual limit. Try fewer lines or a thinner weight." else "That is under 15%, the usual limit for always-on.") }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Input(ask, "Describe a face", Modifier.weight(1f)) { ask = it }; if (ask.isBlank()) Quiet("Talk", !busy) { talk() } else Go("Make", !busy) { design(ask) } }
            if (note.isNotEmpty()) Small(note, Cream)
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { listOf("Faces", "Photo", "Light", "Colours", "Type", "Widgets").forEach { t -> Choice(t, tab == t) { tab = t } } }
            when (tab) {
                "Faces" -> {
                    if (Store.faces.isNotEmpty()) { Head("Your faces"); Gallery(Store.faces, f) { set(it) } }
                    Head("Ready made"); Gallery(Face.PRESETS, f) { set(it) }
                    Wrap {
                        Quiet("Copy design") { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("FS1 X face", f.json().toString())); note = "Design copied" }
                        Quiet("Paste design") { val t = c.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(c)?.toString(); try { set(Face.clean(JSONObject(t!!))); note = "Design pasted" } catch (e: Exception) { note = "That isn’t a face design" } }
                        Quiet("Share picture") { scope.launch { picture(c, f, now()) } }
                        if (Store.faces.any { it.name == f.name }) Quiet("Delete this face") { Store.deleteFace(f); note = "Face deleted" }
                    }
                    Tile {
                        var made by remember { mutableStateOf<Triple<Face, WatchBuild, Pair<ByteArray, FaceFile.Design>>?>(null) }; var style by rememberSaveable { mutableStateOf(WatchLook.Moving) }; var fill by rememberSaveable { mutableStateOf(true) }; var numbers by rememberSaveable { mutableStateOf("Large") }; var pace by rememberSaveable { mutableStateOf("Smooth") }; val look = WatchBuild(if (f.photo.isEmpty()) style else WatchLook.Still, fill, numbers, pace); var sure by remember { mutableStateOf<Pair<ByteArray, Boolean>?>(null) }; var why by remember { mutableStateOf("") }
                        Head("Full watch face"); Small("Builds this design as a real face file. The picture is read back from the finished file.")
                        if (f.photo.isEmpty()) { Wrap { WatchLook.entries.forEach { l -> Choice(l.title, l == style) { style = l } } }; Small(style.about) } else Small("Photo faces stand still. The watch draws numbers on solid boxes, so they sit on a soft dark patch.")
                        if (look.look == WatchLook.Moving) { Text("Movement"); Wrap { WatchBuild.PACES.keys.forEach { n -> Choice(n, n == pace) { pace = n } } } }
                        Toggle("Fill the screen", "Stretches the light to the edges of the watch.", fill) { fill = it }
                        if (f.clock != "Analog" && f.clock != "Hybrid") { Text("Numbers"); Wrap { WatchBuild.NUMBERS.keys.forEach { n -> Choice(n, n == numbers) { numbers = n } } } }
                        else Small("The watch turns the hands itself. Choose hands and marks under Type.")
                        made?.takeIf { it.first == f && it.second == look }?.let { (_, _, m) ->
                            var frame by remember(m) { mutableStateOf<Bitmap?>(null) }; val beat = if (m.second.moving) FaceFile.FRAME_MS.toLong() else 1000L
                            LaunchedEffect(m) { while (true) { frame = withContext(Dispatchers.Default) { FaceArt.shown(m.second, java.util.Calendar.getInstance(), (System.currentTimeMillis() / beat % 100_000).toInt()) }; delay(beat - System.currentTimeMillis() % beat) } }
                            val locked = FaceFile.locked(m.second) || (m.second.moving && !FaceFile.MOVING_APPROVED)
                            Box(Modifier.height(300.dp).aspectRatio(410f / 502f).align(Alignment.CenterHorizontally).clip(RoundedCornerShape21).background(Color.Black)) { frame?.let { Image(it.asImageBitmap(), "How ${f.name} should look on the watch", Modifier.fillMaxSize()) } }
                            Small("Built and checked, ${m.first.size / 1024} KB. " + (if (m.second.moving) "${m.second.frames.size} pictures of the light, in a ${"%.0f".format(m.second.loop.size * FaceFile.FRAME_MS / 1000f)}-second loop. " else "") + if (locked) "Sending this kind of face is locked. With hands, only moving faces are approved so far." else if (Store.faceProved) "Sending replaces the downloaded face on your watch." else "Sending unlocks after the test face.")
                            if (Store.faceProved && !locked) Go("Send to watch", WatchLink.faceSent == null) { sure = m.first to false }
                        }
                        if (why.isNotEmpty()) Small(why, Cream)
                        val view = androidx.compose.ui.platform.LocalView.current
                        WatchLink.faceSent?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth()); DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } } }
                        if (WatchLink.faceNote.isNotEmpty()) Small(WatchLink.faceNote, Cream)
                        val trial = remember { File(c.getExternalFilesDir(null), "test_face.bin") }
                        if (!Store.faceProved && trial.exists()) Quiet("Send the test face", WatchLink.faceSent == null) { sure = trial.readBytes() to true }
                        sure?.let { (file, isTest) -> AlertDialog({ sure = null }, confirmButton = { TextButton({ sure = null; WatchLink.sendFace(file, isTest) }) { Text("Send") } }, dismissButton = { TextButton({ sure = null }) { Text("Cancel") } },
                            title = { Text("Send to your watch?") }, text = { Text("It replaces the downloaded face. Keep the watch next to the phone and this screen open for about a minute. If something goes wrong, FS1 X can’t repair the watch.") }) }
                        Go("Build and preview", !busy) { if (look.look == WatchLook.Moving && (f.lines == 0 || f.speed == 0f || f.glow == 0f)) why = "This design has no moving light. Choose more lines or a higher speed under Light." else { busy = true; why = ""; scope.launch { try { val r = withContext(Dispatchers.Default) { FaceArt.watchFile(f, now().time, look).also { File(c.getExternalFilesDir(null), "last_face.bin").writeBytes(it.first) } }; made = Triple(f, look, r) } catch (e: IllegalArgumentException) { why = "This design doesn’t fit the watch layout. Try a smaller clock" + (if (look.look == WatchLook.Moving) " or fewer lines." else ".") } finally { busy = false } } } }
                    }
                    Tile {
                        Head("Put on watch"); Small("Saves this design’s light and colours as a picture, then opens Fastrack. There, choose Watch faces, Custom, Select from Gallery. Fastrack adds its own time and date, and replaces the downloaded face on your watch.")
                        Go("Save and open Fastrack", !busy) { scope.launch { note = toGallery(c, f); c.packageManager.getLaunchIntentForPackage("com.titan.fastrack.reflex")?.let(c::open) } }
                    }
                }
                "Photo" -> {
                    Head("Your photo behind the clock"); Small("It is cut to the shape of the watch and kept only on this phone. Designs you copy or back up don’t carry the photo.")
                    Wrap { Go(if (f.photo.isEmpty()) "Choose a photo" else "Choose another", !busy) { choose.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }; if (f.photo.isNotEmpty()) Quiet("Remove photo") { set(f.copy(photo = "")) } }
                    if (f.photo.isNotEmpty()) { Range("Darker", f.dim, 0f, .85f) { set(f.copy(dim = it)) }; Small("For light over your photo, raise Lines under Light.") }
                }
                "Light" -> { Options("Shape", Face.SHAPES, f.shape) { set(f.copy(shape = it)) }
                    Range("Lines", f.lines.toFloat(), 0f, 44f, 0) { set(f.copy(lines = it.roundToInt())) }; Range("Thickness", f.thick, .5f, 6f) { set(f.copy(thick = it)) }; Range("Movement", f.amp, .1f, 2.5f) { set(f.copy(amp = it)) }; Range("Speed", f.speed, 0f, 3f) { set(f.copy(speed = it)) }
                    Range("Size", f.size, .3f, 1.6f) { set(f.copy(size = it)) }; Range("Brightness", f.glow, 0f, 1.4f) { set(f.copy(glow = it)) }; Range("Left, right", f.lx, 0f, 100f, 0) { set(f.copy(lx = it)) }; Range("Up, down", f.ly, 0f, 100f, 0) { set(f.copy(ly = it)) } }
                "Colours" -> {
                    Head("Palettes"); Wrap { Face.PALETTES.forEach { (n, p) -> Box(Modifier.size(52.dp).clip(CircleShape).background(Brush.linearGradient(p.map { Color(Face.argb(it)) })).clickable { set(f.copy(colors = p)) }.semantics { contentDescription = "$n palette" }) } }
                    Go("Surprise me") { set(f.copy(colors = Face.surprise())) }
                    listOf("Light 1", "Light 2", "Light 3").forEachIndexed { i, n -> Hex(n, f.colors[i]) { h -> set(f.copy(colors = f.colors.toMutableList().also { it[i] = h })) } }
                    Hex("Hours and text", f.ink) { set(f.copy(ink = it)) }; Hex("Minutes", f.mink.ifEmpty { f.ink }) { set(f.copy(mink = it)) }; if (f.mink.isNotEmpty()) Quiet("Minutes same as hours") { set(f.copy(mink = "")) }
                    Hex("Background", f.bg) { set(Face.clean(JSONObject().put("bg", it), f)) }
                }
                "Type" -> {
                    Options("Clock", Face.CLOCKS, f.clock) { set(f.copy(clock = it, cs = when (it) { "Stack" -> 220f; "Split" -> 210f; "Words" -> 76f; else -> 120f })) }
                    Options("Typeface", Face.FONTS, f.font) { set(f.copy(font = it)) }
                    if (f.clock == "Analog" || f.clock == "Hybrid") { Options("Marks", Face.TICKS, f.ticks) { set(f.copy(ticks = it)) }; Options("Hands", Face.HANDS, f.hands) { set(f.copy(hands = it)) }; Toggle("Second hand", null, f.sech) { set(f.copy(sech = it)) } }
                    else { Options("Fill", Face.FILLS, f.fill) { set(f.copy(fill = it)) }; if (f.clock != "Words") { Options("Numerals", Face.NUMS, f.nums) { set(f.copy(nums = it)) }; Toggle("Leading zero", null, f.lz) { set(f.copy(lz = it)) } } else Options("Letters", Face.CASES, f.cas) { set(f.copy(cas = it)) }
                        if (f.clock == "Digital") Options("Separator", Face.SEPS.keys.toList(), f.sep) { set(f.copy(sep = it)) } }
                    Range("Clock size", f.cs, 36f, 330f, 0) { set(f.copy(cs = it)) }; Range("Weight", f.weight.toFloat(), 100f, 900f, 0) { set(f.copy(weight = it.roundToInt())) }
                    if (f.clock != "Analog" && f.clock != "Hybrid") { Range("Minute size", f.ms, .25f, 1.6f) { set(f.copy(ms = it)) }; Range("Letter gap", f.track, -.15f, .4f) { set(f.copy(track = it)) }; Range("Stretch", f.stretch, .6f, 1.6f) { set(f.copy(stretch = it)) }; Range("Slant", f.slant, -20f, 20f, 0) { set(f.copy(slant = it)) }
                        if (f.clock == "Stack" || f.clock == "Words") Range("Line gap", f.lead, .55f, 1.5f) { set(f.copy(lead = it)) }; if (f.fill == "Outline") Range("Outline", f.ow, .5f, 8f) { set(f.copy(ow = it)) }; if (f.fill == "Solid") Range("Text glow", f.tglow, 0f, 1f) { set(f.copy(tglow = it)) } }
                    Range("Tilt", f.tilt, -45f, 45f, 0) { set(f.copy(tilt = it)) }; Range("Left, right", f.cx, 8f, 92f, 0) { set(f.copy(cx = it)) }; Range("Up, down", f.cy, 8f, 92f, 0) { set(f.copy(cy = it)) }
                }
                else -> Widgets(f, ::set)
            }
        }
    }
}
private val RoundedCornerShape21 = androidx.compose.foundation.shape.RoundedCornerShape(percent = 22)

@Composable private fun Widgets(f: Face, set: (Face) -> Unit) {
    var i by remember { mutableIntStateOf(0) }; val z = f.w.getOrNull(i)
    fun put(n: Widget) = set(f.copy(w = f.w.toMutableList().also { it[i] = n }))
    Head("Add"); Wrap { Face.WIDGETS.forEach { (k, n) -> Choice(n, false) { if (f.w.size < 8) { set(f.copy(w = f.w + Widget(k, 50f, 62f, 24f, if (k == "text") "Your words" else ""))); i = f.w.size } } } }
    Small("Steps, step goal and heart show “--” until FS1 X has read them from your watch.")
    if (f.w.isNotEmpty()) { Head("On this face"); Wrap { f.w.forEachIndexed { n, w -> Choice(Face.WIDGETS.getValue(w.k), n == i) { i = n } } } }
    if (z != null) {
        if (z.k == "text") Input(z.text, "Words") { put(z.copy(text = it.take(24))) }
        Range("Size", z.s, 16f, 90f, 0) { put(z.copy(s = it)) }; Range("Weight", z.w.toFloat(), 100f, 900f, 0) { put(z.copy(w = it.roundToInt())) }; Range("Left, right", z.x, 8f, 92f, 0) { put(z.copy(x = it)) }; Range("Up, down", z.y, 6f, 94f, 0) { put(z.copy(y = it)) }
        Options("Colour", Face.INKS, z.c) { put(z.copy(c = it)) }
        Quiet("Remove this") { set(f.copy(w = f.w.filterIndexed { n, _ -> n != i })); i = 0 }
    }
}
@Composable private fun Gallery(l: List<Face>, now: Face, pick: (Face) -> Unit) = LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(l) { q ->
    Column(Modifier.width(92.dp).clickable { pick(q) }, horizontalAlignment = Alignment.CenterHorizontally) { WatchFace(q, Modifier.fillMaxWidth().border(2.dp, if (q.name == now.name) Cream else Color.Transparent, RoundedCornerShape21)); Text(q.name, maxLines = 1, style = MaterialTheme.typography.bodySmall) } } }
@Composable private fun Options(n: String, l: List<String>, on: String, pick: (String) -> Unit) { Head(n); Wrap { l.forEach { o -> Choice(o, o == on) { pick(o) } } } }
@Composable private fun Range(n: String, v: Float, a: Float, b: Float, digits: Int = 2, set: (Float) -> Unit) = Column {
    Row { Text(n, Modifier.weight(1f)); Small("%.${digits}f".format(v)) }
    Slider(v.coerceIn(a, b), set, valueRange = a..b, modifier = Modifier.semantics { contentDescription = n }, colors = SliderDefaults.colors(inactiveTrackColor = Field))
}
@Composable private fun Hex(n: String, v: String, set: (String) -> Unit) {
    var t by remember(v) { mutableStateOf(v) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Box(Modifier.size(44.dp).clip(CircleShape).background(Color(Face.argb(v))).border(2.dp, Color.White, CircleShape)); Input(t, n, Modifier.weight(1f)) { t = it.take(7); if (Face.isHex(t)) set(t.lowercase()) } }
}
private suspend fun toGallery(c: Context, f: Face): String = withContext(Dispatchers.IO) {
    if (android.os.Build.VERSION.SDK_INT < 29) return@withContext "This needs Android 10 or newer. Use Share picture instead."
    try {
        val images = android.provider.MediaStore.Images.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val u = c.contentResolver.insert(images, ContentValues().apply {
            put("_display_name", "FS1X ${f.name.filter { it.isLetterOrDigit() || it == ' ' }}.png"); put("mime_type", "image/png"); put("relative_path", "Pictures/FS1X")
        })!!
        c.contentResolver.openOutputStream(u)!!.use { FaceArt.background(f).compress(Bitmap.CompressFormat.PNG, 100, it) }
        "Saved to your gallery in Pictures, FS1X"
    } catch (e: Exception) { "Couldn’t save the picture. Check your free storage." }
}
private suspend fun picture(c: Context, f: Face, live: Live) {
    val file = File(c.cacheDir, "shared/face.png")
    withContext(Dispatchers.IO) { file.parentFile!!.mkdirs(); val b = FaceArt.bitmap(f, live, 2f); file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    val u = FileProvider.getUriForFile(c, "dev.fs1x.companion.files", file)
    c.open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).apply { clipData = ClipData.newRawUri(null, u) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share picture"))
}
