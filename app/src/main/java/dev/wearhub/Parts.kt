package dev.wearhub

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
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

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Ink.Deck) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }

@Composable
fun Small(text: String, modifier: Modifier = Modifier, colour: Color = Ink.Mist) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = colour)

/** One of a few choices. The chosen one is filled. */
@Composable
fun Choice(label: String, chosen: Boolean, modifier: Modifier = Modifier, rest: Color = Color.Transparent, onClick: () -> Unit) {
    val fill by animateColorAsState(if (chosen) Ink.Signal else rest, tween(180), label = "fill")
    val ink by animateColorAsState(if (chosen) Ink.OnSignal else Ink.Paper, tween(180), label = "ink")
    Box(
        modifier.clip(CircleShape).background(fill).selectable(chosen, role = Role.Tab, onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1) }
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

/** A day's readings as a small line from midnight to midnight, ending in a dot at the latest one. */
@Composable
fun Spark(points: List<Sample>, colour: Color, modifier: Modifier = Modifier) = Canvas(modifier) {
    if (points.size < 2) return@Canvas
    val low = points.minOf { it.value }
    val high = points.maxOf { it.value }
    val inset = 3.dp.toPx()
    fun at(p: Sample) = Offset(
        inset + p.time.toLocalTime().toSecondOfDay() / 86_400f * (size.width - 2 * inset),
        inset + (size.height - 2 * inset) * (1f - (p.value - low).toFloat() / (high - low).coerceAtLeast(1)),
    )
    val line = Path()
    points.forEachIndexed { i, p -> at(p).let { if (i == 0) line.moveTo(it.x, it.y) else line.lineTo(it.x, it.y) } }
    drawPath(line, colour, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(Ink.Deck, 4.5.dp.toPx(), at(points.last()))
    drawCircle(colour, 3.dp.toPx(), at(points.last()))
}
