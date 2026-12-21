package dev.lc120.diag.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import dev.lc120.diag.session.LinkTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

/**
 * Classic Bluetooth serial (RFCOMM / SPP), the link ELMScan Toyota uses with the Vgate.
 * Callers must hold BLUETOOTH_CONNECT.
 */
class SppTransport internal constructor(
    private val socket: BluetoothSocket,
    override val name: String,
) : Transport {

    private val input = socket.inputStream
    private val output = socket.outputStream

    override fun read(buffer: ByteArray): Int = input.read(buffer)

    override fun write(bytes: ByteArray) {
        output.write(bytes)
        output.flush()
    }

    override fun close() {
        runCatching { socket.close() }
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}

/**
 * Opens an SPP link to a paired dongle. [abort] closes a socket that is still connecting, which makes
 * the blocking connect() fail at once (used by Disconnect / car session end).
 * No discovery is started, so BLUETOOTH_SCAN is not needed.
 */
@SuppressLint("MissingPermission")
class SppTarget(private val device: BluetoothDevice) : LinkTarget {
    override val address: String = device.address

    @Volatile private var pending: BluetoothSocket? = null
    @Volatile private var aborted = false

    override suspend fun open(): Transport = withContext(Dispatchers.IO) {
        val label = "${device.name ?: "?"} (${device.address})"
        try {
            SppTransport(connectSocket(device.createRfcommSocketToServiceRecord(SppTransport.SPP_UUID)), label)
        } catch (first: IOException) {
            if (aborted) throw first
            // Some clones only accept an insecure (unauthenticated) RFCOMM link.
            try {
                SppTransport(connectSocket(device.createInsecureRfcommSocketToServiceRecord(SppTransport.SPP_UUID)), label)
            } catch (second: IOException) {
                second.addSuppressed(first)
                throw second
            }
        }
    }

    private fun connectSocket(socket: BluetoothSocket): BluetoothSocket {
        pending = socket
        try {
            if (aborted) throw IOException("aborted")
            socket.connect()
            return socket
        } catch (e: IOException) {
            runCatching { socket.close() }
            throw e
        } finally {
            pending = null
        }
    }

    override fun abort() {
        aborted = true
        pending?.let { runCatching { it.close() } }
    }
}
