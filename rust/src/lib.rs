//! Ferris Browser — native Rust core (Android JNI).
//!
//! Architecture (inspired by the Rust+WebView browsers on GitHub —
//! Veyra-Browser, Orbit, ducklingWeb, Webview-Rust — and Servo's engine
//! philosophy): a small, fast Rust core owns all policy decisions
//! (URL resolution, blocking, security, MV3 extension matching, tab/history
//! rules) while Android's Chromium System WebView does the rendering.
//! This keeps the APK small, the logic unit-testable on host, and the
//! renderer standards-compliant (EME/Widevine, WebGPU, etc. come free).

pub mod blocker;
pub mod dnr;
pub mod easylist;
pub mod extension;
pub mod history;
pub mod palette;
pub mod security;
pub mod settings;
pub mod tab_manager;
pub mod url_engine;
mod webstore;

pub const VERSION: &str = env!("CARGO_PKG_VERSION");

// ---------------------------------------------------------------------------
// JNI bindings — class: com.ferris.browser.rust.FerrisNative (companion, @JvmStatic)
// ---------------------------------------------------------------------------

use jni::objects::{JObject, JString};
use jni::sys::{jboolean, jint, jstring};
use jni::JNIEnv;

fn jstr_to_string(env: &mut JNIEnv, input: JString) -> String {
    // get_string returns JavaStr; convert to owned String.
    match env.get_string(&input) {
        Ok(s) => s.to_str().map(|v| v.to_owned()).unwrap_or_default(),
        Err(_) => String::new(),
    }
}

fn string_to_jstring(env: &mut JNIEnv, s: &str) -> jstring {
    match env.new_string(s) {
        Ok(js) => js.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn bool_to_jboolean(b: bool) -> jboolean {
    if b { 1 } else { 0 }
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeVersion(
    mut env: JNIEnv,
    _class: JObject,
) -> jstring {
    string_to_jstring(&mut env, VERSION)
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeResolveUrl(
    mut env: JNIEnv,
    _class: JObject,
    input: JString,
    search_template: JString,
) -> jstring {
    let input = jstr_to_string(&mut env, input);
    let tpl = jstr_to_string(&mut env, search_template);
    let tpl_ref = if tpl.is_empty() { url_engine::DEFAULT_SEARCH_TEMPLATE } else { tpl.as_str() };
    string_to_jstring(&mut env, &url_engine::resolve_input(&input, tpl_ref))
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeIsProbablyUrl(
    mut env: JNIEnv,
    _class: JObject,
    input: JString,
) -> jboolean {
    let input = jstr_to_string(&mut env, input);
    bool_to_jboolean(url_engine::is_probably_url(&input))
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeClassifyInput(
    mut env: JNIEnv,
    _class: JObject,
    input: JString,
) -> jstring {
    let input = jstr_to_string(&mut env, input);
    string_to_jstring(&mut env, url_engine::classify_input(&input))
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeExtractHost(
    mut env: JNIEnv,
    _class: JObject,
    url: JString,
) -> jstring {
    let url = jstr_to_string(&mut env, url);
    string_to_jstring(&mut env, &url_engine::extract_host(&url))
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeFaviconUrl(
    mut env: JNIEnv,
    _class: JObject,
    url: JString,
) -> jstring {
    let url = jstr_to_string(&mut env, url);
    string_to_jstring(&mut env, &url_engine::favicon_url(&url))
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeShouldBlockRequest(
    mut env: JNIEnv,
    _class: JObject,
    url: JString,
) -> jboolean {
    let url = jstr_to_string(&mut env, url);
    bool_to_jboolean(blocker::should_block_request(&url))
}

/// EasyList/EasyPrivacy text → rule JSON ({"rules":[…],"network":n,…}).
#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeFilterParse(
    mut env: JNIEnv,
    _class: JObject,
    text: JString,
) -> jstring {
    let text = jstr_to_string(&mut env, text);
    let out = easylist::parse_list(&text);
    string_to_jstring(&mut env, &out)
}

/// EasyList element-hiding lines → one stylesheet.
#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeFilterCosmetic(
    mut env: JNIEnv,
    _class: JObject,
    text: JString,
) -> jstring {
    let text = jstr_to_string(&mut env, text);
    let out = easylist::cosmetic_css(&text);
    string_to_jstring(&mut env, &out)
}

/// Install the built-in filter-list rules (separate from extension rules).
#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeDnrSetFilters(
    mut env: JNIEnv,
    _class: JObject,
    rules_json: JString,
) -> jint {
    let json = jstr_to_string(&mut env, rules_json);
    dnr::set_filters(&json) as jint
}

/// Replace the compiled `declarativeNetRequest` rule set. Returns rule count.
#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeDnrSetRules(
    mut env: JNIEnv,
    _class: JObject,
    rules_json: JString,
) -> jint {
    let json = jstr_to_string(&mut env, rules_json);
    dnr::set_rules(&json) as jint
}

/// `""` allow · `"block"` · `"redirect:<url>"` for one request.
#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeDnrDecide(
    mut env: JNIEnv,
    _class: JObject,
    url: JString,
    resource_type: JString,
    initiator: JString,
) -> jstring {
    let url = jstr_to_string(&mut env, url);
    let rtype = jstr_to_string(&mut env, resource_type);
    let initiator = jstr_to_string(&mut env, initiator);
    let out = dnr::decide(&url, &rtype, &initiator);
    string_to_jstring(&mut env, &out)
}

/// `{"rules":n,"unsupported":n}`
#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeDnrStats(
    mut env: JNIEnv,
    _class: JObject,
) -> jstring {
    let s = dnr::stats();
    string_to_jstring(&mut env, &s)
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeCosmeticCss() -> jstring {
    // No env needed for a constant; use a thread-local JNIEnv lookup is not
    // possible here, so this export is intentionally omitted from JNI and
    // the CSS is exposed via nativeCosmeticCssWithEnv below.
    std::ptr::null_mut()
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeDangerousExtension(
    mut env: JNIEnv,
    _class: JObject,
    url: JString,
) -> jstring {
    let url = jstr_to_string(&mut env, url);
    string_to_jstring(&mut env, &security::dangerous_extension(&url))
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeSuspiciousReason(
    mut env: JNIEnv,
    _class: JObject,
    url: JString,
) -> jstring {
    let url = jstr_to_string(&mut env, url);
    string_to_jstring(&mut env, &security::suspicious_reason(&url))
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeIsCleartextPublic(
    mut env: JNIEnv,
    _class: JObject,
    url: JString,
) -> jboolean {
    let url = jstr_to_string(&mut env, url);
    bool_to_jboolean(security::is_cleartext_public(&url))
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeMatchPattern(
    mut env: JNIEnv,
    _class: JObject,
    pattern: JString,
    url: JString,
) -> jboolean {
    let pattern = jstr_to_string(&mut env, pattern);
    let url = jstr_to_string(&mut env, url);
    bool_to_jboolean(extension::match_pattern(&pattern, &url))
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeParseManifest(
    mut env: JNIEnv,
    _class: JObject,
    manifest_json: JString,
) -> jstring {
    let manifest_json = jstr_to_string(&mut env, manifest_json);
    match extension::parse_manifest(&manifest_json) {
        Ok(m) => {
            let normalized = serde_json::json!({
                "name": m.name,
                "version": m.version,
                "description": m.description,
                "permissions": m.permissions,
                "host_permissions": m.host_permissions,
                "content_scripts": m.content_scripts.len(),
                "has_popup": m.action.as_ref().and_then(|a| a.default_popup.clone()).unwrap_or_default(),
                "service_worker": m.background.as_ref().and_then(|b| b.service_worker.clone()).unwrap_or_default(),
            });
            string_to_jstring(&mut env, &normalized.to_string())
        }
        Err(e) => string_to_jstring(&mut env, &format!("ERROR: {e}")),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeInjectionsForUrl(
    mut env: JNIEnv,
    _class: JObject,
    manifests_json: JString,
    url: JString,
) -> jstring {
    let manifests_json = jstr_to_string(&mut env, manifests_json);
    let url = jstr_to_string(&mut env, url);
    let injections = extension::injections_for_url(&manifests_json, &url);
    let json = serde_json::to_string(&injections).unwrap_or_else(|_| "[]".into());
    string_to_jstring(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeExtensionCanAccess(
    mut env: JNIEnv,
    _class: JObject,
    manifest_json: JString,
    url: JString,
) -> jboolean {
    let manifest_json = jstr_to_string(&mut env, manifest_json);
    let url = jstr_to_string(&mut env, url);
    bool_to_jboolean(extension::extension_can_access(&manifest_json, &url))
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeDominantColor(
    mut env: JNIEnv,
    _class: JObject,
    rgba: jni::objects::JByteArray,
) -> jstring {
    // Read bytes via JNIEnv::get_byte_array_contents is unsafe in 0.21;
    // use the safe conversion through a Vec.
    let bytes: Vec<u8> = match env.convert_byte_array(&rgba) {
        Ok(v) => v,
        Err(_) => Vec::new(),
    };
    string_to_jstring(&mut env, &palette::dominant_hex(&bytes))
}

#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeSettingsDefault(
    mut env: JNIEnv,
    _class: JObject,
) -> jstring {
    string_to_jstring(&mut env, &settings::Settings::default().to_json())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn version_is_set() {
        assert!(!VERSION.is_empty());
    }

    #[test]
    fn end_to_end_policy() {
        // Omnibox -> block -> security -> extension, the full native pipeline.
        let url = url_engine::resolve_input("example.com", url_engine::DEFAULT_SEARCH_TEMPLATE);
        assert_eq!(url, "https://example.com");
        assert!(!blocker::should_block_request(&url));
        assert!(blocker::should_block_request("https://www.google-analytics.com/collect?v=1"));
        assert_eq!(security::dangerous_extension("https://x.com/a.apk"), "apk");
        assert!(extension::match_pattern("*://*/*", &url));
    }
}

// ---------------------------------------------------------------------------
// Chrome Web Store
// ---------------------------------------------------------------------------

/// Extract a 32-char extension id from a store URL (empty string when none).
#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeWebStoreId(
    mut env: JNIEnv,
    _class: JObject,
    input: JString,
) -> jstring {
    let input = jstr_to_string(&mut env, input);
    let id = webstore::extension_id_from_url(&input).unwrap_or_default();
    string_to_jstring(&mut env, &id)
}

/// Update-check URL that returns the signed CRX3 for an extension id.
#[no_mangle]
pub extern "system" fn Java_com_ferris_browser_rust_FerrisNative_nativeCrxUrl(
    mut env: JNIEnv,
    _class: JObject,
    id: JString,
    prodversion: JString,
) -> jstring {
    let id = jstr_to_string(&mut env, id);
    let prodversion = jstr_to_string(&mut env, prodversion);
    if !webstore::is_valid_extension_id(&id) {
        return string_to_jstring(&mut env, "ERROR: invalid extension id");
    }
    string_to_jstring(&mut env, &webstore::crx_download_url(&id, &prodversion))
}
