package dev.fs1x.companion

import android.app.Notification
import androidx.compose.runtime.Composable

/** Decides what may reach the wrist. Messages that hold codes or passwords are stopped before they get here. */
object WristRules {
    fun words(s: String) = s.split(',', '\n').map { it.trim().take(40) }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
    /** Whole words only, so "exam" is not found in "example". */
    fun has(text: String, words: List<String>) = words.any { Regex("(?<![\\p{L}\\p{N}])${Regex.escape(it)}(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).containsMatchIn(text) }
    /** Words in [always] win over quiet hours and over [never]. */
    fun passes(text: String, quiet: Boolean, always: List<String>, never: List<String>) = has(text, always) || (!quiet && !has(text, never))
    /** True while a call is coming in. [type] is Android's own: 1 coming in, 2 being spoken, 3 being screened. Older phones leave it at 0. */
    fun ringing(category: String?, type: Int, fillsScreen: Boolean) = category == Notification.CATEGORY_CALL && (type == 1 || (type == 0 && fillsScreen))
}

@Composable fun WristRulesTile() = Tile {
    Head("Wrist rules")
    Toggle("Calls on my wrist", "Shows who is calling, from your phone app and from call apps. You can’t answer on the watch this way.", Store.calls) { Store.calls(it) }
    Input(Store.alwaysWords, "Always let through") { Store.always(it) }
    Small("Names or words, with commas between them. These also come through in quiet hours.")
    Input(Store.neverWords, "Never send") { Store.never(it) }
    Small("For example: sale, offer, cashback. Messages with these words stay on your phone.")
}
