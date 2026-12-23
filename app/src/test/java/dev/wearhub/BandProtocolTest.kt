package dev.wearhub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime

/** All readings here are made up. */
class BandProtocolTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private fun packet(type: Int, seq: Int, key: Int, data: ByteArray): ByteArray {
        val payload = bytes(0x0A, 0, key, data.size shr 8, data.size and 0xFF) + data
        val crc = BandParser.crc(payload, 0)
        return bytes(0xBA, type, payload.size shr 8, payload.size and 0xFF, crc shr 8, crc and 0xFF, seq shr 8, seq and 0xFF) + payload
    }

    private fun samples(r: BandReading?) = (r as BandReading.Samples).items

    @Test fun checksumMatchesTheStandardTestValue() =
        assertEquals(0x29B1, BandParser.crc("123456789".toByteArray(), 0))

    @Test fun readsHeartRateHistory() {
        val s = samples(BandParser().add(packet(0x31, 1, 0xA4, bytes(26, 1, 2, 3, 4, 5, 61, 26, 1, 2, 3, 14, 5, 64))))
        assertEquals(Sample(Measure.HEART, LocalDateTime.of(2026, 1, 2, 3, 4, 5), 61, false), s[0])
        assertEquals(64, s[1].value)
    }

    @Test fun readsFatigueMoodAndVitality() {
        val at = LocalDateTime.of(2026, 1, 2, 3, 4, 5)
        assertEquals(listOf(Sample(Measure.FATIGUE, at, 15, false)), samples(BandParser().add(packet(0x31, 1, 0xC6, bytes(26, 1, 2, 3, 4, 5, 15)))))
        // Mood is 0 while moving, which means no reading
        val mood = samples(BandParser().add(packet(0x31, 1, 0xC9, bytes(26, 1, 2, 3, 4, 5, 0, 26, 1, 2, 3, 14, 5, 61))))
        assertEquals(listOf(Sample(Measure.MOOD, at.plusMinutes(10), 61, false)), mood)
        assertEquals(listOf(Sample(Measure.MOOD, at, 84, true)), samples(BandParser().add(packet(0x21, 768, 0xBF, bytes(84, 26, 1, 2, 3, 4, 5)))))
        val days = samples(BandParser().add(packet(0x31, 1, 0xC8, bytes(26, 1, 1, 70, 26, 1, 2, 90))))
        assertEquals(listOf(Sample(Measure.VITALITY, LocalDateTime.of(2026, 1, 1, 0, 0), 70, false), Sample(Measure.VITALITY, LocalDateTime.of(2026, 1, 2, 0, 0), 90, false)), days)
        assertNull(BandParser().add(packet(0x31, 1, 0xC8, bytes(26, 1, 1))))
    }

    @Test fun readsTheBatteryLevelTheBandReports() {
        fun device(key: Int, vararg data: Int): ByteArray {
            val payload = bytes(0x04, 0, key, 0, data.size) + bytes(*data)
            val crc = BandParser.crc(payload, 0)
            return bytes(0xBA, 0x31, 0, payload.size, crc shr 8, crc and 0xFF, 0, 1) + payload
        }
        assertEquals(BandReading.Battery(76), BandParser().add(device(0x41, 76, 0)))
        assertNull(BandParser().add(device(0x41, 101, 0)))
        assertNull(BandParser().add(device(0x41, 76)))
        assertNull(BandParser().add(device(0x45, 76, 0)))
    }

    @Test fun evensOutBusyReadingsForDrawing() {
        val at = LocalDateTime.of(2026, 1, 2, 10, 0)
        val busy = listOf(60, 62, 64).mapIndexed { i, v -> Sample(Measure.HEART, at.plusMinutes(i.toLong()), v, false) } +
            Sample(Measure.HEART, at.plusMinutes(25), 80, false)
        assertEquals(listOf(at.plusMinutes(10) to 62, at.plusMinutes(30) to 80), busy.evenedOut(20).map { it.time to it.value })
        assertEquals(busy.take(1), busy.take(1).evenedOut(20))
    }

    @Test fun joinsPartsEvenWhenARecordIsCutInHalf() {
        val all = bytes(26, 1, 2, 3, 4, 5, 97, 26, 1, 2, 3, 14, 5, 98)
        val p = BandParser()
        assertNull(p.add(packet(0x71, 9, 0xAF, all.copyOf(10))))
        assertEquals(listOf(97, 98), samples(p.add(packet(0x31, 9, 0xAF, all.copyOfRange(10, 14)))).map { it.value })
    }

    @Test fun aLiveMessageDoesNotDisturbAnAnswerInParts() {
        val all = bytes(26, 1, 2, 3, 4, 5, 61, 26, 1, 2, 3, 14, 5, 64)
        val p = BandParser()
        p.add(packet(0x71, 9, 0xA4, all.copyOf(10)))
        assertEquals(70, samples(p.add(packet(0x21, 768, 0xAB, bytes(70, 0, 26, 1, 2, 3, 4, 5))))[0].value)
        assertEquals(2, samples(p.add(packet(0x31, 9, 0xA4, all.copyOfRange(10, 14)))).size)
    }

    @Test fun anUnfinishedAnswerIsDroppedWhenAnotherStarts() {
        val p = BandParser()
        p.add(packet(0x71, 1, 0xA4, bytes(26, 1, 2, 3)))
        assertEquals(1, samples(p.add(packet(0x31, 2, 0xA4, bytes(26, 1, 2, 3, 4, 5, 61)))).size)
    }

    @Test fun readsHrvAndBreathingInBothOrders() {
        val h = samples(BandParser().add(packet(0x31, 1, 0xC5, bytes(26, 1, 2, 3, 4, 5, 48, 14))))
        assertEquals(mapOf(Measure.HRV to 48, Measure.BREATHING to 14), h.associate { it.measure to it.value })
        val l = samples(BandParser().add(packet(0x21, 1, 0xBE, bytes(14, 48, 26, 1, 2, 3, 4, 5))))
        assertEquals(mapOf(Measure.HRV to 48, Measure.BREATHING to 14), l.associate { it.measure to it.value })
    }

    @Test fun readsStepsCaloriesAndDistance() {
        val r = BandParser().add(packet(0x31, 1, 0xAC, bytes(0, 0, 0x03, 0xE8, 0x42, 0x20, 0, 0, 0x3F, 0x40, 0, 0)))
        assertEquals(BandReading.Activity(1000, 40f, 0.75f), r)
    }

    @Test fun sleepCrossesMidnightAndLeavesOutTimeAwake() {
        val r = BandParser().add(packet(0x31, 1, 0xA2, bytes(26, 1, 2, 1, 23, 0, 2, 23, 30, 0, 1, 0, 1, 1, 20, 0, 6, 0, 0xFE, 0, 5)))
        assertEquals(BandReading.Nights(listOf(
            BandReading.Sleep(LocalDateTime.of(2026, 1, 2, 23, 0), LocalDateTime.of(2026, 1, 3, 6, 0), Duration.ofMinutes(400)),
        )), r)
    }

    @Test fun aNapAfterALongTimeAwakeIsItsOwnSleep() {
        // Asleep 22:30 to 05:00, awake until 09:56, then a nap until 10:28
        val r = BandParser().add(packet(0x31, 1, 0xA2, bytes(26, 1, 2, 1, 22, 30, 2, 23, 0, 0, 5, 0, 1, 9, 56, 0, 10, 28, 0xFE, 0, 5)))
        assertEquals(BandReading.Nights(listOf(
            BandReading.Sleep(LocalDateTime.of(2026, 1, 2, 22, 30), LocalDateTime.of(2026, 1, 3, 5, 0), Duration.ofMinutes(390)),
            BandReading.Sleep(LocalDateTime.of(2026, 1, 3, 9, 56), LocalDateTime.of(2026, 1, 3, 10, 28), Duration.ofMinutes(32)),
        )), r)
    }

    @Test fun ignoresDamagedEmptyAndImpossibleMessages() {
        val good = packet(0x31, 1, 0xA4, bytes(26, 1, 2, 3, 4, 5, 61))
        assertTrue(BandParser.isValid(good))
        assertFalse(BandParser.isValid(good.copyOf().also { it[14] = 9 }))
        assertNull(BandParser().add(good.copyOf(good.size - 1)))
        assertNull(BandParser().add(ByteArray(0)))
        assertNull(BandParser().add(packet(0x31, 1, 0xA4, ByteArray(0))))
        assertNull(BandParser().add(packet(0x31, 1, 0xA4, bytes(26, 13, 40, 3, 4, 5, 61))))
        assertNull(BandParser().add(packet(0x31, 1, 0xA4, bytes(26, 1, 2, 3, 4, 5, 0))))
        assertNull(BandParser().add(packet(0x31, 1, 0xA2, bytes(26, 1, 2, 1, 23, 0))))
    }

    @Test fun mergingKeepsOneSamplePerMomentInOrder() {
        fun s(minute: Int, v: Int) = Sample(Measure.HEART, LocalDateTime.of(2026, 1, 2, 3, minute), v, false)
        assertEquals(listOf(s(1, 60), s(2, 65), s(3, 70)), merge(listOf(s(3, 70), s(1, 60)), listOf(s(2, 65), s(3, 70))))
        assertEquals(listOf(s(3, 70)), merge(listOf(s(1, 60)), listOf(s(3, 70)), max = 1))
    }
}
