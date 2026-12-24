package com.hkrob.autostart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReolinkLogsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val now = 1_798_070_000_000L
    private val day = 86_400L

    private fun dayFolder(daysAgo: Long): File =
        File(tmp.root, (now / 1000 - daysAgo * day).toString()).apply {
            File(this, "log").mkdirs()
            File(this, "log/com.mcu.reolink@1.txt").writeText("log")
        }

    @Test
    fun clearsOnlyFoldersOlderThanTheLimit() {
        val today = dayFolder(0)
        val limit = dayFolder(7)
        val old = dayFolder(8)
        val ancient = dayFolder(500)

        assertEquals(2, ReolinkLogs.clear(tmp.root, now))

        assertTrue(File(today, "log/com.mcu.reolink@1.txt").exists())
        assertTrue(limit.exists())
        assertFalse(old.exists())
        assertFalse(ancient.exists())
    }

    @Test
    fun leavesAnythingNotNamedAsADayAlone() {
        val other = listOf("reolink", "123", "17000000000", "1700000000x").map { tmp.newFolder(it) }
        val file = tmp.newFile("1700000000")

        assertEquals(0, ReolinkLogs.clear(tmp.root, now))

        assertTrue(other.all { it.exists() })
        assertTrue(file.exists())
    }

    @Test
    fun missingFolderIsNotAnError() {
        assertEquals(0, ReolinkLogs.clear(File(tmp.root, "nope"), now))
    }
}
