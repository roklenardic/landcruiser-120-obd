package dev.lc120.diag.toyota

/**
 * Meanings found in the Toyota status blocks (FINDINGS.md, "Status bits decoded"). Each function takes the
 * data bytes after `61 xx` and returns null when the block is too short.
 */
object StatusBits {

    /** `21E6` byte 1 bit 5: the A/C signal. It cycles on and off like the compressor clutch. */
    fun acCompressor(e6: IntArray): Boolean? = e6.getOrNull(0)?.let { it and 0x20 != 0 }

    /** `21E6` byte 1 bit 2: the stop-light (brake pedal) switch. */
    fun brake(e6: IntArray): Boolean? = e6.getOrNull(0)?.let { it and 0x04 != 0 }

    /** `21D3` byte 5 bits 0–1: stop-light switches 1 and 2, the brake again (cruise-control block). */
    fun brakeSwitches(d3: IntArray): Int? = d3.getOrNull(4)?.and(0x03)

    /** `21D3` byte 1: road speed in km/h (cruise-control speed). */
    fun roadSpeed(d3: IntArray): Int? = d3.getOrNull(0)

    /** `21EE` byte 1 bit 3: the EGR vacuum switching valve. */
    fun egrValve(ee: IntArray): Boolean? = ee.getOrNull(0)?.let { it and 0x08 != 0 }

    /** `21EE` byte 2 bit 2: set whenever the accelerator reads 0 % (found in our drives; not in ELMScan's list). */
    fun accelReleased(ee: IntArray): Boolean? = ee.getOrNull(1)?.let { it and 0x04 != 0 }

    /** "00 0A 03" → bytes; null when it is not plain hex. */
    fun parse(raw: String): IntArray? = runCatching {
        raw.trim().split(Regex("\\s+")).map { it.toInt(16) }.toIntArray()
    }.getOrNull()?.takeIf { it.isNotEmpty() }
}
