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

    /** Bytes for an allowed command. Anything else throws, so it can never reach the radio. */
    fun encode(command: String): ByteArray {
        require(command in ALLOWED) { "Command is not on the allowlist" }
        return (command + "\u0000").toByteArray(Charsets.US_ASCII)
    }

    /** "AT+GBS:86,0" gives 86; anything else gives null. */
    fun battery(reply: String): Int? =
        Regex("AT\\+GBS:(\\d{1,3})(?:,.*)?", RegexOption.DOT_MATCHES_ALL).matchEntire(reply)?.groupValues?.get(1)?.toInt()?.takeIf { it <= 100 }

    /** Only the command name is logged, because values could be private. */
    fun safeName(reply: String): String = Regex("AT\\+[A-Z]{2,5}").find(reply)?.takeIf { it.range.first == 0 }?.value ?: "data"
}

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

    private val ui = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var answered = false
    private var lastSent = ""
    private var joiner = ReplyJoiner(WatchProtocol.TODAY_REPLY)
    private var dataReady = false
    private var packetSize = 23
    private enum class Step { None, Asked, Blocks, Finishing }
    private var step = Step.None
    private var blocks = emptyList<List<ByteArray>>()
    private var block = 0; private var piece = 0; private var tries = 0; private var heardStart = false; private var taken = false; private var installed = 0; private var test = false
    private val faceStuck = Runnable { endFace(false, "The watch stopped answering at ${((faceSent ?: 0f) * 100).toInt()}%. Check that the watch still works, then try again.") }
    private val timeout = Runnable { if (state != Link.Ready) fail("Couldn’t connect. Force stop Fastrack Smart World, then try again.") }
    private val noAnswer = Runnable { if (!answered) { say("No battery answer after 8 seconds"); status = "Connected, but the watch didn’t answer" } }
    private val noReadings = Runnable { say("No readings after 8 seconds"); todayNote = "The watch didn’t send its readings." }
    private val refresh = object : Runnable { override fun run() { askBattery(); ui.postDelayed(this, REFRESH_MS) } }

    fun connect(context: Context) {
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

    fun disconnect() { if (gatt != null) { say("Disconnected by you"); fail("Not connected") } }

    fun askBattery() {
        val g = gatt ?: return
        if (state != Link.Ready || step != Step.None) return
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
        block = 0; piece = 0; tries = 0; heardStart = false; taken = false; installed = 0; test = isTest; step = Step.Asked; faceSent = 0f; faceNote = "Asking the watch…"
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
        if (step == Step.None) return
        step = Step.None; faceSent = null; faceNote = why; blocks = emptyList(); say(if (ok) "Face finished" else "Face stopped at block $block")
        if (ok && test) Store.proveFace()
        try { gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED) } catch (_: SecurityException) { }
        if (gatt != null) ui.postDelayed({ askBattery() }, 3000)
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
            else if (now == BluetoothProfile.STATE_DISCONNECTED) { say("Link closed, status $st"); fail("The watch disconnected (code $st)") }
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
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, st: Int) = on(g) { if (c.uuid == DATA_TO_WATCH && step == Step.Blocks) pieceGone(st) else if (c.uuid == TO_WATCH && lastSent == WatchProtocol.BATTERY) askToday() }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            val v = c.value?.clone() ?: return
            if (c.uuid == DATA_FROM_WATCH) on(g) { heardData(v) }
            else on(g) { heard(String(v, Charsets.US_ASCII).replace("\u0000", "").trim()) }
        }
    }

    private fun ready() {
        if (state == Link.Ready) return
        ui.removeCallbacks(timeout); state = Link.Ready; status = "Connected"; say("Ready"); ui.post(refresh)
    }
    private fun heardData(v: ByteArray) {
        WatchProtocol.faceBlock(v)?.let { blockTaken(it); return }
        val body = joiner.add(v) ?: return
        ui.removeCallbacks(noReadings); say("Watch: readings, ${body.size} bytes, battery byte ${body.getOrNull(92)}, filled at " + body.indices.filter { body[it] != 0.toByte() }.joinToString(","))
        val r = Readings.decode(body)
        if (r == null) todayNote = "The watch’s answer wasn’t in the expected form." else { today = r; todayAt = System.currentTimeMillis() }
    }
    private fun heard(reply: String) {
        val transfer = Regex("AT\\+(SUM:\\d{1,3}|FSS:\\d{1,3},\\d{1,3})").matches(reply)
        if (!reply.startsWith("AT+FSS:23,")) say("Watch: " + if (transfer) reply else WatchProtocol.safeName(reply))
        if (transfer) { faceReply(reply); return }
        val pc = WatchProtocol.battery(reply) ?: return
        answered = true; ui.removeCallbacks(noAnswer); status = "Connected"; Store.setBattery(pc, System.currentTimeMillis())
    }
    /** Runs on the screen thread and drops events from a link that is already closed. */
    private fun on(g: BluetoothGatt, r: () -> Unit) { ui.post { if (g === gatt) try { r() } catch (e: SecurityException) { fail("Allow Nearby devices for FS1 X in phone settings") } } }
    private fun fail(why: String) {
        endFace(false, "The connection was lost before the face was finished. Check that the watch still works, then try again.")
        dataReady = false
        listOf(timeout, noAnswer, noReadings, refresh).forEach(ui::removeCallbacks)
        val g = gatt; gatt = null; state = Link.Off; status = why
        try { g?.disconnect(); g?.close() } catch (_: SecurityException) { }
    }
    private fun say(t: String) { log.add(SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + "  " + t); if (log.size > 200) log.removeAt(0) }
}
