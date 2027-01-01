package dev.fs1x.companion

import java.io.ByteArrayOutputStream

/**
 * Builds and reads FS1 Pro watch face files, laid out as in docs/FS1X_BLE_PROTOCOL.md.
 * Nothing here talks to the watch. WatchLink sends, and only what [checked] lets through.
 */
object FaceFile {
    const val W = 410; const val H = 502
    const val PREVIEW_W = 300; const val PREVIEW_H = 367
    /** Unpacked size of the face this watch is known to accept. Never send a bigger one: its storage limit is unknown. */
    const val MOST = 762168
    private const val PART = 2048
    private const val BASE = 0x800
    private const val TABLE = 0x40
    private const val PICTURES = 40
    private val NAME = "393-2".toByteArray().copyOf(12)

    class Pic(val w: Int, val h: Int, val rgb: IntArray) { init { require(w > 0 && h > 0 && rgb.size == w * h) } }
    data class Spot(val x: Int, val y: Int)
    /**
     * One clock hand, drawn pointing up. The watch turns it about the middle of the screen, [pivot] rows below the tip. Black is see-through.
     * The watch blends each dot with the next one in memory, so the outer columns have to be black.
     */
    class Hand(val pic: Pic, val pivot: Int) {
        init {
            require(pic.w in 4..60 && pic.w % 2 == 0 && pic.h in 20..240 && pivot in 1..pic.h) { "Not a hand" }
            for (end in listOf(pivot, pic.h - pivot)) require(end * end + pic.w * pic.w / 4 <= 200 * 200) { "The hand leaves the screen" }
            require((0 until pic.h).all { pic.rgb[it * pic.w] and 0xFFFFFF == 0 && pic.rgb[it * pic.w + pic.w - 1] and 0xFFFFFF == 0 }) { "The hand has no clear edge" }
        }
    }
    /**
     * [spots] are the places for hours, colon, minutes, weekday and day of the month, in that order.
     * [frames] make the background move: the watch plays them there and back. Behind them is a plain [background].
     */
    class Design(val preview: Pic, val background: Pic, val symbols: List<Pic>, val weekdays: List<Pic>, val small: List<Pic>, val spots: List<Spot>, val time: Int, val frames: List<Pic> = emptyList(),
        val hands: List<Hand> = emptyList(), val compact: Boolean = frames.isNotEmpty()) {
        init {
            require(preview.w == PREVIEW_W && preview.h == PREVIEW_H && background.w == W && background.h == H)
            require(symbols.size == 14 && weekdays.size == 14 && small.size == 10 && spots.size == 5)
            for (set in listOf(symbols, weekdays, small)) require(set.all { it.w == set[0].w && it.h == set[0].h })
            LAYERS.forEachIndexed { i, l ->
                val p = pictures[l.first]; val s = spots[i]
                require(s.x >= 0 && s.y >= 0 && s.x + p.w * l.digits <= W && s.y + p.h <= H) { "Layer $i is off the screen" }
            }
            if (moving) require(compact && frames.size in 3..MOST_FRAMES && frames.all { it.w == W && it.h == H })
            require(hands.size in listOf(0, 2, 3))
        }
        val moving get() = frames.isNotEmpty()
        /** The order the watch plays the frames in, one full loop. Going there and back leaves no jump. */
        val loop: List<Int> get() = if (moving) frames.indices + (frames.size - 2 downTo 1) else emptyList()
        val pictures: List<Pic> get() = listOf(preview, background) + symbols + weekdays + small
    }
    private class Layer(val first: Int, val digits: Int, val icon: Int)
    private val LAYERS = listOf(Layer(2, 2, 4), Layer(12, 1, 1), Layer(2, 2, 4), Layer(16, 1, 1), Layer(30, 2, 4))
    /** What each layer shows, background first: nothing, hours, nothing, minutes, weekday, day. */
    private val SHOWS = "FF010302FF01040207040202"
    /**
     * A moving face has one more layer, right after the background: a loop of pictures (kind 5).
     * The loop must never be the first layer. The watch puts a layer of its own in front and would then read the loop's length as zero.
     */
    private const val MOVING_SHOWS = "FF01FF050302FF01040207040202"
    private const val LOOP = 0x430
    /** How long each frame stays. The watch's own program accepts 200, 250, 500 and 1000. */
    const val FRAME_MS = 200
    const val MOST_FRAMES = 24
    /** The owner approved sending faces with a moving background on 1 January 2027, after seeing the preview, the new bytes and the risk. */
    const val MOVING_APPROVED = true
    /** The owner approved a moving face with hands (Orbit) on 1 January 2027, after seeing the preview and the risk. Still faces with hands or a compact background still wait. */
    const val HANDS_APPROVED = true
    const val HAND_X = 205; const val HAND_Y = 251

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun ByteArray.put(at: Int, s: String) = hex(s).copyInto(this, at)
    private fun ByteArray.put16(at: Int, v: Int) { this[at] = v.toByte(); this[at + 1] = (v shr 8).toByte() }
    private fun ByteArray.put32(at: Int, v: Int) { put16(at, v); put16(at + 2, v ushr 16) }
    /** The creation time is the one number stored with its largest byte first. */
    private fun ByteArray.time(at: Int, v: Int) { for (i in 0..3) this[at + i] = (v ushr (24 - 8 * i)).toByte() }
    private fun ByteArray.u8(at: Int) = this[at].toInt() and 0xFF
    private fun ByteArray.u16(at: Int) = u8(at) or (u8(at + 1) shl 8)
    private fun ByteArray.i32(at: Int) = u16(at) or (u16(at + 2) shl 16)

    /** The whole face before packing. */
    fun build(d: Design): ByteArray {
        val pics = d.pictures; val loop = d.loop; val count = PICTURES + loop.size + d.hands.size; val start = TABLE + 4 * count; val frames = d.frames.map(::squash)
        // A compact background leaves room for moving light or bigger numbers.
        val plain = if (d.compact) squash(d.background) else ByteArray(0)
        val still = pics.indices.filter { it != 1 || !d.compact }; val pixels = still.sumOf { pics[it].w * pics[it].h * 2 } + plain.size + frames.sumOf { it.size } + d.hands.sumOf { it.pic.rgb.size * 2 }
        val o = ByteArray(BASE + start + pixels + 16)
        o.put(0, "01000203090200040000000803002000"); o.fill(-1, 0x10, 0x2F)
        o.put(0x2F, "0400040008000011000101120002FEFF14000400080000150001001600040000000822000102")
        o.put(0x200, "09007019FEFF0000000400001D6A69F12F38EA1182A767370A3CA32E"); o.fill(-1, 0x21C, 0x260)
        o.put(0x260, "00000008"); o.fill(-1, 0x264, 0x374); o.fill(-1, 0x394, 0x400)
        o.time(0x400, d.time); o.put16(0x408, PREVIEW_W); o.put16(0x40A, PREVIEW_H); o.put16(0x414, W); o.put16(0x416, H); o.put16(0x418, 1); o.put16(0x41E, 1)
        LAYERS.forEachIndexed { i, l ->
            val a = 0x430 + (if (d.moving) i + 1 else i) * 0x30; val p = pics[l.first]
            o.put16(a + 12, d.spots[i].x); o.put16(a + 14, d.spots[i].y); o.put16(a + 20, p.w); o.put16(a + 22, p.h)
            o.put32(a + 24, l.first); o.put16(a + 28, l.icon); o.put16(a + 30, 1)
        }
        o.put(0x70C, if (d.moving) MOVING_SHOWS else SHOWS)
        if (d.compact) o[0x41F] = 1
        // Hands come last, so they lie on top. The watch takes the first as hours, the next as minutes and the third as seconds.
        d.hands.forEachIndexed { i, h ->
            val n = LAYERS.size + i + if (d.moving) 1 else 0; val a = 0x430 + n * 0x30
            o.put16(a + 12, HAND_X - h.pic.w / 2); o.put16(a + 14, HAND_Y - h.pivot); o.put16(a + 20, h.pic.w); o.put16(a + 22, h.pic.h); o.put32(a + 24, PICTURES + loop.size + i); o.put16(a + 28, 3); o.put16(a + 30, 1)
            o.put16(a + 32, HAND_X); o.put16(a + 34, HAND_Y); o.put16(a + 36, h.pic.w); o.put16(a + 38, h.pic.h); o.put16(a + 40, h.pivot); o.put32(a + 44, 0x3F800000)
            o.put(0x70E + 2 * n, "FF06")
        }
        if (d.moving) {
            o.put16(LOOP + 20, W); o.put16(LOOP + 22, H); o.put32(LOOP + 24, PICTURES); o.put16(LOOP + 30, 0x0101)
            o.put16(LOOP + 32, FRAME_MS); o.put16(LOOP + 34, loop.size)
        }
        o.put(0x74C, "C800"); o.put16(0x74E, (0x400 until 0x40A).sumOf { o.u8(it) }.inv()); o.fill(-1, 0x750, BASE)
        NAME.copyInto(o, BASE); o.put16(BASE + 12, count); o.put16(BASE + 14, 2)
        o.put32(BASE + 0x34, start); o.put32(BASE + 0x38, pixels); o.time(BASE + 0x3C, d.time)
        var at = start
        fun raw(p: Pic) { for (c in p.rgb) { val v = to565(c); o[BASE + at] = (v shr 8).toByte(); o[BASE + at + 1] = v.toByte(); at += 2 } }
        for (i in still) { o.put32(BASE + TABLE + 4 * i, at); raw(pics[i]) }
        if (d.compact) { o.put32(BASE + TABLE + 4, at); plain.copyInto(o, BASE + at); at += plain.size }
        val places = frames.map { f -> at.also { f.copyInto(o, BASE + at); at += f.size } }
        loop.forEachIndexed { i, n -> o.put32(BASE + TABLE + 4 * (PICTURES + i), places[n]) }
        d.hands.forEachIndexed { i, h -> o.put32(BASE + TABLE + 4 * (PICTURES + loop.size + i), at); raw(h.pic) }
        NAME.copyInto(o, BASE + at); o.time(BASE + at + 12, d.time)
        return o
    }

    /** Bytes left for [frames] in the largest accepted face, next to these still pictures and a plain [background]. */
    fun room(still: List<Pic>, background: Pic) = MOST - squash(background).size - BASE - TABLE - 4 * PICTURES - 16 - still.sumOf { it.w * it.h * 2 }
    /** Bytes one picture takes when it is stored compactly. */
    fun weigh(p: Pic) = squash(p).size
    fun weight(frames: List<Pic>) = frames.sumOf { squash(it).size } + 4 * (2 * frames.size - 2)

    /**
     * The watch's own compact picture: where each row starts, then runs of (how many colours, how often each is repeated, the colours).
     * Rows that are the same are stored once.
     */
    private fun squash(p: Pic): ByteArray {
        val out = ByteArrayOutputStream(); val table = ByteArray(4 * p.h); val seen = HashMap<String, Int>()
        for (y in 0 until p.h) {
            val row = String(CharArray(p.w) { to565(p.rgb[y * p.w + it]).toChar() })
            table.put32(4 * y, seen.getOrPut(row) { (table.size + out.size()).also { out.write(runs(row)) } })
        }
        return table + out.toByteArray()
    }
    private fun runs(row: String): ByteArray {
        val o = ByteArrayOutputStream(); val wide = if (row.length % 2 == 0 && row.indices.step(2).all { row[it] == row[it + 1] }) 2 else 1
        val dots = if (wide == 1) row else row.filterIndexed { i, _ -> i % 2 == 0 }
        fun colour(c: Char) { o.write(c.code shr 8); o.write(c.code) }
        var from = 0; var i = 0
        fun plain(to: Int) { while (from < to) { val n = minOf(255, to - from); o.write(n); o.write(wide); repeat(n) { colour(dots[from++]) } } }
        while (i < dots.length) {
            var j = i; while (j < dots.length && dots[j] == dots[i] && (j - i + 1) * wide <= 255) j++
            if (j - i >= 3) { plain(i); o.write(1); o.write((j - i) * wide); colour(dots[i]); from = j }
            i = j
        }
        plain(dots.length); return o.toByteArray()
    }
    private fun unsquash(o: ByteArray, at: Int): Pic {
        val rgb = IntArray(W * H)
        for (y in 0 until H) {
            var p = at + o.i32(at + 4 * y); var x = 0
            while (x < W) {
                val n = o.u8(p); val times = o.u8(p + 1); p += 2; require(n > 0 && times > 0 && x + n * times <= W) { "Damaged picture" }
                repeat(n) { val c = from565((o.u8(p) shl 8) or o.u8(p + 1)); p += 2; repeat(times) { rgb[y * W + x++] = c } }
            }
        }
        return Pic(W, H, rgb)
    }

    /** Reads an unpacked face with the same layer list back into its pieces. */
    fun read(o: ByteArray): Design {
        val moving = o.u8(0x70F) == 5; val compact = o.u8(0x41F) == 1; val layers = if (moving) 0x460 else 0x430
        fun size(i: Int): Pair<Int, Int> = when {
            i == 0 -> o.u16(0x408) to o.u16(0x40A); i == 1 -> o.u16(0x414) to o.u16(0x416)
            else -> (layers + 0x30 * (if (i < 16) 0 else if (i < 30) 3 else 4)).let { o.u16(it + 20) to o.u16(it + 22) }
        }
        val frames = if (!moving) emptyList() else {
            val n = o.u16(LOOP + 34) / 2 + 1; require(n in 3..MOST_FRAMES)
            (0 until n).map { unsquash(o, BASE + o.i32(BASE + TABLE + 4 * (PICTURES + it))) }
        }
        val pics = (0 until PICTURES).map { i ->
            if (i == 1 && compact) return@map unsquash(o, BASE + o.i32(BASE + TABLE + 4))
            val (w, h) = size(i); val at = BASE + o.i32(BASE + TABLE + 4 * i)
            Pic(w, h, IntArray(w * h) { from565((o.u8(at + 2 * it) shl 8) or o.u8(at + 2 * it + 1)) })
        }
        val turn = if (moving) o.u16(LOOP + 34) else 0; val at0 = LAYERS.size + if (moving) 1 else 0
        val hands = (0 until 3).takeWhile { o.u8(0x70F + 2 * (at0 + it)) == 6 }.map {
            val a = 0x430 + (at0 + it) * 0x30; val w = o.u16(a + 20); val h = o.u16(a + 22); require(w in 4..60 && h in 20..240); val at = BASE + o.i32(BASE + TABLE + 4 * (PICTURES + turn + it))
            Hand(Pic(w, h, IntArray(w * h) { from565((o.u8(at + 2 * it) shl 8) or o.u8(at + 2 * it + 1)) }), o.u16(a + 40))
        }
        val spots = LAYERS.indices.map { val a = layers + it * 0x30; Spot(o.u16(a + 12), o.u16(a + 14)) }
        return Design(pics[0], pics[1], pics.subList(2, 16), pics.subList(16, 30), pics.subList(30, 40), spots, Integer.reverseBytes(o.i32(0x400)), frames, hands, compact)
    }

    fun to565(c: Int) = ((c shr 19 and 31) shl 11) or ((c shr 10 and 63) shl 5) or (c shr 3 and 31)
    fun from565(v: Int): Int { val r = v shr 11 and 31; val g = v shr 5 and 63; val b = v and 31; return (255 shl 24) or ((r shl 3 or (r shr 2)) shl 16) or ((g shl 2 or (g shr 4)) shl 8) or (b shl 3 or (b shr 2)) }

    /** Splits a face into 2048-byte parts, each with its own header, as the watch expects. */
    fun pack(raw: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(); val count = (raw.size + PART - 1) / PART
        for (n in 0 until count) {
            val part = raw.copyOfRange(n * PART, minOf(raw.size, (n + 1) * PART)); val q = squeeze(part); val h = ByteArray(32)
            "PCBL".toByteArray().copyInto(h); h[8] = 1
            h.put32(16, raw.size); h.put32(20, n * PART); h.put16(24, count); h.put16(26, n); h.put16(28, part.size); h.put16(30, q.size)
            out.write(h); out.write(q)
        }
        return out.toByteArray()
    }

    /** The reverse of [pack]. Throws if any part is damaged. */
    fun unpack(file: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(); var at = 0; var n = 0
        while (at < file.size) {
            require(at + 41 <= file.size && String(file, at, 4, Charsets.US_ASCII) == "PCBL" && file.u16(at + 26) == n && file.i32(at + 20) == out.size()) { "Part $n is damaged" }
            val size = file.u16(at + 28); val packed = file.u16(at + 30); require(at + 32 + packed <= file.size)
            out.write(expand(file.copyOfRange(at + 32, at + 32 + packed), size)); at += 32 + packed; n++
        }
        require(n > 0 && out.size() == file.i32(16) && n == file.u16(24)) { "The file is incomplete" }
        return out.toByteArray()
    }

    /**
     * The Bluetooth packets for one face, block by block: a 20-byte header, then pieces of up to 242 bytes.
     * Private, so a file can only be sent through [checked].
     */
    private fun packets(file: ByteArray): List<List<ByteArray>> {
        val count = (file.size + PART - 1) / PART
        fun ByteArray.big(at: Int, v: Int) { this[at] = (v shr 8).toByte(); this[at + 1] = v.toByte() }
        return (0 until count).map { n ->
            val data = file.copyOfRange(n * PART, minOf(file.size, (n + 1) * PART)); val h = ByteArray(20)
            h.put(0, "FFFF4247010003F3"); h.big(8, data.size + 2); h.big(10, n * PART ushr 16); h.big(12, n * PART); h.big(14, count); h.big(16, n + 1)
            h.big(18, h.sumOf { it.toInt() and 0xFF }.inv())
            val sum = data.sumOf { it.toInt() and 0xFF }; val body = data + ByteArray(2).also { it.big(0, ((sum and 0xFFFF) + (sum ushr 16)).inv()) }
            listOf(h) + (body.indices step 242).map { a -> val e = minOf(body.size, a + 242); ByteArray(2).also { it.big(0, e) } + body.copyOfRange(a, e) }
        }
    }

    /** Reads a face, only if it is byte for byte one that [build] makes and within the accepted size. Anything else throws. */
    fun proper(file: ByteArray): Design {
        val raw = unpack(file)
        require(raw.size in BASE + 1..MOST) { "Not a face for this watch" }
        val face = read(raw)
        require(build(face).contentEquals(raw)) { "Not a face for this watch" }
        return face
    }

    /** True for a kind of face the owner has not approved yet. */
    fun locked(d: Design) = if (d.moving) d.hands.isNotEmpty() && !HANDS_APPROVED else d.hands.isNotEmpty() || d.compact

    /** The packets for a face, only if it is [proper] and of a kind the owner approved. Anything else throws. */
    fun checked(file: ByteArray): List<List<ByteArray>> {
        val face = proper(file)
        require(!face.moving || MOVING_APPROVED) { "Moving faces are not approved" }
        require(!locked(face)) { "This kind of face is not approved" }
        return packets(file)
    }

    /*
     * QuickLZ level 3: a 9-byte header, then groups of up to 31 items led by a word that says which are copies.
     * It makes the same choices as Fastrack's packer, so the recorded face packs to the same bytes. Keep it that way.
     */
    private fun squeeze(s: ByteArray): ByteArray {
        val o = ByteArray(s.size * 2 + 64); var p = 9; var word = p; p += 4; var bits = 0; var used = 0
        val seen = IntArray(4096 * 16); val times = IntArray(4096); val lastCopy = s.size - 11; var i = 0
        fun item(copy: Boolean) {
            if (used == 31) { o.put32(word, bits or Int.MIN_VALUE); word = p; p += 4; bits = 0; used = 0 }
            if (copy) bits = bits or (1 shl used); used++
        }
        fun key(k: Int): Int { val f = s.u8(k) or (s.u8(k + 1) shl 8) or (s.u8(k + 2) shl 16); return ((f shr 12) xor f) and 4095 }
        fun note(k: Int) { val h = key(k); seen[h * 16 + (times[h] and 15)] = k; times[h] = (times[h] + 1) and 255 }
        while (i < s.size) {
            var best = 0; var at = 0
            if (i <= lastCopy) {
                val most = minOf(255, s.size - 4 - i); val h = key(i)
                for (k in 0 until minOf(16, times[h])) {
                    val c = seen[h * 16 + k]
                    if (c < i - 2 && s[c] == s[i] && s[c + 1] == s[i + 1] && s[c + 2] == s[i + 2]) {
                        var l = 3; while (l < most && s[c + l] == s[i + l]) l++
                        if (l > best || (l == best && c > at)) { best = l; at = c }
                    }
                }
            }
            if (used == 31 && i <= lastCopy && i > 3 * (s.size shr 2) && p > i - (i shr 5)) { p = o.size; break }
            item(best >= 3)
            if (best < 3) { if (i <= lastCopy) note(i); o[p++] = s[i++]; continue }
            val from = i - at
            when {
                best == 3 && from <= 63 -> o[p++] = (from shl 2).toByte()
                best == 3 -> { o.put16(p, (from shl 2) or 1); p += 2 }
                best <= 18 && from <= 1023 -> { o.put16(p, (from shl 6) or ((best - 3) shl 2) or 2); p += 2 }
                best <= 33 -> { val v = (from shl 7) or ((best - 2) shl 2) or 3; o.put16(p, v); o[p + 2] = (v shr 16).toByte(); p += 3 }
                else -> { o.put32(p, (from shl 15) or ((best - 3) shl 7) or 3); p += 4 }
            }
            repeat(best) { note(i++) }
        }
        o.put32(word, bits or Int.MIN_VALUE)
        if (p >= s.size + 9) { p = s.size + 9; o[0] = 0x4E; s.copyInto(o, 9) } else o[0] = 0x4F
        o.put32(1, p); o.put32(5, s.size)
        return o.copyOf(p)
    }

    private fun expand(packed: ByteArray, size: Int): ByteArray {
        require(packed.i32(1) == packed.size && packed.i32(5) == size) { "Wrong part size" }
        if (packed.u8(0) and 1 == 0) return packed.copyOfRange(9, 9 + size)
        val s = packed.copyOf(packed.size + 8); val o = ByteArray(size); var p = 9; var n = 0; var word = 1
        while (n < size) {
            if (word == 1) { word = s.i32(p); p += 4 }
            val copy = word and 1 == 1; word = word ushr 1
            if (!copy) { o[n++] = s[p++]; continue }
            val f = s.i32(p); val from: Int; val len: Int
            when {
                f and 3 == 0 -> { from = f and 0xFF shr 2; len = 3; p += 1 }
                f and 2 == 0 -> { from = f and 0xFFFF shr 2; len = 3; p += 2 }
                f and 1 == 0 -> { from = f and 0xFFFF shr 6; len = (f shr 2 and 15) + 3; p += 2 }
                f and 127 != 3 -> { from = f shr 7 and 0x1FFFF; len = (f shr 2 and 31) + 2; p += 3 }
                else -> { from = f ushr 15; len = (f shr 7 and 255) + 3; p += 4 }
            }
            require(from in 1..n && n + len <= size) { "Damaged copy" }
            repeat(len) { o[n] = o[n - from]; n++ }
        }
        return o
    }

    /** Turns a hand the way the watch does: every dot of the screen looks up its place in the upright picture and blends two neighbours. */
    private fun turn(out: IntArray, h: Hand, angle: Double) {
        val s = Math.sin(angle); val c = Math.cos(angle); val w = h.pic.w; val far = maxOf(h.pivot, h.pic.h - h.pivot) + w
        for (y in maxOf(0, HAND_Y - far) until minOf(H, HAND_Y + far)) for (x in maxOf(0, HAND_X - far) until minOf(W, HAND_X + far)) {
            val dx = x - HAND_X; val dy = y - HAND_Y; val u = dx * c + dy * s + w / 2; val v = Math.floor(dy * c - dx * s).toInt() + h.pivot; val k = Math.floor(u).toInt()
            if (k < 0 || k >= w - 1 || v < 0 || v >= h.pic.h) continue
            val a = h.pic.rgb[v * w + k] and 0xFFFFFF; val b = h.pic.rgb[v * w + k + 1] and 0xFFFFFF; if (a == 0 && b == 0) continue
            val under = out[y * W + x]; val l = if (a == 0) under else a; val r = if (b == 0) under else b; val f = u - k
            fun mix(at: Int) = ((l shr at and 255) * (1 - f) + (r shr at and 255) * f).toInt() shl at
            out[y * W + x] = (255 shl 24) or mix(16) or mix(8) or mix(0)
        }
    }

    /** Draws a face the way the watch should: background, then each layer from its own pictures. [step] is the place in the loop of a moving face. */
    fun compose(d: Design, hour: Int, minute: Int, weekday: Int, day: Int, step: Int = 0, second: Int = 0): Pic {
        val out = d.background.rgb.copyOf()
        // Black in a moving picture is see-through on the watch. FS1 X draws those pictures in pairs of dots, so this holds for every dot.
        if (d.moving) d.frames[d.loop[step % d.loop.size]].rgb.forEachIndexed { i, c -> if (to565(c) != 0) out[i] = c }
        fun lay(p: Pic, x: Int, y: Int) { for (r in 0 until p.h) p.rgb.copyInto(out, (y + r) * W + x, r * p.w, (r + 1) * p.w) }
        fun two(set: List<Pic>, v: Int, s: Spot) { lay(set[v / 10], s.x, s.y); lay(set[v % 10], s.x + set[0].w, s.y) }
        two(d.symbols, hour, d.spots[0]); lay(d.symbols[10], d.spots[1].x, d.spots[1].y); two(d.symbols, minute, d.spots[2])
        lay(d.weekdays[7 + weekday], d.spots[3].x, d.spots[3].y); two(d.small, day, d.spots[4])
        val turns = listOf(hour % 12 * 30.0 + minute / 2.0, minute * 6.0 + second / 10.0, second * 6.0)
        d.hands.forEachIndexed { i, h -> turn(out, h, Math.toRadians(turns[i])) }
        return Pic(W, H, out)
    }
}
