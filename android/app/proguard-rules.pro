# RRF Browser — R8 rules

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

# Application / entry points (R8 keeps these from the manifest, but be explicit)
-keep class com.ferris.browser.FerrisApplication { *; }
-keep class com.ferris.browser.MainActivity { *; }

# Extension runtime: MV3 content scripts reach these through the JS bridge
-keep class com.ferris.browser.extension.** { *; }
-keepclassmembers class com.ferris.browser.engine.** { *; }

# Keep annotations used by Compose/Room
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# kotlinx.serialization / coroutines
-dontwarn kotlinx.**
-dontwarn org.jetbrains.annotations.**
-dontwarn java.lang.invoke.**

# Keep WebView client/callback class names (reflected by the framework)
-keepnames class * extends android.webkit.WebViewClient
-keepnames class * extends android.webkit.WebChromeClient
