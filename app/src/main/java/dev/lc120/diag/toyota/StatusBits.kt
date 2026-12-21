package dev.lc120.diag.toyota

/**
 * Meanings found in the Toyota status blocks (FINDINGS.md, "Status bits decoded"). Each function takes the
 * data bytes after `61 xx` and returns null when the block is too short or the value is not one we know.
 */
object StatusBits {

    /** `21D3` byte 5, bits 0–1: 0 released, 2 part-way, 3 pressed fully (two clutch switches). */
    fun clutch(d3: IntArray): Int? = d3.getOrNull(4)?.and(0x03)

    /** True while the clutch pedal is down at all. */
    fun clutchIn(d3: IntArray): Boolean? = clutch(d3)?.let { it != 0 }

    /** `21D3` byte 1: road speed in km/h. */
    fun roadSpeed(d3: IntArray): Int? = d3.getOrNull(0)

    /** `21EE` byte 2 bit 2: the accelerator idle contact (foot off the pedal). */
    fun accelReleased(ee: IntArray): Boolean? = ee.getOrNull(1)?.let { it and 0x04 != 0 }

    /** `21EA` byte 3: 0x50 while warming up, 0x92 once the ECU counts the engine warm (coolant ≈ 71 °C). */
    fun warm(ea: IntArray): Boolean? = when (ea.getOrNull(2)) {
        0x50 -> false
        0x92 -> true
        else -> null
    }

    /** "00 0A 03" → bytes; null when it is not plain hex. */
    fun parse(raw: String): IntArray? = runCatching {
        raw.trim().split(Regex("\\s+")).map { it.toInt(16) }.toIntArray()
    }.getOrNull()?.takeIf { it.isNotEmpty() }
}
