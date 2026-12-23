package dev.wearhub

import java.io.ByteArrayOutputStream
import java.time.Duration
import java.time.LocalDateTime

/** What the band measures. [checked] is false where the meaning still needs comparing with FitPro. */
enum class Measure(val label: String, val unit: String, val checked: Boolean, val range: IntRange) {
    HEART("Heart rate", "bpm", true, 25..240),
    OXYGEN("Blood oxygen", "%", true, 50..100),
    STRESS("Stress", "", false, 1..100),
    HRV("HRV", "ms", false, 1..250),
    BREATHING("Breathing", "/min", false, 4..60),
    MOOD("Mood", "", false, 1..100),
    FATIGUE("Fatigue", "", true, 1..100),
    VITALITY("Vitality index", "", true, 1..200),
}

data class Sample(val measure: Measure, val time: LocalDateTime, val value: Int, val live: Boolean)

sealed interface BandReading {
    data class Samples(val items: List<Sample>) : BandReading
    /** The level the band reports to its own app. */
    data class Battery(val percent: Int) : BandReading
    data class Activity(val steps: Int, val calories: Float, val km: Float) : BandReading

    /** [asleep] leaves out the time spent awake between [start] and [end]. */
    data class Sleep(val start: LocalDateTime, val end: LocalDateTime, val asleep: Duration) : BandReading

    /** Every sleep in one answer: usually one night, sometimes a nap as well. */
    data class Nights(val items: List<Sleep>) : BandReading
}

/**
 * Reads the band's messages: see docs/BAND-PROTOCOL.md. A long answer comes in parts and a record can
 * be cut in half between them, so the parts are joined before anything is read.
 */
class BandParser {
    private var openId = -1
    private val open = ByteArrayOutputStream()

    fun add(p: ByteArray): BandReading? {
        if (!isValid(p) || p.size < 13) return null
        val command = p[8].u
        val key = p[10].u
        val data = p.copyOfRange(13, p.size)
        if (be16(p, 11) != data.size) return null
        if (command == DEVICE && key == 0x41 && p[1].u == LAST_PART) {
            return if (data.size == 2 && data[0].u in 0..100) BandReading.Battery(data[0].u) else null
        }
        if (command != HEALTH) return null

        if (p[1].u == PUSH) return read(key, data, live = true)
        val id = (be16(p, 6) shl 8) or key
        if (id != openId) { // a new answer, so drop any unfinished one
            open.reset()
            openId = id
        }
        if (open.size() + data.size > MAX_ANSWER) {
            open.reset()
            openId = -1
            return null
        }
        open.write(data)
        if (p[1].u != LAST_PART) return null
        val all = open.toByteArray()
        open.reset()
        openId = -1
        return read(key, all, live = false)
    }

    private fun read(key: Int, d: ByteArray, live: Boolean): BandReading? = when {
        live -> when (key) {
            0xAB -> samples(listOf(Measure.HEART to 0), d, at = 2, live = true)
            0xB2 -> samples(listOf(Measure.OXYGEN to 0), d, at = 1, live = true)
            0xBC -> samples(listOf(Measure.STRESS to 0), d, at = 1, live = true)
            0xBE -> samples(listOf(Measure.BREATHING to 0, Measure.HRV to 1), d, at = 2, live = true)
            0xBF -> samples(listOf(Measure.MOOD to 0), d, at = 1, live = true)
            else -> null
        }
        key == 0xA4 -> history(d, 7, Measure.HEART)
        key == 0xAF -> history(d, 7, Measure.OXYGEN)
        key == 0xBD -> history(d, 7, Measure.STRESS)
        key == 0xC5 -> history(d, 8, Measure.HRV, Measure.BREATHING)
        key == 0xC6 -> history(d, 7, Measure.FATIGUE)
        key == 0xC9 -> history(d, 7, Measure.MOOD)
        key == 0xC8 -> daily(d, Measure.VITALITY)
        key == 0xAC && d.size == 12 -> activity(d)
        key == 0xA2 -> sleep(d)
        else -> null
    }

    private fun samples(values: List<Pair<Measure, Int>>, d: ByteArray, at: Int, live: Boolean): BandReading? {
        if (d.size != at + 6) return null
        val time = time(d, at) ?: return null
        return found(values.mapNotNull { (m, i) -> sample(m, time, d[i].u, live) })
    }

    private fun history(d: ByteArray, size: Int, vararg measures: Measure): BandReading? {
        if (d.size % size != 0) return null
        return found((d.indices step size).flatMap { i ->
            val time = time(d, i) ?: return@flatMap emptyList()
            measures.mapIndexedNotNull { n, m -> sample(m, time, d[i + 6 + n].u, false) }
        })
    }

    /** One score for each whole day, kept at the start of that day. */
    private fun daily(d: ByteArray, measure: Measure): BandReading? {
        if (d.size % 4 != 0) return null
        return found((d.indices step 4).mapNotNull { i ->
            val day = runCatching { LocalDateTime.of(2000 + d[i].u, d[i + 1].u, d[i + 2].u, 0, 0) }.getOrNull()
            day?.let { sample(measure, it, d[i + 3].u, false) }
        })
    }

    private fun found(items: List<Sample>) = if (items.isEmpty()) null else BandReading.Samples(items)

    private fun sample(m: Measure, time: LocalDateTime, value: Int, live: Boolean) =
        if (value in m.range) Sample(m, time, value, live) else null

    private fun activity(d: ByteArray): BandReading? {
        val steps = be32(d, 0)
        val calories = Float.fromBits(be32(d, 4))
        val km = Float.fromBits(be32(d, 8))
        val sane = steps in 0..200_000 && calories.isFinite() && calories >= 0 && km.isFinite() && km >= 0
        return if (sane) BandReading.Activity(steps, calories, km) else null
    }

    /**
     * A start date, then stage, hour and minute for each change. Stage 0 is awake, 0xFE ends the list.
     * A long time awake ends one sleep, so a night and a later nap come out as two.
     */
    private fun sleep(d: ByteArray): BandReading? {
        if (d.size < 9) return null
        var day = runCatching { LocalDateTime.of(2000 + d[0].u, d[1].u, d[2].u, 0, 0) }.getOrNull() ?: return null
        val changes = mutableListOf<Pair<Int, LocalDateTime>>()
        for (i in 3..d.size - 3 step 3) {
            if (d[i].u == 0xFE) break
            if (d[i + 1].u > 23 || d[i + 2].u > 59) return null
            var time = day.plusHours(d[i + 1].u.toLong()).plusMinutes(d[i + 2].u.toLong())
            if (changes.isNotEmpty() && time < changes.last().second) { // past midnight
                day = day.plusDays(1)
                time = time.plusDays(1)
            }
            changes += d[i].u to time
        }
        if (changes.size < 2 || Duration.between(changes.first().second, changes.last().second) > Duration.ofHours(48)) return null
        val sleeps = mutableListOf<BandReading.Sleep>()
        var open: BandReading.Sleep? = null
        changes.zipWithNext().forEach { (from, to) ->
            val length = Duration.between(from.second, to.second)
            val now = open
            if (from.first != 0) {
                open = now?.copy(end = to.second, asleep = now.asleep + length) ?: BandReading.Sleep(from.second, to.second, length)
            } else if (now != null && length >= LONG_AWAKE) {
                sleeps += now
                open = null
            }
        }
        open?.let { sleeps += it }
        return if (sleeps.isEmpty()) null else BandReading.Nights(sleeps)
    }

    companion object {
        private const val HEALTH = 0x0A
        private const val DEVICE = 0x04
        private const val PUSH = 0x21
        private const val LAST_PART = 0x31
        private const val MAX_ANSWER = 64 * 1024
        private val LONG_AWAKE: Duration = Duration.ofMinutes(60)

        private fun be16(p: ByteArray, i: Int) = (p[i].u shl 8) or p[i + 1].u
        private fun be32(p: ByteArray, i: Int) = (be16(p, i) shl 16) or be16(p, i + 2)

        private fun time(d: ByteArray, i: Int): LocalDateTime? = runCatching {
            LocalDateTime.of(2000 + d[i].u, d[i + 1].u, d[i + 2].u, d[i + 3].u, d[i + 4].u, d[i + 5].u)
        }.getOrNull()

        fun isValid(p: ByteArray): Boolean =
            p.size >= 8 && p[0].u == 0xBA && be16(p, 2) == p.size - 8 && be16(p, 4) == crc(p, 8)

        /** CRC-16: polynomial 0x1021, start 0xFFFF. */
        internal fun crc(p: ByteArray, from: Int): Int {
            var c = 0xFFFF
            for (i in from until p.size) {
                c = c xor (p[i].u shl 8)
                repeat(8) { c = (if (c and 0x8000 != 0) (c shl 1) xor 0x1021 else c shl 1) and 0xFFFF }
            }
            return c
        }
    }
}

/**
 * One average for each stretch of [minutes], for drawing. Readings saved every minute make a line too
 * busy to read at a glance; the saved readings themselves are left as they are.
 */
fun List<Sample>.evenedOut(minutes: Int): List<Sample> {
    if (size < 2) return this
    return groupBy { it.time.toLocalDate() to it.time.toLocalTime().toSecondOfDay() / (minutes * 60) }.map { (slot, items) ->
        val start = slot.first.atStartOfDay().plusMinutes(slot.second.toLong() * minutes)
        Sample(items.first().measure, start.plusMinutes(minutes / 2L), Math.round(items.map { it.value }.average()).toInt(), false)
    }.sortedBy { it.time }
}

/** Joins new samples to old ones: one per moment, in time order, keeping the newest [max]. */
fun merge(old: List<Sample>, new: List<Sample>, max: Int = 3_000): List<Sample> =
    (old + new).associateBy { it.time }.values.sortedBy { it.time }.takeLast(max)
