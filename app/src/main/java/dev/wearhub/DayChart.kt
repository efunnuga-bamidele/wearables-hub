package dev.wearhub

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val HM = DateTimeFormatter.ofPattern("HH:mm")
private val DAY = DateTimeFormatter.ofPattern("d MMM")

/** One day of one band measure. Touch the line to read a point. */
@Composable
fun DayChart(readings: Map<Measure, List<Sample>>) {
    val available = Measure.entries.filter { m -> readings[m].orEmpty().count { !it.live } >= 2 }
    if (available.isEmpty()) return
    var chosen by remember { mutableStateOf(Measure.HEART) }
    val measure = if (chosen in available) chosen else available.first()
    val all = readings[measure].orEmpty().filter { !it.live }
    val days = all.map { it.time.toLocalDate() }.distinct().sorted().takeLast(4)
    var chosenDay by remember { mutableStateOf<LocalDate?>(null) }
    val day = chosenDay?.takeIf { it in days } ?: days.last()
    val points = all.filter { it.time.toLocalDate() == day }
    var picked by remember(measure, day) { mutableStateOf<Sample?>(null) }

    val low = points.minOf { it.value }
    val high = points.maxOf { it.value }
    // Leaves room above and below, so small changes aren't exaggerated
    val pad = maxOf(3, (high - low) / 5)
    val bottom = (low - pad).coerceAtLeast(0)
    val top = if (measure == Measure.OXYGEN) minOf(100, high + pad) else high + pad

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                available.forEach { m -> FilterChip(m == measure, { chosen = m }, { Text(m.label) }) }
            }
            if (days.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    days.forEach { d -> FilterChip(d == day, { chosenDay = d }, { Text(d.format(DAY)) }) }
                }
            }
            val mean = points.map { it.value }.average().toInt()
            Text(
                picked?.let { "${it.time.format(HM)}   ${it.value} ${measure.unit}" }
                    ?: "${day.format(DAY)}: lowest $low, average $mean, highest $high ${measure.unit}",
                style = MaterialTheme.typography.titleMedium,
            )
            val line = MaterialTheme.colorScheme.primary
            val grid = MaterialTheme.colorScheme.outlineVariant
            val surface = MaterialTheme.colorScheme.surfaceContainerHighest
            val start = day.atStartOfDay()
            fun nearest(x: Float, width: Float) = points.minByOrNull { abs(position(it, width) - x) }
            Canvas(
                Modifier.fillMaxWidth().height(160.dp)
                    .semantics { contentDescription = "${measure.label} on ${day.format(DAY)}: lowest $low, average $mean, highest $high" }
                    .pointerInput(points) { detectTapGestures { picked = nearest(it.x, size.width.toFloat()) } }
                    .pointerInput(points) {
                        detectDragGesturesAfterLongPress(onDragStart = { picked = nearest(it.x, size.width.toFloat()) }) { change, _ ->
                            picked = nearest(change.position.x, size.width.toFloat())
                        }
                    },
            ) {
                fun y(v: Int) = size.height * (1f - (v - bottom).toFloat() / (top - bottom).coerceAtLeast(1))
                for (i in 0..2) {
                    val gy = size.height * i / 2
                    drawLine(grid, Offset(0f, gy), Offset(size.width, gy), 1.dp.toPx())
                }
                val path = Path()
                points.forEachIndexed { i, p ->
                    val x = position(p, size.width)
                    // A gap of over 30 minutes means no readings, so the line stops instead of guessing
                    val gap = i == 0 || Duration.between(points[i - 1].time, p.time).toMinutes() > 30
                    if (gap) {
                        path.moveTo(x, y(p.value))
                        path.lineTo(x + 0.01f, y(p.value))
                    } else {
                        path.lineTo(x, y(p.value))
                    }
                }
                drawPath(path, line, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                picked?.let { p ->
                    val at = Offset(position(p, size.width), y(p.value))
                    drawLine(grid, Offset(at.x, 0f), Offset(at.x, size.height), 1.dp.toPx())
                    drawCircle(surface, 7.dp.toPx(), at)
                    drawCircle(line, 5.dp.toPx(), at)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(0L, 6L, 12L, 18L).forEach { Axis(start.plusHours(it).format(HM)) }
                Axis("24:00")
            }
            Axis("Scale $bottom to $top ${measure.unit}. Touch the chart to read a point.")
            if (!measure.checked) Axis("Not confirmed yet: please compare with FitPro.")
        }
    }
}

/** Across the chart: midnight on the left, the next midnight on the right. */
private fun position(p: Sample, width: Float) = p.time.toLocalTime().toSecondOfDay() / 86_400f * width

@Composable
private fun Axis(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
