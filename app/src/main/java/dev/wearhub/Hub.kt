package dev.wearhub

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

enum class Status { OFF, CONNECTING, ON }

/** The ring and band connections, their latest readings and the saved history. Use from the main thread. */
@OptIn(ExperimentalCoroutinesApi::class)
class Hub(private val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var ringStatus by mutableStateOf(Status.OFF); private set
    var ringMessage by mutableStateOf<String?>(null); private set
    var ringBattery by mutableStateOf<RingProtocol.Battery?>(null); private set
    var steps by mutableStateOf<StepTotals?>(null); private set
    var heartRate by mutableStateOf<Int?>(null); private set
    var measuring by mutableStateOf(false); private set

    /** What the ring was last asked to measure. */
    var measuringWhat by mutableStateOf(Measure.HEART); private set
    var ringOxygen by mutableStateOf<Int?>(null); private set
    var syncing by mutableStateOf(false); private set

    var bandStatus by mutableStateOf(Status.OFF); private set
    var bandMessage by mutableStateOf<String?>(null); private set
    var bandBattery by mutableStateOf<Int?>(null); private set
    var capturing by mutableStateOf(false); private set
    var bandPackets by mutableStateOf(0); private set

    /** Band readings since the app was opened. [history] keeps the saved ones. */
    val bandReadings = mutableStateMapOf<Measure, List<Sample>>()
    var bandActivity by mutableStateOf<BandReading.Activity?>(null); private set
    var bandSleep by mutableStateOf<BandReading.Sleep?>(null); private set

    val history = HistoryStore(app)
    var historyCount by mutableStateOf(0); private set
    var historyMessage by mutableStateOf<String?>(null); private set

    /** Goes up whenever the saved history changes, so the charts know to reload. */
    var historyVersion by mutableStateOf(0); private set

    val log = mutableStateListOf<String>()

    private val settings = app.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
    var stepGoal by mutableStateOf(settings.getInt("step_goal", 7_000)); private set

    fun changeStepGoal(by: Int) {
        stepGoal = (stepGoal + by).coerceIn(1_000, 40_000)
        settings.edit().putInt("step_goal", stepGoal).apply()
    }

    private val places = app.getSharedPreferences("devices", android.content.Context.MODE_PRIVATE)
    private var ring: BleLink? = null
    private var band: BleLink? = null
    private var measureJob: Job? = null
    private var syncJob: Job? = null
    private var ringHistory = RingHistoryParser()
    private var stepsDay: LocalDate = LocalDate.now()
    private val savedMinute = HashMap<Measure, LocalDateTime>()
    private val oneAtATime = Dispatchers.IO.limitedParallelism(1)
    private val stepsParser = StepsParser()
    private var bandParser = BandParser()
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    init { save { } }

    /** Runs database work in the background, one job at a time, then refreshes the charts. */
    private fun save(done: String? = null, work: (HistoryStore) -> Unit) {
        scope.launch {
            val result = withContext(oneAtATime) { runCatching { work(history); history.count() } }
            result.onSuccess { historyCount = it; if (done != null) historyMessage = done }
                .onFailure { historyMessage = "Couldn't update the history: ${it.message}" }
            historyVersion++
        }
    }

    fun exportHistory(uri: Uri) = save("Exported") { h ->
        checkNotNull(app.contentResolver.openOutputStream(uri, "wt")) { "the file couldn't be opened" }
            .bufferedWriter().use { w -> h.exportCsv { w.write(it) } }
    }

    fun deleteHistory() = save("History deleted") { it.deleteAll() }

    /** Reloads the screens after the saved readings were changed from outside. */
    fun refreshHistory() = save { }

    private fun note(source: String, text: String) {
        if (log.size >= MAX_LOG) log.removeAt(0)
        log.add("${LocalTime.now().format(clock)} $source $text")
    }

    fun clearLog() {
        log.clear()
        bandPackets = 0
    }

    fun logText(): String = log.joinToString("\n")

    /**
     * Finds a device three ways: in the phone's paired list, among the devices another app (such as FitPro)
     * is connected to right now, and at the address it had the last time it connected here.
     */
    @SuppressLint("MissingPermission")
    private fun paired(remember: String, matches: (String) -> Boolean): Result<BluetoothDevice> {
        if (Build.VERSION.SDK_INT >= 31 &&
            app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return Result.failure(Exception("Allow Bluetooth in the app first: tap Connect there once"))
        val manager = app.getSystemService(BluetoothManager::class.java)
        val adapter = manager?.adapter
        if (adapter == null || !adapter.isEnabled) return Result.failure(Exception("Turn on Bluetooth first"))
        val device = adapter.bondedDevices.firstOrNull { matches(it.name ?: "") }
            ?: runCatching { manager.getConnectedDevices(BluetoothProfile.GATT) }.getOrNull()?.firstOrNull { matches(it.name ?: "") }
            ?: places.getString(remember, null)?.let { runCatching { adapter.getRemoteDevice(it) }.getOrNull() }
            ?: return Result.failure(Exception("Not found. Pair it in the phone's Bluetooth settings, or open its own app so it connects, then try again"))
        return Result.success(device)
    }

    private fun rememberPlace(key: String, link: BleLink?) {
        link?.address?.let { places.edit().putString(key, it).apply() }
    }

    // Ring

    fun connectRing() {
        if (ringStatus != Status.OFF) return
        ringMessage = null
        val device = paired("ring") { it.startsWith("R04_") }.getOrElse { ringMessage = it.message; return }
        ringStatus = Status.CONNECTING
        val link = BleLink(app, device, setOf(Ids.RING_SERVICE, Ids.RING_BIG_SERVICE), ringListener)
        ring = link
        link.connect()
    }

    fun disconnectRing() {
        val link = ring ?: return
        val wasMeasuring = measuring
        syncJob?.cancel()
        stopHeartRate()
        ring = null
        ringStatus = Status.OFF
        if (wasMeasuring) {
            // Give the stop request time to reach the ring
            scope.launch { delay(500); link.close() }
        } else {
            link.close()
        }
    }

    fun refreshRing() {
        val link = ring ?: return
        syncJob?.cancel()
        syncJob = scope.launch {
            var full = true
            while (ring === link) { // again every 10 minutes while connected
                syncRing(link, full)
                full = false
                delay(10 * 60_000)
            }
        }
    }

    /** Asks for one thing at a time, with a pause for the ring to answer. */
    private suspend fun syncRing(link: BleLink, full: Boolean) {
        syncing = true
        try {
            val today = LocalDate.now()
            suspend fun ask(packet: ByteArray, wait: Long = 1_500) {
                while (measuring) delay(1_000) // a measurement comes first
                link.sendToRing(packet)
                delay(wait)
            }
            ringHistory = RingHistoryParser()
            stepsParser.reset()
            ask(RingProtocol.batteryRequest, 500)
            for (ago in 0..if (full) RingProtocol.MAX_DAYS_AGO else 0) {
                stepsDay = today.minusDays(ago.toLong())
                ask(RingProtocol.stepsRequest(ago), 1_000)
            }
            for (ago in 0..if (full) 2 else 0) ask(RingProtocol.heartRequest(today.minusDays(ago.toLong())), 2_500)
            ask(RingProtocol.stressRequest)
            for (ago in 0..if (full) 2 else 0) {
                ringHistory.expectHrv(today.minusDays(ago.toLong()))
                ask(RingProtocol.hrvRequest(ago))
            }
            ask(RingProtocol.oxygenRequest, 2_500)
            ringHistory.resetBig()
            ask(RingProtocol.sleepRequest, 2_500)
            ringHistory.resetBig()
        } finally {
            syncing = false
        }
    }

    fun startHeartRate() = startMeasuring(Measure.HEART)

    /** Asks the ring to measure now. Heart rate keeps updating until stopped; blood oxygen stops at its first reading. */
    fun startMeasuring(what: Measure) {
        val link = ring ?: return
        if (measuring || (what != Measure.HEART && what != Measure.OXYGEN)) return
        heartRate = null
        ringOxygen = null
        ringMessage = null
        measuring = true
        measuringWhat = what
        link.sendToRing(if (what == Measure.HEART) RingProtocol.startHeartRate else RingProtocol.startOxygen)
        measureJob = scope.launch {
            delay(MEASURE_LIMIT_MS)
            if (heartRate == null && ringOxygen == null) ringMessage = "No reading. Check the ring is snug and keep still."
            stopHeartRate()
        }
    }

    fun stopHeartRate() {
        if (!measuring) return
        measuring = false
        ring?.sendToRing(if (measuringWhat == Measure.HEART) RingProtocol.stopHeartRate else RingProtocol.stopOxygen)
        val value = if (measuringWhat == Measure.HEART) heartRate else ringOxygen
        value?.takeIf { it in measuringWhat.range }?.let { v ->
            val reading = Sample(measuringWhat, LocalDateTime.now(), v, false)
            save { it.addSamples(Source.RING, listOf(reading)) }
        }
        measureJob?.cancel()
    }

    private val ringListener = object : BleLink.Listener {
        override fun onReady(link: BleLink) {
            val notify = link.service(Ids.RING_SERVICE)?.getCharacteristic(Ids.RING_NOTIFY)
            if (notify == null) {
                disconnectRing()
                ringMessage = "This ring doesn't offer the expected data service"
                return
            }
            ringStatus = Status.ON
            rememberPlace("ring", link)
            note("RING", "connected")
            link.subscribe(notify)
            link.service(Ids.RING_BIG_SERVICE)?.getCharacteristic(Ids.RING_BIG_NOTIFY)?.let(link::subscribe)
            refreshRing()
        }

        override fun onData(characteristic: UUID, value: ByteArray, notified: Boolean) {
            note("RING", value.hex())
            if (characteristic == Ids.RING_BIG_NOTIFY) {
                ringHistory.addBig(value).forEach { r ->
                    when (r) {
                        is BandReading.Samples -> save { it.addSamples(Source.RING, r.items) }
                        is BandReading.Sleep -> save { it.addSleep(Source.RING, r) }
                        is BandReading.Activity, is BandReading.Battery, is BandReading.Nights -> Unit
                    }
                }
                return
            }
            ringHistory.add(value).takeIf { it.isNotEmpty() }?.let { items -> save { it.addSamples(Source.RING, items) } }
            stepsParser.add(value)?.let { t ->
                val day = t.day ?: stepsDay
                if (day == LocalDate.now()) steps = t
                if (t.day != null) save { it.addSteps(Source.RING, t.day, t.steps, t.metres) }
            }
            when (val m = RingProtocol.parse(value)) {
                is RingProtocol.Battery -> ringBattery = m
                is RingProtocol.LiveSteps -> {
                    steps = StepTotals(m.steps, m.metres, LocalDate.now())
                    save { it.addSteps(Source.RING, LocalDate.now(), m.steps, m.metres) }
                }
                is RingProtocol.HeartRate -> if (measuring && m.bpm > 0) heartRate = m.bpm
                is RingProtocol.Oxygen -> if (measuring && m.percent in Measure.OXYGEN.range) {
                    ringOxygen = m.percent
                    stopHeartRate()
                }
                is RingProtocol.MeasureError -> if (measuring) {
                    stopHeartRate()
                    ringMessage = "The ring couldn't measure (code ${m.code}). Is it on your finger?"
                }
                // Not every ring keeps every kind of history, so this is only worth a log line
                is RingProtocol.Rejected -> note("RING", "doesn't support request 0x%02X".format(m.command))
                null -> Unit
            }
        }

        override fun onClosed(reason: String) {
            measureJob?.cancel()
            syncJob?.cancel()
            measuring = false
            ring = null
            ringStatus = Status.OFF
            ringMessage = reason
            note("RING", reason)
        }

        override fun onNote(text: String) = note("RING", text)
    }

    // Band

    fun connectBand() {
        if (bandStatus != Status.OFF) return
        bandMessage = null
        val device = paired("band") { it.equals("ACTIV FIT", ignoreCase = true) }
            .getOrElse { bandMessage = it.message; return }
        bandStatus = Status.CONNECTING
        val link = BleLink(
            app, device, setOf(Ids.BATTERY_SERVICE, Ids.BAND_SERVICE), bandListener,
        )
        band = link
        link.connect()
    }

    fun disconnectBand() {
        band?.close()
        band = null
        bandStatus = Status.OFF
        capturing = false
    }

    /** Listens to the band's undocumented service. Reads and subscribes only; never sends data. */
    fun startCapture() {
        val link = band ?: return
        if (capturing) return
        val service = link.service(Ids.BAND_SERVICE)
        if (service == null) {
            bandMessage = "The band's data service wasn't found"
            return
        }
        capturing = true
        note("BAND", "service ${service.uuid}")
        service.characteristics.forEach { note("BAND", "  ${it.uuid} [${it.describe()}]") }
        service.characteristics.forEach { c ->
            link.subscribe(c)
            if (c.has(BluetoothGattCharacteristic.PROPERTY_READ)) link.read(c)
        }
    }

    private val bandListener = object : BleLink.Listener {
        override fun onReady(link: BleLink) {
            bandStatus = Status.ON
            rememberPlace("band", link)
            bandParser = BandParser()
            note("BAND", "connected")
            val level = link.service(Ids.BATTERY_SERVICE)?.getCharacteristic(Ids.BATTERY_LEVEL)
            if (level == null) {
                bandMessage = "The band didn't offer a battery reading"
            } else {
                link.subscribe(level)
                link.read(level)
            }
            startCapture()
        }

        override fun onData(characteristic: UUID, value: ByteArray, notified: Boolean) {
            if (characteristic == Ids.BATTERY_LEVEL) {
                // Not shown: on this band it stayed at 90% while the band itself reported 77% and then 76%
                note("BAND", "standard battery service says ${value.firstOrNull()?.u}%")
                return
            }
            if (notified) {
                bandPackets++
                when (val r = bandParser.add(value)) {
                    is BandReading.Samples -> {
                        r.items.groupBy { it.measure }
                            .forEach { (m, new) -> bandReadings[m] = merge(bandReadings[m].orEmpty(), new) }
                        // Live readings come every second or two: one a minute is enough to keep
                        val keep = r.items.filter { !it.live } + r.items.filter { it.live }.mapNotNull { s ->
                            val minute = s.time.withSecond(0)
                            if (savedMinute.put(s.measure, minute) == minute) null else s.copy(time = minute, live = false)
                        }
                        if (keep.isNotEmpty()) save { it.addSamples(Source.BAND, keep) }
                    }
                    is BandReading.Battery -> bandBattery = r.percent
                    is BandReading.Activity -> {
                        bandActivity = r
                        val day = LocalDate.now()
                        save { it.addSteps(Source.BAND, day, r.steps, Math.round(r.km * 1000)) }
                    }
                    is BandReading.Nights -> {
                        r.items.forEach { n -> if (n.end >= (bandSleep?.end ?: n.end)) bandSleep = n }
                        // A night saved by an older version as one stretch with its nap is replaced
                        save { store -> r.items.forEach { store.addSleep(Source.BAND, it) } }
                    }
                    is BandReading.Sleep -> Unit
                    null -> Unit
                }
            }
            note("BAND", "${characteristic.toString().take(8)} ${if (notified) "notify" else "read"} ${value.hex()}")
        }

        override fun onClosed(reason: String) {
            band = null
            bandStatus = Status.OFF
            capturing = false
            bandMessage = reason
            note("BAND", reason)
        }

        override fun onNote(text: String) = note("BAND", text)
    }

    private companion object {
        const val MAX_LOG = 5_000
        const val MEASURE_LIMIT_MS = 60_000L
    }
}
