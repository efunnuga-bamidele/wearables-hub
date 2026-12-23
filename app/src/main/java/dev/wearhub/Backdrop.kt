package dev.wearhub

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

/** One heartbeat as it looks on a monitor: across, then up or down, in dp. */
private val BEAT = listOf(0 to 0, 44 to 0, 52 to -7, 60 to 0, 72 to 0, 79 to 18, 88 to -44, 97 to 13, 105 to 0, 122 to 0, 134 to -11, 148 to 0, 170 to 0)

/**
 * The picture behind every page: a heart, a heartbeat trace and people exercising, all faint enough that
 * nothing in front of them is harder to read. Decoration only, so screen readers skip it.
 */
@Composable
fun Backdrop(modifier: Modifier = Modifier) = Box(modifier.fillMaxSize().clearAndSetSemantics { }) {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.radialGradient(listOf(Tone.Heart.copy(alpha = 0.16f), Color.Transparent), Offset(size.width * 0.85f, 90.dp.toPx()), size.width * 0.75f))
        drawRect(Brush.radialGradient(listOf(Tone.Steps.copy(alpha = 0.09f), Color.Transparent), Offset(size.width * 0.1f, size.height * 0.92f), size.width * 0.8f))
        fun trace(y: Float, colour: Color) {
            val line = Path().apply { moveTo(0f, y) }
            var x = 0f
            while (x < size.width) {
                BEAT.forEach { (dx, dy) -> line.lineTo(x + dx.dp.toPx(), y + dy.dp.toPx()) }
                x += BEAT.last().first.dp.toPx()
            }
            drawPath(line, colour, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        trace(96.dp.toPx(), Tone.Heart.copy(alpha = 0.20f))
        trace(size.height - 190.dp.toPx(), Tone.Steps.copy(alpha = 0.10f))
    }
    Icon(painterResource(R.drawable.ic_heart_organ), null, Modifier.align(Alignment.TopEnd).offset(x = 28.dp, y = 6.dp).size(190.dp), Tone.Heart.copy(alpha = 0.13f))
    Icon(painterResource(R.drawable.ic_running), null, Modifier.align(Alignment.BottomStart).offset(x = (-18).dp, y = (-90).dp).size(230.dp), Tone.Steps.copy(alpha = 0.08f))
    Icon(painterResource(R.drawable.ic_weights), null, Modifier.align(Alignment.BottomEnd).offset(x = 20.dp, y = (-250).dp).size(150.dp), Tone.Sleep.copy(alpha = 0.07f))
}
