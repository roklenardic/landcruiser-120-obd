package dev.lc120.diag

import dev.lc120.diag.record.CsvFormat
import dev.lc120.diag.record.Recording
import dev.lc120.diag.session.Reading
import dev.lc120.diag.toyota.Pids
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** One CSV row every 500 ms: fresh values only, decimal points, raw blocks as quoted bytes. */
class CsvFormatTest {
    private val zone = ZoneId.of("Europe/Ljubljana")
    private val start = LocalDateTime.of(2026, 12, 12, 17, 2, 3).atZone(zone).toInstant().toEpochMilli()
    private val now = start + 1_500
    private val raw = Recording.RAW_BLOCKS.first { it.id == 0xDF }
    private val cols = Recording.columns(setOf(raw.id))
    private val header = CsvFormat.header(cols).split(",")

    private fun cell(readings: List<Reading>, column: String, mark: String? = null): String {
        val row = CsvFormat.row(now, start, cols, readings.associateBy { it.pid.id }, mark, zone)
        return row.split(",")[header.indexOf(column)]
    }

    @Test fun headerLockedColumnsFirst() {
        val h = CsvFormat.header(Recording.columns(emptySet()))
        assertTrue(h.startsWith("time,elapsed_s,"))
        assertTrue(h.endsWith(",boost_bar,clutch,accel_released,engine_warm,mark"))
        assertTrue(h.contains("Engine speed [rpm]"))
        assertEquals(Recording.LOCKED.size + Recording.ALWAYS.size + Recording.WATCH.size + 7, h.split(",").size)
        assertTrue(h.contains("Vehicle speed [km/h]"))
        assertTrue(Recording.WATCH.all { h.contains(it.name) })
    }

    @Test fun timeAndElapsed() {
        val row = CsvFormat.row(now, start, cols, emptyMap(), null, zone).split(",")
        assertEquals("2026-12-12T17:02:04.500", row[0])
        assertEquals("1.5", row[1])
    }

    @Test fun decimalPointAndStaleBlank() {
        val v = Reading(Pids.VOLTAGE, 14.023, "36 C7", now - 500)
        val c = Reading(Pids.COOLANT, 84.0, "7C", now - 3_001)
        assertEquals("14.02", cell(listOf(v, c), "Battery voltage [V]"))
        assertEquals("", cell(listOf(v, c), "Coolant temp [°C]"))
    }

    @Test fun boostUsesOldBaro() {
        val map = Reading(Pids.MAP, 190.0, "BE", now - 200)
        val baro = Reading(Pids.BARO, 98.0, "62", now - 60_000)
        assertEquals("0.92", cell(listOf(map, baro), "boost_bar"))
        assertEquals("", cell(listOf(map, baro), "Atmospheric pressure [kPa]"))
    }

    @Test fun boostBlankWhenMapStale() {
        val map = Reading(Pids.MAP, 190.0, "BE", now - 4_000)
        val baro = Reading(Pids.BARO, 98.0, "62", now - 100)
        assertEquals("", cell(listOf(map, baro), "boost_bar"))
    }

    @Test fun rawPidWritesQuotedBytes() {
        val r = Reading(raw, null, "36 C7", now - 100, bytes = true)
        assertEquals("\"36 C7\"", cell(listOf(r), header.first { it.startsWith(raw.name) }))
    }

    @Test fun markIsQuoted() {
        val row = CsvFormat.row(now, start, cols, emptyMap(), "mark 1", zone)
        assertTrue(row.endsWith(",\"mark 1\""))
        assertTrue(CsvFormat.row(now, start, cols, emptyMap(), null, zone).endsWith(","))
    }

    @Test fun rawErrorTextIsBlank() {
        val r = Reading(raw, null, "NO DATA", now - 100)
        assertEquals("", cell(listOf(r), header.first { it.startsWith(raw.name) }))
    }

    @Test fun staleLimitPerColumn() {
        val baro = Reading(Pids.BARO, 98.0, "62", now - 10_000)
        val row = CsvFormat.row(now, start, cols, mapOf(Pids.BARO.id to baro), null, zone) { if (it == Pids.BARO) 20_000 else 3_000 }
        assertEquals("98", row.split(",")[header.indexOf("Atmospheric pressure [kPa]")])
    }

    @Test fun decodedStatusColumns() {
        val rs = listOf(
            Reading(Pids.UNKNOWN_D3, null, "0E 00 00 00 03", now, bytes = true),
            Reading(Pids.UNKNOWN_EE, null, "08 04", now, bytes = true),
            Reading(Pids.UNKNOWN_EA, null, "8D 00 92", now - 60_000, bytes = true),
        )
        assertEquals("3", cell(rs, "clutch"))
        assertEquals("1", cell(rs, "accel_released"))
        // The warm flag changes once a drive: any age counts.
        assertEquals("1", cell(rs, "engine_warm"))
        assertEquals("", cell(emptyList(), "clutch"))
    }
}
