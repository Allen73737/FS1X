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
}
