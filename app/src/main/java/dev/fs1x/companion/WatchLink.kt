@file:Suppress("DEPRECATION")
package dev.fs1x.companion

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.*

/** The only things FS1 X may say to the watch. Adding one needs the owner's yes: see CLAUDE.md. */
object WatchProtocol {
    const val BATTERY = "AT+GBS?"
    /** Makes the watch call out so it can be found. Approved by the owner on 30 December 2026. */
    const val FIND = "AT+TFD"
    /** Tells the watch a face is coming. Approved by the owner on 30 December 2026, together with the face blocks from FaceFile.checked. */
    const val FACE = "AT+SUM:20"
    private val ALLOWED = setOf(BATTERY, FIND, FACE)
    /** Time zone in minutes ahead of UTC, the time in seconds, and the 12 or 24-hour clock. Approved by the owner on 2 January 2027. */
    private val CLOCK = Regex("AT\\+(STZ:\\d{1,3}|SUT:\\d{10}|SHM:(12|24))")
    /** The three clock commands in the order Fastrack sends them. Only zones from UTC eastwards, because no other was ever seen. */
    fun clock(seconds: Long, zone: Int, full: Boolean): List<String> { require(zone in 0..840); return listOf("AT+STZ:$zone", "AT+SUT:$seconds", "AT+SHM:${if (full) 24 else 12}") }

    /** Settings the watch may be asked for. The questions only read. Approved by the owner on 2 January 2027. */
    val SETTINGS = linkedMapOf(0x01 to "Alarms", 0x03 to "Sitting reminder", 0x05 to "Drink water", 0x06 to "Do not disturb", 0x07 to "Heart checks", 0x08 to "Raise to wake", 0x09 to "Goals")
    fun question(n: Int): ByteArray {
        require(n in SETTINGS) { "Question is not on the allowlist" }
        val b = ByteArray(20); listOf(0xFF, 0xFF, 0x42, 0x47, 1, 0, 2, n).forEachIndexed { i, v -> b[i] = v.toByte() }
        val sum = b.sumOf { it.toInt() and 0xFF }.inv(); b[18] = (sum shr 8).toByte(); b[19] = sum.toByte(); return b
    }

    /** The block number if this is the watch's answer to a face block, otherwise null. */
    fun faceBlock(v: ByteArray): Int? {
        if (v.size != 20 || v.take(8) != listOf(0xFF, 0xFF, 0x42, 0x47, 1, 0, 0x83, 0xF3).map { it.toByte() }) return null
        val sum = v.take(18).sumOf { it.toInt() and 0xFF }.inv() and 0xFFFF
        fun u16(i: Int) = ((v[i].toInt() and 0xFF) shl 8) or (v[i + 1].toInt() and 0xFF)
        return if (u16(18) == sum) u16(16) else null
    }

    /** Asks for today's readings. Read-only. The owner approved these exact 20 bytes on 30 December 2026. */
    const val TODAY = "FFFF4247010001020000000000000000" + "0000FD74"
    const val TODAY_REPLY = 0x8102
    fun today(): ByteArray = TODAY.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private const val NOTICE = "FFFF424701000401" + "00F00000000000000000FC82"
    private const val NOTICE_TEXT = 199

    /**
     * The two packets that show a message on the watch. The owner approved this command on 31 December 2026.
     * The layout is the one Fastrack uses: time, text length, then the text, always 240 bytes.
     */
    fun notice(title: String, text: String, seconds: Int): List<ByteArray> {
        // Emoji are left out, as Fastrack does.
        fun plain(s: String) = buildString { s.codePoints().forEach { if (it < 0x10000 && it != 0xFE0F && it != 0x200D && (it >= 32 || it == 10) && it !in 0xD800..0xDFFF) appendCodePoint(it) } }.trim()
        val head = plain(title).replace('\n', ' '); val said = (if (head.isEmpty()) "" else "$head: \n") + plain(text)
        var show = said.toByteArray()
        if (show.size > NOTICE_TEXT) {
            var end = NOTICE_TEXT - 3
            while (end > 0 && show[end].toInt() and 0xC0 == 0x80) end-- // never cut a letter in half
            show = show.copyOf(end) + "...".toByteArray()
        }
        val body = ByteArray(242); body[1] = 0xF0.toByte()
        for (i in 0..3) body[2 + i] = (seconds ushr (8 * i)).toByte()
        body[20] = show.size.toByte(); show.copyInto(body, 42)
        return listOf(NOTICE.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), body)
    }
    /** True if this is the watch's answer to a message. */
    fun noticeTaken(v: ByteArray) = v.size == 20 && v.take(10) == listOf(0xFF, 0xFF, 0x42, 0x47, 1, 0, 0x84, 1, 0, 0xF0).map { it.toByte() }

    /** Bytes for an allowed command. Anything else throws, so it can never reach the radio. */
    fun encode(command: String): ByteArray {
        require(command in ALLOWED || CLOCK.matches(command)) { "Command is not on the allowlist" }
        return (command + "\u0000").toByteArray(Charsets.US_ASCII)
    }

    /** "AT+GBS:86,0" gives 86; anything else gives null. */
    fun battery(reply: String): Int? =
        Regex("AT\\+GBS:(\\d{1,3})(?:,.*)?", RegexOption.DOT_MATCHES_ALL).matchEntire(reply)?.groupValues?.get(1)?.toInt()?.takeIf { it <= 100 }

    /** Only the command name is logged, because values could be private. */
    fun safeName(reply: String): String = Regex("AT\\+[A-Z]{2,5}").find(reply)?.takeIf { it.range.first == 0 }?.value ?: "data"
}

/** Seconds to wait before joining the watch again after [drops] failures in a row. */
object Rejoin { fun wait(drops: Int): Int = listOf(3, 10, 30).getOrElse(drops) { 60 } }

enum class Link { Off, Connecting, Ready }

/** One connection to the already paired FS1 Pro. It never binds and never touches the Realtek update services. */
@SuppressLint("MissingPermission")
object WatchLink {
    private const val NAME_PREFIX = "FT_38086"
    private val MAIN = UUID.fromString("c2e6ffb0-e966-1000-8000-bef9c223df6a")
    private val TO_WATCH = UUID.fromString("c2e6ffb3-e966-1000-8000-bef9c223df6a")
    private val FROM_WATCH = UUID.fromString("c2e6ffb4-e966-1000-8000-bef9c223df6a")
    private val DATA_TO_WATCH = UUID.fromString("c2e6ffb1-e966-1000-8000-bef9c223df6a")
    private val DATA_FROM_WATCH = UUID.fromString("c2e6ffb2-e966-1000-8000-bef9c223df6a")
    private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private const val REFRESH_MS = 10 * 60_000L

    var state by mutableStateOf(Link.Off); private set
    var status by mutableStateOf("Not connected"); private set
    val log = mutableStateListOf<String>()
    /** Kept in memory only, never saved or logged. */
    var today by mutableStateOf<Readings?>(null); private set
    var todayAt by mutableLongStateOf(0L); private set
    var todayNote by mutableStateOf("Connect to read these from your watch."); private set

    /** Share of a face sent so far, or null when none is being sent. */
    var faceSent by mutableStateOf<Float?>(null); private set
    var faceNote by mutableStateOf(""); private set

    /** What happened to the last message for the watch. Never holds the message itself. */
    var noticeNote by mutableStateOf(""); private set

    private class Notice(val title: String, val text: String, val at: Long, val live: Boolean)
    private val notices = kotlin.collections.ArrayDeque<Notice>()
    private var parts = emptyList<ByteArray>(); private var part = 0; private var partTries = 0; private var misses = 0; private var quietUntil = 0L
    /** True when FS1 X connected by itself to deliver a message, so it also lets go by itself. */
    private var byItself = false
    private lateinit var app: Context

    private val ui = Handler(Looper.getMainLooper())
    private val pump = Runnable { nextNotice() }
    private val noticeStuck = Runnable { if (step == Step.Note) endNotice("The watch didn’t confirm the last message.") }
    private val letGo = Runnable { if (byItself && !(shown && Store.keepLink) && step == Step.None && notices.isEmpty()) { say("Message delivered, letting go"); fail("Not connected") } }
    private var gatt: BluetoothGatt? = null
    private var answered = false
    private var lastSent = ""
    private var joiner = ReplyJoiner(WatchProtocol.TODAY_REPLY)
    private var dataReady = false
    private var packetSize = 23
    private enum class Step { None, Asked, Blocks, Finishing, Note, Clock, Read }
    private var step = Step.None
    private var blocks = emptyList<List<ByteArray>>()
    private var block = 0; private var piece = 0; private var tries = 0; private var heardStart = false; private var taken = false; private var installed = 0; private var test = false
    private val faceStuck = Runnable { endFace(false, "The watch stopped answering at ${((faceSent ?: 0f) * 100).toInt()}%. Check that the watch still works, then try again.") }
    private val timeout = Runnable { if (state != Link.Ready) { fail("Couldn’t connect. Force stop Fastrack Smart World, then try again."); rejoin() } }
    private val noAnswer = Runnable { if (!answered) { say("No battery answer after 8 seconds"); status = "Connected, but the watch didn’t answer" } }
    private val noReadings = Runnable { say("No readings after 8 seconds"); todayNote = "The watch didn’t send its readings." }
    private val refresh = object : Runnable { override fun run() { askBattery(); ui.postDelayed(this, REFRESH_MS) } }

    /** True while FS1 X is on the screen. Only then does it connect again by itself. */
    private var shown = false
    private var drops = 0
    private val retry = Runnable { if (shown && Store.keepLink && gatt == null && notices.isEmpty()) { byItself = false; open(app) } }
    /** Called when FS1 X comes to the screen or leaves it. Coming back joins the watch again if the owner was using it. */
    fun shown(context: Context, now: Boolean) {
        app = context.applicationContext; shown = now; ui.removeCallbacks(retry); drops = 0
        val allowed = android.os.Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (now && allowed) ui.post(retry)
    }
    fun connect(context: Context) { Store.keepLink(true); drops = 0; ui.removeCallbacks(retry); byItself = false; ui.removeCallbacks(letGo); open(context) }
    private fun open(context: Context) {
        if (gatt != null) return
        try {
            val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            if (adapter == null || !adapter.isEnabled) { status = "Turn on Bluetooth, then try again"; return }
            val paired = adapter.bondedDevices.filter { it.name?.startsWith(NAME_PREFIX) == true }
            val device = paired.firstOrNull { it.type != BluetoothDevice.DEVICE_TYPE_CLASSIC } ?: paired.firstOrNull()
            if (device == null) { status = "No paired FS1 Pro found. Pair it in Fastrack Smart World first"; return }
            state = Link.Connecting; status = "Connecting…"; say("Connecting to the paired FS1 Pro")
            gatt = device.connectGatt(context.applicationContext, false, callback, BluetoothDevice.TRANSPORT_LE)
            if (gatt == null) fail("Android refused the connection. Try again") else ui.postDelayed(timeout, 25_000)
        } catch (e: SecurityException) { fail("Allow Nearby devices for FS1 X in phone settings") }
    }

    /** The owner ends the connection, so it stays ended until they connect again. */
    fun disconnect() { Store.keepLink(false); ui.removeCallbacks(retry); close() }
    fun close() { notices.clear(); if (gatt != null) { say("Connection closed"); fail("Not connected") } }

    /** Shows a message on the watch, connecting first if needed. Call it on the main thread. A [live] card takes the place of older ones still waiting, so directions never arrive late. */
    fun notify(context: Context, title: String, text: String, live: Boolean = false) {
        app = context.applicationContext
        if (live) { val going = if (step == Step.Note) notices.firstOrNull() else null; notices.removeAll { it.live && it !== going } }
        notices.addLast(Notice(title, text, System.currentTimeMillis(), live)); while (notices.size > 10) notices.removeFirst()
        misses = 0; noticeNote = "Sending a message to the watch…"; ui.removeCallbacks(letGo); again(0)
    }
    private fun again(wait: Long) { ui.removeCallbacks(pump); ui.postDelayed(pump, wait) }
    private fun nextNotice() {
        val now = System.currentTimeMillis(); notices.removeAll { now - it.at > 10 * 60_000 }
        val n = notices.firstOrNull() ?: return
        if (step != Step.None || state == Link.Connecting) return // carries on when that is done
        if (state == Link.Off) {
            byItself = true; open(app)
            if (gatt == null) { notices.clear(); noticeNote = "Not sent: $status" }
            return
        }
        if (!dataReady) { notices.clear(); noticeNote = "Not sent: the watch isn’t answering."; return }
        if (packetSize < 245) { notices.clear(); noticeNote = "Not sent: the Bluetooth connection is too limited."; return }
        if (now < quietUntil) { again(quietUntil - now); return }
        parts = WatchProtocol.notice(n.title, n.text, (n.at / 1000).toInt()); part = 0; partTries = 0; step = Step.Note
        ui.postDelayed(noticeStuck, 8000); say("Sending a message"); noticePart()
    }
    private fun noticePart() {
        val g = gatt ?: return
        if (step != Step.Note || part >= parts.size) return
        val c = g.getService(MAIN)?.getCharacteristic(DATA_TO_WATCH) ?: return
        c.value = parts[part]; c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        if (g.writeCharacteristic(c)) partTries = 0
        else if (++partTries > 40) endNotice("Android couldn’t send the last message.")
        else ui.postDelayed(::noticePart, 50)
    }
    private fun endNotice(why: String) {
        ui.removeCallbacks(noticeStuck); if (step != Step.Note) return
        step = Step.None; notices.removeFirstOrNull(); noticeNote = why; say(why)
        if (notices.isNotEmpty()) again(300) else if (byItself) { ui.removeCallbacks(letGo); ui.postDelayed(letGo, 10_000) }
    }

    /* Settings */
    var settingsNote by mutableStateOf(""); private set
    /** True while the clock is being set or the settings are being read. */
    var busy by mutableStateOf(false); private set
    private var turn = 0; private var full = true; private var sent = ""; private var answers = mapOf<Int, String>()
    private val noSetting = Runnable { if (step == Step.Clock) endSettings("The watch didn’t confirm ${sent.take(6)}, so the clock may not be set.") else if (step == Step.Read) { turn++; nextQuestion() } }
    private val begin = Runnable { beginSettings() }
    private var next = Step.None
    fun setClock(full: Boolean) { this.full = full; startSettings(Step.Clock) }
    fun readSettings() = startSettings(Step.Read)
    private fun startSettings(s: Step) {
        if (busy) return
        if (state != Link.Ready || !dataReady) { settingsNote = "Connect to your watch on Home first."; return }
        busy = true; next = s; settingsNote = "Asking the watch…"; ui.postDelayed(begin, (quietUntil - System.currentTimeMillis()).coerceAtLeast(0)) // after the answers it still owes
    }
    private fun beginSettings() {
        if (!busy || step == Step.Clock || step == Step.Read) return
        if (step != Step.None) { endSettings("The watch is busy. Try again in a moment."); return }
        step = next; turn = 0; answers = emptyMap(); ui.removeCallbacks(letGo); if (step == Step.Clock) nextClock() else nextQuestion()
    }
    private fun nextClock() {
        val g = gatt ?: return; val now = System.currentTimeMillis(); val zone = TimeZone.getDefault().getOffset(now) / 60_000
        if (zone !in 0..840) { endSettings("This time zone hasn’t been tested with your watch, so nothing was sent."); return }
        val all = WatchProtocol.clock(now / 1000, zone, full); if (turn >= all.size) { endSettings("The watch took the time, ${clock(now)}. Check that it shows the same."); return }
        sent = all[turn]; ui.removeCallbacks(noSetting); ui.postDelayed(noSetting, 8000)
        if (!send(g, sent)) endSettings("Android couldn’t send the clock. Try again.")
    }
    private fun nextQuestion() {
        val g = gatt ?: return; val n = WatchProtocol.SETTINGS.keys.elementAtOrNull(turn); ui.removeCallbacks(noSetting)
        if (n == null) {
            if (answers.isNotEmpty()) Store.addPoint(WatchPoint(System.currentTimeMillis(), answers))
            endSettings(if (answers.isEmpty()) "The watch didn’t answer any of the questions." else "Saved ${answers.size} of ${WatchProtocol.SETTINGS.size} settings on this phone."); return
        }
        val c = g.getService(MAIN)?.getCharacteristic(DATA_TO_WATCH) ?: return endSettings("The watch isn’t answering.")
        joiner = ReplyJoiner(0x8200 or n); c.value = WatchProtocol.question(n); c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        settingsNote = "Reading ${turn + 1} of ${WatchProtocol.SETTINGS.size}…"; say("Asked for ${WatchProtocol.SETTINGS[n]}"); ui.postDelayed(noSetting, 5000)
        if (!g.writeCharacteristic(c)) endSettings("Android couldn’t send the question. Try again.")
    }
    private fun endSettings(why: String) {
        ui.removeCallbacks(noSetting); ui.removeCallbacks(begin); if (!busy) return
        if (step == Step.Clock || step == Step.Read) step = Step.None
        busy = false; settingsNote = why; say(why); if (notices.isNotEmpty()) again(300)
    }

    fun askBattery() {
        val g = gatt ?: return
        if (state != Link.Ready || step != Step.None) return
        quietUntil = System.currentTimeMillis() + 9000 // one question at a time: messages wait for the answers
        answered = false; ui.removeCallbacks(noAnswer)
        if (send(g, WatchProtocol.BATTERY)) ui.postDelayed(noAnswer, 8000) else say("Android could not send the question")
    }

    /** One request per tap. Returns false if it could not be sent. */
    fun find(): Boolean { val g = gatt ?: return false; return state == Link.Ready && step == Step.None && send(g, WatchProtocol.FIND) }

    /** Runs after the battery question has gone out, because Android allows one write at a time. */
    private fun askToday() {
        val g = gatt ?: return
        if (state != Link.Ready || !dataReady || step != Step.None) return
        val c = g.getService(MAIN)?.getCharacteristic(DATA_TO_WATCH) ?: return
        joiner = ReplyJoiner(WatchProtocol.TODAY_REPLY)
        c.value = WatchProtocol.today()
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        ui.removeCallbacks(noReadings); say("Sent the readings question")
        if (g.writeCharacteristic(c)) ui.postDelayed(noReadings, 8000) else say("Android could not send the readings question")
    }

    /** Starts sending a face. Every problem is reported in [faceNote] and nothing is sent. */
    fun sendFace(file: ByteArray, isTest: Boolean) {
        if (step == Step.Note) { faceNote = "Busy with a message. Try again in a moment."; return }
        if (step != Step.None) return
        val g = gatt; val pc = Store.battery
        faceNote = when {
            g == null || state != Link.Ready || !dataReady -> "Connect to your watch on Home first."
            packetSize < 247 -> "The Bluetooth connection is too limited for a face. Disconnect, connect and try again."
            pc == null || System.currentTimeMillis() - Store.batteryAt > 15 * 60_000 -> "Tap Refresh on Home first, so the watch battery is known."
            pc < 50 -> "Charge the watch above 50% first."
            !isTest && !Store.faceProved -> "Send the test face first."
            else -> ""
        }
        if (faceNote.isNotEmpty() || g == null) return
        blocks = try { FaceFile.checked(file) } catch (e: RuntimeException) { faceNote = "This isn’t a face for your watch, so it wasn’t sent."; return }
        block = 0; piece = 0; tries = 0; heardStart = false; taken = false; installed = 0; test = isTest; step = Step.Asked; byItself = false; faceSent = 0f; faceNote = "Asking the watch…"
        listOf(noAnswer, noReadings).forEach(ui::removeCallbacks)
        g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
        if (send(g, WatchProtocol.FACE)) ui.postDelayed(faceStuck, 10_000) else endFace(false, "Android could not start the transfer. Nothing was sent.")
    }

    private fun facePiece() {
        val g = gatt ?: return
        if (step != Step.Blocks) return
        val c = g.getService(MAIN)?.getCharacteristic(DATA_TO_WATCH) ?: return
        c.value = blocks[block][piece]
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        if (g.writeCharacteristic(c)) tries = 0
        else if (++tries > 40) endFace(false, "Android stopped sending. Check that the watch still works, then try again.")
        else ui.postDelayed(::facePiece, 50)
    }
    private fun pieceGone(st: Int) {
        if (step != Step.Blocks) return
        if (st != BluetoothGatt.GATT_SUCCESS) { endFace(false, "Sending failed (code $st). Check that the watch still works, then try again."); return }
        if (++piece < blocks[block].size) facePiece() else if (taken) nextBlock()
    }
    private fun blockTaken(n: Int) {
        if (step != Step.Blocks) return
        if (n != block + 1 || piece < blocks[block].size - 1) { endFace(false, "The watch’s answer didn’t match block ${block + 1}, so sending stopped."); return }
        // The answer can arrive before Android reports the last piece as gone. Wait for both, so nothing is sent out of order.
        taken = true
        if (piece == blocks[block].size) nextBlock()
    }
    private fun nextBlock() {
        ui.removeCallbacks(faceStuck); taken = false; block++; piece = 0; faceSent = block.toFloat() / blocks.size; faceNote = "Sending… keep the watch close"
        if (block < blocks.size) { ui.postDelayed(faceStuck, 10_000); facePiece() }
        else { step = Step.Finishing; faceNote = "Sent. The watch is putting it in place…"; ui.postDelayed(faceStuck, 90_000) }
    }
    private fun faceReply(reply: String) {
        if (step != Step.None && reply.startsWith("AT+FSS:23,")) {
            installed = reply.substringAfter(",").toInt()
            if (step == Step.Finishing) { faceNote = "Sent. The watch is installing it: $installed%"; ui.removeCallbacks(faceStuck); ui.postDelayed(faceStuck, 60_000) }
            return
        }
        when {
            step == Step.Asked && reply == WatchProtocol.FACE -> heardStart = true
            step == Step.Asked && reply.startsWith("AT+SUM") -> endFace(false, "The watch said no. Nothing was sent.")
            step == Step.Asked && heardStart && reply == "AT+FSS:25,1" -> { step = Step.Blocks; ui.removeCallbacks(faceStuck); ui.postDelayed(faceStuck, 10_000); say("Sending ${blocks.size} face blocks"); facePiece() }
            step == Step.Finishing && reply == "AT+FSS:25,0" -> { say("The watch installed $installed%")
                if (installed == 100) endFace(true, "Done. The watch says the face is installed.") else endFace(false, "The watch stopped installing at $installed%, so the face isn’t ready to use.") }
            step == Step.Blocks && reply == "AT+FSS:25,0" -> endFace(false, "The watch ended the transfer early.")
        }
    }
    private fun endFace(ok: Boolean, why: String) {
        ui.removeCallbacks(faceStuck)
        if (step != Step.Asked && step != Step.Blocks && step != Step.Finishing) return
        step = Step.None; faceSent = null; faceNote = why; blocks = emptyList(); say(if (ok) "Face finished" else "Face stopped at block $block")
        if (ok && test) Store.proveFace()
        try { gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED) } catch (_: SecurityException) { }
        if (gatt != null) ui.postDelayed({ askBattery() }, 3000)
        if (notices.isNotEmpty()) again(4000)
    }

    /** Turns on replies from one channel. False if the watch doesn't have it or Android refuses. */
    private fun listen(g: BluetoothGatt, id: UUID): Boolean {
        val c = g.getService(MAIN)?.getCharacteristic(id) ?: return false
        val d = c.getDescriptor(CCCD) ?: return false
        if (!g.setCharacteristicNotification(c, true)) return false
        d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        return g.writeDescriptor(d)
    }

    private fun send(g: BluetoothGatt, command: String): Boolean {
        val c = g.getService(MAIN)?.getCharacteristic(TO_WATCH) ?: return false
        c.value = WatchProtocol.encode(command)
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        say("Sent $command"); lastSent = command
        return try { g.writeCharacteristic(c) } catch (e: SecurityException) { false }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, st: Int, now: Int) = on(g) {
            if (now == BluetoothProfile.STATE_CONNECTED) { say("Connected, status $st"); if (!g.requestMtu(247)) g.discoverServices() }
            else if (now == BluetoothProfile.STATE_DISCONNECTED) { say("Link closed, status $st"); fail("The watch disconnected (code $st)"); rejoin() }
        }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, st: Int) = on(g) { packetSize = mtu; say("Packet size $mtu"); if (state != Link.Ready) g.discoverServices() }
        override fun onServicesDiscovered(g: BluetoothGatt, st: Int) = on(g) {
            val s = g.getService(MAIN); val c = s?.getCharacteristic(FROM_WATCH)
            if (c == null || s.getCharacteristic(TO_WATCH) == null) { fail("This watch doesn’t have the expected service"); return@on }
            g.setCharacteristicNotification(c, true)
            val d = c.getDescriptor(CCCD)
            if (d == null) { ready(); return@on }
            d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (!g.writeDescriptor(d)) fail("Could not turn on replies from the watch")
        }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, st: Int) = on(g) {
            say("Listening for replies, status $st")
            if (d.characteristic.uuid == DATA_FROM_WATCH) { dataReady = st == BluetoothGatt.GATT_SUCCESS; ready() }
            else if (!listen(g, DATA_FROM_WATCH)) ready()
        }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, st: Int) = on(g) { if (c.uuid == DATA_TO_WATCH && step == Step.Note) { if (st == BluetoothGatt.GATT_SUCCESS) { part++; noticePart() } else endNotice("The last message couldn’t be sent.") } else if (c.uuid == DATA_TO_WATCH && step == Step.Blocks) pieceGone(st) else if (c.uuid == TO_WATCH && lastSent == WatchProtocol.BATTERY) askToday() }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            val v = c.value?.clone() ?: return
            if (c.uuid == DATA_FROM_WATCH) on(g) { heardData(v) }
            else on(g) { heard(String(v, Charsets.US_ASCII).replace("\u0000", "").trim()) }
        }
    }

    private fun ready() {
        if (state == Link.Ready) return
        ui.removeCallbacks(timeout); state = Link.Ready; status = "Connected"; drops = 0; say("Ready"); ui.post(refresh); again(100)
    }
    private fun heardData(v: ByteArray) {
        if (step == Step.Note && part >= parts.size && WatchProtocol.noticeTaken(v)) { misses = 0; endNotice("The watch took the last message."); return }
        WatchProtocol.faceBlock(v)?.let { blockTaken(it); return }
        val body = joiner.add(v) ?: return
        if (step == Step.Read) { val n = WatchProtocol.SETTINGS.keys.elementAt(turn); say("Watch: ${WatchProtocol.SETTINGS[n]}, ${body.size} bytes"); answers = answers + (n to body.joinToString("") { "%02x".format(it) }); turn++; nextQuestion(); return }
        quietUntil = 0; if (notices.isNotEmpty()) again(200)
        ui.removeCallbacks(noReadings); say("Watch: readings, ${body.size} bytes, battery byte ${body.getOrNull(92)}, filled at " + body.indices.filter { body[it] != 0.toByte() }.joinToString(","))
        val r = Readings.decode(body)
        if (r == null) todayNote = "The watch’s answer wasn’t in the expected form." else { today = r; todayAt = System.currentTimeMillis(); Store.addDay(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()), r.steps) }
    }
    private fun heard(reply: String) {
        val transfer = Regex("AT\\+(SUM:\\d{1,3}|FSS:\\d{1,3},\\d{1,3})").matches(reply)
        if (!reply.startsWith("AT+FSS:23,")) say("Watch: " + if (transfer) reply else WatchProtocol.safeName(reply))
        if (transfer) { faceReply(reply); return }
        if (step == Step.Clock && reply.startsWith(sent.take(6))) { if (reply == sent) { turn++; nextClock() } else endSettings("The watch answered ${sent.take(6)} differently, so the clock may not be set."); return }
        val pc = WatchProtocol.battery(reply) ?: return
        answered = true; ui.removeCallbacks(noAnswer); status = "Connected"; Store.setBattery(pc, System.currentTimeMillis())
    }
    /** Runs on the screen thread and drops events from a link that is already closed. */
    private fun on(g: BluetoothGatt, r: () -> Unit) { ui.post { if (g === gatt) try { r() } catch (e: SecurityException) { fail("Allow Nearby devices for FS1 X in phone settings") } } }
    private fun fail(why: String) {
        endFace(false, "The connection was lost before the face was finished. Check that the watch still works, then try again.")
        endSettings("The connection was lost before this was finished.")
        // A message that was fully sent is not sent again, so it can't show up twice.
        if (step == Step.Note) { step = Step.None; if (part >= parts.size) notices.removeFirstOrNull() }
        dataReady = false; packetSize = 23; quietUntil = 0
        listOf(timeout, noAnswer, noReadings, refresh, noticeStuck, letGo).forEach(ui::removeCallbacks)
        val g = gatt; gatt = null; state = Link.Off; status = why
        try { g?.disconnect(); g?.close() } catch (_: SecurityException) { }
        if (notices.isNotEmpty()) { if (++misses <= 2) again(5000L * misses) else { notices.clear(); noticeNote = "Couldn’t reach the watch, so the last message wasn’t sent."; say(noticeNote) } }
    }
    /** Tries again after a lost link, waiting longer each time the watch stays away. */
    private fun rejoin() {
        if (!shown || !Store.keepLink || notices.isNotEmpty()) return
        val wait = Rejoin.wait(drops++); say("Trying again in $wait s"); ui.removeCallbacks(retry); ui.postDelayed(retry, wait * 1000L)
    }
    private fun say(t: String) { log.add(SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + "  " + t); if (log.size > 200) log.removeAt(0) }
}
