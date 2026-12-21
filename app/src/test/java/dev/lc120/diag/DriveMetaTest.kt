package dev.lc120.diag

import dev.lc120.diag.record.DriveMeta
import dev.lc120.diag.record.EndReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

class DriveMetaTest {
    private val dir = Files.createTempDirectory("meta").toFile()

    @Test fun roundTrip() {
        val f = dir.resolve("drive.meta")
        val m = DriveMeta(1_000L, 61_000L, 120, EndReason.CAR)
        m.write(f)
        assertEquals(m, DriveMeta.read(f))
        assertEquals("Car disconnected", EndReason.CAR.text)
    }

    @Test fun corruptReturnsNull() {
        val f = dir.resolve("bad.meta")
        f.writeText("startMs=abc\n")
        assertNull(DriveMeta.read(f))
        assertNull(DriveMeta.read(dir.resolve("missing.meta")))
    }
}
