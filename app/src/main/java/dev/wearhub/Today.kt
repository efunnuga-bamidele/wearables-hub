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
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.unit.sp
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
    val beat = if (vm.measuring && vm.measuringWhat == Measure.HEART && ringBpm != null) {
        Beat(ringBpm, Source.RING, now, true)
    } else {
        fresh(Measure.HEART)?.let { (source, s) ->
            Beat(s.value, source, s.time, source == Source.BAND && vm.bandStatus == Status.ON && Duration.between(s.time, LocalDateTime.now()).toMinutes() < 2)
        }
    }
    val pulse = day.of(Measure.HEART, Source.BAND) + day.of(Measure.HEART, Source.RING)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text("Today", style = MaterialTheme.typography.labelLarge, color = Ink.Mist)
            Text(today.format(LONG_DAY), style = MaterialTheme.typography.titleLarge)
        }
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
                    val colour = if (beat == null) Ink.Rail else Tone.Heart
                    if (beat?.live == true) BeatingHeart(beat.bpm, colour) else Heart(colour, Modifier.size(24.dp))
                    Count(beat?.bpm, MaterialTheme.typography.displayLarge)
                    Text("bpm", style = MaterialTheme.typography.labelMedium, color = Ink.Mist)
                    Small(
                        when {
                            vm.measuring && vm.measuringWhat == Measure.OXYGEN -> "Measuring blood oxygen…"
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
                    ("Asleep" to Tone.Sleep).takeIf { day.nights.isNotEmpty() },
                ),
                Modifier.align(Alignment.CenterHorizontally),
            )
            if (pulse.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(Color(0x14FFFFFF)).padding(vertical = 10.dp)) {
                    Stat("Lowest", pulse.minOf { it.value }, Modifier.weight(1f))
                    Stat("Average", Math.round(pulse.map { it.value }.average()).toInt(), Modifier.weight(1f))
                    Stat("Highest", pulse.maxOf { it.value }, Modifier.weight(1f))
                }
            }
            if (vm.ringStatus == Status.ON) {
                if (vm.measuring) {
                    Button(vm::stopHeartRate, Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) { Text("Stop measuring") }
                } else {
                    Small("Measure now with the ring", Modifier.align(Alignment.CenterHorizontally))
                    Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ vm.startMeasuring(Measure.HEART) }, Modifier.heightIn(min = 48.dp)) {
                            Glyph(R.drawable.ic_heart_pulse, Ink.OnSignal, Modifier.padding(end = 8.dp))
                            Text("Heart rate")
                        }
                        Button({ vm.startMeasuring(Measure.OXYGEN) }, Modifier.heightIn(min = 48.dp)) {
                            Glyph(R.drawable.ic_droplets, Ink.OnSignal, Modifier.padding(end = 8.dp))
                            Text("Blood oxygen")
                        }
                    }
                }
            }
            vm.ringMessage?.takeIf { vm.ringStatus == Status.ON }?.let { Small(it, colour = Ink.Alert) }
        }

        // Steps and sleep, each against its goal
        Panel {
            val bandSteps = vm.bandActivity?.steps ?: day.steps.firstOrNull { it.source == Source.BAND }?.value
            val ringSteps = vm.steps?.steps ?: day.steps.firstOrNull { it.source == Source.RING }?.value
            val fromBand = bandSteps != null
            val steps = bandSteps ?: ringSteps
            // Distance and calories come from the same device as the steps
            val km = if (fromBand) vm.bandActivity?.km?.toDouble() else vm.steps?.let { it.metres / 1000.0 }
            val kcal = if (fromBand) vm.bandActivity?.calories?.let { Math.round(it) } else vm.steps?.kcal
            val night = day.nights.maxByOrNull { it.asleep }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Goal(
                    "Steps", R.drawable.ic_footprints, Tone.Steps, steps, vm.stepGoal, ::grouped, "of ${grouped(vm.stepGoal)}",
                    listOfNotNull(
                        km?.let { "%.2f km".format(it) }, kcal?.takeIf { it > 0 }?.let { "$it kcal" },
                    ).joinToString(", ").ifEmpty { if (steps == null) "No steps yet" else if (fromBand) "band" else "ring" },
                    Modifier.weight(1f),
                )
                Goal(
                    "Sleep", R.drawable.ic_moon, Tone.Sleep, day.asleepMinutes, SLEEP_GOAL, ::hoursMinutes, "of ${hoursMinutes(SLEEP_GOAL)}",
                    night?.let { n ->
                        "${n.start.format(HM)} to ${n.end.format(HM)}" + if (day.nights.size > 1) ", plus a nap" else ""
                    } ?: "No sleep recorded",
                    Modifier.weight(1f),
                )
            }
            if (bandSteps != null && ringSteps != null) Small("Steps: band ${grouped(bandSteps)}, ring ${grouped(ringSteps)}.", Modifier.align(Alignment.CenterHorizontally))
        }

        listOf(Measure.OXYGEN, Measure.STRESS, Measure.HRV, Measure.BREATHING, Measure.MOOD, Measure.FATIGUE).chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { m -> Tile(m, fresh(m), day.best(m)?.second.orEmpty(), Modifier.weight(1f).fillMaxHeight()) }
            }
        }
        Small("* Not confirmed yet against FitPro. Not a medical device.")
    }
}

private const val SLEEP_GOAL = 8 * 60

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier = Modifier) =
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$value", style = MaterialTheme.typography.titleMedium)
        Small(label)
    }

@Composable
private fun Goal(
    label: String, icon: Int, tone: Color, value: Int?, goal: Int, format: (Int) -> String, ofGoal: String, caption: String,
    modifier: Modifier = Modifier,
) = Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    GoalRing((value ?: 0).toFloat() / goal, tone, Modifier.size(132.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Glyph(icon, tone, size = 22.dp)
            Count(value, MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp), format = format)
            Small(ofGoal)
        }
    }
    Text(label, style = MaterialTheme.typography.titleSmall)
    Small(caption)
}

@Composable
private fun DeviceChip(source: Source, status: Status, battery: Int?, onClick: () -> Unit) {
    val on = status == Status.ON
    val colour = if (on) Ink.of(source) else Ink.Mist
    val state = when (status) {
        Status.OFF -> "off"
        Status.CONNECTING -> "connecting…"
        Status.ON -> battery?.let { "$it%" } ?: "on"
    }
    Row(
        Modifier.panel(CircleShape).clickable(role = Role.Button, onClick = onClick).heightIn(min = 44.dp).padding(start = 6.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Badge(source.icon, colour, size = 32.dp)
        Text("${source.label} $state", style = MaterialTheme.typography.labelLarge, color = if (on) Ink.Paper else Ink.Mist)
    }
}

/** One kind of reading: the latest value, the day so far, and where the latest sits in the day's range. */
@Composable
private fun Tile(m: Measure, latest: Pair<Source, Sample>?, day: List<Sample>, modifier: Modifier = Modifier) =
    Column(
        modifier.panel(MaterialTheme.shapes.medium).padding(16.dp).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Badge(m.icon, m.tone)
            Text(if (m.checked) m.label else "${m.label}*", style = MaterialTheme.typography.titleSmall)
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Count(latest?.second?.value, MaterialTheme.typography.headlineSmall.copy(fontSize = 34.sp))
            if (m.unit.isNotEmpty() && latest != null) Small(m.unit, Modifier.padding(bottom = 5.dp))
        }
        if (day.size > 1) {
            Spark(day.evenedOut(20), m.tone, Modifier.fillMaxWidth().height(40.dp))
            RangeBar(day.minOf { it.value }, day.maxOf { it.value }, latest?.second?.value ?: day.last().value, m.tone, Modifier.fillMaxWidth())
        } else {
            Spacer(Modifier.weight(1f))
        }
        Small(latest?.let { (source, s) -> "${s.time.format(HM)}, ${source.label.lowercase()}" } ?: "No reading yet")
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
    Heart(colour, Modifier.size(24.dp).graphicsLayer { scaleX = scale; scaleY = scale })
}

/**
 * The day as a 24-hour clock face, midnight at the top: heart rate drawn around it (further out is
 * faster), sleep along the rim, and a marker at the present time.
 */
@Composable
fun DayDial(day: DayData, now: LocalDateTime, modifier: Modifier = Modifier, centre: @Composable () -> Unit) {
    val measurer = rememberTextMeasurer()
    val hours = MaterialTheme.typography.labelSmall.copy(color = Ink.Mist)
    val band = remember(day) { day.of(Measure.HEART, Source.BAND).evenedOut(10) }
    val ring = remember(day) { day.of(Measure.HEART, Source.RING).evenedOut(10) }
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
            val thick = 10.dp.toPx()
            val outer = rim - thick / 2 - 14.dp.toPx()
            val inner = rim * 0.66f
            fun turn(time: LocalDateTime) =
                if (time.toLocalDate() < day.date) 0f else if (time.toLocalDate() > day.date) 1f else time.toLocalTime().toSecondOfDay() / 86_400f
            fun at(turn: Float, radius: Float): Offset {
                val angle = Math.toRadians(turn * 360.0 - 90.0)
                return Offset(center.x + radius * cos(angle).toFloat(), center.y + radius * sin(angle).toFloat())
            }
            fun radius(v: Int) = inner + (outer - inner) * (v - low).toFloat() / (high - low).coerceAtLeast(1)

            drawCircle(Brush.sweepGradient(listOf(Color(0xFF2B3960), Color(0xFF3A4A7A), Color(0xFF2B3960)), center), rim, style = Stroke(thick))
            day.nights.forEach { n ->
                val from = turn(n.start)
                drawArc(
                    Tone.Sleep, from * 360f - 90f, (turn(n.end) - from) * 360f, false,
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
                        drawCircle(Color(0xFF1A2542), 5.5.dp.toPx(), at(turn(p.time), radius(p.value)))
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
                // A soft wider stroke underneath gives the line a glow
                drawPath(line, colour.copy(alpha = 0.22f), style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(line, colour, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            trace(band, Ink.Band)
            trace(ring, Ink.Ring)

            val present = at(turn(now), rim)
            drawCircle(Ink.Paper.copy(alpha = 0.25f), 11.dp.toPx(), present)
            drawCircle(Color(0xFF1A2542), 8.dp.toPx(), present)
            drawCircle(Ink.Paper, 5.dp.toPx(), present)
        }
        centre()
    }
}
