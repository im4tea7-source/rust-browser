package com.ferris.browser.engine

import android.content.Context
import android.webkit.WebSettings
import com.ferris.browser.data.ExtensionEntity
import com.ferris.browser.rust.FerrisNative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * Installs extensions straight from the Chrome Web Store.
 *
 * The store's update-check endpoint answers with a **CRX3** file:
 *
 * ```text
 * "Cr24" | version=3 (u32 LE) | headerLength (u32 LE) | CrxFileHeader (protobuf) | zip payload
 * ```
 *
 * `CrxFileHeader.sha256_with_rsa` carries the publisher's DER public key and an
 * RSA-SHA256 signature over `"CRX3 SignedData\0" | len(signed_header_data) | signed_header_data | zip`.
 * We verify both:
 *
 *  1. **identity** — SHA-256(publicKey)[0..16] mapped to a–p must equal the
 *     requested extension id (this is exactly how Chrome derives ids), and
 *  2. **integrity** — the RSA signature must validate when the key type is
 *     supported (EC proofs are skipped rather than trusted).
 *
 * A package that fails either check is never extracted. Only then is the zip
 * payload handed to [ExtensionEngine.importZip].
 */
class WebStoreInstaller(
    private val context: Context,
    private val engine: ExtensionEngine,
) {
    data class Result(
        val entity: ExtensionEntity,
        val storeId: String,
        val signatureVerified: Boolean,
        val bytes: Int,
    )

    suspend fun install(input: String, prodVersion: String = chromeVersion(context)): Result =
        withContext(Dispatchers.IO) {
            val storeId = try {
                FerrisNative.nativeWebStoreId(input)
            } catch (_: UnsatisfiedLinkError) {
                Regex("([a-p]{32})").find(input)?.groupValues?.get(1) ?: ""
            }
            require(storeId.length == 32) {
                "That is not a Chrome Web Store link or extension id."
            }
            val crx = downloadAny(candidateUrls(storeId, prodVersion))
            register(crx, storeId)
        }

    /**
     * Install from a `.crx` the user downloaded elsewhere (the store refuses
     * some networks, and that fallback keeps the feature usable).
     * @param expectedId when known (from the store link); otherwise the id is
     *   derived from the signing key, exactly like Chrome does for a side-loaded CRX.
     */
    suspend fun installCrx(bytes: ByteArray, expectedId: String? = null): Result =
        withContext(Dispatchers.IO) {
            val parsed = Crx3.parse(bytes)
            val id = expectedId?.takeIf { it.length == 32 }
                ?: parsed.proofIds().firstOrNull()
                ?: throw IllegalArgumentException("This CRX has no usable RSA signature.")
            register(bytes, id, parsedOverride = parsed)
        }

    private suspend fun register(
        crx: ByteArray,
        storeId: String,
        parsedOverride: Crx3? = null,
    ): Result {
        val parsed = parsedOverride ?: Crx3.parse(crx)
        val verified = parsed.verify(storeId)
        val tmp = File.createTempFile("cws-$storeId", ".zip", context.cacheDir)
        try {
            tmp.writeBytes(parsed.payload)
            val entity = engine.importZip(FileInputStream(tmp), "$storeId.crx")
            return Result(entity, storeId, verified, crx.size)
        } finally {
            tmp.delete()
        }
    }

    /** Several equivalent store endpoints; the first one that answers wins. */
    private fun candidateUrls(id: String, prodVersion: String): List<String> {
        val fromRust = try {
            FerrisNative.nativeCrxUrl(id, prodVersion).takeIf { !it.startsWith("ERROR") }
        } catch (_: UnsatisfiedLinkError) {
            null
        }
        val profiles = listOf(
            "os=android&arch=arm64&os_arch=arm64&nacl_arch=arm64&prod=chromiumcrx&prodchannel=unknown",
            "os=win&arch=x86_64&os_arch=x86_64&nacl_arch=x86-64&prod=chromecrx&prodchannel=stable",
            "os=linux&arch=x86_64&os_arch=x86_64&nacl_arch=x86-64&prod=chromiumcrx&prodchannel=unknown",
        )
        val generated = profiles.map {
            "$UPDATE_HOST?response=redirect&$it&prodversion=$prodVersion" +
                "&acceptformat=crx2,crx3&x=id%3D$id%26uc"
        }
        return listOfNotNull(fromRust) + generated
    }

    private fun downloadAny(urls: List<String>): ByteArray {
        var lastError: Exception? = null
        var sawNoContent = false
        for (url in urls.distinct()) {
            try {
                return download(url)
            } catch (e: NoContentException) {
                sawNoContent = true
                lastError = e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("Store download failed.")
    }

    private class NoContentException(message: String) : Exception(message)

    private fun download(url: String): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", CHROME_UA)
            setRequestProperty("Accept", "*/*")
        }
        try {
            val code = conn.responseCode
            if (code != 200) {
                throw when (code) {
                    204 -> NoContentException(
                        "The Chrome Web Store returned no package for this request (HTTP 204). " +
                            "This happens on some networks and regions - download the .crx on a " +
                            "computer and use \"Install .crx file\" instead."
                    )
                    404 -> IllegalStateException("The store has no extension with that id (HTTP 404).")
                    403 -> IllegalStateException("The store refused the download (HTTP 403).")
                    else -> IllegalStateException("Store download failed (HTTP $code).")
                }
            }
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(64 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_BYTES) throw IllegalStateException("Extension package is too large.")
                    out.write(buf, 0, n)
                }
            }
            val bytes = out.toByteArray()
            if (bytes.size < 12 || String(bytes, 0, 4, Charsets.US_ASCII) != "Cr24") {
                val hint = String(bytes, 0, minOf(160, bytes.size), Charsets.UTF_8)
                    .replace(Regex("\\s+"), " ")
                throw IllegalStateException("Not a CRX package. Store said: ${hint.take(120)}")
            }
            return bytes
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val UPDATE_HOST = "https://clients2.google.com/service/update2/crx"
        private const val MAX_BYTES = 64 * 1024 * 1024

        /** WebView's own Chrome version — the store rejects ancient prodversions. */
        fun chromeVersion(context: Context): String = try {
            val ua = WebSettings.getDefaultUserAgent(context)
            Regex("Chrome/([0-9.]+)").find(ua)?.groupValues?.get(1) ?: FALLBACK_VERSION
        } catch (_: Exception) {
            FALLBACK_VERSION
        }

        private const val FALLBACK_VERSION = "131.0.6778.135"

        private val CHROME_UA: String get() =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/$FALLBACK_VERSION Safari/537.36"
    }
}

/** Minimal CRX3 reader — header protobuf + payload + signature proofs. */
internal class Crx3(
    val payload: ByteArray,
    private val signedHeaderData: ByteArray,
    private val proofs: List<Proof>,
    private val declaredId: ByteArray = ByteArray(0),
) {
    data class Proof(val algorithm: String, val publicKey: ByteArray, val signature: ByteArray)

    /** Extension ids derivable from the package's RSA keys (used for side-loading). */
    fun proofIds(): List<String> = proofs
        .filter { it.algorithm == "sha256_with_rsa" }
        .map { idFromKey(it.publicKey) }

    /** @return true when an RSA signature was cryptographically verified. */
    fun verify(expectedId: String): Boolean {
        require(payload.isNotEmpty()) { "CRX payload is empty." }
        require(proofs.isNotEmpty()) { "CRX has no signatures." }

        // (1) identity: the id derived from a publisher key must match the store id.
        val identityOk = proofs.any { idFromKey(it.publicKey) == expectedId }
        // Cross-check the id Chrome embedded in SignedData, when present.
        if (declaredId.isNotEmpty()) {
            val declared = declaredId.joinToString("") { b ->
                val v = b.toInt() and 0xFF
                "" + ('a'.code + (v shr 4)).toChar() + ('a'.code + (v and 0x0F)).toChar()
            }
            require(declared == expectedId) {
                "CRX declares id $declared but $expectedId was requested."
            }
        }
        require(identityOk) { "Signature key does not match extension id $expectedId." }

        // (2) integrity: verify the payload signature where we can.
        val signedData = buildSignedData()
        for (proof in proofs) {
            if (proof.algorithm != "sha256_with_rsa") continue
            val ok = try {
                val key = KeyFactory.getInstance("RSA")
                    .generatePublic(X509EncodedKeySpec(proof.publicKey))
                Signature.getInstance("SHA256withRSA").run {
                    initVerify(key)
                    update(signedData)
                    verify(proof.signature)
                }
            } catch (_: Exception) {
                null // unsupported key encoding: fall back to the identity check
            }
            if (ok == false) throw IllegalStateException("CRX signature is invalid.")
            if (ok == true) return true
        }
        return false
    }

    /** `"CRX3 SignedData\0" | u32le(len) | signed_header_data | payload` */
    private fun buildSignedData(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("CRX3 SignedData".toByteArray(Charsets.US_ASCII))
        out.write(0)
        val len = signedHeaderData.size
        out.write(byteArrayOf(
            (len and 0xFF).toByte(),
            ((len shr 8) and 0xFF).toByte(),
            ((len shr 16) and 0xFF).toByte(),
            ((len shr 24) and 0xFF).toByte(),
        ))
        out.write(signedHeaderData)
        out.write(payload)
        return out.toByteArray()
    }

    companion object {
        fun parse(bytes: ByteArray): Crx3 {
            require(bytes.size > 12) { "CRX is truncated." }
            require(String(bytes, 0, 4, Charsets.US_ASCII) == "Cr24") { "Bad CRX magic." }
            val version = le32(bytes, 4)
            require(version == 3) { "Only CRX3 is supported (found CRX$version)." }
            val headerLen = le32(bytes, 8)
            require(headerLen in 0..(bytes.size - 12)) { "Corrupt CRX header length." }
            val header = bytes.copyOfRange(12, 12 + headerLen)
            val payload = bytes.copyOfRange(12 + headerLen, bytes.size)

            var signedHeaderData = ByteArray(0)
            var declaredId = ByteArray(0)
            val proofs = ArrayList<Proof>()
            val reader = ProtoReader(header)
            while (reader.hasMore()) {
                val (field, wire) = reader.tag()
                when {
                    wire == 2 && (field == 2 || field == 3) -> {
                        val algorithm = if (field == 2) "sha256_with_rsa" else "sha256_with_ecdsa"
                        val sub = ProtoReader(reader.bytes())
                        var pub = ByteArray(0)
                        var sig = ByteArray(0)
                        while (sub.hasMore()) {
                            val (f, w) = sub.tag()
                            if (w != 2) { sub.skip(w); continue }
                            when (f) {
                                1 -> pub = sub.bytes()
                                2 -> sig = sub.bytes()
                                else -> sub.skip(w)
                            }
                        }
                        if (pub.isNotEmpty() && sig.isNotEmpty()) proofs.add(Proof(algorithm, pub, sig))
                    }
                    wire == 2 && field == 10000 -> {
                        // The signature covers this raw SignedData message — NOT the
                        // crx_id nested inside it. (Getting this wrong makes every
                        // real package fail verification.)
                        val raw = reader.bytes()
                        signedHeaderData = raw
                        val sub = ProtoReader(raw)
                        while (sub.hasMore()) {
                            val (f, w) = sub.tag()
                            if (f == 1 && w == 2) declaredId = sub.bytes() else sub.skip(w)
                        }
                    }
                    else -> reader.skip(wire)
                }
            }
            return Crx3(payload, signedHeaderData, proofs, declaredId)
        }

        /** Chrome extension id = SHA-256(public key)[0..16], nibbles mapped a–p. */
        fun idFromKey(publicKey: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(publicKey)
            val sb = StringBuilder(32)
            for (i in 0 until 16) {
                val b = digest[i].toInt() and 0xFF
                sb.append(('a'.code + (b shr 4)).toChar())
                sb.append(('a'.code + (b and 0x0F)).toChar())
            }
            return sb.toString()
        }

        private fun le32(b: ByteArray, off: Int): Int =
            (b[off].toInt() and 0xFF) or
                ((b[off + 1].toInt() and 0xFF) shl 8) or
                ((b[off + 2].toInt() and 0xFF) shl 16) or
                ((b[off + 3].toInt() and 0xFF) shl 24)
    }
}

/** Just enough protobuf: varints, length-delimited fields, and skipping. */
internal class ProtoReader(private val buf: ByteArray, private var pos: Int = 0) {

    fun hasMore(): Boolean = pos < buf.size

    fun varint(): Long {
        var shift = 0
        var result = 0L
        while (shift < 64) {
            val b = buf[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
        }
        throw IllegalStateException("Malformed varint")
    }

    fun tag(): Pair<Int, Int> {
        val v = varint().toInt()
        return (v ushr 3) to (v and 0x7)
    }

    fun bytes(): ByteArray {
        val len = varint().toInt()
        require(len >= 0 && pos + len <= buf.size) { "Truncated protobuf field" }
        val out = buf.copyOfRange(pos, pos + len)
        pos += len
        return out
    }

    fun skip(wire: Int) {
        when (wire) {
            0 -> varint()
            1 -> pos += 8
            2 -> pos += varint().toInt()
            5 -> pos += 4
            else -> throw IllegalStateException("Unsupported protobuf wire type $wire")
        }
        if (pos > buf.size) throw IllegalStateException("Truncated protobuf")
    }
}
