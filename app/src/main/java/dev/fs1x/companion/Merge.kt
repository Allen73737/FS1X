package dev.fs1x.companion

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.log2

/** A sliding number puzzle on a 4 by 4 board, held as 16 numbers. Equal neighbours join when pushed together. */
object Merge {
    const val LEFT = 0; const val RIGHT = 1; const val UP = 2; const val DOWN = 3
    /** Pushes a line to its start. Each tile joins at most once. Returns the line and the points made. */
    fun push(line: List<Int>): Pair<List<Int>, Int> {
        val full = line.filter { it > 0 }; val out = ArrayList<Int>(); var points = 0; var i = 0
        while (i < full.size) { if (i + 1 < full.size && full[i] == full[i + 1]) { out.add(full[i] * 2); points += full[i] * 2; i += 2 } else out.add(full[i++]) }
        while (out.size < line.size) out.add(0)
        return out to points
    }
    private fun cells(n: Int, way: Int) = (0..3).map { k -> when (way) { LEFT -> n * 4 + k; RIGHT -> n * 4 + 3 - k; UP -> k * 4 + n; else -> (3 - k) * 4 + n } }
    fun move(b: List<Int>, way: Int): Pair<List<Int>, Int> { val out = b.toMutableList(); var points = 0; for (n in 0..3) { val at = cells(n, way); val (l, p) = push(at.map { b[it] }); points += p; at.forEachIndexed { k, i -> out[i] = l[k] } }; return out to points }
    fun add(b: List<Int>): List<Int> { val free = b.indices.filter { b[it] == 0 }; if (free.isEmpty()) return b; val at = free.random(); return b.mapIndexed { i, v -> if (i == at) (if ((0..9).random() == 0) 4 else 2) else v } }
    fun start() = add(add(List(16) { 0 }))
    fun over(b: List<Int>) = (0..3).all { move(b, it).first == b }
}
@Composable fun MergeTool(back: @Composable () -> Unit) {
    var board by rememberSaveable { mutableStateOf(ArrayList(Store.board.ifEmpty { Merge.start() }).toList()) }; var score by rememberSaveable { mutableIntStateOf(Store.boardScore) }; val tick = rememberTick(); val over = Merge.over(board)
    fun save(b: List<Int>, s: Int) { board = ArrayList(b); score = s; Store.keepBoard(b, s) }
    fun go(way: Int): Boolean { val (b, p) = Merge.move(board, way); if (b == board) return false; tick(); save(Merge.add(b), score + p); return true }
    val latest by rememberUpdatedState(::go)
    // This screen doesn't scroll, so every swipe belongs to the board.
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 14.dp).aboveDock(), Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Merge", style = MaterialTheme.typography.headlineMedium); Small("Swipe to join equal numbers") }; back() }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(28.dp)) { Column { Small("Score"); Rolling("$score", MaterialTheme.typography.headlineMedium) }; Column { Small("Best"); Rolling("${maxOf(score, Store.best)}", MaterialTheme.typography.headlineMedium.copy(color = Cream)) } }
        Box(Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) { var sum = Offset.Zero; detectDragGestures(onDragStart = { sum = Offset.Zero }, onDragEnd = { if (sum.getDistance() > 24.dp.toPx()) latest(if (abs(sum.x) > abs(sum.y)) (if (sum.x > 0) Merge.RIGHT else Merge.LEFT) else if (sum.y > 0) Merge.DOWN else Merge.UP) }) { e, d -> e.consume(); sum += d } }, Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().aspectRatio(1f, matchHeightConstraintsFirst = false).clip(RoundedCornerShape(34.dp)).background(Panel).padding(10.dp).semantics(true) {
                contentDescription = "Board. " + board.chunked(4).joinToString(". ") { r -> r.joinToString(", ") { if (it == 0) "empty" else "$it" } }
                customActions = listOf("Left" to Merge.LEFT, "Right" to Merge.RIGHT, "Up" to Merge.UP, "Down" to Merge.DOWN).map { (n, w) -> CustomAccessibilityAction(n) { latest(w) } }
            }, Arrangement.spacedBy(8.dp)) {
                board.chunked(4).forEach { row -> Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) { row.forEach { v -> Piece(v, Modifier.weight(1f).fillMaxHeight()) } } }
            }
            if (over) Box(Modifier.widthIn(max = 460.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(34.dp)).background(Color.Black.copy(alpha = .72f)), Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) { Text("No moves left", style = MaterialTheme.typography.headlineMedium); Go("Play again") { save(Merge.start(), 0) } } }
        }
        if (!over) Quiet("Start again") { save(Merge.start(), 0) }
    }
}
@Composable private fun Piece(v: Int, modifier: Modifier) {
    val k = remember { Animatable(1f) }; var last by remember { mutableIntStateOf(v) }
    LaunchedEffect(v) { if (v > last) { k.snapTo(if (last == 0) .5f else 1.18f); last = v; k.animateTo(1f, spring(.5f, 420f)) } else last = v }
    val step = if (v == 0) 0f else (log2(v.toFloat()) / 11f).coerceIn(0f, 1f); val fill = if (v == 0) Field else if (step < .5f) lerp(Color(0xFF2F4146), Aqua, step * 2) else lerp(Cream, Coral, step * 2 - 1)
    Box(modifier.graphicsLayer { scaleX = k.value; scaleY = k.value }.clip(RoundedCornerShape(20.dp)).background(fill), Alignment.Center) { if (v > 0) Text("$v", fontSize = if (v < 100) 32.sp else if (v < 1000) 26.sp else 20.sp, fontWeight = FontWeight(500), color = if (step < .3f) Color.White else Deep, maxLines = 1) }
}
