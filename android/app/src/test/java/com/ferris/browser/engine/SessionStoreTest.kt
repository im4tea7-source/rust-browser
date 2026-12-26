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
    fun `round trips tab groups and membership`() {
        val s = store()
        s.save(
            listOf(
                SavedTab("https://a.example/", "A", false, false, groupId = 7),
                SavedTab("https://b.example/", "B", false, false, groupId = 7),
                SavedTab("https://c.example/", "C", false, false),
            ),
            activeIndex = 0,
            groups = listOf(SavedGroup(7, "Research", colorIndex = 3, collapsed = true)),
        )
        val loaded = s.load()!!
        assertEquals(1, loaded.groups.size)
        val g = loaded.groups[0]
        assertEquals(7L, g.id)
        assertEquals("Research", g.name)
        assertEquals(3, g.colorIndex)
        assertTrue(g.collapsed)
        assertEquals(7L, loaded.tabs[0].groupId)
        assertEquals(7L, loaded.tabs[1].groupId)
        assertNull(loaded.tabs[2].groupId)
    }

    @Test
    fun `old sessions without groups still load`() {
        val f = File(tmp.root, "session.json")
        f.writeText(
            """{"savedAt":1,"activeIndex":0,"tabs":[{"url":"https://a.example/","title":"A"}]}""",
        )
        val loaded = SessionStore(f).load()!!
        assertEquals(1, loaded.tabs.size)
        assertTrue(loaded.groups.isEmpty())
        assertNull(loaded.tabs[0].groupId)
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
