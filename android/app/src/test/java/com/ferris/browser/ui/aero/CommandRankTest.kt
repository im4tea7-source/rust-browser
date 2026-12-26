package com.ferris.browser.ui.aero

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The palette's ranking is pure string work, so it is testable on the JVM. */
class CommandRankTest {

    private fun cmd(id: String, title: String, subtitle: String = "", keywords: String = "") =
        AeroCommand(id = id, title = title, subtitle = subtitle, keywords = keywords) {}

    private val commands = listOf(
        cmd("themes", "Themes", "Aero Glass", "appearance skins"),
        cmd("tab1", "themeforest.net", "https://themeforest.net/item/1", "switch tab"),
        cmd("dl", "Downloads", "3 files", "files"),
        cmd("site", "Site settings", "news.example.com", "per site permissions"),
        cmd("fork", "New private tab", "No saved history", "incognito"),
    )

    @Test
    fun blankQueryKeepsSuppliedOrder() {
        assertEquals(commands.map { it.id }, rank(commands, "").map { it.id })
        assertEquals(commands.map { it.id }, rank(commands, "   ").map { it.id })
    }

    @Test
    fun titlePrefixRanksAboveSubstring() {
        val r = rank(commands, "the").map { it.id }
        assertEquals("themes", r.first())
        assertTrue(r.contains("tab1"))
    }

    @Test
    fun keywordHitsAreFound() {
        assertEquals("site", rank(commands, "permissions").first().id)
        assertEquals("dl", rank(commands, "files").first().id)
        assertEquals("fork", rank(commands, "incognito").first().id)
    }

    @Test
    fun allTokensMustMatch() {
        assertTrue(rank(commands, "site example").isNotEmpty())
        assertTrue(rank(commands, "site zzz").isEmpty())
        assertTrue(rank(commands, "qqq").isEmpty())
    }

    @Test
    fun matchingIsCaseInsensitive() {
        assertEquals(rank(commands, "downloads").map { it.id }, rank(commands, "DoWnLoAdS").map { it.id })
    }
}
