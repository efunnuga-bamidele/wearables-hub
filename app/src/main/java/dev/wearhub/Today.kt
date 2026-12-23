package dev.wearhub

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin

private val HM = DateTimeFormatter.ofPattern("HH:mm")
private val LONG_DAY = DateTimeFormatter.ofPattern("EEEE d MMMM")

/** Everything saved for one day. */
class DayData(
    val date: LocalDate,
    private val series: Map<Measure, Map<Source, List<Sample>>> = emptyMap(),
    nights: List<Pair<Source, BandReading.Sleep>> = emptyList(),
    val steps: List<DayTotal> = emptyList(),
) {
    fun of(measure: Measure, source: Source): List<Sample> = series[measure]?.get(source).orEmpty()

    /** The device to show for [measure]: the band where it has readings, as it measures more often. */
    fun best(measure: Measure): Pair<Source, List<Sample>>? =
        Source.entries.firstNotNullOfOrNull { s -> of(measure, s).takeIf { it.isNotEmpty() }?.let { s to it } }

    fun latest(measure: Measure): Pair<Source, Sample>? =
        Source.entries.mapNotNull { s -> of(measure, s).lastOrNull()?.let { s to it } }.maxByOrNull { it.second.time }

    /** Both devices record the same night, so only one is shown: the band's where there is one. */
    val sleepSource: Source? = Source.entries.firstOrNull { s -> nights.any { it.first == s } }
    val nights: List<BandReading.Sleep> = nights.filter { it.first == sleepSource }.map { it.second }
    val asleepMinutes: Int? = this.nights.takeIf { it.isNotEmpty() }?.sumOf { it.asleep.toMinutes() }?.toInt()

    val isEmpty get() = steps.isEmpty() && nights.isEmpty() && Measure.entries.all { latest(it) == null }
}

fun loadDay(store: HistoryStore, date: LocalDate) = DayData(
    date,
    Measure.entries.associateWith { m -> Source.entries.associateWith { s -> store.samples(s, m, date) } },
    store.nights(date),
    store.steps(date, date),
)

private class Beat(val bpm: Int, val source: Source, val time: LocalDateTime, val live: Boolean)

@Composable
fun TodayScreen(vm: Hub, onOpenDevices: () -> Unit) {
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            delay(30_000)
            value = LocalDateTime.now()
        }
    }
    val today = now.toLocalDate()
    var day by remember { mutableStateOf(DayData(today)) }
    LaunchedEffect(today, vm.historyVersion) { day = withContext(Dispatchers.IO) { loadDay(vm.history, today) } }

    fun fresh(m: Measure): Pair<Source, Sample>? {
        val saved = day.latest(m)
        val live = vm.bandReadings[m]?.lastOrNull()?.takeIf { it.time.toLocalDate() == today }
        return if (live != null && (saved == null || live.time >= saved.second.time)) Source.BAND to live else saved
    }
    val ringBpm = vm.heartRate
    val beat = if (vm.measuring && ringBpm != null) {
        Beat(ringBpm, Source.RING, now, true)
    } else {
        fresh(Measure.HEART)?.let { (source, s) ->
            Beat(s.value, source, s.time, source == Source.BAND && vm.bandStatus == Status.ON && Duration.between(s.time, LocalDateTime.now()).toMinutes() < 2)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(today.format(LONG_DAY), style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeviceChip(Source.RING, vm.ringStatus, vm.ringBattery?.percent, onOpenDevices)
            DeviceChip(Source.BAND, vm.bandStatus, vm.bandBattery, onOpenDevices)
        }
        if (day.isEmpty && beat == null && vm.ringStatus == Status.OFF && vm.bandStatus == Status.OFF) {
            Panel {
                Text("Nothing recorded yet today", style = MaterialTheme.typography.titleMedium)
                Text("Connect your ring and band, and today fills in as they report.", color = Ink.Mist)
                Button(onOpenDevices) { Text("Open devices") }
            }
        }
        Panel {
            DayDial(day, now, Modifier.widthIn(max = 340.dp).align(Alignment.CenterHorizontally)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val colour = beat?.let { Ink.of(it.source) } ?: Ink.Rail
                    if (beat?.live == true) BeatingHeart(beat.bpm, colour) else Heart(colour, Modifier.size(22.dp))
                    Count(beat?.bpm, MaterialTheme.typography.displayLarge)
                    Text("bpm", style = MaterialTheme.typography.labelMedium, color = Ink.Mist)
                    Small(
                        when {
                            vm.measuring && ringBpm == null -> "Measuring…"
                            beat == null -> "No heart rate yet"
                            beat.live -> "${beat.source.label}, now"
                            else -> "${beat.source.label}, ${beat.time.format(HM)}"
                        },
                    )
                }
            }
            Legend(
                listOfNotNull(
                    ("Band" to Ink.Band).takeIf { day.of(Measure.HEART, Source.BAND).isNotEmpty() },
                    ("Ring" to Ink.Ring).takeIf { day.of(Measure.HEART, Source.RING).isNotEmpty() },
                    ("Asleep" to Ink.Signal).takeIf { day.nights.isNotEmpty() },
                ),
                Modifier.align(Alignment.CenterHorizontally),
            )
            if (vm.ringStatus == Status.ON) {
                Button(
                    { if (vm.measuring) vm.stopHeartRate() else vm.startHeartRate() },
                    Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp),
                ) { Text(if (vm.measuring) "Stop measuring" else "Measure heart rate with the ring") }
            }
            vm.ringMessage?.takeIf { vm.ringStatus == Status.ON }?.let { Small(it, colour = Ink.Alert) }
        }

        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val band = vm.bandActivity?.steps ?: day.steps.firstOrNull { it.source == Source.BAND }?.value
            val ring = vm.steps?.steps ?: day.steps.firstOrNull { it.source == Source.RING }?.value
            val km = vm.bandActivity?.km?.toDouble() ?: vm.steps?.let { it.metres / 1000.0 }
            Tile(
                "Steps", band ?: ring, "", Modifier.weight(1f).fillMaxHeight(),
                caption = listOfNotNull(
                    km?.let { "%.2f km".format(it) },
                    vm.bandActivity?.calories?.takeIf { it > 0 }?.let { "${Math.round(it)} kcal" },
                    ring?.takeIf { band != null }?.let { "ring ${grouped(it)}" },
                ).joinToString(", ").ifEmpty { "No steps yet" },
            )
            Tile(
                "Sleep", day.asleepMinutes, "", Modifier.weight(1f).fillMaxHeight(), format = ::hoursMinutes,
                caption = day.nights.takeIf { it.isNotEmpty() }
                    ?.let { n -> "${n.minOf { it.start }.format(HM)} to ${n.maxOf { it.end }.format(HM)}, ${day.sleepSource?.label?.lowercase()}" }
                    ?: "No sleep recorded",
            )
        }
        listOf(Measure.OXYGEN, Measure.STRESS, Measure.HRV, Measure.BREATHING, Measure.MOOD, Measure.FATIGUE).chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { m ->
                    val latest = fresh(m)
                    val shown = day.best(m)
                    Tile(
                        if (m.checked) m.label else "${m.label}*", latest?.second?.value, m.unit, Modifier.weight(1f).fillMaxHeight(),
                        caption = latest?.let { (source, s) -> "${s.time.format(HM)}, ${source.label.lowercase()}" } ?: "No reading yet",
                        spark = shown?.second.orEmpty(), colour = Ink.of(shown?.first ?: Source.BAND),
                    )
                }
            }
        }
        Small("* Not confirmed yet against FitPro. Not a medical device.")
    }
}

@Composable
private fun DeviceChip(source: Source, status: Status, battery: Int?, onClick: () -> Unit) {
    val colour = Ink.of(source)
    val state = when (status) {
        Status.OFF -> "off"
        Status.CONNECTING -> "connecting…"
        Status.ON -> battery?.let { "$it%" } ?: "on"
    }
    Row(
        Modifier.clip(CircleShape).background(Ink.Deck).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Filled when connected, hollow when not, so the state doesn't rest on colour alone
        Canvas(Modifier.size(10.dp)) {
            if (status == Status.ON) drawCircle(colour) else drawCircle(colour, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        }
        Text("${source.label} $state", style = MaterialTheme.typography.labelLarge, color = if (status == Status.ON) Ink.Paper else Ink.Mist)
    }
}

@Composable
private fun Tile(
    label: String, value: Int?, unit: String, modifier: Modifier = Modifier, caption: String = "",
    spark: List<Sample> = emptyList(), colour: Color = Ink.Band, format: (Int) -> String = ::grouped,
) = Surface(modifier, shape = MaterialTheme.shapes.medium, color = Ink.Deck) {
    Column(Modifier.padding(16.dp).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Ink.Mist)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Count(value, MaterialTheme.typography.headlineSmall, format = format)
            if (unit.isNotEmpty() && value != null) Small(unit, Modifier.padding(bottom = 4.dp))
        }
        if (spark.size > 1) Spark(spark, colour, Modifier.fillMaxWidth().height(32.dp)) else Spacer(Modifier.weight(1f))
        Small(caption)
    }
}

private fun heart(size: Size) = Path().apply {
    val (w, h) = size
    moveTo(w / 2, h * 0.94f)
    cubicTo(-w * 0.18f, h * 0.52f, w * 0.12f, -h * 0.08f, w / 2, h * 0.28f)
    cubicTo(w * 0.88f, -h * 0.08f, w * 1.18f, h * 0.52f, w / 2, h * 0.94f)
    close()
}

@Composable
private fun Heart(colour: Color, modifier: Modifier = Modifier) = Canvas(modifier) { drawPath(heart(size), colour) }

/** Beats in time with the reading while it is live. */
@Composable
private fun BeatingHeart(bpm: Int, colour: Color) {
    val period = 60_000 / bpm.coerceIn(30, 220)
    val scale by rememberInfiniteTransition(label = "pulse").animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes { durationMillis = period; 1f at 0; 1.22f at period * 15 / 100; 1f at period * 45 / 100 }, RepeatMode.Restart),
        label = "beat",
    )
    Heart(colour, Modifier.size(22.dp).graphicsLayer { scaleX = scale; scaleY = scale })
}

/**
 * The day as a 24-hour clock face, midnight at the top: heart rate drawn around it (further out is
 * faster), sleep along the rim, and a marker at the present time.
 */
@Composable
fun DayDial(day: DayData, now: LocalDateTime, modifier: Modifier = Modifier, centre: @Composable () -> Unit) {
    val measurer = rememberTextMeasurer()
    val hours = MaterialTheme.typography.labelSmall.copy(color = Ink.Mist)
    val band = day.of(Measure.HEART, Source.BAND)
    val ring = day.of(Measure.HEART, Source.RING)
    val all = band + ring
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(all.isNotEmpty()) {
        if (all.isNotEmpty()) drawn.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) else drawn.snapTo(0f)
    }
    val low = (all.minOfOrNull { it.value } ?: 50) - 4
    val high = (all.maxOfOrNull { it.value } ?: 100) + 4
    val description = buildString {
        append("Today around the clock. ")
        if (all.isEmpty()) append("No heart rate yet. ")
        else append("Heart rate from ${all.minOf { it.value }} to ${all.maxOf { it.value }} bpm. ")
        day.asleepMinutes?.let { append("Asleep ${hoursMinutes(it)}.") }
    }

    Box(modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = description }) {
            val rim = size.minDimension / 2 - 24.dp.toPx()
            val thick = 8.dp.toPx()
            val outer = rim - thick / 2 - 14.dp.toPx()
            val inner = rim * 0.66f
            fun turn(time: LocalDateTime) =
                if (time.toLocalDate() < day.date) 0f else if (time.toLocalDate() > day.date) 1f else time.toLocalTime().toSecondOfDay() / 86_400f
            fun at(turn: Float, radius: Float): Offset {
                val angle = Math.toRadians(turn * 360.0 - 90.0)
                return Offset(center.x + radius * cos(angle).toFloat(), center.y + radius * sin(angle).toFloat())
            }
            fun radius(v: Int) = inner + (outer - inner) * (v - low).toFloat() / (high - low).coerceAtLeast(1)

            drawCircle(Ink.Rail, rim, style = Stroke(thick))
            day.nights.forEach { n ->
                val from = turn(n.start)
                drawArc(
                    Ink.Signal, from * 360f - 90f, (turn(n.end) - from) * 360f, false,
                    Offset(center.x - rim, center.y - rim), Size(rim * 2, rim * 2), style = Stroke(thick, cap = StrokeCap.Round),
                )
            }
            for (h in 0 until 24) {
                val long = h % 6 == 0
                val from = rim - thick / 2 - 4.dp.toPx()
                drawLine(Ink.Mist.copy(alpha = if (long) 0.9f else 0.35f), at(h / 24f, from), at(h / 24f, from - (if (long) 7 else 3).dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round)
                if (long) {
                    val text = measurer.measure("%02d".format(h), hours)
                    val spot = at(h / 24f, rim + thick / 2 + 12.dp.toPx())
                    drawText(text, topLeft = Offset(spot.x - text.size.width / 2, spot.y - text.size.height / 2))
                }
            }

            fun trace(points: List<Sample>, colour: Color) {
                val shown = points.filter { turn(it.time) <= drawn.value }
                if (points.size < 8) { // a few spot readings, such as measurements you started yourself
                    shown.forEach { p ->
                        drawCircle(Ink.Deck, 5.5.dp.toPx(), at(turn(p.time), radius(p.value)))
                        drawCircle(colour, 4.dp.toPx(), at(turn(p.time), radius(p.value)))
                    }
                    return
                }
                val line = Path()
                shown.forEachIndexed { i, p ->
                    val spot = at(turn(p.time), radius(p.value))
                    // A gap of over 30 minutes means no readings, so the line stops instead of guessing
                    if (i == 0 || Duration.between(shown[i - 1].time, p.time).toMinutes() > 30) {
                        line.moveTo(spot.x, spot.y)
                        line.lineTo(spot.x + 0.01f, spot.y)
                    } else {
                        line.lineTo(spot.x, spot.y)
                    }
                }
                drawPath(line, colour, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            trace(band, Ink.Band)
            trace(ring, Ink.Ring)

            val present = at(turn(now), rim)
            drawCircle(Ink.Deck, 8.dp.toPx(), present)
            drawCircle(Ink.Paper, 5.dp.toPx(), present)
        }
        centre()
    }
}
