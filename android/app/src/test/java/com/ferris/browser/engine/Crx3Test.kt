package com.ferris.browser.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Builds real CRX3 containers in-process (RSA keypair + protobuf header + zip)
 * and runs them through the shipping parser, so the file format handling and the
 * signature check are covered without a device or the network.
 */
class Crx3Test {

    // ---------------------------------------------------------------- fixtures
    private val keyPair: KeyPair by lazy {
        KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    }

    private fun varint(value: Long): ByteArray {
        var v = value
        val out = ByteArrayOutputStream()
        while (true) {
            val b = (v and 0x7F).toInt()
            v = v ushr 7
            out.write(b or (if (v != 0L) 0x80 else 0))
            if (v == 0L) break
        }
        return out.toByteArray()
    }

    private fun lengthDelimited(field: Int, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(varint(((field.toLong() shl 3) or 2L)))
        out.write(varint(data.size.toLong()))
        out.write(data)
        return out.toByteArray()
    }

    private fun zipPayload(manifest: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(manifest.toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("background.js"))
            zos.write("chrome.runtime.onStartup.addListener(() => {});".toByteArray())
            zos.closeEntry()
        }
        return out.toByteArray()
    }

    private fun idFromPublicKey(pub: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(pub)
        val sb = StringBuilder()
        for (i in 0 until 16) {
            val b = digest[i].toInt() and 0xFF
            sb.append(('a'.code + (b shr 4)).toChar())
            sb.append(('a'.code + (b and 0x0F)).toChar())
        }
        return sb.toString()
    }

    /** Assembles a valid CRX3 for [payload]; returns (crx bytes, expected id). */
    private fun buildCrx(payload: ByteArray, sign: Boolean = true): Pair<ByteArray, String> {
        val pub = keyPair.public.encoded
        val crxId = MessageDigest.getInstance("SHA-256").digest(pub).copyOf(16)
        val signedHeaderData = lengthDelimited(1, crxId)

        val signed = ByteArrayOutputStream().apply {
            write("CRX3 SignedData".toByteArray(Charsets.US_ASCII))
            write(0)
            val len = signedHeaderData.size
            write(byteArrayOf(
                (len and 0xFF).toByte(),
                ((len shr 8) and 0xFF).toByte(),
                ((len shr 16) and 0xFF).toByte(),
                ((len shr 24) and 0xFF).toByte(),
            ))
            write(signedHeaderData)
            write(payload)
        }.toByteArray()

        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(keyPair.private)
            update(signed)
            sign()
        }
        val effectiveSig = if (sign) signature else signature.also { it[10] = (it[10] + 1).toByte() }

        val proof = lengthDelimited(1, pub) + lengthDelimited(2, effectiveSig)
        val header = lengthDelimited(2, proof) + lengthDelimited(10000, signedHeaderData)

        val crx = ByteArrayOutputStream().apply {
            write("Cr24".toByteArray(Charsets.US_ASCII))
            write(byteArrayOf(3, 0, 0, 0))                       // version 3 (LE)
            val hl = header.size
            write(byteArrayOf(
                (hl and 0xFF).toByte(),
                ((hl shr 8) and 0xFF).toByte(),
                ((hl shr 16) and 0xFF).toByte(),
                ((hl shr 24) and 0xFF).toByte(),
            ))
            write(header)
            write(payload)
        }.toByteArray()

        return crx to idFromPublicKey(pub)
    }

    // ------------------------------------------------------------------- tests
    @Test
    fun `parses header and extracts the zip payload`() {
        val payload = zipPayload("""{"manifest_version":3,"name":"T","version":"1.0.0"}""")
        val (crx, id) = buildCrx(payload)
        val parsed = Crx3.parse(crx)
        assertArrayEqualsMsg(payload, parsed.payload)
        assertEquals(listOf(id), parsed.proofIds())
    }

    @Test
    fun `derives the chrome extension id from the signing key`() {
        val pub = keyPair.public.encoded
        val id = Crx3.idFromKey(pub)
        assertEquals(32, id.length)
        assertTrue(id.all { it in 'a'..'p' })
        assertEquals(idFromPublicKey(pub), id)
    }

    @Test
    fun `verifies a correctly signed package`() {
        val payload = zipPayload("""{"manifest_version":3,"name":"T","version":"1.0.0"}""")
        val (crx, id) = buildCrx(payload)
        val parsed = Crx3.parse(crx)
        assertTrue("signature should verify", parsed.verify(id))
    }

    @Test
    fun `rejects a tampered payload`() {
        val payload = zipPayload("""{"manifest_version":3,"name":"T","version":"1.0.0"}""")
        val (crx, id) = buildCrx(payload)
        crx[crx.size - 20] = (crx[crx.size - 20] + 7).toByte()
        val parsed = Crx3.parse(crx)
        val failure = runCatching { parsed.verify(id) }.exceptionOrNull()
        assertNotNull("tampered package must be rejected", failure)
    }

    @Test
    fun `rejects a package signed by a different key than the requested id`() {
        val payload = zipPayload("""{"manifest_version":3,"name":"T","version":"1.0.0"}""")
        val (crx, _) = buildCrx(payload)
        val someoneElse = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val failure = runCatching { Crx3.parse(crx).verify(someoneElse) }.exceptionOrNull()
        assertNotNull("id mismatch must be rejected", failure)
    }

    @Test
    fun `rejects a corrupted signature`() {
        val payload = zipPayload("""{"manifest_version":3,"name":"T","version":"1.0.0"}""")
        val (crx, id) = buildCrx(payload, sign = false)
        val failure = runCatching { Crx3.parse(crx).verify(id) }.exceptionOrNull()
        assertNotNull("bad signature must be rejected", failure)
    }

    @Test
    fun `rejects non crx input`() {
        assertFalse(runCatching { Crx3.parse("PK\u0003\u0004notacrx".toByteArray()) }.isSuccess)
    }

    private fun assertArrayEqualsMsg(expected: ByteArray, actual: ByteArray) {
        assertEquals("payload length", expected.size, actual.size)
        assertTrue("payload bytes", expected.contentEquals(actual))
    }
}
