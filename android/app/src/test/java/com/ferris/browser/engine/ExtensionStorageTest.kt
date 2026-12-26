package com.ferris.browser.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * chrome.storage area semantics (v2.7.0): local / sync / session are separate
 * namespaces, and only the first two reach the disk.
 */
class ExtensionStorageTest {

    private lateinit var dir: File
    private lateinit var storage: ExtensionStorage
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("ext-storage-test").toFile()
        storage = ExtensionStorage(dir, scope)
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun read(extId: String, area: String, keys: String = "null"): JSONObject =
        JSONObject(storage.get(extId, keys, area))

    @Test
    fun localAndSyncAreSeparateNamespaces() {
        storage.set("ext-a", """{"k":"local-value"}""", ExtensionStorage.AREA_LOCAL)
        storage.set("ext-a", """{"k":"sync-value"}""", ExtensionStorage.AREA_SYNC)

        assertEquals("local-value", read("ext-a", ExtensionStorage.AREA_LOCAL).getString("k"))
        assertEquals("sync-value", read("ext-a", ExtensionStorage.AREA_SYNC).getString("k"))
    }

    @Test
    fun sessionIsVisibleButNeverPersisted() {
        storage.set("ext-a", """{"scratch":"temp"}""", ExtensionStorage.AREA_SESSION)
        assertEquals("temp", read("ext-a", ExtensionStorage.AREA_SESSION).getString("scratch"))

        // session values must not leak into local, and no session file appears
        assertFalse(read("ext-a", ExtensionStorage.AREA_LOCAL).has("scratch"))
        Thread.sleep(120)
        assertFalse(File(dir, "ext-a.session.json").exists())
        assertFalse(File(dir, "ext-a.json").exists())
    }

    @Test
    fun localPersistsToItsOwnFile() {
        storage.set("ext-b", """{"saved":123}""", ExtensionStorage.AREA_LOCAL)
        awaitFile(File(dir, "ext-b.json"))

        // A fresh instance (app restart) reads the value back
        val reopened = ExtensionStorage(dir, scope)
        assertEquals(123, JSONObject(reopened.get("ext-b", "null")).getInt("saved"))
    }

    @Test
    fun sessionIsDroppedByAFreshInstance() {
        storage.set("ext-c", """{"scratch":1}""", ExtensionStorage.AREA_SESSION)
        val reopened = ExtensionStorage(dir, scope)
        assertFalse(JSONObject(reopened.get("ext-c", "null", ExtensionStorage.AREA_SESSION)).has("scratch"))
    }

    @Test
    fun removeAndClearRespectTheArea() {
        storage.set("ext-d", """{"a":1,"b":2}""", ExtensionStorage.AREA_LOCAL)
        storage.set("ext-d", """{"a":9}""", ExtensionStorage.AREA_SYNC)

        storage.remove("ext-d", """["a"]""", ExtensionStorage.AREA_LOCAL)
        val local = read("ext-d", ExtensionStorage.AREA_LOCAL)
        assertFalse(local.has("a"))
        assertEquals(2, local.getInt("b"))            // other keys untouched
        assertEquals(9, read("ext-d", ExtensionStorage.AREA_SYNC).getInt("a"))

        storage.clear("ext-d", ExtensionStorage.AREA_SYNC)
        assertEquals(0, read("ext-d", ExtensionStorage.AREA_SYNC).length())
    }

    @Test
    fun keySelectionStillFilters() {
        storage.set("ext-e", """{"x":1,"y":2}""", ExtensionStorage.AREA_LOCAL)
        val onlyX = read("ext-e", ExtensionStorage.AREA_LOCAL, """["x"]""")
        assertEquals(1, onlyX.getInt("x"))
        assertFalse(onlyX.has("y"))
    }

    @Test
    fun dropRemovesEveryArea() {
        storage.set("ext-f", """{"a":1}""", ExtensionStorage.AREA_LOCAL)
        storage.set("ext-f", """{"a":2}""", ExtensionStorage.AREA_SYNC)
        awaitFile(File(dir, "ext-f.json"))
        storage.drop("ext-f")
        val leftovers = dir.listFiles().orEmpty().map { it.name }.filter { it.startsWith("ext-f") }
        assertTrue("files left behind: $leftovers", leftovers.isEmpty())
        assertEquals(0, read("ext-f", ExtensionStorage.AREA_LOCAL).length())
        assertEquals(0, read("ext-f", ExtensionStorage.AREA_SYNC).length())
    }

    @Test
    fun unknownAreaFallsBackToLocal() {
        assertEquals(ExtensionStorage.AREA_LOCAL, ExtensionStorage.normaliseArea(null))
        assertEquals(ExtensionStorage.AREA_LOCAL, ExtensionStorage.normaliseArea("bogus"))
        assertEquals(ExtensionStorage.AREA_SYNC, ExtensionStorage.normaliseArea(" SYNC "))
        assertEquals(ExtensionStorage.AREA_SESSION, ExtensionStorage.normaliseArea("session"))
    }

    private fun awaitFile(f: File, timeoutMs: Long = 2000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!f.exists() && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertTrue("expected ${f.name} to be written", f.exists())
    }
}
