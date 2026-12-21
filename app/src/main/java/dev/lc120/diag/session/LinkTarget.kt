package dev.lc120.diag.session

import dev.lc120.diag.transport.Transport

/** Something Session can open a link to: the paired Vgate in the app, a simulated dongle in tests. */
interface LinkTarget {
    val address: String

    /** Opens the link; may block for seconds. */
    suspend fun open(): Transport

    /** Called from Disconnect while [open] may still be running: make it give up quickly. */
    fun abort()
}
