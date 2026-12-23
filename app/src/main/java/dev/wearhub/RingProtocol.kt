package dev.wearhub

internal val Byte.u: Int get() = toInt() and 0xFF

fun ByteArray.hex(): String = joinToString(" ") { "%02X".format(it.u) }

/** The 16-byte QRing protocol: command, up to 14 data bytes, then a checksum. */
object RingProtocol {
    private const val CMD_BATTERY = 0x03
    const val CMD_STEPS = 0x43
    private const val CMD_MEASURE = 0x69
    private const val CMD_STOP_MEASURE = 0x6A
    private const val KIND_HEART_RATE = 1

    sealed interface Message
    data class Battery(val percent: Int, val charging: Boolean) : Message
    data class HeartRate(val bpm: Int) : Message
    data class MeasureError(val code: Int) : Message
    data class Rejected(val command: Int) : Message

    val batteryRequest: ByteArray get() = packet(CMD_BATTERY)
    val stepsTodayRequest: ByteArray get() = packet(CMD_STEPS, 0, 0x0F, 0, 0x5F, 1)
    val startHeartRate: ByteArray get() = packet(CMD_MEASURE, KIND_HEART_RATE, 1)
    val stopHeartRate: ByteArray get() = packet(CMD_STOP_MEASURE, KIND_HEART_RATE, 0, 0)

    /** Safety gate: these four requests are the only bytes the app may ever send to the ring. */
    fun isAllowed(bytes: ByteArray): Boolean =
        listOf(batteryRequest, stepsTodayRequest, startHeartRate, stopHeartRate)
            .any { it.contentEquals(bytes) }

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
            command == CMD_MEASURE && p[1].u == KIND_HEART_RATE ->
                if (p[2].u != 0) MeasureError(p[2].u) else HeartRate(p[3].u)
            else -> null
        }
    }
}

data class StepTotals(val steps: Int, val metres: Int)

/** Adds up the several packets the ring sends for one day. Returns the totals on the last one. */
class StepsParser {
    private var started = false
    private var steps = 0
    private var metres = 0

    fun reset() {
        started = false
        steps = 0
        metres = 0
    }

    fun add(p: ByteArray): StepTotals? {
        if (!RingProtocol.isValid(p) || p[0].u != RingProtocol.CMD_STEPS) return null
        if (!started && p[1].u == 0xFF) return StepTotals(0, 0) // no data today
        if (p[1].u == 0xF0) { // header
            reset()
            started = true
            return null
        }
        started = true
        steps += p[9].u or (p[10].u shl 8)
        metres += p[11].u or (p[12].u shl 8)
        if (p[5].u != p[6].u - 1) return null
        return StepTotals(steps, metres).also { reset() }
    }
}
