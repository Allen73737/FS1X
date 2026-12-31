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

    private fun context(c: Context): String = buildString {
        append("You are the assistant in FS1 X, a smartwatch companion app. Answer in plain, friendly words, in at most 60 words unless asked for more. ")
        append("You cannot send messages, make calls, pay or read health data. Never diagnose medical problems. ${Ai.DATA_RULE}\nNow: ${dayClock(System.currentTimeMillis())}.")
        if (Store.useNotes && Store.notes.isNotEmpty()) append("\nThe user's saved notes:\n" + Store.notes.take(80).joinToString("\n") { "- [${dayClock(it.id)}] ${it.text.take(400)}" })
        if (Store.useCalendar) Agenda.today(c).takeIf { it.isNotEmpty() }?.let { l -> append("\nToday's calendar:\n" + l.joinToString("\n") { "- ${clock(it.first)} ${it.second}" }) }
        if (Store.useCalendar && Store.reminders.isNotEmpty()) append("\nReminders:\n" + Store.reminders.joinToString("\n") { "- ${dayClock(it.at)} ${it.text}" })
    }

    /** Returns the reply to speak, or null if nothing should be said. */
    suspend fun send(c: Context, input: String, image: Bitmap? = null): String? {
        val q = input.trim().take(4000)
        if (q.isEmpty() || busy) return null
        messages.add(Msg(true, q))
        if (image == null) Quick.parse(q)?.let { return reply(act(c, it), "FS1 X") }
        val who = if (council && image == null) Provider.entries.filter { Ai.ready(it) } else listOf(Store.provider)
        if (who.none { Ai.ready(it) }) return reply("Add an AI key and choose a model in Settings first. Notes, reminders, focus timers, workouts and habits work without one.", "FS1 X")
        busy = true
        try {
            val history = messages.filter { it.from != "FS1 X" && it.from != "error" }.takeLast(if (council) 1 else 12)
            val answers = coroutineScope { who.map { p -> async { p to try { Ai.ask(c, context(c), history, image, p) to true } catch (e: AiError) { e.message!! to false } } }.awaitAll() }
            answers.forEach { (p, a) -> messages.add(Msg(false, a.first, if (a.second) p.title else "error")) }
            return answers.firstOrNull { it.second.second }?.second?.first
        } finally { busy = false }
    }
    private fun reply(t: String, from: String): String { messages.add(Msg(false, t, from)); return t }
    private fun act(c: Context, q: Quick): String = when (q) {
        is Quick.SaveNote -> { Store.addNote(q.text); "Saved to your notes." }
        is Quick.Remind -> { Store.addReminder(q.text, q.at); "I’ll remind you: ${q.text}, ${dayClock(q.at)}." }
        is Quick.Train -> if (Store.workout != null) "A workout is already running. Say “finish my workout” to end it." else { startWorkout(q.kind); "${q.kind} started." }
        Quick.EndTraining -> finishWorkout()?.let { "${it.kind} saved, ${(it.seconds / 60).let { m -> if (m == 1) "1 minute" else "$m minutes" }}" + (it.steps?.let { n -> " and %,d steps.".format(n) } ?: ".") } ?: "No workout is running."
        is Quick.Log -> Store.habits.firstOrNull { it.name.equals(q.habit, true) }?.let { Store.count(it, 1); val h = Store.habits.first { x -> x.id == it.id }; "${h.name}: ${h.count} of ${h.goal} today." } ?: "You don’t have a habit called ${q.habit}. Add it under Apps, Habits."
        Quick.FindWatch -> if (WatchLink.find()) "I asked your watch to call out." else "Your watch isn’t connected. Connect on Home first."
        Quick.Light -> if (Torch.flip(c)) (if (Torch.on) "Torch on." else "Torch off.") else "The torch isn’t available right now."
        Quick.Battery -> Store.battery?.let { "Your watch was at $it%, read ${dayClock(Store.batteryAt)}." } ?: "I haven’t read your watch’s battery yet. Connect on Home first."
        Quick.Steps -> Store.days[java.time.LocalDate.now().toString()]?.let { "%,d steps today, up to the last time I read your watch.".format(it) } ?: "I haven’t read today’s steps yet. Connect on Home first."
        is Quick.StartFocus -> { Focus.start(c, q.minutes, false); "Focus timer started for ${q.minutes} minutes." }
    }
}
