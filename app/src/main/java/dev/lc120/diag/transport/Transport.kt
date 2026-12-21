package dev.lc120.diag.transport

import java.io.IOException

/** A byte pipe to the OBD dongle. Classic SPP today; BLE can be a second implementation later. */
interface Transport {
    val name: String

    /** Blocks until bytes arrive. Returns the number of bytes read, or -1 when the link is closed. */
    @Throws(IOException::class)
    fun read(buffer: ByteArray): Int

    @Throws(IOException::class)
    fun write(bytes: ByteArray)

    fun close()
}
