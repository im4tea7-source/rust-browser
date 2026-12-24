//! Network-level ad & tracker blocker.
//! A compact suffix-list classifier (EasyList-style `||domain^` rules distilled
//! to host suffixes) evaluated in Rust at native speed. The Android layer calls
//! `should_block_request()` from `WebViewClient.shouldInterceptRequest`.

/// Host suffixes that are always blocked (ads, trackers, fingerprinting, social widgets).
pub const BLOCKED_HOST_SUFFIXES: &[&str] = &[
    // Google ads / analytics / tag manager
    "doubleclick.net", "googlesyndication.com", "google-analytics.com",
    "googletagmanager.com", "googleadservices.com", "adservice.google.com",
    "pagead2.googlesyndication.com", "analytics.google.com",
    // Meta / Facebook
    "facebook.net", "connect.facebook.net", "an.facebook.com",
    // Amazon ads
    "amazon-adsystem.com", "aax.amazon-adsystem.com",
    // Microsoft / Bing ads
    "bat.bing.com", "clarity.ms", "c.clarity.ms",
    // Hotjar / Mixpanel / Segment / Amplitude (fingerprinting + analytics)
    "hotjar.com", "static.hotjar.com", "mixpanel.com", "segment.io",
    "segment.com", "amplitude.com", "fullstory.com", "mouseflow.com",
    // Ad networks
    "adsrvr.org", "adnxs.com", "adsafeprotected.com", "pubmatic.com",
    "rubiconproject.com", "openx.net", "criteo.com", "criteo.net",
    "taboola.com", "outbrain.com", "revcontent.com", "mgid.com",
    "smartadserver.com", "yieldlab.net", "adform.net", "adroll.com",
    "quantserve.com", "scorecardresearch.com", "newrelic.com",
    "datadoghq.com", "sentry.io", "bugsnag.com",
    // Social widgets / trackers
    "platform.twitter.com", "t.co", "pinterest.com/pin/create",
    "snap.licdn.com", "linkedin.com/trk", "redditmedia.com",
    // Cookie / consent walls
    "cookiebot.com", "cookielaw.org", "trustarc.com", "onetrust.com",
    "cookieyes.com",
    // Known fingerprinting
    "fingerprintjs.com", "fingerprint.com", "threatmetrix.com",
    "deviceprint.net", "clearcode detect",
    // Crypto miners (legacy but still seen)
    "coinhive.com", "cryptoloot.pro", "minero.cc", "coinimp.com",
];

/// URL path fragments that indicate a tracking/ad endpoint even on a first-party host.
pub const BLOCKED_PATH_FRAGMENTS: &[&str] = &[
    "/__utm.gif", "/_utm.gif", "/track?", "/tracking?", "/pixel?",
    "/beacon?", "/collect?", "/ads?", "/ad?", "/banner?", "/popunder",
    "/popunder.js", "/adsbygoogle", "/pagead/js/adsbygoogle",
];

fn host_of(url: &str) -> String {
    // Lightweight host extraction without the url crate (called per-request).
    let s = url.trim();
    let after_scheme = s.split("://").nth(1).unwrap_or(s);
    let host_port = after_scheme.split('/').next().unwrap_or(after_scheme);
    let host_port = host_port.split('?').next().unwrap_or(host_port);
    let host = host_port.rsplit('@').next().unwrap_or(host_port);
    let host = host.split(':').next().unwrap_or(host);
    host.trim_matches(['[', ']']).to_ascii_lowercase()
}

/// Returns true if a subresource request should be blocked.
pub fn should_block_request(url: &str) -> bool {
    if url.is_empty() {
        return false;
    }
    let lower = url.to_ascii_lowercase();
    // Never block the main frame's own document navigation — only subresources.
    // The caller (shouldInterceptRequest) already distinguishes isForMainFrame.
    for frag in BLOCKED_PATH_FRAGMENTS {
        if lower.contains(frag) {
            return true;
        }
    }
    let host = host_of(url);
    if host.is_empty() {
        return false;
    }
    for suffix in BLOCKED_HOST_SUFFIXES {
        if host == *suffix || host.ends_with(&format!(".{suffix}")) {
            return true;
        }
    }
    false
}

/// Cosmetic hiding: CSS selectors for common ad slots (injected by Kotlin when enabled).
pub const COSMETIC_CSS: &str = r#"
.ad, .ads, .advert, .advertisement, .banner-ad, .sponsored,
#ad, #ads, #advert, .ad-container, .ad-wrapper, .ad-slot,
[class*="ad-banner"], [class*="advert"], [id*="ad-banner"],
ins.adsbygoogle, .goog-ad, .taboola, .outbrain, .mgid,
[class*="popup"], [class*="popunder"], .cookie-banner, .gdpr-banner
{ display:none !important; visibility:hidden !important; height:0 !important; }
"#;

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn blocks_known_trackers() {
        assert!(should_block_request("https://www.googletagmanager.com/gtag/js?id=G-123"));
        assert!(should_block_request("https://connect.facebook.net/en_US/sdk.js"));
        assert!(should_block_request("https://sub.doubleclick.net/activity"));
        assert!(should_block_request("https://example.com/__utm.gif?v=1"));
    }

    #[test]
    fn allows_normal_content() {
        assert!(!should_block_request("https://example.com/style.css"));
        assert!(!should_block_request("https://cdn.example.com/app.js"));
        assert!(!should_block_request(""));
    }

    #[test]
    fn suffix_match_is_exact_label() {
        // notdoubleclick.net must NOT match doubleclick.net suffix rule
        assert!(!should_block_request("https://notdoubleclick.net/x.js"));
        assert!(should_block_request("https://a.b.doubleclick.net/x.js"));
    }
}
