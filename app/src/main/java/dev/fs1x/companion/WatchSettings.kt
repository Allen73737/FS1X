package dev.fs1x.companion

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

/** The watch's own settings as it gave them at one moment: the question's number, and the answer as hex. */
data class WatchPoint(val at: Long, val replies: Map<Int, String>)

@Composable fun WatchSettingsTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var full by rememberSaveable { mutableStateOf(DateFormat.is24HourFormat(c)) }; val free = WatchLink.state == Link.Ready && !WatchLink.busy
    Page("Watch settings", "Set the clock, and keep a copy of the settings", back) {
        if (WatchLink.state != Link.Ready) Small("Connect to your watch on Home first.", Cream)
        if (WatchLink.settingsNote.isNotEmpty()) Tile { Text(WatchLink.settingsNote) }
        Tile {
            Head("Clock"); Small("Gives the watch this phone’s time and time zone.")
            Wrap { Choice("24-hour", full) { full = true }; Choice("12-hour", !full) { full = false } }
            Go("Set the watch’s clock", free) { WatchLink.setClock(full) }
        }
        Tile {
            Head("Restore point"); Small("Reads the watch’s settings and saves them on this phone. It changes nothing on the watch. FS1 X can’t put them back yet.")
            Go("Read and save", free) { WatchLink.readSettings() }
            Store.points.lastOrNull()?.let { p ->
                Small("Newest copy: ${dayClock(p.at)}" + if (Store.points.size > 1) ". The first one, from ${dayClock(Store.points.first().at)}, is always kept." else "", Cream)
                WatchProtocol.SETTINGS.forEach { (n, name) -> Row { Text(name, Modifier.weight(1f)); Small(p.replies[n]?.let { "Saved, ${it.length / 2} bytes" } ?: "No answer") } }
            }
        }
    }
}
