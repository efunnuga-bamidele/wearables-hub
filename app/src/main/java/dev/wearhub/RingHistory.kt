package dev.wearhub

import java.io.ByteArrayOutputStream
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * Reads the history the ring keeps by itself. The layouts were worked out by the colmi_r02_client,
 * colmi-docs and Gadgetbridge projects for sister rings; see docs/RING-PROTOCOL.md.
 */
class RingHistoryParser(private val now: () -> LocalDateTime = LocalDateTime::now) {
    private var heartDay: LocalDate? = null
    private var heartStep = 5
    private val hrvDays = ArrayDeque<LocalDate>()
    private var hrvDay: LocalDate? = null
    private val big = ByteArrayOutputStream()

    fun expectHrv(day: LocalDate) { hrvDays.addLast(day) }

    /** A 16-byte packet from the main service. */
    fun add(p: ByteArray): List<Sample> {
        if (!RingProtocol.isValid(p)) return emptyList()
        val part = p[1].u
        return when (p[0].u) {
            RingProtocol.CMD_HEART_HISTORY -> when (part) {
                0xFF -> { heartDay = null; emptyList() }
                0 -> { heartDay = null; heartStep = p[3].u.takeIf { it in 1..60 } ?: 5; emptyList() }
                else -> {
                    if (part == 1) heartDay = LocalDateTime.ofEpochSecond(le32(p, 2), 0, ZoneOffset.UTC).toLocalDate()
                    val from = if (part == 1) 6 else 2
                    val before = if (part == 1) 0 else 9 + (part - 2) * 13
                    values(Measure.HEART, heartDay, p, from, before, heartStep)
                }
            }
            RingProtocol.CMD_STRESS_HISTORY ->
                if (part == 0 || part == 0xFF) emptyList() else halfHours(Measure.STRESS, now().toLocalDate(), p, part)
            RingProtocol.CMD_HRV_HISTORY -> when (part) {
                0, 0xFF -> { hrvDay = hrvDays.removeFirstOrNull(); emptyList() }
                else -> halfHours(Measure.HRV, hrvDay, p, part)
            }
            else -> emptyList()
        }
    }

    private fun halfHours(m: Measure, day: LocalDate?, p: ByteArray, part: Int) =
        values(m, day, p, if (part == 1) 3 else 2, if (part == 1) 0 else 12 + (part - 2) * 13, 30)

    private fun values(m: Measure, day: LocalDate?, p: ByteArray, from: Int, before: Int, minutes: Int): List<Sample> {
        if (day == null) return emptyList()
        return (from until 15).mapNotNull { i ->
            val minute = (before + i - from) * minutes
            if (minute < 24 * 60) sample(m, day.atStartOfDay().plusMinutes(minute.toLong()), p[i].u) else null
        }
    }

    private fun sample(m: Measure, time: LocalDateTime, value: Int) =
        if (value in m.range && time <= now()) Sample(m, time, value, false) else null

    /** A piece of a longer answer from the second service. Returns what a finished answer holds. */
    fun addBig(piece: ByteArray): List<BandReading> {
        if (big.size() == 0 && (piece.isEmpty() || piece[0].u != RingProtocol.BIG)) return emptyList()
        big.write(piece)
        val b = big.toByteArray()
        if (b.size < 6) return emptyList()
        val length = le16(b, 2)
        if (length > 8 * 1024) { big.reset(); return emptyList() }
        if (b.size < length + 6) return emptyList()
        big.reset()
        val d = b.copyOfRange(6, 6 + length)
        return when (b[1].u) {
            RingProtocol.BIG_OXYGEN -> oxygen(d)
            RingProtocol.BIG_SLEEP -> sleep(d)
            else -> emptyList()
        }
    }

    /** Forget a half-received answer, so it can't be joined to the next one. */
    fun resetBig() = big.reset()

    /** For each day: how many days ago, then 24 pairs of hourly lowest and highest. */
    private fun oxygen(d: ByteArray): List<BandReading> {
        val items = mutableListOf<Sample>()
        for (at in 0..d.size - 49 step 49) {
            if (d[at].u > 30) break
            val day = now().toLocalDate().minusDays(d[at].u.toLong())
            for (h in 0..23) {
                val low = d[at + 1 + h * 2].u
                val high = d[at + 2 + h * 2].u
                if (low > 0 && high >= low) sample(Measure.OXYGEN, day.atTime(h, 0), (low + high + 1) / 2)?.let { items += it }
            }
        }
        return if (items.isEmpty()) emptyList() else listOf(BandReading.Samples(items))
    }

    /** For each night: days ago, size, start and end in minutes, then pairs of stage and minutes. */
    private fun sleep(d: ByteArray): List<BandReading> {
        if (d.isEmpty()) return emptyList()
        val nights = mutableListOf<BandReading>()
        var at = 1
        repeat(d[0].u) {
            if (at + 6 > d.size) return nights
            val day = now().toLocalDate().minusDays(d[at].u.toLong())
            val size = d[at + 1].u
            val startMinute = le16(d, at + 2)
            val endMinute = le16(d, at + 4)
            val next = at + 2 + size
            if (size < 4 || next > d.size || startMinute >= 1440 || endMinute >= 1440) return nights
            val asleep = (at + 6..next - 2 step 2).filter { d[it].u in 2..4 }.sumOf { d[it + 1].u }
            val end = day.atStartOfDay().plusMinutes(endMinute.toLong())
            val start = day.atStartOfDay().plusMinutes(startMinute.toLong()).let { if (startMinute > endMinute) it.minusDays(1) else it }
            if (asleep > 0) nights += BandReading.Sleep(start, end, Duration.ofMinutes(asleep.toLong()))
            at = next
        }
        return nights
    }

    private fun le16(p: ByteArray, i: Int) = p[i].u or (p[i + 1].u shl 8)
    private fun le32(p: ByteArray, i: Int) = le16(p, i).toLong() or (le16(p, i + 2).toLong() shl 16)
}
