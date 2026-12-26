package com.ferris.browser.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Session persistence: the tab list must survive a restart byte-exactly. */
class SessionStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = SessionStore(File(tmp.root, "session.json"))

    @Test
    fun `round trips tabs and the active index`() {
        val s = store()
        s.save(
            listOf(
                SavedTab("https://a.example/", "A", startPage = false, pinned = true),
                SavedTab("https://b.example/x?y=1", "B", startPage = false, pinned = false),
                SavedTab("https://c.example/", "", startPage = true, pinned = false),
            ),
            activeIndex = 1,
        )
        val loaded = s.load()
        assertNotNull(loaded)
        assertEquals(3, loaded!!.tabs.size)
        assertEquals(1, loaded.activeIndex)
        assertEquals("https://b.example/x?y=1", loaded.tabs[1].url)
        assertEquals("A", loaded.tabs[0].title)
        assertTrue(loaded.tabs[0].pinned)
        assertTrue(loaded.tabs[2].startPage)
        assertTrue(loaded.savedAt > 0)
    }

    @Test
    fun `missing file loads as null`() {
        assertNull(store().load())
    }

    @Test
    fun `saving an empty list deletes the session`() {
        val s = store()
        s.save(listOf(SavedTab("https://a.example/", "A", false, false)), 0)
        assertNotNull(s.load())
        s.save(emptyList(), 0)
        assertNull(s.load())
    }

    @Test
    fun `active index is clamped and corrupt files are ignored`() {
        val s = store()
        s.save(listOf(SavedTab("https://a.example/", "A", false, false)), activeIndex = 7)
        assertEquals(0, s.load()!!.activeIndex)

        File(tmp.root, "session.json").writeText("{not json")
        assertNull(s.load())
    }
}
