package dev.fs1x.companion

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.service.quicksettings.Tile as PanelTile
import android.service.quicksettings.TileService
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.*
import java.util.Calendar
import kotlin.math.roundToInt

/* The parts of FS1 X that stand in for parts of the phone's own system. None of them talk to the watch. */

/* The phone's own apps */
data class PhoneApp(val pkg: String, val cls: String, val name: String)
object PhoneApps {
    var all by mutableStateOf(emptyList<PhoneApp>()); private set
    private val icons = HashMap<String, ImageBitmap>()
    suspend fun load(c: Context) {
        all = withContext(Dispatchers.IO) { val pm = c.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).filter { it.activityInfo.packageName != c.packageName }
                .map { PhoneApp(it.activityInfo.packageName, it.activityInfo.name, it.loadLabel(pm).toString()) }.sortedBy { it.name.lowercase() } }
    }
    suspend fun icon(c: Context, a: PhoneApp): ImageBitmap? = icons[a.pkg + a.cls] ?: withContext(Dispatchers.IO) { try { c.packageManager.getActivityIcon(ComponentName(a.pkg, a.cls)).toBitmap(144, 144).asImageBitmap() } catch (e: Exception) { null } }?.also { icons[a.pkg + a.cls] = it }
    fun open(c: Context, a: PhoneApp) = c.open(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(ComponentName(a.pkg, a.cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
    /** The app someone means by [name]: its whole name, or else the first that begins with it. */
    fun named(name: String, apps: List<PhoneApp> = all) = name.trim().let { n -> if (n.isEmpty()) null else apps.firstOrNull { it.name.equals(n, true) } ?: apps.firstOrNull { it.name.startsWith(n, true) } }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable fun PhoneAppIcon(a: PhoneApp, modifier: Modifier = Modifier) {
    val c = LocalContext.current; var menu by remember { mutableStateOf(false) }; var pic by remember(a) { mutableStateOf<ImageBitmap?>(null) }; LaunchedEffect(a) { pic = PhoneApps.icon(c, a) }; val pinned = a.pkg in Store.pinned
    Column(modifier.clip(RoundedCornerShape(24.dp)).combinedClickable(onLongClickLabel = "Options", onLongClick = { menu = true }) { PhoneApps.open(c, a) }.padding(vertical = 8.dp, horizontal = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp)) { pic?.let { Image(it, null, Modifier.fillMaxSize()) } }
        Text(a.name, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (menu) AlertDialog({ menu = false }, { TextButton({ Store.pin(a.pkg); menu = false }) { Text(if (pinned) "Take off Home" else "Put on Home") } }, dismissButton = { TextButton({ menu = false; c.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg))) }) { Text("App info") } }, title = { Text(a.name) })
}
@Composable fun PhoneAppsTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var find by rememberSaveable { mutableStateOf("") }; val apps = PhoneApps.all.filter { it.name.contains(find.trim(), true) }
    LaunchedEffect(Unit) { PhoneApps.load(c) }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 14.dp), Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Phone apps", style = MaterialTheme.typography.headlineMedium); Small("Hold an app to put it on Home") }; back() }
        Input(find, "Find an app") { find = it.take(40) }
        if (apps.isEmpty() && PhoneApps.all.isNotEmpty()) Small("No app with that name.")
        LazyVerticalGrid(GridCells.Fixed(4), contentPadding = PaddingValues(bottom = 150.dp)) { items(apps, { it.pkg + it.cls }) { PhoneAppIcon(it) } }
    }
}
/** The pinned apps on the Home screen. */
@Composable fun PinnedApps() {
    val apps = Store.pinned.mapNotNull { p -> PhoneApps.all.firstOrNull { it.pkg == p } }
    if (apps.isEmpty() && !PhoneHome.chosen) return
    Tile {
        Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Head("Phone apps") }; TextButton({ Route.app = "Phone apps" }) { Text("All apps") } }
        if (apps.isEmpty()) Small("Open All apps, then hold an app to put it here.")
        apps.chunked(4).forEach { row -> Row(Modifier.fillMaxWidth()) { row.forEach { key(it.pkg) { PhoneAppIcon(it, Modifier.weight(1f)) } }; repeat(4 - row.size) { Spacer(Modifier.weight(1f)) } } }
    }
}

/** FS1 X as the phone's home screen. Android only offers it while the switch is on, so turning it off always brings the old home screen back. */
object PhoneHome {
    private fun door(c: Context) = ComponentName(c.packageName, "dev.fs1x.companion.PhoneHome")
    /** True when the Home button opens FS1 X. */
    var chosen by mutableStateOf(false); private set
    var offered by mutableStateOf(false); private set
    fun look(c: Context) {
        offered = c.packageManager.getComponentEnabledSetting(door(c)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        chosen = offered && c.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == c.packageName
    }
    fun offer(c: Context, on: Boolean) {
        c.packageManager.setComponentEnabledSetting(door(c), if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        look(c); if (on) c.open(Intent(Settings.ACTION_HOME_SETTINGS))
    }
}
@Composable fun SystemTile() = Tile {
    val c = LocalContext.current
    Head("Part of your phone")
    Toggle("FS1 X as my home screen", "The Home button then opens FS1 X, with your phone’s apps on it. Android asks you to choose FS1 X in a list. Turn this off to get your old home screen back.", PhoneHome.offered) { PhoneHome.offer(c, it) }
    if (PhoneHome.offered && !PhoneHome.chosen) { Small("FS1 X isn’t chosen yet.", Cream); Quiet("Choose home screen") { c.open(Intent(Settings.ACTION_HOME_SETTINGS)) } }
    if (PhoneHome.offered && Store.locked) Small("The FS1 X lock is on, so going home can ask for your fingerprint or PIN.", Cream)
    Small("FS1 X can also be your phone’s assistant. Open the assistant setting, choose the assistant app, then FS1 X.")
    Quiet("Assistant setting") { c.open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
    Small("When you select text in another app, look for FS1 X in the menu that appears. In quick settings you can add Ask FS1 X, Messages to watch and Focus.")
}

/* Quick settings */
private fun panelIcon(name: String): Icon {
    val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
    Canvas(b).apply { scale(4f, 4f); drawPath(outline(name).asAndroidPath(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; style = Paint.Style.STROKE; strokeWidth = 1.9f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }) }
    return Icon.createWithBitmap(b)
}
/** Opens the assistant from anywhere. */
class AskTile : TileService() {
    override fun onStartListening() { qsTile?.apply { state = PanelTile.STATE_INACTIVE; icon = panelIcon("spark"); updateTile() } }
    @Suppress("DEPRECATION") @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated") // the old call is only used where the new one doesn't exist
    override fun onClick() {
        val i = Intent(this, MainActivity::class.java).setAction(Intent.ACTION_ASSIST).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_IMMUTABLE)) else startActivityAndCollapse(i)
    }
}
/** Turns messages to the watch on and off. */
class WristTile : TileService() {
    private fun show() { qsTile?.apply { state = if (Store.direct) PanelTile.STATE_ACTIVE else PanelTile.STATE_INACTIVE; icon = panelIcon("bell"); updateTile() } }
    override fun onStartListening() = show()
    override fun onClick() { Store.direct(!Store.direct); show() }
}

/* Inbox */
/** What is in the phone's notification panel now. It is read while Inbox is open, and never saved or sent anywhere. */
object Inbox {
    fun shows(flags: Int, own: Boolean, title: String, text: String) = !own && flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT) == 0 && (title.isNotBlank() || text.isNotBlank())
    fun title(n: StatusBarNotification) = n.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
    fun text(n: StatusBarNotification) = n.notification.extras.let { it.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: it.getCharSequence(Notification.EXTRA_TEXT) }?.toString().orEmpty()
    fun now(c: Context): List<StatusBarNotification> = try { MessageListener.live?.activeNotifications.orEmpty().filter { shows(it.notification.flags, it.packageName == c.packageName, title(it), text(it)) }.sortedByDescending { it.postTime } } catch (e: RuntimeException) { emptyList() }
    private fun send(c: Context, p: PendingIntent, fill: Intent? = null) = try {
        // From Android 14 an app on the screen has to say that what it sends may open another app.
        val o = if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
        p.send(c, 0, fill, null, null, null, o); true
    } catch (e: PendingIntent.CanceledException) { false }
    fun open(c: Context, n: StatusBarNotification) { val p = n.notification.contentIntent; if (p == null || !send(c, p)) c.toast("This one can’t be opened"); else if (n.notification.flags and Notification.FLAG_AUTO_CANCEL != 0) clear(n) }
    fun clear(n: StatusBarNotification) { try { MessageListener.live?.cancelNotification(n.key) } catch (e: RuntimeException) { } }
    private fun box(a: Notification.Action) = a.remoteInputs?.firstOrNull { it.allowFreeFormInput }
    fun answer(n: StatusBarNotification) = n.notification.actions?.firstOrNull { box(it) != null }
    fun reply(c: Context, a: Notification.Action, text: String): Boolean {
        val b = box(a) ?: return false; val i = Intent(); RemoteInput.addResultsToIntent(a.remoteInputs, i, Bundle().apply { putCharSequence(b.resultKey, text) }); return send(c, a.actionIntent, i)
    }
}
@Composable fun InboxTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var all by remember { mutableStateOf(emptyList<StatusBarNotification>()) }; var access by remember { mutableStateOf(true) }; val scope = rememberCoroutineScope()
    fun look() { access = c.packageName in NotificationManagerCompat.getEnabledListenerPackages(c); all = Inbox.now(c) }
    LaunchedEffect(Unit) { while (true) { look(); delay(1500) } }
    fun soon() { scope.launch { delay(250); look() } }
    Page("Inbox", "Your phone’s notifications. Read only while this is open, never saved or sent.", back) {
        if (!access) Tile { Head("One permission needed"); Small("Android shows notifications to FS1 X only with notification access."); Go("Open notification access") { c.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
        else if (all.isEmpty()) Small("Nothing waiting.")
        val free = all.filter { it.isClearable }; if (free.size > 1) Quiet("Clear all ${free.size}") { free.forEach(Inbox::clear); soon() }
        all.forEach { n -> key(n.key) {
            var say by rememberSaveable(n.key) { mutableStateOf<String?>(null) }; val answer = Inbox.answer(n); val draft = say
            val app = remember(n.packageName) { try { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(n.packageName, 0)).toString() } catch (e: PackageManager.NameNotFoundException) { "" } }
            Tile {
                Row { Text(Inbox.title(n).ifEmpty { app }, Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis); Small(clock(n.postTime)) }
                if (Inbox.text(n).isNotEmpty()) Text(Inbox.text(n), maxLines = 8, overflow = TextOverflow.Ellipsis)
                if (app.isNotEmpty()) Small(app)
                if (draft != null && answer != null) { Input(draft, "Your reply", lines = 2) { say = it }; Wrap { Go("Send", draft.isNotBlank()) { if (Inbox.reply(c, answer, draft.trim())) { say = null; c.toast("Reply handed to ${app.ifEmpty { "the app" }}") } else c.toast("The app didn’t take the reply"); soon() }; Quiet("Cancel") { say = null } } }
                else Wrap { Quiet("Open") { Inbox.open(c, n); soon() }; if (answer != null) Quiet("Reply") { say = "" }; if (n.isClearable) Quiet("Clear") { Inbox.clear(n); soon() } }
            }
        } }
    }
}

/* Controls */
@Composable fun ControlsTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val audio = remember { c.getSystemService(AudioManager::class.java) }; var turn by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); turn++ } }
    fun sound(mode: Int) {
        // Silent counts as Do Not Disturb on Android, so it needs the same permission.
        try { audio.ringerMode = mode } catch (e: SecurityException) { c.toast("Allow FS1 X to use Do Not Disturb, then come back"); c.open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }; turn++
    }
    Page("Controls", "Your phone’s sound, connections and health", back) {
        key(turn) { val mode = audio.ringerMode; Tile { Head("Sound"); Wrap { Choice("Ring", mode == AudioManager.RINGER_MODE_NORMAL) { sound(AudioManager.RINGER_MODE_NORMAL) }; Choice("Vibrate", mode == AudioManager.RINGER_MODE_VIBRATE) { sound(AudioManager.RINGER_MODE_VIBRATE) }; Choice("Silent", mode == AudioManager.RINGER_MODE_SILENT) { sound(AudioManager.RINGER_MODE_SILENT) } } } }
        Tile { listOf("Music and video" to AudioManager.STREAM_MUSIC, "Ringtone" to AudioManager.STREAM_RING, "Alarm" to AudioManager.STREAM_ALARM).forEach { (name, s) ->
            val top = audio.getStreamMaxVolume(s); val low = if (Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(s) else 0; var at by remember { mutableIntStateOf(audio.getStreamVolume(s)) }; LaunchedEffect(turn) { at = audio.getStreamVolume(s) }
            Small(name); Slider(at.toFloat(), { val n = it.roundToInt(); if (n != at) { at = n; try { audio.setStreamVolume(s, n, 0) } catch (e: SecurityException) { at = audio.getStreamVolume(s) } } }, valueRange = low.toFloat()..top.toFloat(), modifier = Modifier.semantics { contentDescription = "$name volume" }, colors = SliderDefaults.colors(inactiveTrackColor = Field))
        } }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            Tog("torch", "Torch", Torch.on, Modifier.weight(1f).fillMaxHeight()) { if (!Torch.flip(c)) c.toast("The torch isn’t available right now") }
            Tog("globe", "Internet", false, Modifier.weight(1f).fillMaxHeight()) { c.open(Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS)) }
            Tog("bt", "Bluetooth", false, Modifier.weight(1f).fillMaxHeight()) { c.open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            Tog("sun", "Display", false, Modifier.weight(1f).fillMaxHeight()) { c.open(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }
        }
        Tile {
            val percent = c.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY); val disk = remember { StatFs(Environment.getDataDirectory().path) }; val ram = remember(turn / 5) { ActivityManager.MemoryInfo().also { c.getSystemService(ActivityManager::class.java).getMemoryInfo(it) } }
            Head("This phone"); if (percent in 0..100) Meter("Battery", percent / 100f, "$percent%")
            Meter("Storage used", 1 - disk.availableBytes / disk.totalBytes.toFloat(), "%.0f GB free".format(disk.availableBytes / 1e9)); Meter("Memory used", 1 - ram.availMem / ram.totalMem.toFloat(), "%.1f GB free".format(ram.availMem / 1e9))
        }
    }
}
@Composable private fun Meter(name: String, part: Float, text: String) {
    Row { Text(name, Modifier.weight(1f)); Text(text, color = Cream) }
    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Field)) { Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(Aqua)) }
}

/* Screen time */
object ScreenTime {
    /** One app coming to the screen ([on]) or leaving it. An empty [pkg] is the screen going dark. */
    data class Seen(val pkg: String, val on: Boolean, val at: Long)
    /** Milliseconds each app was on the screen between [from] and [to]. [events] are oldest first. */
    fun totals(events: List<Seen>, from: Long, to: Long): Map<String, Long> {
        val sum = HashMap<String, Long>(); var now: String? = null; var since = from
        fun close(at: Long) { now?.let { sum[it] = (sum[it] ?: 0) + (at - since).coerceAtLeast(0) }; now = null }
        events.forEachIndexed { i, e ->
            // An app that leaves before anything arrived was already open when the day began.
            if (i == 0 && !e.on && e.pkg.isNotEmpty()) now = e.pkg
            if (e.on) { close(e.at); now = e.pkg; since = e.at } else if (e.pkg.isEmpty() || e.pkg == now) close(e.at)
        }
        close(to); return sum
    }
    fun text(ms: Long) = (ms / 60_000).let { if (it < 1) "under a minute" else if (it < 60) "$it min" else "${it / 60} h ${it % 60} min" }
    @Suppress("DEPRECATION") // the newer call only exists from Android 10
    fun allowed(c: Context) = c.getSystemService(AppOpsManager::class.java).checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
    @Suppress("DEPRECATION") // the old names have the same numbers as the new ones
    fun today(c: Context): Map<String, Long> {
        val from = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis; val to = System.currentTimeMillis()
        val q = c.getSystemService(UsageStatsManager::class.java).queryEvents(from, to) ?: return emptyMap(); val e = UsageEvents.Event()
        return totals(buildList { while (q.getNextEvent(e)) when (e.eventType) { UsageEvents.Event.MOVE_TO_FOREGROUND -> add(Seen(e.packageName, true, e.timeStamp)); UsageEvents.Event.MOVE_TO_BACKGROUND -> add(Seen(e.packageName, false, e.timeStamp)); 16, 26 -> add(Seen("", false, e.timeStamp)) } }, from, to) // 16 is the screen going dark, 26 the phone shutting down
    }
}
@Composable fun ScreenTimeTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var allowed by remember { mutableStateOf(ScreenTime.allowed(c)) }; var used by remember { mutableStateOf<List<Pair<String, Long>>?>(null) }
    LaunchedEffect(Unit) { while (true) {
        allowed = ScreenTime.allowed(c)
        if (allowed) { val all = withContext(Dispatchers.IO) { ScreenTime.today(c) }; val names = PhoneApps.all.associate { it.pkg to it.name } + (c.packageName to "FS1 X"); used = all.mapNotNull { (p, t) -> names[p]?.to(t) }.sortedByDescending { it.second } }
        delay(if (allowed) 20_000 else 1500)
    } }
    Page("Screen time", "Today, counted by your phone", back) {
        if (!allowed) Tile { Head("One permission needed"); Small("Android calls it usage access. FS1 X uses it only to add up how long each app was open. Nothing is saved or sent."); Go("Open usage access") { c.open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } }
        else used?.let { l ->
            Tile { Big(ScreenTime.text(l.sumOf { it.second })); Small("Since midnight, in ${l.size} ${if (l.size == 1) "app" else "apps"}") }
            val most = l.firstOrNull()?.second ?: 1L; if (l.isNotEmpty()) Tile { l.take(12).forEach { (n, t) -> Meter(n, t / most.coerceAtLeast(1).toFloat(), ScreenTime.text(t)) } }
        }
    }
}
