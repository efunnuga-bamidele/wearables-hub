package dev.wearhub

import java.time.LocalDate
import java.time.ZoneOffset

internal val Byte.u: Int get() = toInt() and 0xFF

fun ByteArray.hex(): String = joinToString(" ") { "%02X".format(it.u) }

/** The ring's messages: see docs/RING-PROTOCOL.md. */
object RingProtocol {
    private const val CMD_BATTERY = 0x03
    const val CMD_HEART_HISTORY = 0x15
    const val CMD_STRESS_HISTORY = 0x37
    const val CMD_HRV_HISTORY = 0x39
    const val CMD_STEPS = 0x43
    private const val CMD_MEASURE = 0x69
    private const val CMD_STOP_MEASURE = 0x6A
    private const val CMD_NEWS = 0x73
    private const val KIND_HEART_RATE = 1
    private const val KIND_OXYGEN = 3
    const val BIG = 0xBC
    const val BIG_SLEEP = 0x27
    const val BIG_OXYGEN = 0x2A
    const val MAX_DAYS_AGO = 6

    sealed interface Message
    data class Battery(val percent: Int, val charging: Boolean) : Message
    data class HeartRate(val bpm: Int) : Message
    data class Oxygen(val percent: Int) : Message
    data class LiveSteps(val steps: Int, val metres: Int) : Message
    data class MeasureError(val code: Int) : Message
    data class Rejected(val command: Int) : Message

    val batteryRequest: ByteArray get() = packet(CMD_BATTERY)
    val stepsTodayRequest: ByteArray get() = stepsRequest(0)
    val startHeartRate: ByteArray get() = packet(CMD_MEASURE, KIND_HEART_RATE, 1)
    val stopHeartRate: ByteArray get() = packet(CMD_STOP_MEASURE, KIND_HEART_RATE, 0, 0)
    val startOxygen: ByteArray get() = packet(CMD_MEASURE, KIND_OXYGEN, 1)
    val stopOxygen: ByteArray get() = packet(CMD_STOP_MEASURE, KIND_OXYGEN, 0, 0)
    val stressRequest: ByteArray get() = packet(CMD_STRESS_HISTORY)
    val oxygenRequest: ByteArray get() = bigRequest(BIG_OXYGEN)
    val sleepRequest: ByteArray get() = bigRequest(BIG_SLEEP)

    fun stepsRequest(daysAgo: Int): ByteArray = packet(CMD_STEPS, daysAgo, 0x0F, 0, 0x5F, 1)
    fun hrvRequest(daysAgo: Int): ByteArray = packet(CMD_HRV_HISTORY, daysAgo, 0, 0, 0)

    /** The ring counts seconds as if its local time were UTC. */
    fun heartRequest(day: LocalDate): ByteArray {
        val t = day.atStartOfDay().toEpochSecond(ZoneOffset.UTC)
        return packet(CMD_HEART_HISTORY, *IntArray(4) { (t shr (8 * it)).toInt() and 0xFF })
    }

    private fun bigRequest(kind: Int) = intArrayOf(BIG, kind, 1, 0, 0xFF, 0, 0xFF).map { it.toByte() }.toByteArray()

    /**
     * Safety gate: the app can only send the ring these requests. They ask for readings, or start and
     * stop a heart rate measurement. Settings, resets and firmware updates can never pass.
     */
    fun isAllowed(bytes: ByteArray): Boolean {
        val fixed = listOf(batteryRequest, startHeartRate, stopHeartRate, startOxygen, stopOxygen, stressRequest, oxygenRequest, sleepRequest) +
            (0..MAX_DAYS_AGO).flatMap { listOf(stepsRequest(it), hrvRequest(it)) }
        if (fixed.any { it.contentEquals(bytes) }) return true
        // Heart history: the same shape whichever day it asks for
        return bytes.size == 16 && bytes[0].u == CMD_HEART_HISTORY && isValid(bytes) && (5..14).all { bytes[it].u == 0 }
    }

    /** The two longer requests go to the ring's second service. */
    fun isBig(bytes: ByteArray) = bytes.size == 7

    private fun packet(command: Int, vararg data: Int): ByteArray {
        val p = ByteArray(16)
        p[0] = command.toByte()
        data.forEachIndexed { i, v -> p[i + 1] = v.toByte() }
        p[15] = checksum(p)
        return p
    }

    private fun checksum(p: ByteArray): Byte = p.take(15).sumOf { it.u }.toByte()

    fun isValid(p: ByteArray): Boolean = p.size == 16 && p[15] == checksum(p)

    fun parse(p: ByteArray): Message? {
        if (!isValid(p)) return null
        val command = p[0].u
        return when {
            command and 0x80 != 0 -> Rejected(command and 0x7F)
            command == CMD_BATTERY && p[1].u <= 100 -> Battery(p[1].u, p[2].u != 0)
            command == CMD_NEWS && p[1].u == 0x0C && p[2].u in 1..100 -> Battery(p[2].u, p[3].u != 0)
            command == CMD_NEWS && p[1].u == 0x12 -> LiveSteps(be24(p, 2), be24(p, 8))
            command == CMD_MEASURE && p[1].u == KIND_HEART_RATE ->
                if (p[2].u != 0) MeasureError(p[2].u) else HeartRate(p[3].u)
            command == CMD_MEASURE && p[1].u == KIND_OXYGEN ->
                if (p[2].u != 0) MeasureError(p[2].u) else Oxygen(p[3].u)
            else -> null
        }
    }

    private fun be24(p: ByteArray, i: Int) = (p[i].u shl 16) or (p[i + 1].u shl 8) or p[i + 2].u
}

/** [day] is null when the ring has nothing for the day it was asked about. */
data class StepTotals(val steps: Int, val metres: Int, val day: LocalDate? = null, val kcal: Int = 0)

/** Adds up the several packets the ring sends for one day. Returns the totals on the last one. */
class StepsParser {
    private var started = false
    private var steps = 0
    private var metres = 0
    private var calories = 0
    private var timesTen = false

    fun reset() {
        started = false
        steps = 0
        metres = 0
        calories = 0
    }

    fun add(p: ByteArray): StepTotals? {
        if (!RingProtocol.isValid(p) || p[0].u != RingProtocol.CMD_STEPS) return null
        if (!started && p[1].u == 0xFF) return StepTotals(0, 0) // no data
        if (p[1].u == 0xF0) { // header
            reset()
            started = true
            timesTen = p[3].u == 1 // newer rings count calories in tens
            return null
        }
        started = true
        steps += p[9].u or (p[10].u shl 8)
        metres += p[11].u or (p[12].u shl 8)
        calories += (p[7].u or (p[8].u shl 8)) * if (timesTen) 10 else 1
        if (p[5].u != p[6].u - 1) return null
        // The date is written so that 0x26 means 26
        val day = runCatching { LocalDate.of(2000 + "%02X".format(p[1].u).toInt(), "%02X".format(p[2].u).toInt(), "%02X".format(p[3].u).toInt()) }
        return StepTotals(steps, metres, day.getOrNull(), Math.round(calories / 1000f)).also { reset() }
    }
}
