//! URL normalization, omnibox resolution, HTTPS-First upgrade.
//! Pure, allocation-light logic shared by the Android UI via JNI.
//! No external URL crate — parsing is hand-rolled to keep the .so small
//! (important for the 800 MB workspace / APK size budget).

pub const SEARCH_ENGINES: &[(&str, &str)] = &[
    ("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    ("Google", "https://www.google.com/search?q=%s"),
    ("Brave Search", "https://search.brave.com/search?q=%s"),
    ("Bing", "https://www.bing.com/search?q=%s"),
    ("Startpage", "https://www.startpage.com/sp/search?query=%s"),
    ("Ecosia", "https://www.ecosia.org/search?q=%s"),
    ("Mojeek", "https://www.mojeek.com/search?q=%s"),
];

pub const DEFAULT_SEARCH_TEMPLATE: &str = "https://duckduckgo.com/?q=%s";
pub const DEFAULT_HOMEPAGE: &str = "https://duckduckgo.com";

fn encode_query(q: &str) -> String {
    let mut out = String::with_capacity(q.len());
    for b in q.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(b as char)
            }
            b' ' => out.push('+'),
            _ => out.push_str(&format!("%{:02X}", b)),
        }
    }
    out
}

pub fn build_search_url(query: &str, template: &str) -> String {
    let tpl = if template.contains("%s") {
        template
    } else {
        DEFAULT_SEARCH_TEMPLATE
    };
    tpl.replacen("%s", &encode_query(query), 1)
}

pub fn is_probably_url(input: &str) -> bool {
    let s = input.trim();
    if s.is_empty() {
        return false;
    }
    if s.starts_with("http://") || s.starts_with("https://") || s.starts_with("ftp://") {
        return true;
    }
    if s.starts_with("about:") || s.starts_with("file://") || s.starts_with("data:") {
        return true;
    }
    if s.contains(' ') || s.contains('\t') {
        return false;
    }
    let host_part = s.split('/').next().unwrap_or(s);
    let host_part = host_part.split('?').next().unwrap_or(host_part);
    let host_part = host_part.split('#').next().unwrap_or(host_part);
    let host_only = host_part.split(':').next().unwrap_or(host_part);
    if host_only == "localhost" {
        return true;
    }
    if host_only.parse::<std::net::IpAddr>().is_ok() {
        return true;
    }
    if let Some(dot) = host_only.rfind('.') {
        let tld = &host_only[dot + 1..];
        if tld.len() >= 2 && tld.chars().all(|c| c.is_ascii_alphabetic()) {
            return true;
        }
    }
    false
}

pub fn resolve_input(input: &str, search_template: &str) -> String {
    let s = input.trim();
    if s.is_empty() {
        return DEFAULT_HOMEPAGE.to_string();
    }
    if s.starts_with("about:") || s.starts_with("data:") || s.starts_with("file://") {
        return s.to_string();
    }
    if is_probably_url(s) {
        let with_scheme = if s.contains("://") {
            s.to_string()
        } else {
            format!("https://{s}")
        };
        return upgrade_to_https(&with_scheme);
    }
    build_search_url(s, search_template)
}

pub fn upgrade_to_https(url: &str) -> String {
    let lower = url.to_ascii_lowercase();
    if let Some(rest) = lower.strip_prefix("http://") {
        let host = extract_host(url);
        if !host.is_empty() && !is_local_or_private(&host) {
            // Preserve original case/path after the scheme.
            return format!("https://{}", &url[7..]);
        }
        let _ = rest;
    }
    url.to_string()
}

pub fn is_local_or_private(host: &str) -> bool {
    let h = host.trim().trim_matches(['[', ']']).to_ascii_lowercase();
    if h == "localhost" || h.ends_with(".local") || h.ends_with(".lan") || h.ends_with(".home") {
        return true;
    }
    if let Ok(ip) = h.parse::<std::net::IpAddr>() {
        return match ip {
            std::net::IpAddr::V4(v4) => {
                v4.is_loopback() || v4.is_private() || v4.is_link_local() || v4.octets()[0] == 0
            }
            std::net::IpAddr::V6(v6) => v6.is_loopback() || v6.is_unique_local(),
        };
    }
    false
}

pub fn extract_host(url: &str) -> String {
    let s = url.trim();
    let after_scheme = s.split("://").nth(1).unwrap_or(s);
    let host_port = after_scheme.split('/').next().unwrap_or(after_scheme);
    let host_port = host_port.split('?').next().unwrap_or(host_port);
    let host_port = host_port.split('#').next().unwrap_or(host_port);
    let host = host_port.rsplit('@').next().unwrap_or(host_port);
    let host = host.split(':').next().unwrap_or(host);
    host.trim_matches(['[', ']']).to_ascii_lowercase()
}

pub fn extract_domain(url: &str) -> String {
    let host = extract_host(url);
    if host.is_empty() {
        return String::new();
    }
    let parts: Vec<&str> = host.split('.').collect();
    if parts.len() <= 2 {
        host
    } else {
        format!("{}.{}", parts[parts.len() - 2], parts[parts.len() - 1])
    }
}

pub fn favicon_url(url: &str) -> String {
    let host = extract_host(url);
    if host.is_empty() {
        return String::new();
    }
    format!("https://www.google.com/s2/favicons?domain={host}&sz=64")
}

pub fn classify_input(input: &str) -> &'static str {
    let s = input.trim();
    if s.is_empty() {
        "empty"
    } else if is_probably_url(s) {
        "url"
    } else {
        "search"
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn resolves_bare_domain_to_https() {
        assert_eq!(resolve_input("example.com", DEFAULT_SEARCH_TEMPLATE), "https://example.com");
    }

    #[test]
    fn resolves_query_to_search() {
        let u = resolve_input("rust android browser", DEFAULT_SEARCH_TEMPLATE);
        assert!(u.starts_with("https://duckduckgo.com/?q=rust+android+browser"), "{u}");
    }

    #[test]
    fn keeps_localhost_http() {
        assert_eq!(resolve_input("http://localhost:8080/x", DEFAULT_SEARCH_TEMPLATE), "http://localhost:8080/x");
        assert_eq!(resolve_input("192.168.1.1/admin", DEFAULT_SEARCH_TEMPLATE), "https://192.168.1.1/admin");
    }

    #[test]
    fn upgrades_http_to_https() {
        assert_eq!(upgrade_to_https("http://example.com/a"), "https://example.com/a");
    }

    #[test]
    fn detects_urls() {
        assert!(is_probably_url("github.com/ferris"));
        assert!(is_probably_url("https://example.com"));
        assert!(!is_probably_url("how to bake bread"));
        assert!(!is_probably_url("hello"));
    }

    #[test]
    fn custom_search_template() {
        assert_eq!(
            build_search_url("a b", "https://search.example/?q=%s&lang=en"),
            "https://search.example/?q=a+b&lang=en"
        );
    }

    #[test]
    fn favicon_and_host() {
        assert_eq!(extract_host("https://sub.example.com/p?q=1"), "sub.example.com");
        assert!(favicon_url("https://example.com").contains("domain=example.com"));
    }
}
