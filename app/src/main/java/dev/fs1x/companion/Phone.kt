package dev.fs1x.companion

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CalendarContract
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*

class App : Application() {
    override fun onCreate() { super.onCreate(); Store.init(this); FaceArt.init(this); FaceArt.tidyPhotos((Store.faces + Store.face).map { it.photo }.toSet()); Wrist.channel(this) }
}

/** Shows a normal phone notification, and sends it to the watch too when that is turned on. */
object Wrist {
    private const val CHANNEL = "wrist"
    fun channel(c: Context) = c.getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel(CHANNEL, "Sent to your wrist", NotificationManager.IMPORTANCE_HIGH))
    /** A button on a reminder. With [text] it rings again in ten minutes; without, it only clears the notification. */
    private fun later(c: Context, id: Int, text: String?) = PendingIntent.getBroadcast(c, id * 2 + if (text == null) 1 else 0, Intent(c, AlarmReceiver::class.java).setAction("later").putExtra("id", id).putExtra("text", text), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun allowed(c: Context) = NotificationManagerCompat.from(c).areNotificationsEnabled()
    fun send(c: Context, title: String, text: String, id: Int = (System.currentTimeMillis() % 1_000_000).toInt() + 1000, snooze: Boolean = false): Boolean {
        if (Store.direct) WatchLink.notify(c, title, text)
        return phone(c, title, text, id, snooze) || Store.direct
    }
    /** Only on the phone. Fastrack may still pass it on. */
    fun phone(c: Context, title: String, text: String, id: Int, snooze: Boolean = false): Boolean {
        if (!allowed(c)) return false
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        c.getSystemService(NotificationManager::class.java).notify(id, Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_note)
            .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_MESSAGE).setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true)
            .apply { if (snooze) { addAction(Notification.Action.Builder(null, "10 min later", later(c, id, text)).build()); addAction(Notification.Action.Builder(null, "Done", later(c, id, null)).build()) } }.build())
        return true
    }
}

object Alarms {
    const val FOCUS_ID = 1
    const val MORNING_ID = 2
    const val LESSON_ID = 3
    const val WAY_OUT_ID = 5
    const val COACH_ID = 6
    private fun intent(c: Context, id: Int) = PendingIntent.getBroadcast(c, id, Intent(c, AlarmReceiver::class.java).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun exact(c: Context) = Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    fun set(c: Context, r: Reminder) = at(c, r.id, r.at)
    fun at(c: Context, id: Int, time: Long) {
        val m = c.getSystemService(AlarmManager::class.java)
        if (exact(c)) m.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent(c, id)) else m.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent(c, id))
    }
    fun cancel(c: Context, id: Int) = c.getSystemService(AlarmManager::class.java).cancel(intent(c, id))
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getIntExtra("id", 0)
        if (i.action == "later") { c.getSystemService(NotificationManager::class.java).cancel(id); i.getStringExtra("text")?.let { Store.addReminder(it, System.currentTimeMillis() + 10 * 60_000) }; return }
        if (id == Alarms.MORNING_ID) {
            Morning.set(c); if (!Store.morningOn) return
            val r = goAsync(); CoroutineScope(Dispatchers.Main).launch { try { Morning.ring(c); if (Store.direct) delay(8000) } finally { r.finish() } }
            return
        }
        if (id in Routines.IDS) { val r = goAsync(); CoroutineScope(Dispatchers.Main).launch { try { Routines.ring(c, id); if (Store.direct) delay(8000) } finally { r.finish() } }; return }
        if (id == Alarms.COACH_ID) { val r = goAsync(); CoroutineScope(Dispatchers.Main).launch { try { Coach.ring(c); if (Store.direct) delay(8000) } finally { r.finish() } }; return }
        if (Store.direct) { val r = goAsync(); android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ r.finish() }, 8000) } // time to reach the watch
        if (id == Alarms.FOCUS_ID) { if (Store.focusEnds > 0) { Focus.stop(c); Wrist.send(c, "Focus finished", "Time for a break.") }; return }
        if (id == Alarms.LESSON_ID) { Lessons.ring(c); return }
        if (id in Nudges.IDS) { Nudges.ring(c, id); return }
        if (id == Alarms.WAY_OUT_ID) { if (Store.wayOutAt > 0) { Wrist.send(c, Store.wayOutFrom, Store.wayOutText, id); Store.wayOut("", "", 0) }; return }
        val r = Store.reminders.firstOrNull { it.id == id } ?: return
        if (r.daily) Store.repeatReminder(r) else Store.removeReminder(id)
        Wrist.send(c, "Reminder", r.text, id, snooze = true)
    }
}

/** Android forgets alarms after a restart, and a new time zone moves the hours of the day, so they are set again here. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action !in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED)) return
        Store.reminders.toList().forEach { Alarms.set(c, it) }
        if (Store.focusEnds > 0) Alarms.at(c, Alarms.FOCUS_ID, Store.focusEnds)
        Store.wayOutAt.let { if (it > System.currentTimeMillis()) Alarms.at(c, Alarms.WAY_OUT_ID, it) }; Morning.set(c); Coach.set(c); Lessons.set(c); Store.nudges.toList().forEach { Nudges.set(c, it) }; Store.routines.toList().forEach { Routines.set(c, it) }
    }
}

object Focus {
    fun canSilence(c: Context) = c.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
    fun start(c: Context, minutes: Int, silence: Boolean) {
        if (Store.focusEnds > 0) stop(c) // ends the old one properly, which also gives back Do Not Disturb
        val m = c.getSystemService(NotificationManager::class.java)
        // Leave Do Not Disturb alone if the owner already turned it on.
        val quiet = silence && canSilence(c) && m.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
        if (quiet) m.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        val ends = System.currentTimeMillis() + minutes * 60_000L
        Store.focus(ends, quiet); Alarms.at(c, Alarms.FOCUS_ID, ends)
    }
    fun stop(c: Context) {
        if (Store.focusSilenced && canSilence(c)) c.getSystemService(NotificationManager::class.java).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        Alarms.cancel(c, Alarms.FOCUS_ID); Store.focus(0, false)
    }
}

object Agenda {
    fun allowed(c: Context) = c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    /** What is left of today, as (start time, title). */
    fun today(c: Context): List<Pair<Long, String>> = read(c, "").map { it.first to it.third }
    /** The same as (start, end, title), without things that last the whole day. */
    fun spans(c: Context) = read(c, CalendarContract.Instances.ALL_DAY + " = 0")
    private fun read(c: Context, only: String): List<Triple<Long, Long, String>> {
        if (!allowed(c)) return emptyList()
        val now = System.currentTimeMillis()
        val end = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59) }.timeInMillis
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().let { ContentUris.appendId(it, now); ContentUris.appendId(it, end); it.build() }
        return try {
            c.contentResolver.query(uri, arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.TITLE), only.ifEmpty { null }, null, CalendarContract.Instances.BEGIN)?.use {
                buildList { while (it.moveToNext() && size < 12) add(Triple(it.getLong(0), it.getLong(1), it.getString(2) ?: "Busy")) }
            } ?: emptyList()
        } catch (e: Exception) { emptyList() }
    }
}

object MessageRules {
    private val SECRET = Regex("\\b(otp|one[- ]time|verification|passcode|password|pin|cvv|security code|login code)\\b", RegexOption.IGNORE_CASE)
    /** Codes and passwords are never sent to an AI provider or saved. */
    fun private(text: String) = SECRET.containsMatchIn(text)
    fun long(text: String) = text.length > 90
}

/** Reads notifications only from apps the owner picked, and only while summaries or sending to the watch are on. With calls on, it also reads who is calling. Live cards read the ongoing notification of the apps chosen for that. Inbox shows all of them, but only on the screen and only while it is open. */
class MessageListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val waiting = HashMap<String, Job>()
    private val shown = HashMap<String, Int>()

    companion object { /** The running listener, while Android has it connected. */ var live: MessageListener? = null; private set }
    override fun onListenerConnected() { live = this }
    override fun onListenerDisconnected() { live = null }

    private val rung = HashSet<String>()
    private fun call(n: StatusBarNotification) {
        val x = n.notification.extras
        if (!WristRules.ringing(n.notification.category, x.getInt("android.callType", 0), n.notification.fullScreenIntent != null)) { rung.remove(n.key); return }
        val who = x.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim().take(60)
        // The phone app posts the same call again and again while it rings.
        if (!rung.add(n.key) || !WristRules.passes(who, Store.hushed(), WristRules.words(Store.alwaysWords), WristRules.words(Store.neverWords))) return
        WatchLink.notify(this, "Incoming call", who.ifEmpty { "Unknown caller" })
    }

    private val cards = HashMap<String, WristLive.Sent>()
    private fun live(n: StatusBarNotification) {
        val x = n.notification.extras; fun part(k: String) = x.getCharSequence(k)?.toString().orEmpty().trim().take(120)
        val title = part(Notification.EXTRA_TITLE); val step = part(Notification.EXTRA_TEXT); val body = listOf(step, part(Notification.EXTRA_SUB_TEXT)).filter { it.isNotEmpty() }.joinToString("\n")
        val all = "$title\n$body".trim(); if (all.isEmpty() || MessageRules.private(all)) return
        val now = System.currentTimeMillis(); val old = cards[n.key]; val card = WristLive.Sent(WristLive.shape("$title\n$step"), all, WristLive.near("$title\n$step"), now)
        waiting.remove(n.key)?.cancel(); if (!WristLive.worth(old, card)) return
        val wait = if (old == null) 0 else old.at + WristLive.GAP - now
        // Too soon after the last card: the newest one goes out when the pause is over.
        if (wait > 0) { waiting[n.key] = scope.launch { delay(wait); live(n) }; return }
        cards[n.key] = card; WristLive.last = all; WatchLink.notify(this, title, body, live = true)
    }

    override fun onNotificationPosted(n: StatusBarNotification) {
        if (Store.calls && Store.direct && n.packageName != packageName && n.notification.category == Notification.CATEGORY_CALL) { call(n); return }
        if (Store.direct && n.isOngoing && n.packageName in Store.live && n.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0) { live(n); return }
        if ((!Store.summariesOn && !Store.direct) || n.packageName == packageName || n.packageName !in Store.apps || n.isOngoing) return
        if (n.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val x = n.notification.extras
        val who = x.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().take(60)
        val text = (x.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: x.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty().trim().take(6000)
        if (text.isEmpty() || MessageRules.private("$who $text")) return
        val label = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(n.packageName, 0)).toString() } catch (e: Exception) { "Message" }
        scope.launch {
            waiting[n.key]?.cancel()
            waiting[n.key] = launch {
                delay(3000) // several quick updates become one summary
                val short = if (!MessageRules.long(text)) text else if (!Store.summariesOn || !Ai.ready()) null else try {
                    Ai.ask(this@MessageListener, "Shorten a phone message for a smartwatch. Reply with at most 18 plain words. Keep names, times, places and any request. Do not add anything. ${Ai.DATA_RULE}", listOf(Msg(true, "Message:\n$text"))).take(240)
                } catch (e: AiError) { null }
                val hush = !WristRules.passes("$who $text", Store.hushed(), WristRules.words(Store.alwaysWords), WristRules.words(Store.neverWords))
                if (Store.direct && !hush) {
                    val say = short ?: text
                    if (shown[n.key] != say.hashCode()) { shown[n.key] = say.hashCode(); WatchLink.notify(this@MessageListener, who.ifEmpty { label }, say) }
                }
                if (short == null || !Store.summariesOn) return@launch
                val old = Store.summaries.firstOrNull()
                if (old?.who == who && old.text == short) return@launch
                Store.addSummary(Summary(label, who, short, System.currentTimeMillis()))
                if (Store.toWrist && !Store.direct && !hush && MessageRules.long(text)) Wrist.send(this@MessageListener, who.ifEmpty { label }, short, n.key.hashCode())
            }
        }
    }
    override fun onNotificationRemoved(n: StatusBarNotification) { shown.remove(n.key); rung.remove(n.key); if (cards.remove(n.key) != null) waiting.remove(n.key)?.cancel() }
    override fun onDestroy() { if (live === this) live = null; scope.cancel(); super.onDestroy() }
}

/** Simple spoken commands that run at once, without AI. */
sealed class Quick {
    data class SaveNote(val text: String) : Quick()
    data class Remind(val text: String, val at: Long) : Quick()
    data class Repeat(val text: String, val at: Long, val days: Set<Int>) : Quick()
    data class StartFocus(val minutes: Int) : Quick()
    data class Train(val kind: String) : Quick()
    data class Log(val habit: String) : Quick()
    data object EndTraining : Quick()
    data class Begin(val mission: String) : Quick()
    data object FindWatch : Quick()
    data object Light : Quick()
    data object Battery : Quick()
    data object Steps : Quick()
    data object Coin : Quick()
    data object Dice : Quick()
    data object Outside : Quick()
    data class AddTo(val list: String, val text: String) : Quick()
    data class ReadList(val list: String) : Quick()
    data class Until(val name: String) : Quick()
    data class Open(val name: String) : Quick()
    data class Spent(val amount: Long, val on: String) : Quick()
    data object MonthSpent : Quick()
    data object NextClass : Quick()
    data object MyDay : Quick()
    data object Missed : Quick()
    data object Known : Quick()
    /** One step from the assistant's own list. */
    data class Do(val act: Act) : Quick()
    /** An answer that was worked out here, such as a sum. */
    data class Say(val text: String) : Quick()

    companion object {
        fun parse(input: String, now: Calendar = Calendar.getInstance()): Quick? {
            val s = input.trim().trimEnd('.', '!')
            Regex("^(?:remember|note) about me(?: that)?[:,]?\\s+(.{2,200})$", RegexOption.IGNORE_CASE).find(s)?.let { return Do(Act.Learn(it.groupValues[1])) }
            Regex("^(?:save (?:a )?note|note|remember)(?: that)?[:,]?\\s+(.+)", RegexOption.IGNORE_CASE).find(s)?.let { return SaveNote(it.groupValues[1]) }
            val plain = s.trimEnd('?').lowercase()
            if (Regex("(?:find|ring|where is|where's|where’s) my watch").matches(plain)) return FindWatch
            if (Regex("(?:turn (?:on|off) the |turn the )?(?:torch|flashlight)(?: on| off)?").matches(plain)) return Light
            if (Regex("(?:(?:what is|what's|what’s|how is) )?(?:my )?watch battery").matches(plain)) return Battery
            if (Regex("(?:how many steps(?: today| have i (?:done|taken|walked)(?: today)?)?|my steps(?: today)?)").matches(plain)) return Steps
            if (Regex("(?:flip|toss) a coin").matches(plain)) return Coin
            if (Regex("roll (?:a |the )?(?:dice|die)").matches(plain)) return Dice
            if (Regex("(?:(?:what is|what's|what’s|how is|how's|show me) )?(?:the |today's |today’s )?weather(?: like)?(?: today| now)?|will it rain(?: today)?").matches(plain)) return Outside
            Regex("^add (.{1,200}?) to (?:my |the )?(?:(to[- ]?do|shopping)(?: list)?|(.{1,20}?) list)$", RegexOption.IGNORE_CASE).find(s)?.let { return AddTo(it.groupValues[2].ifEmpty { it.groupValues[3] }, it.groupValues[1]) }
            Regex("(?:what is|what's|what’s|read) (?:on )?(?:my |the )?(.{1,20}?) list").matchEntire(plain)?.let { return ReadList(it.groupValues[1]) }
            Regex("how (?:many days|long)(?: is it| are left)? (?:until|till|to) (?:my |the )?(.{2,40})").matchEntire(plain)?.let { return Until(it.groupValues[1]) }
            Regex("^open (?:my |the )?(.{2,20})$", RegexOption.IGNORE_CASE).find(s)?.let { return Open(it.groupValues[1]) }
            Regex("^(?:i )?(?:just )?(?:spent|paid) (?:[₹$€£]|rs\\.?)? ?([\\d,]+(?:\\.\\d{1,2})?)(?: ?(?:rupees|rs|dollars|euros|pounds))? (?:on|for) (.{1,60})$", RegexOption.IGNORE_CASE).find(s)?.let { m -> Money.read(m.groupValues[1])?.let { return Spent(it, m.groupValues[2]) } }
            if (Regex("how much (?:have i spent|did i spend)(?: this month)?").matches(plain)) return MonthSpent
            if (Regex("(?:(?:what is|what's|what’s|when is|when's|when’s) )?(?:my |the )?next (?:class|lesson)").matches(plain)) return NextClass
            if (Regex("(?:what(?: is|'s|’s) (?:on )?(?:my day|today|on today|next)|how (?:does|is) my day(?: look(?:ing)?)?|brief me)").matches(plain)) return MyDay
            if (Regex("what did i miss|(?:what(?: is|'s|’s) new|catch me up)").matches(plain)) return Missed
            if (Regex("what do you (?:know|remember) about me").matches(plain)) return Known
            Regex("^(?:show|tell|send) (?:on |to )?my watch[:,]? (.{1,160})$", RegexOption.IGNORE_CASE).find(s)?.let { return Do(Act.ToWrist(it.groupValues[1])) }
            Regex("^(?:call|phone|dial) (?!me\\b|it\\b|of\\b|my watch)(?:my )?(.{2,40})$", RegexOption.IGNORE_CASE).find(s)?.let { return Do(Act.Call(it.groupValues[1])) }
            Regex("^(?:text|message|whatsapp) (?:.{2,30}?)(?: saying| that|:) (.+)$", RegexOption.IGNORE_CASE).find(s)?.let { return Do(Act.Message(it.groupValues[1])) }
            Regex("^(?:navigate to|directions to|take me to|how do i get to) (.{2,120})$", RegexOption.IGNORE_CASE).find(s.trimEnd('?'))?.let { return Do(Act.Go(it.groupValues[1])) }
            Regex("^(?:search (?:the web|google|online) for|google) (.{2,120})$", RegexOption.IGNORE_CASE).find(s)?.let { return Do(Act.Find(it.groupValues[1])) }
            Regex("^play (.{2,80})$", RegexOption.IGNORE_CASE).find(s)?.let { return Do(Act.Play(it.groupValues[1])) }
            Regex("^(?:wake me(?: up)?|set an? alarm)(?: for| at)? (\\d{1,2}(?:[:.]\\d{2})? ?(?:[ap]\\.?m\\.?)?)$", RegexOption.IGNORE_CASE).find(s)?.let { m -> minuteOf(m.groupValues[1], now)?.let { return Do(Act.Wake(it, "")) } }
            answer(plain)?.let { return Say(it) }
            Regex("start (?:a |my |an? evening |a morning )?(?:new )?(walk|run|cycle|gym|yoga|sport)(?: workout| session)?").matchEntire(plain)?.let { return Train(it.groupValues[1].replaceFirstChar(Char::uppercase)) }
            Regex("(?:start|begin) (?:my |the |a )?(.{2,24}) mission").matchEntire(plain)?.let { return Begin(it.groupValues[1]) }
            if (Regex("(?:finish|stop|end) (?:my |the )?(?:workout|walk|run|cycle|gym|yoga|sport)(?: workout| session)?").matches(plain)) return EndTraining
            Regex("^log (?:a |one |my )?(.{2,24})$", RegexOption.IGNORE_CASE).find(s)?.let { return Log(it.groupValues[1]) }
            Regex("^(?:start )?(?:a )?(?:(?:focus|timer)(?: for)? (\\d{1,3})(?: ?min\\w*)?|(\\d{1,3})[- ]?min\\w* (?:focus|timer))$", RegexOption.IGNORE_CASE).find(s)?.let {
                val m = it.groupValues.drop(1).first { g -> g.isNotEmpty() }.toInt(); if (m in 1..180) return StartFocus(m)
            }
            // "remind me every weekday at 8 pm to study" and "remind me to study every weekday at 8 pm"
            val often = "every ?(day|weekday|weekend|monday|tuesday|wednesday|thursday|friday|saturday|sunday)"; val hour = "at (\\d{1,2}(?:[:.]\\d{2})? ?(?:[ap]\\.?m\\.?)?)"
            (Regex("^remind me $often $hour (?:to )?(.+)$", RegexOption.IGNORE_CASE).find(s)?.destructured?.let { (d, h, t) -> Triple(d, h, t) } ?: Regex("^remind me (?:to )?(.+?) $often $hour$", RegexOption.IGNORE_CASE).find(s)?.destructured?.let { (t, d, h) -> Triple(d, h, t) })?.let { (d, h, t) ->
                val at = (parse("remind me to x at ${h.trim()}", now) as? Remind)?.at ?: return null
                val days = when (val w = d.lowercase()) { "day" -> emptySet(); "weekday" -> (1..5).toSet(); "weekend" -> setOf(6, 7); else -> setOf(java.time.DayOfWeek.valueOf(w.uppercase()).value) }
                return Repeat(t.trim(), Reminder(0, t, at, true, days).fit().at, days)
            }
            // "remind me tomorrow at 5 to call" and "remind me to call on Friday at 5 pm"
            val day = "(?:on )?(today|tomorrow|(?:next )?(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday))"
            (Regex("^remind me $day $hour (?:to )?(.+)$", RegexOption.IGNORE_CASE).find(s)?.destructured?.let { (d, h, t) -> Triple(d, h, t) } ?: Regex("^remind me (?:to )?(.+?) $day $hour$", RegexOption.IGNORE_CASE).find(s)?.destructured?.let { (t, d, h) -> Triple(d, h, t) })?.let { (d, h, t) ->
                val word = d.lowercase().removePrefix("next ").trim()
                if (word == "today") return (parse("remind me to x at ${h.trim()}", now) as? Remind)?.let { Remind(t.trim(), it.at) }
                val m = minuteOf(h, now) ?: return null
                val at = (now.clone() as Calendar).apply {
                    do add(Calendar.DAY_OF_YEAR, 1) while (word != "tomorrow" && (get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1 != java.time.DayOfWeek.valueOf(word.uppercase()).value)
                    set(Calendar.HOUR_OF_DAY, m / 60); set(Calendar.MINUTE, m % 60); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }
                return Remind(t.trim(), at.timeInMillis)
            }
            Regex("^remind me in (\\d{1,4} ?(?:min\\w*|hours?|hrs?)) (?:to )?(.+)$", RegexOption.IGNORE_CASE).find(s)?.destructured?.let { (n, t) -> return parse("remind me to $t in $n", now) }
            Regex("^remind me (?:to )?(.+?) in (\\d{1,4}) ?(min\\w*|hours?|hrs?)$", RegexOption.IGNORE_CASE).find(s)?.let {
                val (what, n, unit) = it.destructured
                return Remind(what, now.timeInMillis + n.toLong() * if (unit.startsWith("h", true)) 3_600_000L else 60_000L)
            }
            Regex("^remind me (?:to )?(.+?) at (\\d{1,2})(?:[:.](\\d{2}))? ?([ap])?\\.?m?\\.?$", RegexOption.IGNORE_CASE).find(s)?.let {
                val (what, h0, m0, ap) = it.destructured
                var h = h0.toInt(); val m = m0.ifEmpty { "0" }.toInt()
                if (m > 59 || h > 23 || (ap.isNotEmpty() && h !in 1..12)) return null
                if (ap.equals("p", true) && h < 12) h += 12
                if (ap.equals("a", true) && h == 12) h = 0
                val t = (now.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
                // "at 5" said in the afternoon means 5 pm, not tomorrow morning.
                if (ap.isEmpty() && h in 1..11 && t <= now) t.add(Calendar.HOUR_OF_DAY, 12)
                if (t <= now) t.add(Calendar.DAY_OF_YEAR, 1)
                return Remind(what, t.timeInMillis)
            }
            return null
        }
        /** A time said for another day, in minutes after midnight. Without am or pm, 7 to 11 is the morning and 1 to 6 the afternoon. */
        private fun minuteOf(h: String, now: Calendar): Int? {
            val early = (now.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 6); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 0) }
            return (parse("remind me to x at ${h.trim()}", early) as? Remind)?.let { local(it.at).run { this.hour * 60 + minute } }
        }
        /** Conversions such as "5 km to miles" and sums such as "15% of 240". Null for anything else. */
        private fun answer(plain: String): String? {
            val asked = Regex("^(?:what is|what's|what’s|how much is|convert|calculate|work out) "); val q = plain.replace(asked, "").trim()
            Regex("(-?\\d+(?:\\.\\d+)?) ?(.+?) (?:to|in|into) (.+)").matchEntire(q)?.let { m ->
                val (n, a, b) = m.destructured; val x = Units.named(a); val y = Units.named(b)
                if (x != null && y != null && x.first == y.first) return "$n ${x.second.name} = ${Units.show(Units.turn(n.toDouble(), x.second, y.second))} ${y.second.name}"
            }
            val sum = q.replace("% of ", "% × ").replace(" plus ", " + ").replace(" minus ", " - ").replace(" times ", " × ").replace(" x ", " × ").replace(" divided by ", " ÷ ")
            // A date or a phone number also has dashes, so those need to be asked for or spaced out.
            if (!Regex("[\\d.+\\-−×÷*/()% ]*\\d[\\d.+\\-−×÷*/()% ]*").matches(sum) || !Regex("\\d.*[+\\-−×÷*/].*\\d").containsMatchIn(sum)) return null
            if (!asked.containsMatchIn(plain) && !Regex("[+×÷*]| [-−/] ").containsMatchIn(sum)) return null
            return Sum.of(sum)?.let { "$sum = ${Sum.show(it)}" }
        }
    }
}

fun clock(at: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(at))
fun dayClock(at: Long): String = SimpleDateFormat("EEE d MMM, h:mm a", Locale.getDefault()).format(Date(at))
