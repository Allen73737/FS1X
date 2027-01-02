package dev.fs1x.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.*

class LogicTest {
    @Test fun onlyTheBatteryQuestionCanBeSent() {
        assertArrayEquals(byteArrayOf(0x41, 0x54, 0x2B, 0x47, 0x42, 0x53, 0x3F, 0), WatchProtocol.encode("AT+GBS?"))
        for (bad in listOf("AT+RST", "AT+RES", "AT+OFF", "AT+SUT:1", "AT+BDQ:1", "at+gbs?", "AT+GBS? ", "AT+GBS?\u0000AT+RST", ""))
            assertThrows(IllegalArgumentException::class.java) { WatchProtocol.encode(bad) }
    }
    @Test fun onlyTheApprovedClockCommands() {
        val l = WatchProtocol.clock(1798658545, 330, true); assertEquals(listOf("AT+STZ:330", "AT+SUT:1798658545", "AT+SHM:24"), l); l.forEach { assertEquals(it.length + 1, WatchProtocol.encode(it).size) }
        assertEquals("AT+SHM:12", WatchProtocol.clock(1798658545, 0, false)[2]); assertThrows(IllegalArgumentException::class.java) { WatchProtocol.clock(1798658545, -60, true) }
        for (bad in listOf("AT+SHM:13", "AT+STZ:", "AT+STZ:-60", "AT+SUT:17986585450", "AT+SUT:1798658545\u0000AT+RST", "AT+STZ:330\n")) assertThrows(IllegalArgumentException::class.java) { WatchProtocol.encode(bad) }
    }
    /** The exact bytes the owner approved on 2 January 2027. */
    @Test fun onlyTheSevenApprovedQuestions() {
        val checks = mapOf(1 to "fd74", 3 to "fd72", 5 to "fd70", 6 to "fd6f", 7 to "fd6e", 8 to "fd6d", 9 to "fd6c"); assertEquals(checks.keys, WatchProtocol.SETTINGS.keys)
        checks.forEach { (n, sum) -> assertEquals("ffff4247010002%02x".format(n) + "0".repeat(20) + sum, WatchProtocol.question(n).joinToString("") { "%02x".format(it) }) }
        for (bad in listOf(0, 2, 4, 10, 0x50, 0x101)) assertThrows(IllegalArgumentException::class.java) { WatchProtocol.question(bad) }
    }
    @Test fun rejoiningSlowsDown() { assertEquals(listOf(3, 10, 30, 60, 60), (0..4).map(Rejoin::wait)) }
    @Test fun batteryReplies() {
        assertEquals(93, WatchProtocol.battery("AT+GBS:93,0")); assertEquals(100, WatchProtocol.battery("AT+GBS:100"))
        for (bad in listOf("AT+GBS:101,0", "AT+GBS:", "AT+SUT:93", "xAT+GBS:93", "")) assertNull(WatchProtocol.battery(bad))
    }
    @Test fun logKeepsValuesOut() { assertEquals("AT+SUT", WatchProtocol.safeName("AT+SUT:1798565253")); assertEquals("data", WatchProtocol.safeName("hello from Meera")) }

    private val afternoon = GregorianCalendar(2026, Calendar.DECEMBER, 30, 15, 0, 0)
    private fun at(s: String): Calendar = Calendar.getInstance().apply { timeInMillis = (Quick.parse(s, afternoon) as Quick.Remind).at }
    @Test fun quickCommands() {
        assertEquals(Quick.SaveNote("buy milk"), Quick.parse("Note: buy milk")); assertEquals(Quick.SaveNote("the gate code changed"), Quick.parse("remember that the gate code changed"))
        assertEquals(Quick.StartFocus(25), Quick.parse("focus for 25 minutes")); assertEquals(Quick.StartFocus(10), Quick.parse("timer 10 minutes")); assertEquals(Quick.StartFocus(10), Quick.parse("start a 10 minute timer"))
        assertEquals(Quick.Remind("call mum", afternoon.timeInMillis + 600_000), Quick.parse("Remind me to call mum in 10 minutes", afternoon))
        assertEquals(17, at("remind me to leave at 5").get(Calendar.HOUR_OF_DAY)); assertEquals(17, at("remind me to leave at 5:30 pm").get(Calendar.HOUR_OF_DAY))
        assertEquals(31, at("remind me to run at 7 am").get(Calendar.DAY_OF_MONTH)); assertEquals(30, at("remind me to run at 18:15").get(Calendar.DAY_OF_MONTH))
        assertNull(Quick.parse("remind me to run at 29")); assertNull(Quick.parse("what is a timer")); assertNull(Quick.parse("focus 900 minutes"))
    }
    @Test fun secretsNeverGoToAi() {
        assertTrue(MessageRules.private("Your OTP is 482913")); assertTrue(MessageRules.private("Use this verification code")); assertFalse(MessageRules.private("Dinner at 6, shopping after"))
    }
    @Test fun wristRulesDecide() {
        val always = WristRules.words("Mum, exam ,, mum\nC++"); assertEquals(listOf("Mum", "exam", "C++"), always); val never = WristRules.words("sale")
        assertTrue(WristRules.passes("mum: big SALE", true, always, never)); assertFalse(WristRules.passes("Shop: big Sale!", false, always, never)); assertTrue(WristRules.passes("Ravi: for sales", false, always, never))
        assertFalse(WristRules.passes("for example", true, always, never)); assertTrue(WristRules.passes("learn C++ now", true, always, never)); assertTrue(WristRules.passes("hello", false, emptyList(), emptyList())); assertFalse(WristRules.passes("hello", true, emptyList(), emptyList()))
        assertTrue(WristRules.ringing("call", 1, false)); assertTrue(WristRules.ringing("call", 0, true)); assertFalse(WristRules.ringing("call", 2, true)); assertFalse(WristRules.ringing("call", 0, false)); assertFalse(WristRules.ringing("msg", 1, true)); assertFalse(WristRules.ringing(null, 1, true))
    }
    @Test fun screenTimeAddsUp() {
        fun on(p: String, t: Long) = ScreenTime.Seen(p, true, t)
        fun off(p: String, t: Long) = ScreenTime.Seen(p, false, t)
        assertEquals(mapOf("a" to 30L, "b" to 20L), ScreenTime.totals(listOf(on("a", 10), off("a", 20), on("b", 20), off("b", 40), on("a", 80)), 0, 100))
        assertEquals("open since midnight", mapOf("a" to 15L), ScreenTime.totals(listOf(off("a", 15)), 0, 100))
        assertEquals("stops when the screen goes dark", mapOf("a" to 5L), ScreenTime.totals(listOf(on("a", 10), off("", 15), off("a", 60)), 0, 100))
        assertEquals("a late goodbye from the last app is ignored", mapOf("a" to 10L, "b" to 80L), ScreenTime.totals(listOf(on("a", 10), on("b", 20), off("a", 25)), 0, 100))
        assertTrue(ScreenTime.totals(emptyList(), 0, 100).isEmpty()); assertEquals("1 h 5 min", ScreenTime.text(65 * 60_000L)); assertEquals("under a minute", ScreenTime.text(59_000))
    }
    @Test fun phoneAppsAreFoundByName() {
        val l = listOf("Camera Pro", "Camera", "WhatsApp").map { PhoneApp(it, it, it) }
        assertEquals("Camera", PhoneApps.named("camera", l)!!.name); assertEquals("WhatsApp", PhoneApps.named("whats", l)!!.name); assertNull(PhoneApps.named("app", l)); assertNull(PhoneApps.named(" ", l))
    }
    @Test fun liveCardsOnlySayWhatIsNew() {
        fun card(t: String, at: Long) = WristLive.Sent(WristLive.shape(t), t, WristLive.near(t), at)
        val a = card("300 m\nTurn left onto MG Road", 0); assertTrue(WristLive.worth(null, a)); assertFalse("only the distance moved", WristLive.worth(a, card("250 m\nTurn left onto MG Road", 20_000)))
        val b = card("90\u00A0m\nTurn left onto MG Road", 40_000); assertTrue("nearly there", WristLive.worth(a, b)); assertFalse(WristLive.worth(b, card("40 m\nTurn left onto MG Road", 60_000)))
        assertTrue("next turn", WristLive.worth(b, card("2 km\nTurn right onto NH 66", 70_000))); assertTrue(WristLive.worth(a, card("200 m\nTurn left onto MG Road", 300_000))); assertFalse(WristLive.worth(a, a.copy(at = 900_000)))
        assertTrue(WristLive.near("300 ft")); assertFalse(WristLive.near("1,2 km")); assertTrue(WristLive.near("0.05 mi")); assertFalse("minutes are not metres", WristLive.near("5 min")); assertFalse(WristLive.near("Turn left"))
    }
    @Test fun inboxLeavesOutWhatIsNotAMessage() {
        assertTrue(Inbox.shows(0, false, "Meera", "Hi")); assertFalse(Inbox.shows(0, true, "Meera", "Hi")); assertFalse(Inbox.shows(0x200, false, "3 chats", "")); assertFalse(Inbox.shows(0x2, false, "Playing", "")); assertFalse(Inbox.shows(0, false, " ", ""))
    }
    @Test fun photoNamesAreSafe() {
        val f = Face(photo = "1767000000000", dim = .5f); assertEquals(f, Face.clean(f.json())); assertEquals("", Face.clean(JSONObject("""{"photo":"../../store"}""")).photo)
        assertEquals("", Face.clean(JSONObject("""{"photo":""}"""), f).photo); assertEquals(f.photo, Face.clean(JSONObject("""{"lines":3}"""), f).photo); assertFalse(Face().json().has("photo")); assertEquals("", f.alwaysOn().photo)
    }
    @Test fun aiReplies() {
        assertEquals("Hi", Ai.readReply("""{"choices":[{"message":{"content":"<think>hm</think>\nHi"}}]}""")); assertNull(Ai.readReply("""{"choices":[]}""")); assertNull(Ai.readReply("""{"choices":[{"message":{"content":null}}]}"""))
        assertEquals("Sea", Ai.json("Sure!\n```json\n{\"name\":\"Sea\"}\n```")!!.getString("name")); assertNull(Ai.json("no design"))
    }
    @Test fun facesAreMadeSafe() {
        val f = Face.clean(JSONObject("""{"name":"A very very long face name","shape":"Virus","lines":9999,"thick":"x","colors":["red","#00FF00"],"bg":"#ffffff","cs":-5,"mink":"","w":[{"k":"hack"},{"k":"text","text":"hi","x":500}]}"""))
        assertEquals(18, f.name.length); assertEquals("Ribbon", f.shape); assertEquals(44, f.lines); assertEquals(1.5f, f.thick); assertEquals(listOf("#5fd4e0", "#00ff00", "#ff7e6b"), f.colors)
        assertNotEquals("#ffffff", f.bg); assertEquals(36f, f.cs); assertEquals(1, f.w.size); assertEquals(92f, f.w[0].x)
    }
    @Test fun facesSurviveSaving() { Face.PRESETS.forEach { assertEquals(it, Face.clean(JSONObject(it.json().toString()))) } }
    @Test fun surpriseColoursAreValid() { repeat(200) { assertTrue(Face.surprise().all(Face::isHex)) } }
    @Test fun spokenMinutes() { assertEquals("o’clock", FaceArt.words(0)); assertEquals("oh five", FaceArt.words(5)); assertEquals("twelve", FaceArt.words(12)); assertEquals("forty\ntwo", FaceArt.words(42)); assertEquals("fifty", FaceArt.words(50)) }

    private fun header(command: Int, length: Int): ByteArray {
        val h = ByteArray(20); h[0] = -1; h[1] = -1; h[2] = 0x42; h[3] = 0x47; h[4] = 1
        h[6] = (command shr 8).toByte(); h[7] = command.toByte(); h[8] = (length shr 8).toByte(); h[9] = length.toByte()
        val sum = h.sumOf { it.toInt() and 0xFF }.inv() and 0xFFFF
        h[18] = (sum shr 8).toByte(); h[19] = sum.toByte(); return h
    }

    @Test fun findIsExactlyTheApprovedBytes() { assertArrayEquals(byteArrayOf(0x41, 0x54, 0x2B, 0x54, 0x46, 0x44, 0), WatchProtocol.encode(WatchProtocol.FIND)) }

    @Test fun todayQuestionIsExactlyTheApprovedBytes() { assertArrayEquals(header(0x0102, 0), WatchProtocol.today()); assertEquals(20, WatchProtocol.today().size) }

    @Test fun readingsDecode() {
        val b = ByteArray(256)
        b[4] = 0x39; b[5] = 0x30; b[8] = 0x2C; b[9] = 1; b[12] = 0x10; b[13] = 0x27
        b[26] = 72; b[28] = 0x96.toByte(); b[29] = 55; b[62] = 97; b[140] = 7; b[141] = 30
        assertEquals(Readings(12345, 300, 10000, 72, 150, 55, 97, 450), Readings.decode(b))
        b[26] = 0; b[28] = -1; b[62] = 0; b[140] = 0; b[141] = 0
        val none = Readings.decode(b)!!
        assertNull(none.heartRate); assertNull(none.heartMax); assertNull(none.oxygen); assertNull(none.sleepMinutes)
        assertNull(Readings.decode(ByteArray(100)))
    }

    @Test fun replyPiecesJoin() {
        val body = ByteArray(256) { it.toByte() }
        val first = byteArrayOf(0, 0xF2.toByte()) + body.copyOfRange(0, 242)
        val second = byteArrayOf(1, 0) + body.copyOfRange(242, 256)
        val j = ReplyJoiner(0x8102)
        assertNull(j.add(header(0x8102, 256))); assertNull(j.add(first)); assertArrayEquals(body, j.add(second))
        assertNull(j.add(header(0x8102, 256))); assertNull(j.add(second)); assertNull(j.add(first))
        assertNull(j.add(header(0x8101, 256))); assertNull(j.add(first)); assertNull(j.add(second))
        val broken = header(0x8102, 256); broken[19] = (broken[19] + 1).toByte()
        assertNull(j.add(broken)); assertNull(j.add(first)); assertNull(j.add(second))
    }

    private fun sampleFace(): FaceFile.Design {
        val r = java.util.Random(7)
        fun pic(w: Int, h: Int, noisy: Boolean = false) = FaceFile.Pic(w, h, IntArray(w * h) { FaceFile.from565(if (noisy) r.nextInt(65536) else (it / w) * 3 and 0xFFFF) })
        return FaceFile.Design(pic(300, 367), pic(410, 502, true), List(14) { pic(40, 60) }, List(14) { pic(70, 26) }, List(10) { pic(19, 26) },
            listOf(FaceFile.Spot(90, 45), FaceFile.Spot(180, 45), FaceFile.Spot(226, 45), FaceFile.Spot(120, 129), FaceFile.Spot(253, 129)), 0x5A09356B)
    }

    @Test fun faceTimeIsStoredLargestByteFirst() {
        val d = sampleFace(); val raw = FaceFile.build(FaceFile.Design(d.preview, d.background, d.symbols, d.weekdays, d.small, d.spots, 1798637914))
        for (at in listOf(0x400, 0x83C, raw.size - 4)) assertArrayEquals(byteArrayOf(0x6B, 0x35, 0x09, 0x5A), raw.copyOfRange(at, at + 4))
        assertEquals(1798637914, FaceFile.read(raw).time)
    }

    @Test fun oversizedFacesAreRefused() {
        val d = sampleFace(); val huge = List(14) { FaceFile.Pic(70, 95, IntArray(70 * 95)) }
        val file = FaceFile.pack(FaceFile.build(FaceFile.Design(d.preview, d.background, huge, d.weekdays, d.small, List(5) { FaceFile.Spot(0, 0) }, 1)))
        assertThrows(IllegalArgumentException::class.java) { FaceFile.checked(file) }
    }

    @Test fun faceFileSurvivesPackingAndReading() {
        val raw = FaceFile.build(sampleFace()); val file = FaceFile.pack(raw)
        assertArrayEquals(raw, FaceFile.unpack(file)); assertArrayEquals(raw, FaceFile.build(FaceFile.read(raw)))
        assertThrows(IllegalArgumentException::class.java) { FaceFile.unpack(file.copyOf(file.size - 1)) }
    }

    @Test fun onlyKnownFacesCanBeSent() {
        val raw = FaceFile.build(sampleFace()); val file = FaceFile.pack(raw); val blocks = FaceFile.checked(file)
        assertEquals((file.size + 2047) / 2048, blocks.size); assertTrue(blocks.all { b -> b[0].size == 20 && b.all { it.size <= 244 } })
        for (at in listOf(0x04, 0x210, 0x70E, 0x80C, 0x840, raw.size - 1)) { val bad = raw.clone(); bad[at] = (bad[at] + 1).toByte(); assertThrows(RuntimeException::class.java) { FaceFile.checked(FaceFile.pack(bad)) } }
        assertThrows(RuntimeException::class.java) { FaceFile.checked(ByteArray(5000)) }
    }

    @Test fun faceBlockAnswers() {
        val ok = header(0x83F3, 0x527).also { it[17] = 71; val s = it.take(18).sumOf { b -> b.toInt() and 0xFF }.inv(); it[18] = (s shr 8).toByte(); it[19] = s.toByte() }
        assertEquals(71, WatchProtocol.faceBlock(ok)); assertNull(WatchProtocol.faceBlock(header(0x8102, 0)))
        ok[17] = 70; assertNull(WatchProtocol.faceBlock(ok))
    }

    @Test fun faceLayersMustStayOnTheScreen() {
        val d = sampleFace()
        assertThrows(IllegalArgumentException::class.java) { FaceFile.Design(d.preview, d.background, d.symbols, d.weekdays, d.small, d.spots.toMutableList().also { it[2] = FaceFile.Spot(331, 45) }, 0) }
    }

    @Test fun everyShapeStaysOnFiniteGround() {
        val at = FloatArray(2)
        for (shape in Face.SHAPES) for (t in listOf(0f, 3f, 500f, 9000f)) for (j in 0..20) for (i in 0..9) {
            FaceArt.point(shape, j / 20f, i / 9f, i, t, 2.5f, 1.6f, at); assertTrue("$shape $t", at.all { it.isFinite() && it in -1500f..2000f })
        }
    }

    @Test fun calculatorFollowsTheUsualOrder() {
        assertEquals(14.0, Sum.of("2+3×4")!!, 1e-9); assertEquals(20.0, Sum.of("(2+3)×4")!!, 1e-9); assertEquals(-1.5, Sum.of("−3÷2")!!, 1e-9); assertEquals(5.0, Sum.of("50%×10")!!, 1e-9)
        for (bad in listOf("", "2+", "(2", "2)", "1÷0", "1.2.3", "+")) assertNull(bad, Sum.of(bad))
        assertEquals("0.3", Sum.show(Sum.of("0.1+0.2")!!)); assertEquals("−1200", Sum.show(-1200.0)); assertEquals("0", Sum.show(0.0))
        assertEquals("a shown answer can be used again", -1200.0, Sum.of(Sum.show(-1200.0))!!, 0.0)
    }

    @Test fun goalIsNeverInvented() {
        val w = Widget("goal", 50f, 50f)
        assertEquals("--%", FaceArt.value(w, Live())); assertEquals("--%", FaceArt.value(w, Live(goal = 8000))); assertEquals("50%", FaceArt.value(w, Live(steps = 4000, goal = 8000)))
    }

    /** The bytes Fastrack sent for a made-up message on 31 December 2026. */
    @Test fun noticeMatchesFastrack() {
        val (head, body) = WatchProtocol.notice("FS1X TEST", "ABCDEFGH 12345", 0x6B355BCB)
        assertEquals("ffff42470100040100f00000000000000000fc82", head.joinToString("") { "%02x".format(it) })
        val want = ByteArray(242); byteArrayOf(0, 0xF0.toByte(), 0xCB.toByte(), 0x5B, 0x35, 0x6B).copyInto(want); want[20] = 0x1A
        "FS1X TEST: \nABCDEFGH 12345".toByteArray().copyInto(want, 42)
        assertArrayEquals(want, body)
    }

    @Test fun longNoticesAreCutBetweenLetters() {
        for (letter in listOf("a", "é", "മ")) {
            val body = WatchProtocol.notice("T", letter.repeat(300), 1)[1]; val n = body[20].toInt() and 0xFF
            assertEquals(242, body.size); assertTrue(n in 190..199); assertEquals(0, body[241].toInt())
            val text = String(body, 42, n); assertTrue(text.endsWith("...")); assertFalse(text.contains('\uFFFD'))
        }
        val body = WatchProtocol.notice("", "ok 😀\u0007", 1)[1]
        assertEquals("ok", String(body, 42, body[20].toInt()))
    }

    @Test fun noticeAnswerIsRecognised() {
        assertTrue(WatchProtocol.noticeTaken(header(0x8401, 0xF0))); assertFalse(WatchProtocol.noticeTaken(header(0x83F3, 0xF0))); assertFalse(WatchProtocol.noticeTaken(ByteArray(3)))
    }

    /** The watch silently drops a face when this check is wrong. The second value comes from a second recorded face. */
    @Test fun faceCheckFollowsTheTime() {
        val d = sampleFace()
        for ((time, check) in listOf(0x6B35095A to 0xCF, 0x6B355B3E to 0x99)) {
            val raw = FaceFile.build(FaceFile.Design(d.preview, d.background, d.symbols, d.weekdays, d.small, d.spots, time))
            assertArrayEquals(byteArrayOf(check.toByte(), 0xFE.toByte()), raw.copyOfRange(0x74E, 0x750))
        }
    }

    @Test fun rebuildsTheSecondRecordedFaceExactly() {
        val f = java.io.File("../captures/lotus_file.bin"); org.junit.Assume.assumeTrue(f.exists())
        assertArrayEquals(f.readBytes(), FaceFile.pack(FaceFile.build(FaceFile.read(FaceFile.unpack(f.readBytes())))))
    }

    @Test fun everyWatchLayoutFits() {
        for (q in Face.PRESETS + Face.PRESETS.flatMap { p -> listOf(8f, 92f).flatMap { v -> listOf(p.copy(cx = v, cy = v, lx = v, ly = v), p.copy(cy = v, ly = v, w = p.w.map { it.copy(x = 100 - v, y = v) })) } }) for (clock in listOf(q.clock, "Hybrid")) for (k in listOf(1f, .85f, .72f, .6f)) {
            val p = WatchPlan.of(q.copy(clock = clock), k); val name = "${q.name} $clock $k"
            assertTrue(name, p.pixels <= WatchPlan.ROOM)
            for (b in p.boxes) assertTrue(name, b.x >= 0 && b.y >= 0 && b.x + b.w <= FaceFile.W && b.y + b.h <= FaceFile.H)
            if (p.boxes.size == 2) assertFalse(name, p.boxes[0].hits(p.boxes[1]))
            fun set(n: Int, w: Int, h: Int) = List(n) { FaceFile.Pic(w, h, IntArray(w * h)) }
            // Building checks that every layer is on the screen.
            val d = FaceFile.Design(set(1, 300, 367)[0], set(1, 410, 502)[0], set(14, p.digitW, p.digitH), set(14, p.dayW, p.dayH), set(10, p.smallW, p.smallH), p.spots, 1, compact = true)
            if (q === Face.PRESETS[0]) assertTrue(FaceFile.build(d).size <= FaceFile.MOST)
        }
    }

    private fun movingFace(): FaceFile.Design {
        val d = sampleFace(); val r = java.util.Random(3)
        // Black, long runs, doubled dots, single dots and repeated rows, so every way of storing a row is used.
        val frames = List(5) { n -> FaceFile.Pic(410, 502, IntArray(410 * 502).also { px -> for (y in 150 until 300) for (x in 0 until 410) px[y * 410 + x] = FaceFile.from565(when {
            y < 170 -> 0x07E0 + n; y < 190 -> (x / 2 * 7 + y + n) and 0xFFFF; y < 200 -> r.nextInt(65536); y % 2 == 1 -> FaceFile.to565(px[(y - 1) * 410 + x]); x in 100 + n..200 -> (x * 31 + y) and 0xFFFF; else -> 0 }) }) }
        return FaceFile.Design(d.preview, FaceFile.Pic(410, 502, IntArray(410 * 502)), d.symbols, d.weekdays, d.small, d.spots, d.time, frames)
    }

    /** A moving face is the accepted face with one more layer after the background. That layer must never come first. */
    @Test fun movingFacesChangeOnlyTheBackground() {
        val m = movingFace(); val a = FaceFile.build(FaceFile.Design(m.preview, m.background, m.symbols, m.weekdays, m.small, m.spots, m.time)); val b = FaceFile.build(m)
        // Taking the extra layer out again must give the accepted settings, apart from the "stored compactly" mark.
        val c = b.copyOf(0x800); b.copyInto(c, 0x430, 0x460, 0x70C); c.fill(0, 0x6DC, 0x70C); b.copyInto(c, 0x70E, 0x710, 0x71C); c.fill(0, 0x71A, 0x71C)
        assertEquals(listOf(0x41F), (0 until 0x800).filter { a[it] != c[it] })
        assertEquals(mapOf(20 to 0x9A, 21 to 1, 22 to 0xF6, 23 to 1, 24 to 40, 30 to 1, 31 to 1, 32 to 200, 34 to 8), (0 until 48).associateWith { b[0x430 + it].toInt() and 0xFF }.filterValues { it != 0 })
        assertArrayEquals(byteArrayOf(-1, 1, -1, 5), b.copyOfRange(0x70C, 0x710))
        assertEquals(listOf(0, 1, 2, 3, 4, 3, 2, 1), m.loop); assertEquals(48, b[0x80C].toInt()); assertTrue(b.size < a.size)
    }

    @Test fun movingFacesSurviveAndStayLocked() {
        val m = movingFace(); val raw = FaceFile.build(m); val file = FaceFile.pack(raw); val back = FaceFile.proper(file)
        m.frames.zip(back.frames).forEach { (x, y) -> assertArrayEquals(x.rgb.map { it and 0xFFFFFF }.toIntArray(), y.rgb.map { it and 0xFFFFFF }.toIntArray()) }
        assertEquals(FaceFile.weight(m.frames), raw.size - (FaceFile.MOST - FaceFile.room(listOf(m.preview) + m.symbols + m.weekdays + m.small, m.background)))
        for (at in listOf(0x418, 0x41F, 0x422, 0x448, 0x44C, 0x44F, 0x450, 0x452, 0x454, 0x70D, 0x70F, 0x718, 0x844, 0x8E0)) for (v in listOf(0, 2, 3, 6, 7, 255)) {
            val bad = raw.copyOf().also { it[at] = v.toByte() }; if (!bad.contentEquals(raw)) assertThrows("$at $v", RuntimeException::class.java) { FaceFile.proper(FaceFile.pack(bad)) }
        }
        if (FaceFile.MOVING_APPROVED) assertTrue(FaceFile.checked(file).isNotEmpty()) else assertThrows(IllegalArgumentException::class.java) { FaceFile.checked(file) }
    }

    private fun hand(w: Int, h: Int, pivot: Int) = FaceFile.Hand(FaceFile.Pic(w, h, IntArray(w * h) { if (it % w in 4 until w - 4) -1 else 0xFF shl 24 }), pivot)
    private fun handFace(hands: Int, moving: Boolean): FaceFile.Design {
        val d = if (moving) movingFace() else sampleFace(); val tiny = List(14) { FaceFile.Pic(8, 8, IntArray(64) { 0xFF shl 24 }) }
        return FaceFile.Design(d.preview, d.background, tiny, d.weekdays, d.small, d.spots, d.time, d.frames, listOf(hand(20, 122, 115), hand(24, 186, 172), hand(20, 218, 188)).take(hands))
    }

    /** The layer must look like the hands in the watch's own program: 20x122 about 205,251 with the tip 115 rows up. */
    @Test fun handsMatchTheWatchsOwn() {
        val raw = FaceFile.build(handFace(3, false)); val a = 0x40C + 6 * 0x30
        val own = "c3008800000000001400" + "7a002800000003000100cd00fb0014007a0073000000" + "0000803f0000000000000000" + "00000000"
        assertEquals(own, raw.copyOfRange(a, a + 48).joinToString("") { "%02x".format(it) })
        assertEquals("ff06ff06ff060000", raw.copyOfRange(0x718, 0x720).joinToString("") { "%02x".format(it) })
    }
    @Test fun handFacesSurviveAndStayLocked() {
        for (moving in listOf(false, true)) for (n in 2..3) {
            val raw = FaceFile.build(handFace(n, moving)); val file = FaceFile.pack(raw); val back = FaceFile.proper(file)
            assertEquals(n, back.hands.size); assertEquals(moving, back.moving); assertEquals(listOf(115, 172, 188).take(n), back.hands.map { it.pivot })
            val first = 0x40C + (if (moving) 7 else 6) * 0x30
            for (at in listOf(first, first + 8, first + 12, first + 16, first + 20, first + 28, first + 35)) { val bad = raw.clone(); bad[at] = (bad[at] + 2).toByte(); assertThrows("$at", RuntimeException::class.java) { FaceFile.proper(FaceFile.pack(bad)) } }
            if (moving && FaceFile.HANDS_APPROVED) assertTrue(FaceFile.checked(file).isNotEmpty()) else assertThrows(IllegalArgumentException::class.java) { FaceFile.checked(file) }
        }
        for (bad in listOf(Triple(21, 122, 115), Triple(20, 230, 210), Triple(20, 122, 0), Triple(64, 122, 115))) assertThrows(IllegalArgumentException::class.java) { hand(bad.first, bad.second, bad.third) }
        assertThrows(IllegalArgumentException::class.java) { FaceFile.Hand(FaceFile.Pic(20, 122, IntArray(20 * 122) { -1 }), 115) }
    }
    @Test fun theBackgroundShowsThroughMovingBlack() {
        val d = movingFace(); val red = 0xFFFF0000.toInt(); val black = 0xFF shl 24; fun whole(c: (Int) -> Int) = FaceFile.Pic(410, 502, IntArray(410 * 502, c))
        val light = whole { if (it % 410 < 200) -1 else black }; val m = FaceFile.Design(d.preview, whole { red }, d.symbols, d.weekdays, d.small, d.spots, d.time, List(3) { light })
        val p = FaceFile.compose(FaceFile.read(FaceFile.build(m)), 10, 9, 0, 1); assertEquals(-1, p.rgb[10]); assertEquals(FaceFile.to565(red), FaceFile.to565(p.rgb[405]))
    }
    @Test fun handsPointTheRightWay() {
        val d = handFace(2, true); fun lit(p: FaceFile.Pic, x: Int, y: Int) = p.rgb[y * 410 + x] and 0xFFFFFF == 0xFFFFFF
        // At three the hour hand points right and the minute hand up. At half past six the minute hand points down.
        val three = FaceFile.compose(d, 15, 0, 0, 1); assertTrue(lit(three, 300, 251) && lit(three, 205, 90)); assertFalse(lit(three, 110, 251))
        val half = FaceFile.compose(d, 6, 30, 0, 1); assertTrue(lit(half, 205, 410)); assertFalse(lit(half, 205, 90))
    }

    @Test fun promisesAreFound() {
        assertEquals(listOf("I'll send it tomorrow."), Promises.find("Nice to see you. I'll send it tomorrow. Bye!")); assertEquals(1, Promises.find("I’m going to call the bank on Friday").size)
        for (no in listOf("Let me know when you are free.", "I will be there at five.", "Will you call me?", "She will send it tomorrow.", "")) assertTrue(no, Promises.find(no).isEmpty())
        val friday = java.time.LocalDateTime.of(2027, 1, 1, 21, 0); fun on(t: String) = Promises.due(t, friday).toString()
        assertEquals("2027-01-02T09:00", on("I'll send it")); assertEquals("2027-01-04T09:00", on("I'll call on Monday")); assertEquals("2027-01-08T09:00", on("I'll call on Friday")); assertEquals("2027-01-01T22:00", on("I'll call tonight"))
    }
    @Test fun theCoachKnowsWhatIsNext() {
        fun at(h: Int, m: Int = 0, d: Int = 1) = java.time.LocalDateTime.of(2027, 1, d, h, m)
        assertNull(Coach.next(emptySet(), listOf(at(15)), at(14)))
        assertEquals(at(15) to setOf(Tip.Hour), Coach.next(setOf(Tip.Hour), emptyList(), at(14, 5))); assertEquals(at(15) to emptySet<Tip>(), Coach.next(setOf(Tip.Evening), emptyList(), at(14, 5)))
        assertEquals(at(14, 20) to setOf(Tip.Plans), Coach.next(setOf(Tip.Plans, Tip.Hour), listOf(at(14, 30), at(14, 8)), at(14, 5))); assertEquals(at(18) to setOf(Tip.Hour, Tip.Steps, Tip.Plans), Coach.next(setOf(Tip.Hour, Tip.Steps, Tip.Plans), listOf(at(18, 10)), at(17, 30)))
        assertEquals(at(21, 30) to setOf(Tip.Evening), Coach.next(setOf(Tip.Evening), emptyList(), at(21))); assertEquals(at(5, 0, 2) to emptySet<Tip>(), Coach.next(setOf(Tip.Hour), emptyList(), at(21, 40)))
        assertEquals("Nothing recorded today. Nothing set for tomorrow.", Coach.evening(null, 0, 0, null)); assertEquals("25 min of focus, 1 habit done. Tomorrow starts with Maths at 9.", Coach.evening(null, 25, 1, "Maths at 9"))
        assertEquals(Quick.Begin("study"), Quick.parse("Start my study mission"))
    }
    @Test fun rightNowShowsOnlyWhatIsTrue() {
        val noon = java.time.LocalDateTime.of(2027, 1, 1, 12, 0); fun at(now: java.time.LocalDateTime, battery: Int? = null, steps: Int? = null, habits: List<Habit> = emptyList()) = Now.hints(now, emptyList(), listOf(noon.plusMinutes(5) to "Call", noon.plusHours(3) to "Later", noon.minusMinutes(5) to "Gone"), null, battery, habits, 0, 0, steps, 8000).map { it.title }
        assertEquals(listOf("Call"), at(noon)); assertEquals(listOf("Call", "Charge your watch", "Nearly at your goal"), at(noon, 12, 7000)); assertEquals(listOf("Call"), at(noon, 60, 8000)); assertEquals(listOf("Call"), at(noon, null, 3000))
        val open = listOf(Habit(1, "Read", 1, 0)); assertEquals(listOf("Call"), at(noon, habits = open)); assertEquals(listOf("Read"), at(noon.withHour(18), habits = open))
    }
    @Test fun questLevelsAddUp() {
        assertEquals(Triple(1, 0, 100), Quests.level(0)); assertEquals(Triple(1, 99, 100), Quests.level(99)); assertEquals(Triple(2, 0, 150), Quests.level(100)); assertEquals(Triple(3, 5, 200), Quests.level(255))
        val day = java.time.LocalDate.of(2027, 1, 1); val t = day.toEpochDay()
        assertEquals(50 + 25 + 15 + 15, Quests.points(t, mapOf("2027-01-01" to 5000, "2026-01-01" to 9000), mapOf("2027-01-01" to 25), emptyList(), listOf(Habit(1, "Read", 1, t, 1, 0, listOf(t, t - 200))), listOf(Entry(t, 4, "Good"))))
    }
    @Test fun speechIsCutIntoCards() {
        val text = "Good morning everyone. " + "This sentence is here to fill the card. ".repeat(6) + "word ".repeat(60); val cards = Prompt.cards(text)
        assertTrue(cards.all { it.length <= 110 }); assertEquals(text.trim().split(Regex("\\s+")), cards.flatMap { it.split(' ') }); assertTrue(Prompt.cards("  \n ").isEmpty())
        assertEquals(3, Prompt.seconds("Hello", 130)); assertEquals(60, Prompt.seconds(List(130) { "a" }.joinToString(" "), 130))
    }
    @Test fun yearArtShowsOnlyRecordedDays() { assertNull(YearArt.part(null, 8000, null, 0)); assertEquals(.6f, YearArt.part(8000, 8000, null, 0)!!, .001f); assertEquals(1f, YearArt.part(90_000, 8000, 300, 200)!!, 0f) }
    @Test fun cardQuestionsPreferWeakDueCards() {
        val a = Card(1, "D", "a", "x", 2, 5); val b = Card(2, "D", "b", "x", 0, 99); val c = Card(3, "D", "c", "x", 3, 5)
        assertNull(Cards.ask(emptyList(), 10)); assertEquals(a, Cards.ask(listOf(a, b, c), 10)); assertEquals(b, Cards.ask(listOf(b), 10))
    }

    @Test fun smallAppsAreCleaned() {
        val m = MiniApp.clean(JSONObject("""{"name":"  Gym bag and a very long name indeed ","blocks":[{"t":"count","label":"Sets","goal":-4,"step":0,"v":3},{"t":"run","label":"rm"},{"t":"check","items":["Shoes","",7,"Towel"],"on":[1,9]},{"t":"pick","items":["one"]},{"t":"timer","min":9999}]}"""), 5)!!
        assertEquals(20, m.name.length); assertEquals(listOf("count", "check", "timer"), m.blocks.map { it.kind })
        assertEquals(0, m.blocks[0].goal); assertEquals(1, m.blocks[0].step); assertEquals(listOf("Shoes", "Towel"), m.blocks[1].items); assertEquals(setOf(1), m.blocks[1].ticked); assertEquals(180, m.blocks[2].min)
        assertEquals(m, MiniApp.clean(JSONObject(m.json().toString()))); assertTrue(m.fresh().blocks.all { it.count == 0 && it.ticked.isEmpty() })
        for (bad in listOf("{}", """{"name":"x"}""", """{"name":"x","blocks":[]}""", """{"name":"","blocks":[{"t":"timer"}]}""")) assertNull(MiniApp.clean(JSONObject(bad)))
        for (r in MiniApp.READY) assertEquals(r, MiniApp.clean(JSONObject(r.json().toString())))
    }

    @Test fun moreQuickCommands() {
        assertEquals(Quick.FindWatch, Quick.parse("Find my watch")); assertEquals(Quick.FindWatch, Quick.parse("where's my watch?")); assertEquals(Quick.Light, Quick.parse("Torch on"))
        assertEquals(Quick.Train("Walk"), Quick.parse("Start a walk")); assertEquals(Quick.Train("Run"), Quick.parse("start my run")); assertEquals(Quick.EndTraining, Quick.parse("finish my workout"))
        assertEquals(Quick.Log("water"), Quick.parse("log water")); assertEquals(Quick.Steps, Quick.parse("How many steps today?")); assertEquals(Quick.Battery, Quick.parse("what's my watch battery?"))
        for (no in listOf("how do I start a run club", "find my watch strap online", "steps to bake bread", "why is my watch battery low")) assertNull(no, Quick.parse(no))
    }

    @Test fun habitsStartAgainEachDay() {
        val h = Habit(1, "Water", 2, 100, 2, 3)
        assertEquals(4, h.run); assertEquals(h, h.on(100)); assertEquals(Habit(1, "Water", 2, 101, 0, 4), h.on(101)); assertEquals(0, h.on(102).run); assertEquals(0, h.copy(count = 1).on(101).run)
    }

    @Test fun oldWeatherIsNotShownAsNow() {
        val now = 1_000_000_000_000L
        assertTrue(Weather.fresh(now - 60_000, now)); assertFalse(Weather.fresh(now - Weather.FRESH, now))
        assertFalse(Weather.fresh(0, now)); assertFalse(Weather.fresh(now + 60_000, now))
    }

    @Test fun yearlyCountdownsComeRoundAgain() {
        fun day(y: Int, m: Int, d: Int) = java.time.LocalDate.of(y, m, d).toEpochDay()
        val today = day(2026, 12, 31)
        assertEquals(day(2027, 3, 5), Event(1, "Birthday", day(2008, 3, 5), true).next(today)); assertEquals(today, Event(1, "x", day(2000, 12, 31), true).next(today))
        assertEquals(day(2027, 2, 28), Event(1, "Leap", day(2008, 2, 29), true).next(today)); assertEquals(day(2025, 1, 1), Event(1, "Once", day(2025, 1, 1)).next(today))
        assertEquals("Today", away(0)); assertEquals("3 days ago", away(-3)); assertEquals(3, streak(setOf(9, 8, 7, 5), 10)); assertEquals(0, streak(setOf(5), 10))
    }

    @Test fun intervalsHaveNoRestAtTheEnd() {
        assertEquals(Beat(1, true, 20), beat(0, 20, 10, 2)); assertEquals(Beat(1, false, 10), beat(20, 20, 10, 2)); assertEquals(Beat(2, true, 1), beat(49, 20, 10, 2)); assertNull(beat(50, 20, 10, 2)); assertEquals(Beat(2, true, 5), beat(5, 5, 0, 3))
    }

    @Test fun unitsAndWinds() {
        fun u(kind: String, n: String) = Units.ALL.getValue(kind).first { it.name == n }
        assertEquals(212.0, Units.turn(100.0, u("Heat", "°C"), u("Heat", "°F")), 1e-9); assertEquals(-40.0, Units.turn(-40.0, u("Heat", "°F"), u("Heat", "°C")), 1e-9); assertEquals(273.15, Units.turn(32.0, u("Heat", "°F"), u("Heat", "K")), 1e-9)
        assertEquals("5280", Units.show(Units.turn(1.0, u("Length", "mile"), u("Length", "foot")))); assertEquals("North", wind(359f)); assertEquals("North", wind(-10f)); assertEquals("West", wind(270f))
    }

    @Test fun newSpokenCommands() {
        assertEquals(Quick.AddTo("shopping", "milk and eggs"), Quick.parse("Add milk and eggs to my shopping list")); assertEquals(Quick.AddTo("to do", "call the bank"), Quick.parse("add call the bank to to do")); assertEquals(Quick.AddTo("Trip", "tent"), Quick.parse("add tent to the Trip list"))
        assertNull(Quick.parse("add salt to the soup")); assertEquals(Quick.ReadList("shopping"), Quick.parse("What's on my shopping list?")); assertEquals(Quick.Until("birthday"), Quick.parse("how many days until my birthday?")); assertEquals(Quick.Open("calculator"), Quick.parse("open calculator"))
        assertEquals(Quick.Coin, Quick.parse("flip a coin")); assertEquals(Quick.Dice, Quick.parse("Roll a dice")); assertEquals(Quick.Outside, Quick.parse("What's the weather today?")); assertNull(Quick.parse("what's the weather in Delhi"))
        assertEquals(Quick.Say("5 km = 3.106856 mile"), Quick.parse("5 km to miles")); assertEquals(Quick.Say("100 °F = 37.77778 °C"), Quick.parse("what is 100 f in celsius?")); assertNull(Quick.parse("5 km to kg")); assertNull(Quick.parse("2 friends to dinner"))
        assertEquals(Quick.Say("15% × 240 = 36"), Quick.parse("what is 15% of 240?")); assertEquals(Quick.Say("12 × 8 = 96"), Quick.parse("12 x 8")); assertNull(Quick.parse("2026-12-31")); assertNull(Quick.parse("24/7")); assertNull(Quick.parse("42")); assertNull(Quick.parse("0484-2345678"))
    }

    @Test fun classesComeRoundEachWeek() {
        val mon = java.time.LocalDateTime.of(2027, 1, 4, 9, 0); val maths = Lesson(1, "Maths", 1, 540, 600); val art = Lesson(2, "Art", 1, 605, 660); val all = listOf(art, maths)
        assertEquals("the one starting now is under way", listOf(art, maths), Lessons.starts(all, mon).map { it.first }); assertEquals(mon.plusDays(7), Lessons.starts(all, mon)[1].second)
        assertEquals(maths, Lessons.now(all, mon)); assertNull(Lessons.now(all, mon.withHour(10)))
        assertEquals(maths, Lessons.due(all, mon.minusMinutes(11), 10)!!.first); assertEquals("after the warning rings, the next one is set", art, Lessons.due(all, mon.minusMinutes(10), 10)!!.first); assertNull(Lessons.due(emptyList(), mon, 10))
    }

    @Test fun cardsWaitLongerOnceKnown() {
        var c = Card(1, "d", "q", "a"); val waits = (1..6).map { c = c.answer(true, 100); c.due - 100 }
        assertEquals(listOf(1L, 3L, 7L, 16L, 35L, 35L), waits); assertEquals(Card(1, "d", "q", "a", 0, 200), c.answer(false, 200))
        assertEquals(listOf("2 + 2" to "4", "a" to "b = c"), Cards.lines("2 + 2 = 4\nno answer\n = x\na= b = c")); assertEquals(listOf("q" to "a"), Cards.read(JSONObject("""{"cards":[{"q":"q","a":"a"},{"q":"only"},5]}"""))); assertTrue(Cards.read(null).isEmpty())
    }

    @Test fun moneyIsExact() {
        assertEquals(12050L, Money.read("120.5")); assertEquals(123400L, Money.read("1,234")); for (bad in listOf("", "0", "-5", "x", "999999999999")) assertNull(bad, Money.read(bad))
        assertEquals("₹120.05", Money.show(12005, "₹")); assertEquals("−$5", Money.show(-500, "$")); assertEquals("Travel", Money.kind("auto to college")); assertEquals("Other", Money.kind("a gift"))
        val s = Spend(1, java.time.LocalDate.of(2027, 1, 31).toEpochDay(), 250, "Food", "=tea \"big\""); assertEquals("Date,Amount,Kind,Note\n2027-01-31,2.50,Food,\"'=tea \"\"big\"\"\"", Money.csv(listOf(s))); assertTrue(Money.month(listOf(s), java.time.YearMonth.of(2027, 2)).isEmpty())
        assertEquals(Quick.Spent(12000, "lunch"), Quick.parse("I spent ₹120 on lunch")); assertEquals(Quick.Spent(150050, "books"), Quick.parse("paid 1,500.50 rupees for books")); assertEquals(Quick.MonthSpent, Quick.parse("How much have I spent this month?")); assertEquals(Quick.NextClass, Quick.parse("What's my next class?")); assertNull(Quick.parse("I spent hours on homework"))
    }

    @Test fun nudgesStayInsideTheirHours() {
        val n = Nudge(10, "Water", 120, 540, 780); val d = java.time.LocalDateTime.of(2027, 1, 1, 0, 0)
        assertEquals(d.withHour(9), Nudges.next(n, d)); assertEquals(d.withHour(11), Nudges.next(n, d.withHour(9))); assertEquals(d.withHour(13), Nudges.next(n, d.withHour(12))); assertEquals(d.plusDays(1).withHour(9), Nudges.next(n, d.withHour(13)))
    }

    @Test fun reportShowsOnlyWhatWasRecorded() {
        val end = java.time.LocalDate.of(2027, 1, 10).toEpochDay(); fun week(e: Long) = Report.week(e, mapOf("2027-01-10" to 4000, "2027-01-04" to 6000, "2027-01-03" to 9000), emptyList(), mapOf("2027-01-05" to 90), listOf(Entry(end, 4, ""), Entry(end - 7, 1, "")), listOf(Spend(1, end, 300, "Food"), Spend(2, end - 7, 200, "Food")))
        val w = week(end); assertEquals(listOf(6000, 4000), w.steps.sortedDescending()); assertEquals(listOf(4), w.moods)
        assertEquals(listOf(Triple("Steps a day", "%,d".format(5000), "From 2 of 7 days"), Triple("Focus", "1 h 30 min", null), Triple("Mood", "Good", "Average of 1 day"), Triple("Spent", "₹3", "50% more than the week before")), Report.lines(w, week(end - 7), "₹"))
        assertTrue(Report.lines(Report.week(0, emptyMap(), emptyList(), emptyMap(), emptyList(), emptyList()), w, "₹").isEmpty()); assertEquals("About the same as the week before", Report.change(101.0, 100.0))
    }

    @Test fun mergeJoinsEachTileOnce() {
        assertEquals(listOf(4, 4, 0, 0) to 8, Merge.push(listOf(2, 2, 2, 2))); assertEquals(listOf(4, 2, 0, 0) to 4, Merge.push(listOf(2, 0, 2, 2))); assertEquals(listOf(8, 4, 0, 0) to 8, Merge.push(listOf(4, 0, 4, 4)))
        val b = listOf(2, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 4)
        assertEquals(listOf(4, 0, 0, 4) + List(12) { 0 } to 4, Merge.move(b, Merge.UP)); assertEquals(4, Merge.move(b, Merge.DOWN).first[12]); assertEquals(2, Merge.move(b, Merge.RIGHT).first[3])
        assertEquals(2, Merge.start().count { it > 0 }); assertFalse(Merge.over(b)); assertTrue(Merge.over(List(16) { if ((it / 4 + it) % 2 == 0) 2 else 4 })); assertFalse(Merge.over(List(16) { 2 }))
    }

    @Test fun soundsRepeatWithoutAClick() {
        for (k in Noise.KINDS) { val s = Noise.make(k); assertEquals(Noise.RATE * Noise.SECONDS, s.size); val loud = Math.sqrt(s.sumOf { it.toDouble() * it } / s.size); assertTrue("$k is audible", loud > 500)
            val usual = s.asList().zipWithNext { a, b -> Math.abs(b - a) }.max(); assertTrue("$k joins smoothly", Math.abs(s.first() - s.last()) <= usual) }
    }

    @Test fun answersBecomeLists() {
        assertEquals(listOf("Pack bag", "Buy milk", "Call home"), points("Here is a plan:\n- **Pack bag**\n2. Buy milk\n * Call home\nGood luck")); assertTrue(points("No list at 5.30 here").isEmpty())
    }

    @Test fun theLockForgivesAShortAbsence() { assertTrue(Gate.stale(0, 5)); assertFalse(Gate.stale(1000, 20_000)); assertTrue(Gate.stale(1000, 40_000)) }

    @Test fun remindersKeepToTheirWeekdays() {
        fun at(d: Int, h: Int) = millis(java.time.LocalDateTime.of(2027, 1, d, h, 0)) // 1 January 2027 is a Friday
        val r = Reminder(1, "x", at(1, 20), true, (1..5).toSet()); assertEquals(r, r.fit()); assertEquals(at(4, 20), r.next(at(1, 20))); assertEquals(at(3, 20), Reminder(1, "x", at(1, 20), true, setOf(7)).fit().at)
        assertEquals(at(9, 20), Reminder(1, "x", at(1, 20), true, setOf(6)).next(at(2, 20))); assertEquals("Every weekday", daysText((1..5).toSet())); assertEquals("Every day", daysText(emptySet()))
        val now = Calendar.getInstance().apply { timeInMillis = at(2, 12) }
        assertEquals(Quick.Repeat("study", at(4, 20), (1..5).toSet()), Quick.parse("Remind me every weekday at 8 pm to study", now)); assertEquals(Quick.Repeat("call mum", at(3, 18), setOf(7)), Quick.parse("remind me to call mum every Sunday at 6 pm", now)); assertEquals(Quick.Repeat("drink water", at(2, 21), emptySet()), Quick.parse("remind me to drink water every day at 9:00 pm", now))
        assertEquals(Quick.Remind("study", at(2, 20)), Quick.parse("remind me to study at 8 pm", now))
    }

    @Test fun habitsRememberTheirDays() {
        val h = Habit(1, "Water", 2, 100).step(1, 100); assertTrue(h.done.isEmpty()); val full = h.step(1, 100); assertEquals(listOf(100L), full.done); assertEquals(listOf(100L), full.step(1, 100).done)
        assertTrue(full.step(-1, 100).done.isEmpty()); assertEquals(listOf(100L, 101L), full.step(2, 101).done); assertEquals(1, full.step(2, 101).streak)
    }

    @Test fun quietHoursCrossMidnight() {
        assertTrue(within(23 * 60, 1320, 420)); assertTrue(within(0, 1320, 420)); assertFalse(within(420, 1320, 420)); assertFalse(within(720, 1320, 420)); assertTrue(within(600, 540, 660)); assertFalse(within(660, 540, 660)); assertFalse(within(5, 60, 60))
        val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 31, 7, 30, 0); set(Calendar.MILLISECOND, 0) }
        assertEquals(now.timeInMillis + 60_000, nextAt(451, now)); assertEquals(1, Calendar.getInstance().apply { timeInMillis = nextAt(450, now) }.get(Calendar.DAY_OF_MONTH))
    }

    @Test fun morningSaysOnlyWhatIsKnown() {
        assertEquals("Nothing planned.", Morning.text(null, emptyList(), emptyList(), 0))
        assertEquals("28° clear. 9:00 AM Maths, 5:00 PM Gym. Exam: tomorrow. 1 thing on your lists.", Morning.text("28° clear", listOf("9:00 AM Maths", "5:00 PM Gym"), listOf("Exam: tomorrow"), 1))
    }

    @Test fun batteryLeftNeedsEnoughReadings() {
        fun l(h: Int, p: Int) = Level(h * 3_600_000L, p)
        assertNull(Power.hoursLeft(emptyList())); assertNull(Power.hoursLeft(listOf(l(0, 90), l(20, 87)))); assertNull(Power.hoursLeft(listOf(l(0, 90), l(2, 80))))
        assertEquals(80.0, Power.hoursLeft(listOf(l(0, 20), l(1, 100), l(11, 90), l(21, 80)))!!, 1e-9); assertEquals("3 days", Power.text(80.0)); assertEquals("1 hour", Power.text(.4))
        assertTrue(Finder.has("Buy Milk and eggs", Finder.words(" milk  buy "))); assertFalse(Finder.has("Buy milk", Finder.words("milk tea")))
    }

    @Test fun forecastKeepsWhatIsMissingMissing() {
        val p = Place("Kochi", 9.93, 76.27)
        val raw = """{"current":{"time":"2026-12-31T14:15","temperature_2m":29.6,"weather_code":61,"wind_speed_10m":null},
            "hourly":{"time":["2026-12-31T13:00","2026-12-31T14:00","2026-12-31T15:00"],"temperature_2m":[30,29.4,28],"weather_code":[1,61,3],"precipitation_probability":[5,20,70]},
            "daily":{"time":["2026-12-31","2027-01-01"],"weather_code":[61,0],"temperature_2m_max":[31.2,30],"temperature_2m_min":[24,null],"precipitation_probability_max":[70,null],"sunrise":["2026-12-31T06:40"],"sunset":["2026-12-31T18:15"]}}"""
        val s = Weather.read(raw, p)
        assertEquals("30°", s.temp); assertEquals("Rain in Kochi. High 31°, low 24°, rain chance 70%", s.words); assertNull(s.wind); assertNull(s.feels)
        assertEquals(listOf("14:00", "15:00"), s.hours.map { it.at }); assertEquals("15:00", Weather.rainAt(s)!!.at); assertEquals("a day without its low is left out", 1, s.days.size); assertEquals("06:40", s.days[0].rise)
        assertThrows(Exception::class.java) { Weather.read("{}", p) }
    }

    @Test fun citiesAreKnownByOldAndNewNames() {
        assertEquals("Kochi", Cities.find(" cochin ")!!.name); assertEquals("Bengaluru", Cities.find("Bangalore, India")!!.name); assertNull(Cities.find("Atlantis"))
        assertEquals(Cities.ALL.size, Cities.ALL.map { it.name.lowercase() }.toSet().size); assertTrue(Cities.ALL.all { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 }); assertTrue(Cities.like("Ko").any { it.name == "Kollam" })
    }

    @Test fun dailyRemindersMoveToTheNextDayToCome() {
        val r = Reminder(1, "x", afternoon.timeInMillis, true); val c = Calendar.getInstance().apply { timeInMillis = r.next(afternoon.timeInMillis) }
        assertEquals(31, c.get(Calendar.DAY_OF_MONTH)); assertEquals(15, c.get(Calendar.HOUR_OF_DAY))
        assertTrue(r.next(afternoon.timeInMillis + 5 * 86_400_000L) > afternoon.timeInMillis + 5 * 86_400_000L)
    }

    private val friday = java.time.LocalDateTime.of(2027, 1, 1, 12, 0)
    @Test fun offeredStepsAreTakenOutOfAnswers() {
        val (text, acts) = Act.split("Good plan.\nDO {\"do\":\"remind\",\"text\":\"Pack bag\",\"at\":\"2027-01-05T17:00\"}\n- DO {\"do\":\"task\",\"list\":\"to do\",\"text\":\"Buy pens\"}\nDO: {\"do\":\"alarm\",\"time\":\"7:05\"}", friday)
        assertEquals("Good plan.", text); assertEquals(listOf(Act.Remind("Pack bag", millis(java.time.LocalDateTime.of(2027, 1, 5, 17, 0))), Act.AddTask("To do", "Buy pens"), Act.Wake(425, "")), acts)
        assertEquals(listOf(false, false, true), acts.map { it.away }); assertEquals("DO your best today." to emptyList<Act>(), Act.split("DO your best today.", friday))
        assertEquals(Act.MOST, Act.split((1..20).joinToString("\n") { "DO {\"do\":\"note\",\"text\":\"n$it\"}" }, friday).second.size)
    }
    @Test fun onlyWholeKnownStepsAreOffered() {
        fun read(s: String) = Act.read(JSONObject(s), friday)
        for (bad in listOf("""{"do":"pay","text":"x"}""", """{"do":"remind","text":"x","at":"2026-12-31T10:00"}""", """{"do":"remind","text":"x","at":"soon"}""", """{"do":"remind","text":" ","at":"2027-01-05T17:00"}""", """{"do":"remind","text":"x","at":"2050-01-05T17:00"}""", """{"do":"remind","text":"x","at":"2027-01-05T17:00","days":[9]}""",
            """{"do":"focus","minutes":900}""", """{"do":"alarm","time":"25:00"}""", """{"do":"countdown","name":"x","date":"2026-01-01"}""", """{"do":"call"}""", "{}")) assertNull(bad, read(bad))
        assertEquals(Act.Remind("Gym", millis(java.time.LocalDateTime.of(2027, 1, 4, 7, 0)), setOf(1)), read("""{"do":"remind","text":"Gym","at":"2026-12-28T07:00","days":[1]}"""))
        assertEquals(Act.Track("Read", 1), read("""{"do":"habit","name":"Read"}"""))
    }
    @Test fun assistantCommands() {
        val now = Calendar.getInstance().apply { timeInMillis = millis(friday) }; fun at(d: Int, h: Int, m: Int = 0) = millis(java.time.LocalDateTime.of(2027, 1, d, h, m))
        assertEquals(Quick.Remind("call mum", at(2, 17)), Quick.parse("Remind me to call mum tomorrow at 5", now)); assertEquals(Quick.Remind("pay rent", at(2, 9, 30)), Quick.parse("remind me tomorrow at 9:30 to pay rent", now))
        assertEquals(Quick.Remind("submit it", at(8, 20)), Quick.parse("remind me to submit it on Friday at 8 pm", now)); assertEquals(Quick.Remind("rest", at(3, 12)), Quick.parse("remind me to rest next Sunday at 12", now)); assertEquals(Quick.Remind("rest", at(1, 17)), Quick.parse("remind me to rest today at 5", now))
        assertEquals(Quick.Remind("stretch", now.timeInMillis + 1_200_000), Quick.parse("remind me in 20 minutes to stretch", now))
        assertEquals(Quick.Do(Act.Learn("I run on Sundays")), Quick.parse("Remember about me that I run on Sundays")); assertEquals(Quick.Do(Act.Call("mum")), Quick.parse("Call mum")); assertEquals(Quick.Do(Act.Message("I am late")), Quick.parse("text Riya saying I am late"))
        assertEquals(Quick.Do(Act.Go("the airport")), Quick.parse("navigate to the airport")); assertEquals(Quick.Do(Act.Wake(390, "")), Quick.parse("wake me up at 6:30 am", now)); assertEquals(Quick.Do(Act.Wake(420, "")), Quick.parse("set an alarm for 7", now))
        assertEquals(Quick.MyDay, Quick.parse("How does my day look?")); assertEquals(Quick.Missed, Quick.parse("What did I miss?")); assertEquals(Quick.Known, Quick.parse("what do you know about me?"))
        for (no in listOf("call me later", "call of duty tips", "what's the time in Delhi", "play", "set an alarm for 29")) assertNull(no, Quick.parse(no, now))
    }
    @Test fun thePlanFillsTheGaps() {
        val (day, left) = DayPlan.fit(listOf(Slot(600, 660, "Class", true), Slot(700, 720, "Call", true)), listOf("A", "B", "C"), 30, 575, 790)
        assertEquals(listOf(Slot(600, 660, "Class", true), Slot(660, 690, "A", false), Slot(700, 720, "Call", true), Slot(720, 750, "B", false), Slot(760, 790, "C", false)), day); assertTrue(left.isEmpty())
        assertEquals(listOf("B"), DayPlan.fit(emptyList(), listOf("A", "B"), 60, 1200, 1300).second)
    }
    @Test fun routinesKeepToTheirDays() {
        val now = Calendar.getInstance().apply { timeInMillis = millis(friday) }; fun at(d: Int, h: Int) = millis(java.time.LocalDateTime.of(2027, 1, d, h, 0))
        assertEquals(at(1, 20), Routine(30, "x", 1200).next(now)); assertEquals(at(2, 8), Routine(30, "x", 480).next(now)); assertEquals(at(4, 20), Routine(30, "x", 1200, setOf(1)).next(now))
        assertTrue(Routines.IDS.none { it in Nudges.IDS || it in 40 until 40 + Tip.entries.size })
    }

    /** Uses the owner's private recording when it is there. It is never in git, so this is skipped elsewhere. */
    @Test fun rebuildsTheRecordedFaceExactly() {
        val f = java.io.File("../captures/face_file.bin"); org.junit.Assume.assumeTrue(f.exists())
        val raw = FaceFile.unpack(f.readBytes()); val again = FaceFile.build(FaceFile.read(raw))
        assertArrayEquals(raw, again); val mine = FaceFile.pack(again); assertArrayEquals(raw, FaceFile.unpack(mine)); assertArrayEquals(f.readBytes(), mine)
        java.io.File("../captures/face_rebuilt.bin").writeBytes(mine)
        java.io.File("../captures/face_packets.txt").writeText(FaceFile.checked(f.readBytes()).flatten().joinToString("\n") { p -> p.joinToString("") { "%02x".format(it) } })
    }
}
