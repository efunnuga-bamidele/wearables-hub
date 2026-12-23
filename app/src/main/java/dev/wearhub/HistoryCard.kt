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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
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
private val BandColour = Color(0xFF3987E5)
private val RingColour = Color(0xFFD95926)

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
            ChartData(topic, span, first, last, ranges = store.ranges(topic.measure, first, last))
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

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("History", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Span.entries.forEach { s -> FilterChip(s == span, { span = s }, { Text(s.label) }) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Topic.all.forEach { t -> FilterChip(t == topic, { topic = t }, { Text(t.label) }) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ last = last.minusDays(span.days.toLong()) }) { Text("Earlier") }
                Text(
                    if (span == Span.DAY) last.format(DAY) else "${span.firstDay(last).format(DAY)} to ${last.format(DAY)}",
                    Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                TextButton({ last = minOf(today, last.plusDays(span.days.toLong())) }, enabled = last < today) { Text("Later") }
            }
            data?.let { d -> if (d.isEmpty) Small("Nothing saved for this period.") else Chart(d) }
            (topic as? Topic.Of)?.measure?.takeIf { !it.checked }?.let { Small("Not confirmed yet: please compare with FitPro.") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton({ export.launch("wearables-$today.csv") }, enabled = hub.historyCount > 0) { Text("Export CSV") }
                TextButton({ asking = true }, enabled = hub.historyCount > 0) { Text("Delete history") }
            }
            hub.historyMessage?.let { Small(it) }
            Small("${hub.historyCount} readings saved privately on this phone. Uninstalling the app deletes them, so export first.")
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
    }) {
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
        drawPath(path, BandColour, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        d.ringPoints.forEach { dot(RingColour, Offset(x(it, size.width), y(it.value)), it) }
        picked?.let { dot(if (it in d.ringPoints) RingColour else BandColour, Offset(x(it, size.width), y(it.value)), it, big = true) }
    }
    AxisRow(listOf("00:00", "06:00", "12:00", "18:00", "24:00"))
    if (d.ringPoints.isNotEmpty()) Legend(listOf("Band" to BandColour, "Ring" to RingColour))
}

@Suppress("UNUSED_PARAMETER")
private fun DrawScope.dot(colour: Color, at: Offset, p: Sample, big: Boolean = false) {
    drawCircle(Color(0xFF1A2326), (if (big) 8 else 6).dp.toPx(), at)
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
    Plot(top, bottom, "${measure.label} by day. $summary", { at, width -> picked = d.ranges.minByOrNull { abs(centre(it.day, d, width) - at) } }) {
        fun y(v: Int) = size.height * (1f - (v - bottom).toFloat() / (top - bottom).coerceAtLeast(1))
        val w = barWidth(d, size.width, 1)
        d.ranges.forEach { r ->
            val cx = centre(r.day, d, size.width)
            val faint = picked != null && picked != r
            drawRoundRect(BandColour.copy(alpha = if (faint) 0.25f else 0.45f), Offset(cx - w / 2, y(r.high)),
                Size(w, (y(r.low) - y(r.high)).coerceAtLeast(2.dp.toPx())), CornerRadius(w / 2))
            drawCircle(BandColour, w / 2, Offset(cx, y(r.average)))
        }
    }
    AxisRow(listOf(d.first.format(DAY), d.last.format(DAY)))
    Small("Bar: lowest to highest. Dot: average. Band only.")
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
    }, { if (sleep) "${it / 60}h" else "$it" }) {
        val w = barWidth(d, size.width, sources.size)
        val gap = 2.dp.toPx()
        d.totals.forEach { t ->
            val slot = sources.indexOf(t.source) - (sources.size - 1) / 2f
            val left = centre(t.day, d, size.width) + slot * (w + gap) - w / 2
            val h = size.height * t.value / top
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
    format: (Int) -> String = { "$it" }, draw: DrawScope.() -> Unit,
) {
    val grid = MaterialTheme.colorScheme.outlineVariant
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
            draw()
        }
    }
}

@Composable
private fun Legend(items: List<Pair<String, Color>>) = Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
    items.forEach { (label, colour) ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Canvas(Modifier.size(10.dp)) { drawCircle(colour) }
            Small(label)
        }
    }
}

@Composable
private fun AxisRow(labels: List<String>) =
    Row(Modifier.fillMaxWidth().padding(start = 32.dp), horizontalArrangement = Arrangement.SpaceBetween) { labels.forEach { Small(it) } }

@Composable
private fun Reading(text: String) = Text(text, style = MaterialTheme.typography.titleSmall)

@Composable
private fun Small(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
