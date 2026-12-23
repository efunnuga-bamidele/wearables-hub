package dev.wearhub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RingProtocolTest {
    private fun packet(vararg data: Int) = ByteArray(16).also { p ->
        data.forEachIndexed { i, v -> p[i] = v.toByte() }
        p[15] = p.take(15).sumOf { it.toInt() and 0xFF }.toByte()
    }

    @Test fun requestsHaveTheExpectedBytes() {
        assertEquals("03 00 00 00 00 00 00 00 00 00 00 00 00 00 00 03", RingProtocol.batteryRequest.hex())
        assertEquals("43 00 0F 00 5F 01 00 00 00 00 00 00 00 00 00 B2", RingProtocol.stepsTodayRequest.hex())
        assertEquals("69 01 01 00 00 00 00 00 00 00 00 00 00 00 00 6B", RingProtocol.startHeartRate.hex())
        assertEquals("6A 01 00 00 00 00 00 00 00 00 00 00 00 00 00 6B", RingProtocol.stopHeartRate.hex())
    }

    @Test fun onlyRequestsForReadingsAreAllowed() {
        val day = LocalDate.of(2026, 1, 2)
        val allowed = listOf(RingProtocol.batteryRequest, RingProtocol.startHeartRate, RingProtocol.stopHeartRate,
            RingProtocol.stressRequest, RingProtocol.oxygenRequest, RingProtocol.sleepRequest, RingProtocol.heartRequest(day)) +
            (0..6).flatMap { listOf(RingProtocol.stepsRequest(it), RingProtocol.hrvRequest(it)) }
        allowed.forEach { assertTrue(it.hex(), RingProtocol.isAllowed(it)) }
        // A lone command byte passes only for the four that ask for readings
        for (command in 0..255) {
            if (command !in setOf(0x03, 0x15, 0x37, 0x39)) assertFalse("0x%02X".format(command), RingProtocol.isAllowed(packet(command)))
        }
        val refused = listOf(
            packet(0x01, 0x26, 0x01, 0x02), // set the clock
            packet(0x08, 1), // power off
            packet(0xFF, 0x66, 0x66), // factory reset
            packet(0x16, 2, 1, 5), packet(0x2C, 2, 1), packet(0x36, 2, 1), packet(0x38, 2, 1), // change settings
            packet(0x16, 1), packet(0x21, 1), // even reading the settings isn't needed
            packet(0x43, 7, 0x0F, 0, 0x5F, 1), // further back than a week
            packet(0x39, 7), packet(0x15, 1, 2, 3, 4, 9), packet(0x69, 2, 1), packet(0x50, 0x55, 0xAA),
            RingProtocol.batteryRequest.copyOf(15), RingProtocol.batteryRequest.also { it[15] = 0 },
            byteArrayOf(0xBC.toByte(), 0x2B, 1, 0, -1, 0, -1), byteArrayOf(0xBC.toByte(), 0x27, 2, 0, -1, 0, -1),
            byteArrayOf(0xBC.toByte(), 0x27), ByteArray(7), ByteArray(0),
        )
        refused.forEach { assertFalse(it.hex(), RingProtocol.isAllowed(it)) }
    }

    @Test fun historyRequestsHaveTheExpectedBytes() {
        // 2026-01-02 00:00 counted as if local time were UTC is 0x69570A80, sent lowest byte first
        assertEquals("15 80 0A 57 69 00 00 00 00 00 00 00 00 00 00 5F", RingProtocol.heartRequest(LocalDate.of(2026, 1, 2)).hex())
        assertEquals("39 02 00 00 00 00 00 00 00 00 00 00 00 00 00 3B", RingProtocol.hrvRequest(2).hex())
        assertEquals("BC 2A 01 00 FF 00 FF", RingProtocol.oxygenRequest.hex())
        assertEquals("BC 27 01 00 FF 00 FF", RingProtocol.sleepRequest.hex())
    }

    @Test fun readsBatteryAndStepNews() {
        assertEquals(RingProtocol.Battery(87, false), RingProtocol.parse(packet(0x73, 0x0C, 87)))
        assertEquals(RingProtocol.LiveSteps(2329, 1650), RingProtocol.parse(packet(0x73, 0x12, 0, 0x09, 0x19, 0, 0, 0, 0, 0x06, 0x72)))
    }

    @Test fun readsBatteryAndCharging() {
        assertEquals(RingProtocol.Battery(82, false), RingProtocol.parse(packet(0x03, 82)))
        assertEquals(RingProtocol.Battery(100, true), RingProtocol.parse(packet(0x03, 100, 1)))
        assertNull(RingProtocol.parse(packet(0x03, 101)))
    }

    @Test fun readsHeartRateAndErrors() {
        assertEquals(RingProtocol.HeartRate(70), RingProtocol.parse(packet(0x69, 1, 0, 70)))
        assertEquals(RingProtocol.MeasureError(2), RingProtocol.parse(packet(0x69, 1, 2)))
    }

    @Test fun measuresBloodOxygenOnRequest() {
        assertEquals("69 03 01 00 00 00 00 00 00 00 00 00 00 00 00 6D", RingProtocol.startOxygen.hex())
        assertEquals("6A 03 00 00 00 00 00 00 00 00 00 00 00 00 00 6D", RingProtocol.stopOxygen.hex())
        assertTrue(RingProtocol.isAllowed(RingProtocol.startOxygen))
        assertTrue(RingProtocol.isAllowed(RingProtocol.stopOxygen))
        assertEquals(RingProtocol.Oxygen(97), RingProtocol.parse(packet(0x69, 3, 0, 97)))
        assertEquals(RingProtocol.MeasureError(1), RingProtocol.parse(packet(0x69, 3, 1)))
        // Other kinds of measurement, such as blood pressure, stay refused
        for (kind in listOf(2, 4, 5, 7, 8, 9, 10)) assertFalse("$kind", RingProtocol.isAllowed(packet(0x69, kind, 1)))
    }

    @Test fun readsRejectedCommand() =
        assertEquals(RingProtocol.Rejected(0x43), RingProtocol.parse(packet(0xC3)))

    @Test fun ignoresDamagedPackets() {
        val bad = packet(0x03, 50).also { it[15] = 0 }
        assertNull(RingProtocol.parse(bad))
        assertNull(RingProtocol.parse(byteArrayOf(3, 50)))
    }

    @Test fun addsUpStepPackets() {
        val p = StepsParser()
        assertNull(p.add(packet(0x43, 0xF0, 2)))
        assertNull(p.add(packet(0x43, 0x26, 0x12, 0x23, 32, 0, 2, 0, 0, 0x2C, 0x01, 200, 0)))
        assertEquals(
            StepTotals(400, 270, LocalDate.of(2026, 12, 23)),
            p.add(packet(0x43, 0x26, 0x12, 0x23, 36, 1, 2, 0, 0, 100, 0, 70, 0)),
        )
    }

    @Test fun addsUpCaloriesCountedInTens() {
        val p = StepsParser()
        p.add(packet(0x43, 0xF0, 1, 1))
        // 30,000 units of ten calories is 300 kcal
        assertEquals(StepTotals(100, 70, LocalDate.of(2026, 12, 23), 300), p.add(packet(0x43, 0x26, 0x12, 0x23, 36, 0, 1, 0x30, 0x75, 100, 0, 70, 0)))
    }

    @Test fun noStepsTodayIsZero() =
        assertEquals(StepTotals(0, 0), StepsParser().add(packet(0x43, 0xFF)))
}
