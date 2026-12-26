package com.ferris.browser.engine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Per-site overrides: normalised hosts, null-means-inherit, clean round-trip. */
class SiteSettingsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun file() = File(tmp.root, "site-prefs.json")
    private fun store() = SiteSettings(file())

    @Test
    fun `hosts are normalised`() {
        val s = store()
        assertEquals("example.com", s.keyFor("https://www.Example.com/a/b?c=1"))
        assertEquals("example.com", s.keyFor("http://example.com:8080/x"))
        assertEquals("example.com", s.keyFor("example.com/path"))
        assertEquals("sub.example.com", s.keyFor("https://user:pw@sub.example.com/"))
        assertEquals("", s.keyFor(""))
    }

    @Test
    fun `www and bare host share one entry`() {
        val s = store()
        s.update("https://www.example.com/", SitePrefs(jsEnabled = false))
        assertFalse(s.forUrl("https://example.com/page").jsEnabled ?: true)
    }

    private fun assertFalse(v: Boolean) = org.junit.Assert.assertFalse(v)

    @Test
    fun `unset fields inherit and empty prefs remove the host`() {
        val s = store()
        assertTrue(s.forUrl("https://a.dev").isEmpty)
        s.update("a.dev", SitePrefs(desktopUa = true))
        val p = s.forUrl("https://a.dev")
        assertEquals(true, p.desktopUa)
        assertNull(p.jsEnabled)
        assertNull(p.blockerOff)
        s.update("a.dev", SitePrefs())
        assertTrue(s.hosts().isEmpty())
        s.update("b.dev", SitePrefs(jsEnabled = true))
        s.clear("b.dev")
        assertTrue(s.hosts().isEmpty())
    }

    @Test
    fun `overrides survive a reload`() {
        store().update("news.example", SitePrefs(jsEnabled = false, blockerOff = true, httpsOnly = true))
        val reloaded = SiteSettings(file()).forHost("news.example")
        assertEquals(false, reloaded.jsEnabled)
        assertEquals(true, reloaded.blockerOff)
        assertEquals(true, reloaded.httpsOnly)
        assertNull(reloaded.desktopUa)
        assertTrue(reloaded.updatedAt > 0)
    }

    @Test
    fun `corrupt files fall back to empty`() {
        file().writeText("{oops")
        assertTrue(store().hosts().isEmpty())
        // and it must still be usable afterwards
        store().update("x.dev", SitePrefs(jsEnabled = false))
        assertEquals(1, SiteSettings(file()).hosts().size)
    }

    @Test
    fun `entries are written as a flat host map`() {
        val s = store()
        s.update("a.dev", SitePrefs(jsEnabled = false))
        val root = JSONObject(file().readText())
        assertTrue(root.has("a.dev"))
        assertEquals(false, root.getJSONObject("a.dev").getBoolean("js"))
    }
}
