//! Chrome Web Store link handling.
//!
//! Chrome installs Web Store extensions from an "update check" endpoint that
//! answers with a signed CRX3 archive:
//!
//! ```text
//! https://clients2.google.com/service/update2/crx?response=redirect
//!   &prodversion=<chrome version>&acceptformat=crx2,crx3&x=id%3D<id>%26uc
//! ```
//!
//! This module owns the *policy* half (recognise a store URL, extract and
//! validate the 32-char extension id, build the download URL). The CRX container
//! (protobuf header + signature verification + unzip) is handled in Kotlin, where
//! `java.security` already provides RSA/SHA-256.

/// Extension ids are 32 characters drawn from a–p (the hex alphabet remapped).
pub fn is_valid_extension_id(id: &str) -> bool {
    id.len() == 32 && id.bytes().all(|b| (b'a'..=b'p').contains(&b))
}

const STORE_HOSTS: [&str; 4] = [
    "chromewebstore.google.com",
    "chrome.google.com",
    "chromewebstore.googleusercontent.com",
    "www.google.com",
];

/// Pull the extension id out of any of the shapes a store link can take:
///
/// * `https://chromewebstore.google.com/detail/<slug>/<id>`
/// * `https://chromewebstore.google.com/detail/<id>`
/// * `https://chrome.google.com/webstore/detail/<slug>/<id>?hl=en`
/// * a bare id pasted by the user
pub fn extension_id_from_url(input: &str) -> Option<String> {
    let trimmed = input.trim();
    if trimmed.is_empty() {
        return None;
    }
    if is_valid_extension_id(trimmed) {
        return Some(trimmed.to_string());
    }

    let without_scheme = trimmed
        .strip_prefix("https://")
        .or_else(|| trimmed.strip_prefix("http://"))
        .unwrap_or(trimmed);

    let (host_path, _query) = match without_scheme.split_once('?') {
        Some((h, q)) => (h, Some(q)),
        None => (without_scheme, None),
    };
    let host_path = host_path.split('#').next().unwrap_or(host_path);

    let (host, path) = match host_path.split_once('/') {
        Some((h, p)) => (h, p),
        None => (host_path, ""),
    };
    let host = host.split(':').next().unwrap_or(host).to_ascii_lowercase();

    if !STORE_HOSTS.iter().any(|h| host == *h || host.ends_with(&format!(".{h}"))) {
        // Not a store link: still accept a bare id hiding in a path (e.g. pasted
        // "webstore/detail/<id>") but nothing else.
        if !(host.contains("chromewebstore") || host.contains("chrome.google")) {
            return None;
        }
    }

    path.split('/')
        .rev()
        .find(|seg| is_valid_extension_id(seg))
        .map(|seg| seg.to_ascii_lowercase())
}

/// The update-check URL that yields the signed CRX3 for `id`.
///
/// `prodversion` should be a Chrome version string; the store rejects very old
/// ones (`< 0` of the form "0.0.0.0") and may fall back to an XML error body.
pub fn crx_download_url(id: &str, prodversion: &str) -> String {
    format!(
        "https://clients2.google.com/service/update2/crx\
?response=redirect&os=android&arch=arm64&os_arch=arm64&nacl_arch=arm64\
&prod=chromiumcrx&prodchannel=unknown&prodversion={v}&acceptformat=crx2,crx3&x=id%3D{id}%26uc",
        v = encode_component(prodversion),
        id = id
    )
}

/// Canonical store detail page for an id (used for the "View in store" row).
pub fn store_detail_url(id: &str) -> String {
    format!("https://chromewebstore.google.com/detail/{id}")
}

fn encode_component(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for b in s.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(b as char)
            }
            _ => out.push_str(&format!("%{b:02X}")),
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    const ID: &str = "cjpalhdlnbpafiamejdnhcphjbkeiagm"; // uBlock Origin

    #[test]
    fn accepts_bare_id() {
        assert_eq!(extension_id_from_url(ID), Some(ID.to_string()));
    }

    #[test]
    fn parses_new_store_urls() {
        let slug = format!("https://chromewebstore.google.com/detail/ublock-origin/{ID}");
        assert_eq!(extension_id_from_url(&slug), Some(ID.to_string()));
        let bare = format!("https://chromewebstore.google.com/detail/{ID}");
        assert_eq!(extension_id_from_url(&bare), Some(ID.to_string()));
        let query = format!("https://chromewebstore.google.com/detail/x/{ID}?hl=en&authuser=0");
        assert_eq!(extension_id_from_url(&query), Some(ID.to_string()));
    }

    #[test]
    fn parses_legacy_store_urls() {
        let legacy = format!("https://chrome.google.com/webstore/detail/ublock/{ID}?hl=en");
        assert_eq!(extension_id_from_url(&legacy), Some(ID.to_string()));
    }

    #[test]
    fn rejects_non_store_and_invalid_ids() {
        assert_eq!(extension_id_from_url("https://example.com/detail/abc"), None);
        assert_eq!(extension_id_from_url("hello world"), None);
        // 'q'-'z' are not part of the extension-id alphabet
        assert_eq!(
            extension_id_from_url("https://chromewebstore.google.com/detail/zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"),
            None
        );
    }

    #[test]
    fn builds_the_update_check_url() {
        let url = crx_download_url(ID, "131.0.6778.135");
        assert!(url.starts_with("https://clients2.google.com/service/update2/crx?"));
        assert!(url.contains("prodversion=131.0.6778.135"));
        assert!(url.contains(&format!("x=id%3D{ID}%26uc")));
        assert!(url.contains("acceptformat=crx2,crx3"));
    }

    #[test]
    fn store_detail_roundtrip() {
        assert_eq!(extension_id_from_url(&store_detail_url(ID)), Some(ID.to_string()));
    }
}
