package dev.wearhub

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.LocalDate

/** All readings here are made up. */
class RingHistoryTest {
    private val day = LocalDate.of(2026, 1, 2)
    private val parser = RingHistoryParser { day.atTime(20, 0) }

    private fun packet(vararg data: Int) = ByteArray(16).also { p ->
        data.forEachIndexed { i, v -> p[i] = v.toByte() }
        p[15] = p.take(15).sumOf { it.toInt() and 0xFF }.toByte()
    }

    private fun values(items: List<Sample>) = items.map { it.time.toLocalTime().toString() to it.value }

    @Test fun readsHeartRateEveryFiveMinutes() {
        assertEquals(emptyList<Sample>(), parser.add(packet(0x15, 0, 24, 5)))
        val first = parser.add(packet(0x15, 1, 0x80, 0x0A, 0x57, 0x69, 61, 0, 63, 0, 0, 0, 0, 0, 0))
        assertEquals(listOf(Sample(Measure.HEART, day.atStartOfDay(), 61, false), Sample(Measure.HEART, day.atTime(0, 10), 63, false)), first)
        // The second packet carries on after the first one's nine readings
        assertEquals(listOf("00:45" to 70, "01:45" to 72), values(parser.add(packet(0x15, 2, 70, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 72))))
        assertEquals(emptyList<Sample>(), parser.add(packet(0x15, 0xFF)))
    }

    @Test fun leavesOutReadingsFromLaterThanNow() {
        parser.add(packet(0x15, 0, 24, 5))
        parser.add(packet(0x15, 1, 0x80, 0x0A, 0x57, 0x69, 61))
        // Packet 19 starts at 19:10; now is 20:00
        assertEquals(listOf("19:10" to 80, "20:00" to 82), values(parser.add(packet(0x15, 19, 80, 0, 0, 0, 0, 0, 0, 0, 0, 0, 82, 84, 86))))
    }

    @Test fun ignoresHeartRateWithoutItsFirstPacket() =
        assertEquals(emptyList<Sample>(), parser.add(packet(0x15, 2, 70, 71)))

    @Test fun readsStressEveryHalfHour() {
        val items = parser.add(packet(0x37, 1, 0, 30, 0, 0, 45))
        assertEquals(listOf(Sample(Measure.STRESS, day.atStartOfDay(), 30, false), Sample(Measure.STRESS, day.atTime(1, 30), 45, false)), items)
        assertEquals(listOf("06:00" to 50), values(parser.add(packet(0x37, 2, 50))))
    }

    @Test fun readsHrvForTheDayThatWasAskedFor() {
        parser.expectHrv(day)
        parser.expectHrv(day.minusDays(1))
        parser.add(packet(0x39, 0, 4, 30))
        assertEquals(listOf(Sample(Measure.HRV, day.atTime(0, 30), 48, false)), parser.add(packet(0x39, 1, 0, 0, 48)))
        parser.add(packet(0x39, 0, 4, 30))
        assertEquals(listOf(Sample(Measure.HRV, day.minusDays(1).atTime(23, 30), 52, false)),
            parser.add(packet(0x39, 4, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 52)))
    }

    private fun big(kind: Int, data: List<Int>) =
        (listOf(0xBC, kind, data.size and 0xFF, data.size shr 8, 0, 0) + data).map { it.toByte() }.toByteArray()

    @Test fun readsHourlyBloodOxygenSentInPieces() {
        val yesterday = listOf(1) + List(24) { h -> if (h == 3) listOf(94, 98) else listOf(0, 0) }.flatten()
        val today = listOf(0) + List(24) { h -> if (h == 7) listOf(96, 97) else listOf(0, 0) }.flatten()
        val all = big(0x2A, yesterday + today)
        assertEquals(emptyList<BandReading>(), parser.addBig(all.copyOfRange(0, 20)))
        assertEquals(emptyList<BandReading>(), parser.addBig(all.copyOfRange(20, 60)))
        assertEquals(
            listOf(BandReading.Samples(listOf(
                Sample(Measure.OXYGEN, day.minusDays(1).atTime(3, 0), 96, false), Sample(Measure.OXYGEN, day.atTime(7, 0), 97, false),
            ))),
            parser.addBig(all.copyOfRange(60, all.size)),
        )
    }

    @Test fun readsSleepAndLeavesOutTimeAwake() {
        // From 23:00 to 07:00: light 120, deep 90, awake 10, REM 60, light 140
        val night = listOf(0, 14, 1380 and 0xFF, 1380 shr 8, 420 and 0xFF, 420 shr 8, 2, 120, 3, 90, 5, 10, 4, 60, 2, 140)
        assertEquals(
            listOf(BandReading.Sleep(day.minusDays(1).atTime(23, 0), day.atTime(7, 0), Duration.ofMinutes(410))),
            parser.addBig(big(0x27, listOf(1) + night)),
        )
    }

    @Test fun ignoresDamagedLongAnswers() {
        assertEquals(emptyList<BandReading>(), parser.addBig(byteArrayOf(1, 2, 3))) // not the start of an answer
        assertEquals(emptyList<BandReading>(), parser.addBig(big(0x27, listOf(3, 0, 200, 1)))) // says more than it holds
        assertEquals(emptyList<BandReading>(), parser.addBig(big(0x2A, listOf(0, 96)))) // cut short
        assertEquals(emptyList<BandReading>(), parser.addBig(big(0x99, listOf(1, 2, 3))))
    }

    @Test fun aHalfReceivedAnswerCanBeDropped() {
        parser.addBig(big(0x27, List(40) { 0 }).copyOfRange(0, 10))
        parser.resetBig()
        val night = listOf(1, 0, 6, 0, 0, 60, 0, 2, 60)
        assertEquals(listOf(BandReading.Sleep(day.atStartOfDay(), day.atTime(1, 0), Duration.ofMinutes(60))), parser.addBig(big(0x27, night)))
    }

    @Test fun ignoresOtherPackets() {
        assertEquals(emptyList<Sample>(), parser.add(packet(0x03, 80)))
        assertEquals(emptyList<Sample>(), parser.add(byteArrayOf(0x15, 1)))
    }

}
