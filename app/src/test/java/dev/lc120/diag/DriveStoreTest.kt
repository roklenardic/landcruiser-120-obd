package dev.lc120.diag

import dev.lc120.diag.record.DriveMeta
import dev.lc120.diag.record.DriveStore
import dev.lc120.diag.record.EndReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files
import java.time.ZoneId

class DriveStoreTest {
    private val zone = ZoneId.of("Europe/Ljubljana")
    private val store = DriveStore(Files.createTempDirectory("rec").toFile().resolve("recordings"), zone)
    private val t1 = 1_797_080_000_000L // 2026-12-12 13:53 in Ljubljana
    private val t2 = t1 + 3_600_000L

    @Test fun namesFilesByLocalStartTime() {
        val f = store.newFile(t1, zone)
        assertEquals("drive-20261212-", f.name.take(15))
        assertEquals(".csv", f.name.takeLast(4))
    }

    @Test fun listsNewestFirstWithMeta() {
        val a = store.newFile(t1, zone).apply { writeText("time\n") }
        DriveMeta(t1, t1 + 1000, 2, EndReason.USER).write(store.metaFile(a))
        store.newFile(t2, zone).writeText("time\n")
        val list = store.list()
        assertEquals(listOf(t2, t1), list.map { it.startMs })
        assertNotNull(list[1].meta)
    }

    @Test fun csvWithoutMetaIsInterrupted() {
        store.newFile(t1, zone).writeText("time\n")
        assertNull(store.list().single().meta)
    }

    @Test fun deleteRemovesBoth() {
        val a = store.newFile(t1, zone).apply { writeText("time\n") }
        DriveMeta(t1, t1 + 1000, 2, EndReason.USER).write(store.metaFile(a))
        store.delete(store.list().single())
        assertFalse(a.exists())
        assertFalse(store.metaFile(a).exists())
        assertEquals(0, store.list().size)
    }
}
