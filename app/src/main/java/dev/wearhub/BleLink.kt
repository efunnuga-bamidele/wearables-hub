package dev.wearhub

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID

fun shortUuid(s: String): UUID = UUID.fromString("0000$s-0000-1000-8000-00805f9b34fb")

object Ids {
    val RING_SERVICE: UUID = UUID.fromString("6e40fff0-b5a3-f393-e0a9-e50e24dcca9e")
    val RING_WRITE: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
    val RING_NOTIFY: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
    val RING_BIG_SERVICE: UUID = UUID.fromString("de5bf728-d711-4e47-af26-65e3012a5dc7")
    val RING_BIG_NOTIFY: UUID = UUID.fromString("de5bf729-d711-4e47-af26-65e3012a5dc7")
    val RING_BIG_WRITE: UUID = UUID.fromString("de5bf72a-d711-4e47-af26-65e3012a5dc7")
    val BATTERY_SERVICE: UUID = shortUuid("180f")
    val BATTERY_LEVEL: UUID = shortUuid("2a19")
    val BAND_SERVICE: UUID = UUID.fromString("4cdabaa0-2cea-c0c1-b38d-a0481ae60a97")
    val CCCD: UUID = shortUuid("2902")
}

fun BluetoothGattCharacteristic.has(property: Int): Boolean = properties and property != 0

fun BluetoothGattCharacteristic.describe(): String = listOf(
    BluetoothGattCharacteristic.PROPERTY_READ to "READ",
    BluetoothGattCharacteristic.PROPERTY_WRITE to "WRITE",
    BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE to "WRITE NO RESPONSE",
    BluetoothGattCharacteristic.PROPERTY_NOTIFY to "NOTIFY",
    BluetoothGattCharacteristic.PROPERTY_INDICATE to "INDICATE",
).filter { has(it.first) }.joinToString { it.second }

/**
 * One Bluetooth connection. Runs one operation at a time, and only touches [allowedServices],
 * and only sends what [RingProtocol.isAllowed] accepts. All callbacks arrive on the main thread.
 */
@SuppressLint("MissingPermission") // MainActivity asks for BLUETOOTH_CONNECT first
class BleLink(
    private val context: Context,
    private val device: BluetoothDevice,
    private val allowedServices: Set<UUID>,
    private val listener: Listener,
) {
    val address: String get() = device.address

    interface Listener {
        fun onReady(link: BleLink)
        fun onData(characteristic: UUID, value: ByteArray, notified: Boolean)
        fun onClosed(reason: String)
        fun onNote(text: String)
    }

    private class Op(val name: String, val run: (BluetoothGatt) -> Boolean)

    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Op>()
    private var gatt: BluetoothGatt? = null
    private var current: Op? = null
    private var closed = false
    private val opTimeout = Runnable { finishOp("timed out") }
    private val connectTimeout = Runnable { fail("Couldn't connect. Is it nearby and charged?") }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (closed) return
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                if (!g.discoverServices()) fail("Couldn't read the device's services")
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                fail("Disconnected (status $status)")
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (closed) return
            main.removeCallbacks(connectTimeout)
            if (status == BluetoothGatt.GATT_SUCCESS) listener.onReady(this@BleLink)
            else fail("Couldn't read the device's services (status $status)")
        }

        override fun onCharacteristicRead(
            g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int,
        ) = onRead(c, value, status)

        @Deprecated("Used before Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < 33) onRead(c, c.value ?: ByteArray(0), status)
        }

        private fun onRead(c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            if (closed) return
            if (status == BluetoothGatt.GATT_SUCCESS) listener.onData(c.uuid, value, false)
            finishOp(status)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray,
        ) {
            if (!closed) listener.onData(c.uuid, value, true)
        }

        @Deprecated("Used before Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33 && !closed) {
                listener.onData(c.uuid, c.value?.copyOf() ?: return, true)
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) =
            finishOp(status)

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) =
            finishOp(status)
    }

    fun connect() {
        main.postDelayed(connectTimeout, 20_000)
        gatt = device.connectGatt(
            context, false, callback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, main,
        )
        if (gatt == null) fail("Bluetooth is unavailable")
    }

    fun close() {
        if (closed) return
        closed = true
        main.removeCallbacks(connectTimeout)
        main.removeCallbacks(opTimeout)
        queue.clear()
        gatt?.disconnect()
        gatt?.close()
        gatt = null
    }

    private fun fail(reason: String) {
        if (closed) return
        close()
        listener.onClosed(reason)
    }

    fun service(id: UUID): BluetoothGattService? =
        if (id in allowedServices) gatt?.getService(id) else null

    fun read(c: BluetoothGattCharacteristic) {
        if (c.service.uuid !in allowedServices) return
        enqueue(Op("read ${c.uuid}") { it.readCharacteristic(c) })
    }

    @Suppress("DEPRECATION")
    fun subscribe(c: BluetoothGattCharacteristic) {
        if (c.service.uuid !in allowedServices) return
        val value = when {
            c.has(BluetoothGattCharacteristic.PROPERTY_NOTIFY) -> BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            c.has(BluetoothGattCharacteristic.PROPERTY_INDICATE) -> BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            else -> return
        }
        enqueue(Op("subscribe ${c.uuid}") { g ->
            val d = c.getDescriptor(Ids.CCCD)
            if (!g.setCharacteristicNotification(c, true) || d == null) {
                false
            } else if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(d, value) == BluetoothStatusCodes.SUCCESS
            } else {
                d.value = value
                g.writeDescriptor(d)
            }
        })
    }

    /** The only method that writes data to a device. It refuses anything not on the approved list. */
    @Suppress("DEPRECATION")
    fun sendToRing(packet: ByteArray) {
        require(RingProtocol.isAllowed(packet)) { "Refusing unapproved ring command" }
        val c = if (RingProtocol.isBig(packet)) service(Ids.RING_BIG_SERVICE)?.getCharacteristic(Ids.RING_BIG_WRITE)
        else service(Ids.RING_SERVICE)?.getCharacteristic(Ids.RING_WRITE)
        if (c == null) return
        val type = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        enqueue(Op("ring request") { g ->
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, packet, type) == BluetoothStatusCodes.SUCCESS
            } else {
                c.writeType = type
                c.value = packet
                g.writeCharacteristic(c)
            }
        })
    }

    private fun enqueue(op: Op) {
        if (closed) return
        queue.addLast(op)
        next()
    }

    private fun next() {
        val g = gatt ?: return
        if (current != null) return
        val op = queue.removeFirstOrNull() ?: return
        current = op
        main.postDelayed(opTimeout, 6_000)
        if (!op.run(g)) finishOp("could not start")
    }

    private fun finishOp(status: Int) =
        finishOp(if (status == BluetoothGatt.GATT_SUCCESS) null else "failed (status $status)")

    private fun finishOp(problem: String?) {
        main.removeCallbacks(opTimeout)
        val op = current ?: return
        current = null
        if (problem != null) listener.onNote("${op.name}: $problem")
        main.post { next() }
    }
}
