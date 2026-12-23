package dev.wearhub

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val HM = DateTimeFormatter.ofPattern("HH:mm")
private val DAY = DateTimeFormatter.ofPattern("d MMM")
private val BandColour = Ink.Band
private val RingColour = Ink.Ring

/** What one chart needs. Exactly one of the lists is filled, apart from the ring's readings in a day. */
private class ChartData(
    val topic: Topic, val span: Span, val first: LocalDate, val last: LocalDate,
    val points: List<Sample> = emptyList(), val ringPoints: List<Sample> = emptyList(),
    val ranges: List<DayRange> = emptyList(), val totals: List<DayTotal> = emptyList(),
) {
    val isEmpty get() = points.isEmpty() && ringPoints.isEmpty() && ranges.isEmpty() && totals.isEmpty()
}

private fun load(store: HistoryStore, topic: Topic, span: Span, last: LocalDate): ChartData {
    val first = span.firstDay(last)
    return when (topic) {
        Topic.Steps -> ChartData(topic, span, first, last, totals = store.steps(first, last))
        Topic.Sleep -> ChartData(topic, span, first, last, totals = store.sleep(first, last))
        is Topic.Of -> if (span == Span.DAY) {
            ChartData(topic, span, first, last, points = store.samples(Source.BAND, topic.measure, last),
                ringPoints = store.samples(Source.RING, topic.measure, last))
        } else {
            ChartData(topic, span, first, last, ranges = Source.entries.firstNotNullOfOrNull { s -> store.ranges(s, topic.measure, first, last).takeIf { it.isNotEmpty() } }.orEmpty())
        }
    }
}

@Composable
fun HistoryCard(hub: Hub, today: LocalDate = LocalDate.now()) {
    var topic by remember { mutableStateOf(Topic.all.first()) }
    var span by remember { mutableStateOf(Span.DAY) }
    var last by remember { mutableStateOf(today) }
    var data by remember { mutableStateOf<ChartData?>(null) }
    var asking by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) hub.exportHistory(uri)
    }
    LaunchedEffect(topic, span, last, hub.historyVersion) {
        data = withContext(Dispatchers.IO) { load(hub.history, topic, span, last) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Segmented(Span.entries, span, { it.label }) { span = it }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Topic.all.forEach { t -> Choice(t.label, t == topic, rest = Ink.Deck, icon = t.icon) { topic = t } }
        }
        Panel {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ last = last.minusDays(span.days.toLong()) }) { Icon(painterResource(R.drawable.ic_chevron_left), "Earlier", tint = Ink.Signal) }
                Text(
                    if (span == Span.DAY) last.format(DAY) else "${span.firstDay(last).format(DAY)} to ${last.format(DAY)}",
                    Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                )
                IconButton({ last = minOf(today, last.plusDays(span.days.toLong())) }, enabled = last < today) {
                    Icon(painterResource(R.drawable.ic_chevron_right), "Later", tint = if (last < today) Ink.Signal else Ink.Rail)
                }
            }
            // The old chart fades into the new one, then the new one draws itself in
            Crossfade(data, animationSpec = tween(200), label = "chart") { d ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (d != null) { if (d.isEmpty) Small("Nothing saved for this period.") else Chart(d) }
                }
            }
            (topic as? Topic.Of)?.measure?.takeIf { !it.checked }?.let { Small("Not confirmed yet: please compare with FitPro.") }
        }
        Panel {
            Text("Your saved readings", style = MaterialTheme.typography.titleMedium)
            Small("${grouped(hub.historyCount)} readings are saved privately on this phone. Uninstalling the app deletes them, so export first.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ export.launch("wearables-$today.csv") }, enabled = hub.historyCount > 0) {
                    Glyph(R.drawable.ic_download, if (hub.historyCount > 0) Ink.Signal else Ink.Mist, Modifier.padding(end = 8.dp), 18.dp)
                    Text("Export CSV")
                }
                TextButton({ asking = true }, enabled = hub.historyCount > 0) { Text("Delete history") }
            }
            hub.historyMessage?.let { Small(it) }
        }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Delete all saved readings?") },
            text = { Text("This removes ${hub.historyCount} readings from this phone and can't be undone.") },
            confirmButton = { TextButton({ asking = false; hub.deleteHistory() }) { Text("Delete") } },
            dismissButton = { TextButton({ asking = false }) { Text("Keep") } },
        )
    }
}

@Composable
private fun Chart(d: ChartData) = when {
    d.totals.isNotEmpty() && d.span == Span.DAY -> DayTotals(d)
    d.totals.isNotEmpty() -> TotalsChart(d)
    d.ranges.isNotEmpty() -> RangesChart(d)
    else -> DayLine(d)
}

/** One day's total is a number, not a chart. */
@Composable
private fun DayTotals(d: ChartData) = Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
    d.totals.forEach { t ->
        Column {
            Small(t.source.label)
            Text(if (d.topic == Topic.Sleep) hoursMinutes(t.value) else "${t.value}", style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun DayLine(d: ChartData) {
    val measure = (d.topic as Topic.Of).measure
    var picked by remember(d) { mutableStateOf<Sample?>(null) }
    val everything = d.points + d.ringPoints
    val low = everything.minOf { it.value }
    val high = everything.maxOf { it.value }
    // Leaves room above and below, so small changes aren't exaggerated
    val pad = maxOf(3, (high - low) / 5)
    val bottom = (low - pad).coerceAtLeast(0)
    val top = if (measure == Measure.OXYGEN) minOf(100, high + pad) else high + pad
    val average = Math.round(everything.map { it.value }.average())
    val summary = "Lowest $low, average $average, highest $high ${measure.unit}".trim()
    fun x(p: Sample, width: Float) = p.time.toLocalTime().toSecondOfDay() / 86_400f * width

    Reading(picked?.let { p -> "${p.time.format(HM)}   ${p.value} ${measure.unit}" + if (p in d.ringPoints) " (ring)" else "" } ?: summary)
    Plot(top, bottom, "${measure.label} on ${d.last.format(DAY)}. $summary", { at, width ->
        picked = everything.minByOrNull { abs(x(it, width) - at) }
    }) { reveal ->
        fun y(v: Int) = size.height * (1f - (v - bottom).toFloat() / (top - bottom).coerceAtLeast(1))
        val path = Path()
        d.points.forEachIndexed { i, p ->
            val px = x(p, size.width)
            // A gap of over 30 minutes means no readings, so the line stops instead of guessing
            if (i == 0 || Duration.between(d.points[i - 1].time, p.time).toMinutes() > 30) {
                path.moveTo(px, y(p.value))
                path.lineTo(px + 0.01f, y(p.value))
            } else {
                path.lineTo(px, y(p.value))
            }
        }
        clipRect(right = size.width * reveal) {
            drawPath(path, BandColour, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (d.ringPoints.size < 8) {
                d.ringPoints.forEach { dot(RingColour, Offset(x(it, size.width), y(it.value)), it) }
            } else {
                val ring = Path()
                d.ringPoints.forEachIndexed { i, p ->
                    if (i == 0 || Duration.between(d.ringPoints[i - 1].time, p.time).toMinutes() > 30) ring.moveTo(x(p, size.width), y(p.value))
                    else ring.lineTo(x(p, size.width), y(p.value))
                }
                drawPath(ring, RingColour, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        picked?.let { dot(if (it in d.ringPoints) RingColour else BandColour, Offset(x(it, size.width), y(it.value)), it, big = true) }
    }
    AxisRow(listOf("00:00", "06:00", "12:00", "18:00", "24:00"))
    if (d.ringPoints.isNotEmpty() && d.points.isNotEmpty()) Legend(listOf("Band" to BandColour, "Ring" to RingColour))
    else if (d.ringPoints.isNotEmpty()) Legend(listOf("Ring" to RingColour))
}

@Suppress("UNUSED_PARAMETER")
private fun DrawScope.dot(colour: Color, at: Offset, p: Sample, big: Boolean = false) {
    drawCircle(Ink.Deck, (if (big) 8 else 6).dp.toPx(), at)
    drawCircle(colour, (if (big) 6 else 4).dp.toPx(), at)
}

@Composable
private fun RangesChart(d: ChartData) {
    val measure = (d.topic as Topic.Of).measure
    var picked by remember(d) { mutableStateOf<DayRange?>(null) }
    val low = d.ranges.minOf { it.low }
    val high = d.ranges.maxOf { it.high }
    val pad = maxOf(3, (high - low) / 5)
    val bottom = (low - pad).coerceAtLeast(0)
    val top = if (measure == Measure.OXYGEN) minOf(100, high + pad) else high + pad
    val summary = "Daily average ${d.ranges.minOf { it.average }} to ${d.ranges.maxOf { it.average }} ${measure.unit}".trim()
    Reading(picked?.let { "${it.day.format(DAY)}   average ${it.average}, ${it.low} to ${it.high} ${measure.unit}" } ?: summary)
    Plot(top, bottom, "${measure.label} by day. $summary", { at, width -> picked = d.ranges.minByOrNull { abs(centre(it.day, d, width) - at) } }) { reveal ->
        val colour = Ink.of(d.ranges.first().source)
        fun y(v: Int) = size.height * (1f - (v - bottom).toFloat() / (top - bottom).coerceAtLeast(1))
        val w = barWidth(d, size.width, 1)
        d.ranges.forEach { r ->
            val cx = centre(r.day, d, size.width)
            val faint = picked != null && picked != r
            // Each bar opens out from its average
            val from = y(r.average) + (y(r.high) - y(r.average)) * reveal
            val to = y(r.average) + (y(r.low) - y(r.average)) * reveal
            drawRoundRect(colour.copy(alpha = if (faint) 0.25f else 0.45f), Offset(cx - w / 2, from),
                Size(w, (to - from).coerceAtLeast(2.dp.toPx())), CornerRadius(w / 2))
            drawCircle(colour, w / 2, Offset(cx, y(r.average)))
        }
    }
    AxisRow(listOf(d.first.format(DAY), d.last.format(DAY)))
    Small("Bar: lowest to highest. Dot: average. ${d.ranges.first().source.label} only.")
}

@Composable
private fun TotalsChart(d: ChartData) {
    val sleep = d.topic == Topic.Sleep
    val sources = Source.entries.filter { s -> d.totals.any { it.source == s } }
    var picked by remember(d) { mutableStateOf<LocalDate?>(null) }
    fun text(v: Int) = if (sleep) hoursMinutes(v) else "$v"
    val highest = d.totals.maxOf { it.value }
    val top = if (sleep) ((highest + 59) / 60 + 1) * 60 else niceTop(highest)
    val summary = sources.joinToString("   ") { s ->
        val v = d.totals.filter { it.source == s }.map { it.value }
        "${if (sources.size > 1) s.label + " a" else "A"}verage ${text(Math.round(v.average()).toInt())}"
    }
    Reading(picked?.let { day ->
        "${day.format(DAY)}   " + d.totals.filter { it.day == day }
            .joinToString("   ") { (if (sources.size > 1) it.source.label + " " else "") + text(it.value) }
    } ?: summary)
    Plot(top, 0, "${d.topic.label} by day. $summary", { at, width ->
        picked = d.totals.map { it.day }.minByOrNull { abs(centre(it, d, width) - at) }
    }, { if (sleep) "${it / 60}h" else "$it" }) { reveal ->
        val w = barWidth(d, size.width, sources.size)
        val gap = 2.dp.toPx()
        d.totals.forEach { t ->
            val slot = sources.indexOf(t.source) - (sources.size - 1) / 2f
            val left = centre(t.day, d, size.width) + slot * (w + gap) - w / 2
            val h = size.height * t.value / top * reveal
            val colour = if (t.source == Source.BAND) BandColour else RingColour
            val r = minOf(4.dp.toPx(), w / 2, h)
            val bar = Path().apply { // rounded at the top, square on the baseline
                moveTo(left, size.height)
                lineTo(left, size.height - h + r)
                quadraticTo(left, size.height - h, left + r, size.height - h)
                lineTo(left + w - r, size.height - h)
                quadraticTo(left + w, size.height - h, left + w, size.height - h + r)
                lineTo(left + w, size.height)
                close()
            }
            drawPath(bar, colour.copy(alpha = if (picked == null || picked == t.day) 1f else 0.4f))
        }
    }
    AxisRow(listOf(d.first.format(DAY), d.last.format(DAY)))
    if (sources.size > 1) Legend(sources.map { it.label to if (it == Source.BAND) BandColour else RingColour })
}

private fun centre(day: LocalDate, d: ChartData, width: Float) =
    (day.toEpochDay() - d.first.toEpochDay() + 0.5f) / d.span.days * width

private fun DrawScope.barWidth(d: ChartData, width: Float, series: Int) =
    minOf(20.dp.toPx(), (width / d.span.days * 0.7f - (series - 1) * 2.dp.toPx()) / series)

/** The frame every chart shares: three grid lines, their values on the left, and touch. */
@Composable
private fun Plot(
    top: Int, bottom: Int, description: String, onTouch: (Float, Float) -> Unit,
    format: (Int) -> String = { "$it" }, draw: DrawScope.(Float) -> Unit,
) {
    val grid = Ink.Rail
    val reveal = remember(description) { Animatable(0f) }
    LaunchedEffect(description) { reveal.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.height(160.dp), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
            Small(format(top))
            Small(format((top + bottom) / 2))
            Small(format(bottom))
        }
        Canvas(
            Modifier.weight(1f).height(160.dp).padding(vertical = 8.dp).semantics { contentDescription = description }
                .pointerInput(description, top) { detectTapGestures { onTouch(it.x, size.width.toFloat()) } },
        ) {
            for (i in 0..2) drawLine(grid, Offset(0f, size.height * i / 2), Offset(size.width, size.height * i / 2), 1.dp.toPx())
            draw(reveal.value)
        }
    }
}

@Composable
private fun AxisRow(labels: List<String>) =
    Row(Modifier.fillMaxWidth().padding(start = 32.dp), horizontalArrangement = Arrangement.SpaceBetween) { labels.forEach { Small(it) } }

@Composable
private fun Reading(text: String) = Text(text, style = MaterialTheme.typography.titleSmall)
