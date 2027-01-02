package dev.fs1x.companion

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** The conversation lives in memory only and is gone when the app closes. */
object Chat {
    val messages = mutableStateListOf<Msg>()
    var busy by mutableStateOf(false); private set
    var council by mutableStateOf(false)

    /** [short] is for an answer that goes to the wrist. [steps] lets the AI offer things to do. */
    fun context(c: Context, short: Boolean = Store.wristAnswers && Store.direct, steps: Boolean = true): String = buildString {
        append("You are the assistant in FS1 X, a smartwatch companion app. Answer in plain, friendly words, in at most ${if (short) "25 words, because the answer is shown on a small watch" else "60 words unless asked for more"}. ")
        append("You cannot send messages, make calls, pay or read health data${if (steps) "; the message and call steps only open the phone’s own app" else ""}. Never diagnose medical problems. ${Ai.DATA_RULE}\nNow: ${dayClock(System.currentTimeMillis())}, ${java.time.LocalDate.now()}.")
        if (steps) append("\n" + Act.RULES)
        if (Store.facts.isNotEmpty()) append("\nAbout the user:\n" + Store.facts.joinToString("\n") { "- ${it.text}" })
        if (Store.useDay) append(myDay())
        if (Store.useNotes && Store.notes.isNotEmpty()) append("\nThe user's saved notes:\n" + Store.notes.take(80).joinToString("\n") { "- [${dayClock(it.id)}] ${it.text.take(400)}" })
        if (Store.useCalendar) Agenda.today(c).takeIf { it.isNotEmpty() }?.let { l -> append("\nToday's calendar:\n" + l.joinToString("\n") { "- ${clock(it.first)} ${it.second}" }) }
        if (Store.useCalendar && Store.reminders.isNotEmpty()) append("\nReminders:\n" + Store.reminders.joinToString("\n") { "- ${dayClock(it.at)} ${it.text}" })
    }

    /** Returns the reply to speak, or null if nothing should be said. */
    suspend fun send(c: Context, input: String, image: Bitmap? = null): String? {
        val q = input.trim().take(4000)
        if (q.isEmpty() || busy) return null
        val open = messages.lastOrNull()?.offers.orEmpty().filter { it.done.isEmpty() && !it.act.away }
        messages.add(Msg(true, q))
        // A plain yes takes the steps offered just before it. Steps that open another app still need a tap.
        if (image == null && open.isNotEmpty() && YES.matches(q)) return reply(open.joinToString(" ") { it.take(c) }, "FS1 X")
        if (image == null) Quick.parse(q)?.let { act(c, it) }?.let { return reply(it, "FS1 X") }
        val who = if (council && image == null) Provider.entries.filter { Ai.ready(it) } else listOf(Store.provider)
        if (who.none { Ai.ready(it) }) return reply("Add an AI key and choose a model in Settings first. Notes, reminders, lists, sums, conversions, weather, spending, your next class, timers, workouts and habits work without one.", "FS1 X")
        busy = true
        try {
            val history = messages.filter { it.from != "FS1 X" && it.from != "error" }.takeLast(if (council) 1 else 12)
            val answers = coroutineScope { who.map { p -> async { p to try { Ai.ask(c, context(c), history, image, p) to true } catch (e: AiError) { e.message!! to false } } }.awaitAll() }
            val read = answers.map { (p, a) -> if (a.second) Act.split(a.first).let { (t, acts) -> Msg(false, t, p.title, acts.map(::Offer)) } else Msg(false, a.first, "error") }; messages.addAll(read)
            val i = answers.indexOfFirst { it.second.second }; val best = read.getOrNull(i) ?: return null
            if (Store.wristAnswers && Store.direct) WatchLink.notify(c, Store.model(answers[i].first).substringAfterLast('/').take(24), best.text)
            val can = best.offers.filter { !it.act.away }; return if (can.isEmpty()) best.text else best.text + "\nI can do this: " + can.joinToString(". ") { it.act.label } + ". Say yes to do it."
        } finally { busy = false }
    }
    private val YES = Regex("(?:yes|yeah|yep|ok|okay|sure)?(?:,? ?(?:please|do it|do all|do them|do that|go ahead))?[.!]?", RegexOption.IGNORE_CASE)
    /** The commands that only tell something. Routines may use these and no others. */
    fun look(c: Context, text: String): String? = Quick.parse(text)?.takeIf { it is Quick.Say || it is Quick.ReadList || it is Quick.Until || it in listOf(Quick.Outside, Quick.Battery, Quick.Steps, Quick.MonthSpent, Quick.NextClass, Quick.MyDay, Quick.Missed) }?.let { act(c, it) }
    private fun reply(t: String, from: String): String { messages.add(Msg(false, t, from)); return t }
    private fun list(said: String): String = when (val n = said.trim().lowercase()) { "to do", "to-do", "todo" -> "To do"; "shopping" -> "Shopping"; else -> Store.tasks.firstOrNull { it.list.equals(n, true) }?.list ?: n.replaceFirstChar(Char::uppercase) }
    /** Does what was asked. Null when it isn't something FS1 X has, so the AI may answer instead. */
    private fun act(c: Context, q: Quick): String? = when (q) {
        Quick.Coin -> if ((0..1).random() == 0) "Heads." else "Tails."
        Quick.Dice -> "You rolled ${(1..6).random()}."
        is Quick.Say -> q.text
        is Quick.Do -> q.act.run(c)
        Quick.MyDay -> Morning.day(c)
        Quick.Missed -> Store.summaries.filter { System.currentTimeMillis() - it.at < 12 * 3_600_000L }.take(4).let { l -> if (l.isEmpty()) "No message summaries in the last 12 hours." else l.joinToString("\n") { "${it.who.ifEmpty { it.app }}: ${it.text}" } }
        Quick.Known -> if (Store.facts.isEmpty()) "Nothing yet. Say “remember about me that I run on Sundays”." else Store.facts.joinToString("\n") { it.text }
        Quick.Outside -> if (Store.weatherNow.first.isEmpty()) "I don’t have recent weather. Open Weather in Apps to load it." else "${Store.weather.first}, ${Store.weather.second}." + (Store.sky?.let { s -> Weather.rainAt(s) }?.let { " Rain is likely around ${it.at}." } ?: "")
        is Quick.AddTo -> { val l = list(q.list); Store.addTask(l, q.text); "Added to $l: ${q.text}." }
        is Quick.ReadList -> { val l = list(q.list); if (Store.tasks.none { it.list == l }) null else Store.tasks.filter { it.list == l && !it.done }.let { if (it.isEmpty()) "Everything on $l is done." else "$l: " + it.joinToString(", ") { t -> t.text } + "." } }
        is Quick.Until -> Store.events.firstOrNull { it.name.equals(q.name, true) || it.name.contains(q.name, true) }?.let { "${it.name}: ${away(it.next(Store.day()) - Store.day()).lowercase()}." }
        is Quick.Open -> APP_NAMES.firstOrNull { it.equals(q.name, true) }?.let { Route.app = it; "Opening $it." } ?: PhoneApps.named(q.name)?.let { PhoneApps.open(c, it); "Opening ${it.name}." }
        is Quick.Spent -> { val k = Money.kind(q.on); Store.spend(q.amount, k, q.on); "Added ${Money.show(q.amount)} for ${q.on}, under $k." }
        Quick.MonthSpent -> "${Money.show(Money.month(Store.spends, java.time.YearMonth.now()).sumOf { it.amount })} so far this month."
        Quick.NextClass -> java.time.LocalDateTime.now().let { now -> Lessons.starts(Store.lessons, now).firstOrNull()?.let { (l, t) -> "${l.name}, ${if (t.toLocalDate() == now.toLocalDate()) "today" else dayName(l.day, java.time.format.TextStyle.FULL)} at ${minuteText(l.from)}" + (if (l.place.isEmpty()) "." else ", ${l.place}.") } ?: "Your timetable is empty. Add classes under Apps, Timetable." }
        is Quick.SaveNote -> { Store.addNote(q.text); "Saved to your notes." }
        is Quick.Remind -> { Store.addReminder(q.text, q.at); "I’ll remind you: ${q.text}, ${dayClock(q.at)}." }
        is Quick.Repeat -> { val r = Store.addReminder(q.text, q.at, true, q.days); "I’ll remind you: ${q.text}. ${daysText(q.days)} at ${clock(r.at)}, starting ${dayClock(r.at)}." }
        is Quick.Train -> if (Store.workout != null) "A workout is already running. Say “finish my workout” to end it." else { startWorkout(q.kind); "${q.kind} started." }
        is Quick.Begin -> (Missions.READY + Store.missions).firstOrNull { it.name.equals(q.mission, true) }?.let { Missions.start(c, it); "${it.name} started, ${it.minutes} minutes." } ?: "You don’t have a mission called ${q.mission}. Add it under Apps, Missions."
        Quick.EndTraining -> finishWorkout()?.let { "${it.kind} saved, ${(it.seconds / 60).let { m -> if (m == 1) "1 minute" else "$m minutes" }}" + (it.steps?.let { n -> " and %,d steps.".format(n) } ?: ".") } ?: "No workout is running."
        is Quick.Log -> Store.habits.firstOrNull { it.name.equals(q.habit, true) }?.let { Store.count(it, 1); val h = Store.habits.first { x -> x.id == it.id }; "${h.name}: ${h.count} of ${h.goal} today." } ?: "You don’t have a habit called ${q.habit}. Add it under Apps, Habits."
        Quick.FindWatch -> if (WatchLink.find()) "I asked your watch to call out." else "Your watch isn’t connected. Connect on Home first."
        Quick.Light -> if (Torch.flip(c)) (if (Torch.on) "Torch on." else "Torch off.") else "The torch isn’t available right now."
        Quick.Battery -> Store.battery?.let { "Your watch was at $it%, read ${dayClock(Store.batteryAt)}." } ?: "I haven’t read your watch’s battery yet. Connect on Home first."
        Quick.Steps -> Store.days[java.time.LocalDate.now().toString()]?.let { "%,d steps today, up to the last time I read your watch.".format(it) } ?: "I haven’t read today’s steps yet. Connect on Home first."
        is Quick.StartFocus -> { Focus.start(c, q.minutes, false); "Focus timer started for ${q.minutes} minutes." }
    }
}
