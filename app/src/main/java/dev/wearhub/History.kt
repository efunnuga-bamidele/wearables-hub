package dev.wearhub

import java.time.LocalDate
import java.time.LocalDateTime

enum class Source(val label: String) { BAND("Band"), RING("Ring") }

/** One day of one measure. */
data class DayRange(val day: LocalDate, val source: Source, val low: Int, val average: Int, val high: Int)

/** One day's total, such as steps or minutes asleep. */
data class DayTotal(val day: LocalDate, val source: Source, val value: Int)

enum class Span(val label: String, val days: Int) { DAY("Day", 1), WEEK("Week", 7), MONTH("Month", 30) }

/** The first day of the period of [span] that ends on [last]. */
fun Span.firstDay(last: LocalDate): LocalDate = last.minusDays(days - 1L)

/** What the history can chart. */
sealed interface Topic {
    val label: String

    data class Of(val measure: Measure) : Topic {
        override val label get() = measure.label
    }
    data object Steps : Topic { override val label = "Steps" }
    data object Sleep : Topic { override val label = "Sleep" }

    val icon: Int
        get() = when (this) {
            is Of -> measure.icon
            Steps -> R.drawable.ic_footprints
            Sleep -> R.drawable.ic_moon
        }

    companion object {
        val all: List<Topic> = listOf(Of(Measure.HEART), Steps, Sleep, Of(Measure.OXYGEN),
            Of(Measure.STRESS), Of(Measure.HRV), Of(Measure.BREATHING), Of(Measure.MOOD), Of(Measure.FATIGUE), Of(Measure.VITALITY))
    }
}

object Csv {
    const val HEADER = "source,reading,start,end,value,unit"

    fun line(source: Source, reading: String, start: String, end: String, value: Number, unit: String) =
        "${source.label},$reading,$start,$end,$value,$unit"
}

/** A steadily readable top for a chart that starts at zero: 1, 2 or 5 followed by zeros. */
fun niceTop(value: Int): Int {
    var step = 1
    while (true) {
        for (m in intArrayOf(1, 2, 5)) if (m * step >= value) return m * step
        step *= 10
    }
}

fun hoursMinutes(minutes: Int) = "${minutes / 60}h ${minutes % 60}m"

internal fun LocalDateTime.key(): String = withNano(0).toString().let { if (it.length == 16) "$it:00" else it }
