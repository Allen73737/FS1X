package dev.fs1x.companion

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.delay

/** Short cards on the wrist from apps that keep a notification up while they work, such as Google Maps on the way somewhere. */
object WristLive {
    const val MAPS = "com.google.android.apps.maps"
    /** Messages closer together than this would only pile up on the watch. */
    const val GAP = 8_000L
    private const val REFRESH = 5 * 60_000L
    /** Maps puts special spaces between a number and its unit, but not always. */
    private val SPACE = Regex("[\\u00A0\\u202F]")
    data class Sent(val shape: String, val text: String, val near: Boolean, val at: Long)
    /** The last card, for the screen only. */
    var last by mutableStateOf("")

    /** The words without their numbers, so "300 m, turn left" and "250 m, turn left" count as the same step. */
    fun shape(text: String) = text.replace(SPACE, " ").replace(Regex("\\d+(?:[.,:]\\d+)*"), "#")
    /** True when the first distance in the text is 100 metres or less. */
    fun near(text: String): Boolean {
        val (n, unit) = Regex("(\\d+(?:[.,]\\d+)?)\\s?(km|mi|m|ft|yd)\\b", RegexOption.IGNORE_CASE).find(text.replace(SPACE, " "))?.destructured ?: return false
        return n.replace(',', '.').toDouble() * when (unit.lowercase()) { "km" -> 1000.0; "mi" -> 1609.0; "ft" -> .305; "yd" -> .914; else -> 1.0 } <= 100
    }
    /** A new step, getting close to it, or five minutes with other numbers is worth a message. */
    fun worth(old: Sent?, new: Sent) = old == null || (new.text != old.text && (new.shape != old.shape || (new.near && !old.near) || new.at - old.at >= REFRESH))
}

@Composable fun LiveTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var picking by rememberSaveable { mutableStateOf(false) }; var access by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { while (true) { access = c.packageName in NotificationManagerCompat.getEnabledListenerPackages(c); delay(1500) } }
    if (picking) { BackHandler { picking = false }; AppPicker({ it in Store.live }, Store::live) { picking = false }; return }
    Page("Live apps", "The short version of phone apps, on your wrist", back) {
        if (!Store.direct) Tile { Head("Straight to your watch"); Small("Live cards need Messages to watch."); Go("Turn on") { Store.direct(true) } }
        if (!access) Tile { Head("One permission needed"); Small("FS1 X reads the notification these apps keep up while they work."); Go("Open notification access") { c.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
        Tile {
            Toggle("Google Maps", "Start directions on your phone. The watch gets each turn, its distance, and the time left when Maps gives it.", WristLive.MAPS in Store.live) { Store.live(WristLive.MAPS) }
            val more = Store.live.count { it != WristLive.MAPS }; Quiet(if (more == 0) "Choose other apps" else "Other apps ($more)") { picking = true }
            Small("Works with apps that keep a notification up while something is going on, such as music, rides and deliveries. These also come through in quiet hours.")
        }
        if (WristLive.last.isNotEmpty()) Tile { Head("Last card"); Text(WristLive.last) }
        Tile {
            Head("Claude, ChatGPT and other AI")
            Toggle("Answers on my wrist", "Ask in Assistant on your phone. The answer is kept to about 25 words and also goes to your watch.", Store.wristAnswers) { Store.wristAnswers(it) }
            Small("Claude and GPT models need an OpenRouter key: choose OpenRouter in Settings, then a model. A Claude or ChatGPT subscription can’t be used here.")
            Small("From the Claude or ChatGPT app itself, select an answer and choose FS1 X, or share it to FS1 X, then Send to watch.")
        }
    }
}
