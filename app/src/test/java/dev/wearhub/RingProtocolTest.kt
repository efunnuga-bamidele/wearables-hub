package dev.wearhub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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

    @Test fun onlyTheFourApprovedRequestsAreAllowed() {
        assertTrue(RingProtocol.isAllowed(RingProtocol.batteryRequest))
        assertTrue(RingProtocol.isAllowed(RingProtocol.stepsTodayRequest))
        assertTrue(RingProtocol.isAllowed(RingProtocol.startHeartRate))
        assertTrue(RingProtocol.isAllowed(RingProtocol.stopHeartRate))
        for (command in 0..255) {
            if (command != 0x03) assertFalse("0x%02X".format(command), RingProtocol.isAllowed(packet(command)))
        }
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
            StepTotals(400, 270),
            p.add(packet(0x43, 0x26, 0x12, 0x23, 36, 1, 2, 0, 0, 100, 0, 70, 0)),
        )
    }

    @Test fun noStepsTodayIsZero() =
        assertEquals(StepTotals(0, 0), StepsParser().add(packet(0x43, 0xFF)))
}
