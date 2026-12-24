package com.ferris.browser.rust

/**
 * JNI bridge to the Rust core (librust ferris_core.so).
 * All policy decisions (URL, blocking, security, MV3 matching) live in Rust;
 * this class is a thin, type-safe facade. Mirrors rust/src/lib.rs exports.
 */
class FerrisNative {
    companion object {
        init {
            try {
                System.loadLibrary("ferris_core")
            } catch (e: UnsatisfiedLinkError) {
                // Host unit tests / preview without the .so: fall back to pure-Kotlin stubs.
                // In production the .so is built by scripts/build-rust.sh (cargo-ndk).
                android.util.Log.w("FerrisNative", "ferris_core.so not loaded: ${e.message}")
            }
        }

        @JvmStatic external fun nativeVersion(): String
        @JvmStatic external fun nativeResolveUrl(input: String, searchTemplate: String): String
        @JvmStatic external fun nativeIsProbablyUrl(input: String): Boolean
        @JvmStatic external fun nativeClassifyInput(input: String): String
        @JvmStatic external fun nativeExtractHost(url: String): String
        @JvmStatic external fun nativeFaviconUrl(url: String): String
        @JvmStatic external fun nativeShouldBlockRequest(url: String): Boolean
        @JvmStatic external fun nativeDangerousExtension(url: String): String
        @JvmStatic external fun nativeSuspiciousReason(url: String): String
        @JvmStatic external fun nativeIsCleartextPublic(url: String): Boolean
        @JvmStatic external fun nativeMatchPattern(pattern: String, url: String): Boolean
        @JvmStatic external fun nativeParseManifest(manifestJson: String): String
        @JvmStatic external fun nativeInjectionsForUrl(manifestsJson: String, url: String): String
        @JvmStatic external fun nativeExtensionCanAccess(manifestJson: String, url: String): Boolean
        @JvmStatic external fun nativeDominantColor(rgba: ByteArray): String
        @JvmStatic external fun nativeSettingsDefault(): String

        // --- Pure-Kotlin fallbacks (used when .so is absent, e.g. JVM tests) ---
        fun resolveUrlSafe(input: String, tpl: String): String =
            try { nativeResolveUrl(input, tpl) } catch (_: UnsatisfiedLinkError) { fallbackResolve(input, tpl) }

        fun shouldBlockSafe(url: String): Boolean =
            try { nativeShouldBlockRequest(url) } catch (_: UnsatisfiedLinkError) {
                url.contains("doubleclick.net") || url.contains("google-analytics.com")
            }

        private fun fallbackResolve(input: String, tpl: String): String {
            val s = input.trim()
            if (s.isEmpty()) return "https://duckduckgo.com"
            if (s.startsWith("http://") || s.startsWith("https://")) return s
            if (!s.contains(' ') && s.contains('.')) return "https://$s"
            val t = if (tpl.contains("%s")) tpl else "https://duckduckgo.com/?q=%s"
            return t.replace("%s", s.replace(" ", "+"))
        }
    }
}
