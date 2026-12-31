package dev.fs1x.companion

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.graphics.drawable.Icon
import android.os.SystemClock
import android.service.quicksettings.Tile as PanelTile
import android.service.quicksettings.TileService
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp

/** The optional lock on FS1 X. It asks for the phone's own screen lock, so there is no new password to forget. */
object Gate {
    var open by mutableStateOf(false)
    private var left = 0L
    fun possible(c: Context) = c.getSystemService(KeyguardManager::class.java).isDeviceSecure
    /** Half a minute away is forgiven, so a quick look at another app doesn't ask again. */
    fun stale(left: Long, now: Long) = left == 0L || now - left > 30_000
    fun away() { left = SystemClock.elapsedRealtime() }
    fun back(c: Context) { if (!Store.locked || !possible(c)) open = true else if (stale(left, SystemClock.elapsedRealtime())) open = false }
}
@Suppress("DEPRECATION") // the newer way needs a library; this one works on every version FS1 X supports
@Composable fun LockScreen() {
    val c = LocalContext.current; val keys = LocalFocusManager.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) Gate.open = true }
    fun unlock() { val i = c.getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent("Unlock FS1 X", null); if (i == null) Gate.open = true else try { ask.launch(i) } catch (e: Exception) { c.toast("Your phone couldn’t show its lock screen") } }
    LaunchedEffect(Unit) { keys.clearFocus(); unlock() }
    BackHandler { (c as? Activity)?.moveTaskToBack(true) }
    Box(Modifier.fillMaxSize().background(Night).clickable(remember { MutableInteractionSource() }, null) { }, Alignment.Center) {
        LivingLight("Ring", .5f, .5f, .6f, .7f)
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) { Text("FS1 X is locked", style = MaterialTheme.typography.headlineMedium); Go("Unlock") { unlock() } }
    }
}

/** Focus in the phone's quick settings: one tap starts 25 minutes, another stops it. */
class FocusTile : TileService() {
    private fun show() { val t = qsTile ?: return; val on = Store.focusEnds > System.currentTimeMillis(); t.state = if (on) PanelTile.STATE_ACTIVE else PanelTile.STATE_INACTIVE; t.label = if (on) "Focus until ${clock(Store.focusEnds)}" else "Focus"; t.icon = Icon.createWithResource(this, R.drawable.ic_note); t.updateTile() }
    override fun onStartListening() = show()
    override fun onClick() { if (Store.focusEnds > System.currentTimeMillis()) Focus.stop(this) else Focus.start(this, 25, false); show() }
}
