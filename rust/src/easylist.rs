//! EasyList / EasyPrivacy (Adblock Plus syntax) → `declarativeNetRequest` rules.
//!
//! The filter lists are plain text. Rather than inventing a second matching
//! engine, this module *translates* ABP filters into the same rule shape the
//! extension API produces, so `dnr::evaluate` does the matching for both —
//! one hot path, one set of semantics to test.
//!
//! Supported filter syntax:
//! ```text
//! ||ads.example^$script,image,third-party        block
//! @@||cdn.example^$document                      exception (allow)
//! /banner/*/300x250^$image                       plain pattern
//! |https://track.example/v1/|                    start/end anchors
//! example.com##.ad-slot                          cosmetic (element hiding)
//! example.com#@#.ad-slot                         cosmetic exception
//! ! comment                                      ignored
//! [Adblock Plus 2.0]                             header, ignored
//! ```
//!
//! Options understood: `script`, `image`, `stylesheet`, `object`, `xmlhttprequest`,
//! `subdocument`, `document`, `font`, `media`, `websocket`, `ping`, `other`,
//! `third-party` / `~third-party` (approximated away — WebView gives us no
//! initiator trust signal per request), `domain=a.com|~b.com`, `important`
//! (priority bump), `popup` (block), `elemhide`/`generichide` (ignored),
//! `redirect…`, `csp…`, `removeparam…` (treated as block).
//! Anything unrecognised is skipped rather than mishandled.

use serde_json::{json, Value};

/// ABP option → DNR resource type.
fn resource_type(opt: &str) -> Option<&'static str> {
    Some(match opt {
        "script" => "script",
        "image" => "image",
        "stylesheet" => "stylesheet",
        "object" | "object-subrequest" => "object",
        "xmlhttprequest" => "xmlhttprequest",
        "subdocument" => "sub_frame",
        "document" => "main_frame",
        "font" => "font",
        "media" => "media",
        "websocket" => "websocket",
        "ping" | "beacon" => "ping",
        "other" => "other",
        _ => return None,
    })
}

/// Split `pattern$opt1,opt2=value` honouring `$` inside `$domain=` values.
fn split_options(line: &str) -> (&str, Option<&str>) {
    match line.find('$') {
        Some(i) => (&line[..i], Some(&line[i + 1..])),
        None => (line, None),
    }
}

fn host_part(pattern: &str) -> Option<String> {
    let rest = pattern.strip_prefix("||")?;
    let end = rest
        .find(|c| matches!(c, '^' | '/' | '*' | '|' | '?' | '&' | '='))
        .unwrap_or(rest.len());
    let host = &rest[..end];
    if host.is_empty() {
        None
    } else {
        Some(host.to_ascii_lowercase())
    }
}

/// One ABP line → a rule object, or None when the line is not a network filter.
pub fn filter_to_rule(line: &str, id: i64) -> Option<Value> {
    let raw = line.trim();
    if raw.is_empty()
        || raw.starts_with('!')
        || raw.starts_with('[')
        || raw.starts_with("# ")
        || raw.starts_with("!#")
    {
        return None;
    }
    // cosmetic / scriptlet lines are handled by `cosmetic_css`
    if raw.contains("##") || raw.contains("#@#") || raw.contains("#?#") || raw.contains("#$#") {
        return None;
    }

    let (body, options) = split_options(raw);
    let mut pattern = body.trim();
    if pattern.is_empty() && options.is_none() {
        return None;
    }

    let mut allow = false;
    if let Some(rest) = pattern.strip_prefix("@@") {
        allow = true;
        pattern = rest;
    }

    let mut types: Vec<&str> = Vec::new();
    let mut initiators: Vec<String> = Vec::new();
    let mut excluded: Vec<String> = Vec::new();
    let mut priority: i64 = 1;

    if let Some(opts) = options {
        for opt in opts.split(',') {
            let opt = opt.trim();
            if opt.is_empty() {
                continue;
            }
            if let Some(t) = resource_type(opt) {
                types.push(t);
                continue;
            }
            if let Some(domains) = opt.strip_prefix("domain=") {
                for d in domains.split('|') {
                    let d = d.trim().to_ascii_lowercase();
                    if d.is_empty() {
                        continue;
                    }
                    if let Some(neg) = d.strip_prefix('~') {
                        excluded.push(neg.to_string());
                    } else {
                        initiators.push(d);
                    }
                }
                continue;
            }
            if opt == "important" {
                priority = 10;
                continue;
            }
            if opt == "third-party" || opt == "~third-party" || opt == "~document" {
                // no per-request initiator trust signal in WebView: ignore
                continue;
            }
            if opt.starts_with("redirect=")
                || opt.starts_with("csp=")
                || opt.starts_with("removeparam")
                || opt == "popup"
                || opt.starts_with("rewrite=")
            {
                continue; // accepted, treated as a plain block
            }
            if opt.starts_with('~') {
                // negated resource type: `~image` etc. — drop the rule (rare, risky)
                if resource_type(opt.trim_start_matches('~')).is_some() {
                    return None;
                }
                continue;
            }
            // unknown option: skip the filter rather than over-block
            if opt.chars().all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_') {
                return None;
            }
        }
    }

    let mut condition = serde_json::Map::new();
    if !pattern.is_empty() {
        condition.insert("urlFilter".into(), json!(pattern));
    }
    if !types.is_empty() {
        condition.insert("resourceTypes".into(), json!(types));
    }
    if !initiators.is_empty() {
        condition.insert("initiatorDomains".into(), json!(initiators));
    }
    if !excluded.is_empty() {
        condition.insert("excludedInitiatorDomains".into(), json!(excluded));
    }

    Some(json!({
        "id": id,
        "priority": if allow { priority + 5 } else { priority },
        "action": { "type": if allow { "allow" } else { "block" } },
        "condition": Value::Object(condition),
    }))
}

/// Parse a whole list. Returns `{"rules":[…],"network":n,"cosmetic":n,"skipped":n}`.
pub fn parse_list(text: &str) -> String {
    let mut rules: Vec<Value> = Vec::new();
    let mut cosmetic = 0usize;
    let mut skipped = 0usize;
    let mut id = 1i64;

    for line in text.lines() {
        let trimmed = line.trim();
        if trimmed.is_empty() || trimmed.starts_with('!') || trimmed.starts_with('[') {
            continue;
        }
        if trimmed.contains("##") || trimmed.contains("#@#") || trimmed.contains("#?#") {
            if !is_cosmetic_exception(trimmed) {
                cosmetic += 1;
            }
            continue;
        }
        match filter_to_rule(trimmed, id) {
            Some(rule) => {
                rules.push(rule);
                id += 1;
            }
            None => {
                if !trimmed.starts_with('#') {
                    skipped += 1;
                }
            }
        }
    }

    json!({
        "rules": rules,
        "network": id - 1,
        "cosmetic": cosmetic,
        "skipped": skipped,
    })
    .to_string()
}

fn is_cosmetic_exception(line: &str) -> bool {
    line.contains("#@#")
}

/// Collect the element-hiding selectors into one stylesheet.
///
/// Generic selectors (`##.ad`) apply everywhere; domain-scoped ones
/// (`example.com##.promo`) are emitted as `body[data-rrf-host~="example.com"]`
/// prefixed rules is *not* possible in a static sheet, so they are folded into a
/// single unscoped rule only when the domain is a suffix anchor we can express —
/// in practice we keep generic rules and drop scoped ones (documented limit).
pub fn cosmetic_css(text: &str) -> String {
    let mut selectors: Vec<String> = Vec::new();
    let mut exceptions: Vec<String> = Vec::new();

    for line in text.lines() {
        let line = line.trim();
        if line.is_empty() || line.starts_with('!') {
            continue;
        }
        if !line.contains("##") && !line.contains("#@#") {
            continue;
        }
        let has_domain = !line.starts_with("##") && !line.starts_with("#@#");
        if has_domain {
            // domain-scoped rules need per-page evaluation; skipped deliberately
            continue;
        }
        if let Some(sel) = line.strip_prefix("##") {
            let sel = sel.trim();
            if is_safe_selector(sel) {
                selectors.push(sel.to_string());
            }
        } else if let Some(sel) = line.strip_prefix("#@#") {
            let sel = sel.trim();
            if is_safe_selector(sel) {
                exceptions.push(sel.to_string());
            }
        }
    }

    selectors.retain(|s| !exceptions.contains(s));
    selectors.sort();
    selectors.dedup();
    if selectors.is_empty() {
        return String::new();
    }
    format!("{}{{display:none!important}}", selectors.join(","))
}

fn is_safe_selector(sel: &str) -> bool {
    !sel.is_empty()
        && sel.len() < 120
        && !sel.contains('{')
        && !sel.contains('}')
        && !sel.contains('<')
        && !sel.contains(';')
        && sel.chars().all(|c| {
            c.is_ascii_alphanumeric()
                || matches!(
                    c,
                    '.' | '#' | '[' | ']' | '=' | '"' | '\'' | '-' | '_' | ':' | ' ' | ',' | '>'
                        | '+' | '~' | '*' | '(' | ')' | '^' | '$' | '|'
                )
        })
}

/// Convenience for the JNI layer: rules JSON array only.
pub fn parse_rules_json(text: &str) -> String {
    let parsed: Value = serde_json::from_str(&parse_list(text)).unwrap_or(Value::Null);
    match parsed.get("rules") {
        Some(r) => r.to_string(),
        None => "[]".to_string(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn rule(line: &str) -> Option<Value> {
        filter_to_rule(line, 1)
    }

    #[test]
    fn comments_and_headers_are_ignored() {
        assert!(rule("! Title: EasyList").is_none());
        assert!(rule("[Adblock Plus 2.0]").is_none());
        assert!(rule("").is_none());
    }

    #[test]
    fn simple_domain_filter_becomes_block() {
        let r = rule("||doubleclick.net^").unwrap();
        assert_eq!(r["action"]["type"], "block");
        assert_eq!(r["condition"]["urlFilter"], "||doubleclick.net^");
        assert_eq!(r["priority"], 1);
    }

    #[test]
    fn resource_type_options_map_to_dnr_types() {
        let r = rule("||ads.example^$script,image,xmlhttprequest").unwrap();
        assert_eq!(
            r["condition"]["resourceTypes"],
            json!(["script", "image", "xmlhttprequest"])
        );
    }

    #[test]
    fn subdocument_and_document_use_frame_types() {
        let r = rule("||ads.example^$subdocument,document").unwrap();
        assert_eq!(r["condition"]["resourceTypes"], json!(["sub_frame", "main_frame"]));
    }

    #[test]
    fn exception_filters_become_allow_rules_with_a_priority_bump() {
        let r = rule("@@||cdn.example^$script").unwrap();
        assert_eq!(r["action"]["type"], "allow");
        assert_eq!(r["priority"], 6);
    }

    #[test]
    fn domain_option_splits_includes_and_excludes() {
        let r = rule("||tracker.example^$domain=news.example|~keep.example").unwrap();
        assert_eq!(r["condition"]["initiatorDomains"], json!(["news.example"]));
        assert_eq!(r["condition"]["excludedInitiatorDomains"], json!(["keep.example"]));
    }

    #[test]
    fn important_raises_priority() {
        let r = rule("||ads.example^$important").unwrap();
        assert_eq!(r["priority"], 10);
    }

    #[test]
    fn third_party_is_approximated_not_dropped() {
        let r = rule("||ads.example^$third-party,script").unwrap();
        assert_eq!(r["condition"]["resourceTypes"], json!(["script"]));
    }

    #[test]
    fn cosmetic_lines_are_not_network_rules() {
        assert!(rule("example.com##.ad-slot").is_none());
        assert!(rule("##.banner-ad").is_none());
    }

    #[test]
    fn parse_list_counts_and_skips() {
        let text = "\
! comment
||ads.example^
||tracker.example^$script
example.com##.ad
##.sponsored
[Adblock Plus 2.0]
";
        let parsed: Value = serde_json::from_str(&parse_list(text)).unwrap();
        assert_eq!(parsed["network"], 2);
        assert_eq!(parsed["cosmetic"], 2);
        assert_eq!(parsed["rules"].as_array().unwrap().len(), 2);
    }

    #[test]
    fn cosmetic_css_keeps_generic_selectors_only() {
        let text = "\
##.banner-ad
##.sponsored
example.com##.scoped
#@#.keepme
##.keepme
";
        let css = cosmetic_css(text);
        assert!(css.contains(".banner-ad"));
        assert!(css.contains(".sponsored"));
        assert!(!css.contains(".scoped"));
        assert!(!css.contains(".keepme"), "exception must remove the selector: {css}");
        assert!(css.ends_with("{display:none!important}"));
    }

    #[test]
    fn unsafe_selectors_are_dropped() {
        assert!(!is_safe_selector("div{background:url(x)}"));
        assert!(!is_safe_selector("<script>"));
        assert!(is_safe_selector("div.ad-slot"));
    }

    #[test]
    fn host_part_extraction() {
        assert_eq!(host_part("||ads.example^").as_deref(), Some("ads.example"));
        assert_eq!(host_part("||ads.example^$script").as_deref(), Some("ads.example"));
        assert_eq!(host_part("/banner^").as_deref(), None);
    }
}
