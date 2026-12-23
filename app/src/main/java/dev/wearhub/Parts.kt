package dev.wearhub

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import java.util.Locale

private val PanelFill = Brush.verticalGradient(listOf(Color(0xFF243257), Color(0xFF1A2542)))
private val PanelEdge = Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x0DFFFFFF)))

/** The surface everything sits on: lit from above, with a fine edge. */
fun Modifier.panel(shape: Shape): Modifier = clip(shape).background(PanelFill).border(1.dp, PanelEdge, shape)

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(
        modifier.fillMaxWidth().panel(MaterialTheme.shapes.medium).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )

@Composable
fun Glyph(icon: Int, tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) =
    Icon(painterResource(icon), null, modifier.size(size), tint)

/** An icon on a soft disc of its own colour. */
@Composable
fun Badge(icon: Int, tone: Color, modifier: Modifier = Modifier, size: Dp = 36.dp) =
    Box(modifier.size(size).clip(CircleShape).background(tone.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Glyph(icon, tone, size = size * 0.55f)
    }

/** A ring that fills towards a goal, with room for a number in the middle. */
@Composable
fun GoalRing(progress: Float, tone: Color, modifier: Modifier = Modifier, thick: Dp = 10.dp, content: @Composable () -> Unit) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(900), label = "goal")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = thick.toPx()
            val box = Size(size.minDimension - w, size.minDimension - w)
            val corner = Offset((size.width - box.width) / 2, (size.height - box.height) / 2)
            drawArc(tone.copy(alpha = 0.18f), 0f, 360f, false, corner, box, style = Stroke(w))
            if (shown > 0f) drawArc(tone, -90f, 360f * shown, false, corner, box, style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

/** Where the latest reading sits between the day's lowest and highest. */
@Composable
fun RangeBar(low: Int, high: Int, latest: Int, tone: Color, modifier: Modifier = Modifier) =
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$low", style = MaterialTheme.typography.labelSmall, color = Ink.Mist)
        Canvas(Modifier.weight(1f).height(12.dp)) {
            val y = size.height / 2
            val inset = 5.dp.toPx()
            drawLine(tone.copy(alpha = 0.3f), Offset(inset, y), Offset(size.width - inset, y), 4.dp.toPx(), StrokeCap.Round)
            val at = inset + (size.width - 2 * inset) * ((latest - low).toFloat() / (high - low).coerceAtLeast(1)).coerceIn(0f, 1f)
            drawCircle(Color(0xFF1A2542), 6.dp.toPx(), Offset(at, y))
            drawCircle(tone, 4.5.dp.toPx(), Offset(at, y))
        }
        Text("$high", style = MaterialTheme.typography.labelSmall, color = Ink.Mist)
    }

@Composable
fun Small(text: String, modifier: Modifier = Modifier, colour: Color = Ink.Mist) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = colour)

/** One of a few choices. The chosen one is filled. */
@Composable
fun Choice(label: String, chosen: Boolean, modifier: Modifier = Modifier, rest: Color = Color.Transparent, icon: Int? = null, onClick: () -> Unit) {
    val fill by animateColorAsState(if (chosen) Ink.Signal else rest, tween(180), label = "fill")
    val ink by animateColorAsState(if (chosen) Ink.OnSignal else Ink.Paper, tween(180), label = "ink")
    Box(
        modifier.clip(CircleShape).background(fill).selectable(chosen, role = Role.Tab, onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (icon != null) Glyph(icon, ink, size = 16.dp)
            Text(label, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1)
        }
    }
}

/** A short set of choices in one bar, such as day, week and month. */
@Composable
fun <T> Segmented(options: List<T>, chosen: T, label: (T) -> String, onPick: (T) -> Unit) =
    Row(Modifier.clip(CircleShape).background(Ink.Deck).padding(4.dp).selectableGroup()) {
        options.forEach { o -> Choice(label(o), o == chosen) { onPick(o) } }
    }

fun grouped(value: Int): String = String.format(Locale.getDefault(), "%,d", value)

/** A number that counts to its new value instead of jumping. */
@Composable
fun Count(value: Int?, style: TextStyle, modifier: Modifier = Modifier, format: (Int) -> String = ::grouped) {
    if (value == null) {
        Text("–", modifier, style = style, color = Ink.Mist)
    } else {
        val shown by animateIntAsState(value, tween(500), label = "count")
        Text(format(shown), modifier, style = style, color = Ink.Paper, maxLines = 1)
    }
}

@Composable
fun Legend(items: List<Pair<String, Color>>, modifier: Modifier = Modifier) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items.forEach { (label, colour) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Canvas(Modifier.size(10.dp)) { drawCircle(colour) }
                Small(label)
            }
        }
    }

/** A day's readings as a small line from midnight to midnight, shaded beneath, ending in a dot at the latest one. */
@Composable
fun Spark(points: List<Sample>, colour: Color, modifier: Modifier = Modifier) = Canvas(modifier) {
    if (points.size < 2) return@Canvas
    val low = points.minOf { it.value }
    val high = points.maxOf { it.value }
    val inset = 4.dp.toPx()
    fun at(p: Sample) = Offset(
        inset + p.time.toLocalTime().toSecondOfDay() / 86_400f * (size.width - 2 * inset),
        inset + (size.height - 2 * inset) * (1f - (p.value - low).toFloat() / (high - low).coerceAtLeast(1)),
    )
    val line = Path()
    points.forEachIndexed { i, p -> at(p).let { if (i == 0) line.moveTo(it.x, it.y) else line.lineTo(it.x, it.y) } }
    val under = Path().apply {
        addPath(line)
        lineTo(at(points.last()).x, size.height)
        lineTo(at(points.first()).x, size.height)
        close()
    }
    drawPath(under, Brush.verticalGradient(listOf(colour.copy(alpha = 0.28f), Color.Transparent)))
    drawPath(line, colour, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(Color(0xFF1A2542), 5.dp.toPx(), at(points.last()))
    drawCircle(colour, 3.5.dp.toPx(), at(points.last()))
}
