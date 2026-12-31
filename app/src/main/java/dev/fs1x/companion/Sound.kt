package dev.fs1x.companion

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.*
import android.os.Build
import android.os.IBinder
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import kotlin.math.*
import kotlin.random.Random

/** Calm sounds made from numbers, so no recordings are bundled and nothing is downloaded. */
object Noise {
    const val RATE = 22050; const val SECONDS = 12
    val KINDS = listOf("Rain", "Waves", "Wind", "Deep")
    /** One stretch of sound whose end runs into its start, ready to be repeated. */
    fun make(kind: String, seed: Int = 7): ShortArray {
        val n = RATE * SECONDS; val fade = RATE; val r = Random(seed); val raw = FloatArray(n + fade); var low = 0f; var mid = 0f; var drop = 0f; var pitch = 0f
        for (i in raw.indices) {
            val white = r.nextFloat() * 2 - 1; val turn = 2 * PI * (i % n) / n
            raw[i] = when (kind) {
                "Rain" -> { low += .35f * (white - low); if (r.nextInt(900) == 0) { drop = .25f + .5f * r.nextFloat(); pitch = .12f + .25f * r.nextFloat() }; drop *= .985f; (white - low) * .4f + low * .5f + drop * sin(i * pitch) * .5f }
                // Two waves roll in during one stretch.
                "Waves" -> { low += .06f * (white - low); mid += .4f * (white - mid); val swell = (.5 - .5 * cos(2 * turn)).pow(2).toFloat(); low * (1.2f + 2.4f * swell) + mid * .35f * swell }
                "Wind" -> { val open = (.02 + .018 * sin(turn) + .01 * sin(3 * turn + 1)).toFloat(); low += open * (white - low); mid += .3f * (low - mid); mid * (3f + 1.4f * sin(2 * turn + .6).toFloat()) }
                else -> { low = low * .995f + white * .03f; low }
            }
        }
        // The extra second at the end is blended over the beginning, which hides the join.
        val out = FloatArray(n) { i -> if (i >= fade) raw[i] else { val k = i / fade.toFloat(); raw[i] * sqrt(k) + raw[n + i] * sqrt(1 - k) } }
        val top = out.maxOf { abs(it) }.coerceAtLeast(1e-6f)
        return ShortArray(n) { (out[it] / top * .7f * Short.MAX_VALUE).toInt().toShort() }
    }
}

object Sounds {
    /** What is playing, or empty. */
    var now by mutableStateOf("")
    /** When the sleep timer stops it, or 0. */
    var ends by mutableLongStateOf(0L)
    fun play(c: Context, kind: String, minutes: Int) { try { c.startForegroundService(Intent(c, SoundService::class.java).putExtra("kind", kind).putExtra("minutes", minutes)) } catch (e: Exception) { c.toast("Android didn’t let the sound start. Try again.") } }
    fun stop(c: Context) { c.stopService(Intent(c, SoundService::class.java)) }
}

/** Keeps the sound going while the screen is off. Android shows a small notification for as long as it plays. */
class SoundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main); private var track: AudioTrack? = null; private var job: Job? = null
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val look = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val focus by lazy { AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(look).setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stopSelf() }.build() }
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == STOP) { stopSelf(); return START_NOT_STICKY }
        val kind = i?.getStringExtra("kind") ?: run { stopSelf(); return START_NOT_STICKY }; val minutes = i.getIntExtra("minutes", 0)
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Sounds playing", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 5, Intent(this, MainActivity::class.java).putExtra("open", "Sounds"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT); val stop = PendingIntent.getService(this, 6, Intent(this, SoundService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_note).setContentTitle("Playing $kind").setContentIntent(open).setOngoing(true).addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(NOTE, n)
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { toast("Another app is using the sound right now"); stopSelf(); return START_NOT_STICKY }
        val end = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L; Sounds.now = kind; Sounds.ends = end; job?.cancel()
        job = scope.launch {
            try {
                val data = withContext(Dispatchers.Default) { Noise.make(kind) }; free()
                val t = AudioTrack.Builder().setAudioAttributes(look).setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(Noise.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setBufferSizeInBytes(data.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
                track = t; t.write(data, 0, data.size); t.setLoopPoints(0, data.size, -1); t.setVolume(0f); t.play()
                for (k in 1..20) { t.setVolume(k / 20f); delay(60) }
                if (end > 0) { delay((end - System.currentTimeMillis() - FADE).coerceAtLeast(0)); for (k in 60 downTo 0) { t.setVolume(k / 60f); delay(FADE / 60) }; stopSelf() }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { toast("This phone couldn’t play the sound"); stopSelf() }
        }
        return START_NOT_STICKY
    }
    private fun free() { track?.let { try { it.stop() } catch (e: IllegalStateException) { }; it.release() }; track = null }
    override fun onDestroy() { scope.cancel(); free(); audio.abandonAudioFocusRequest(focus); Sounds.now = ""; Sounds.ends = 0; super.onDestroy() }
    private companion object { const val CHANNEL = "sounds"; const val STOP = "stop"; const val NOTE = 5; const val FADE = 12_000L }
}

@Composable fun SoundsTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; var minutes by rememberSaveable { mutableIntStateOf(30) }; val on = Sounds.now; var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Sounds.ends) { while (Sounds.ends > 0) { now = System.currentTimeMillis(); delay(1000) } }
    Page("Sounds", "For sleep, study or a quiet minute", back) {
        Box(Modifier.fillMaxWidth().height(280.dp), Alignment.Center) {
            LivingLight(when (on) { "Rain" -> "Column"; "Waves" -> "Ribbon"; "Wind" -> "Veil"; else -> "Bloom" }, if (on.isEmpty()) .35f else 1f, .5f, if (on.isEmpty()) .3f else 1.5f, .7f)
            Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(on.ifEmpty { "Quiet" }, fontSize = 48.sp, fontWeight = FontWeight(300)); if (Sounds.ends > 0) { val left = ((Sounds.ends - now) / 1000).coerceAtLeast(0); Text("%d:%02d left".format(left / 60, left % 60), color = Soft) } }
        }
        Wrap { Noise.KINDS.forEach { k -> Choice(k, on == k) { if (on == k) Sounds.stop(c) else Sounds.play(c, k, minutes) } } }
        if (on.isNotEmpty()) Go("Stop") { Sounds.stop(c) }
        Tile { Head("Stop by itself"); Wrap { listOf(15, 30, 60, 0).forEach { m -> Choice(if (m == 0) "Never" else "$m min", minutes == m) { minutes = m; if (on.isNotEmpty()) Sounds.play(c, on, m) } } }; Small("It fades out at the end. It keeps playing when you leave FS1 X or turn the screen off.") }
    }
}
