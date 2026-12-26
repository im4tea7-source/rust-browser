package com.ferris.browser.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Downloads index: newest first, de-duplicated by DownloadManager id. */
class DownloadStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = DownloadStore(File(tmp.root, "downloads.json"))

    @Test
    fun `records survive a reload, newest first`() {
        val s = store()
        s.add(DownloadRecord(1, "a.zip", "https://x/a.zip", "application/zip", 1000))
        s.add(DownloadRecord(2, "b.pdf", "https://x/b.pdf", "application/pdf", 2000))
        val all = DownloadStore(File(tmp.root, "downloads.json")).all()
        assertEquals(2, all.size)
        assertEquals(2, all[0].id)
        assertEquals("b.pdf", all[0].fileName)
    }

    @Test
    fun `adding the same id twice keeps one row`() {
        val s = store()
        s.add(DownloadRecord(5, "a.bin", "https://x/a", "application/octet-stream", 1))
        s.add(DownloadRecord(5, "a.bin", "https://x/a", "application/octet-stream", 1))
        assertEquals(1, s.all().size)
    }

    @Test
    fun `remove and clear`() {
        val s = store()
        s.add(DownloadRecord(1, "a", "u1", "m", 1))
        s.add(DownloadRecord(2, "b", "u2", "m", 2))
        s.remove(1)
        assertEquals(listOf(2L), s.all().map { it.id })
        s.clear()
        assertTrue(s.all().isEmpty())
    }

    @Test
    fun `human sizes read sensibly`() {
        assertEquals("", DownloadStore.humanSize(0))
        assertEquals("512 B", DownloadStore.humanSize(512))
        assertEquals("2 KB", DownloadStore.humanSize(2048))
        assertEquals("1.5 MB", DownloadStore.humanSize((1.5 * 1024 * 1024).toLong()))
        assertEquals("2.00 GB", DownloadStore.humanSize(2L * 1024 * 1024 * 1024))
    }
}
