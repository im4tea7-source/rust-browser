# Ferris Browser — R8 rules

# JNI bridge: native methods are resolved by name from Rust (com.ferris.browser.rust.FerrisNative)
-keep class com.ferris.browser.rust.FerrisNative { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# JavascriptInterface bridge (called reflectively from WebView)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.ferris.browser.engine.FerrisBridge { *; }

# Room entities/DAOs
-keep class com.ferris.browser.data.** { *; }

# Keep annotations used by Compose/Room
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# kotlinx.serialization / coroutines
-dontwarn kotlinx.**
