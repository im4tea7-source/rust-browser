//! `chrome.declarativeNetRequest` — MV3's declarative request-blocking engine.
//!
//! Extensions hand us static + dynamic + session rules; we compile them here in
//! Rust and evaluate them once per request from `shouldInterceptRequest`.
//!
//! Supported rule shape (Chrome subset):
//! ```json
//! { "id": 1, "priority": 1,
//!   "action": { "type": "block" | "redirect" | "upgradeScheme" | "allow" | "allowAllRequests" },
//!   "condition": {
//!     "urlFilter": "||ads.example^",
//!     "regexFilter": "…",                       // limited support, see `regex_to_filter`
//!     "resourceTypes": ["script", "image", "xmlhttprequest"],
//!     "requestDomains": ["ads.example"], "excludedRequestDomains": [],
//!     "initiatorDomains": ["news.example"], "excludedInitiatorDomains": [],
//!     "domains": ["news.example"],              // legacy alias for initiatorDomains
//!     "isUrlFilterCaseSensitive": false
//!   } }
//! ```
//!
//! `urlFilter` semantics implemented (Chrome's Adblock Plus subset):
//! `*` any run of characters · `^` separator or end of URL · `|` start/end anchor ·
//! `||` domain anchor (matches at the start of the host or after a dot).

use serde_json::Value;
use std::sync::{Mutex, OnceLock};

// ---------------------------------------------------------------- filter tokens

#[derive(Debug, Clone, PartialEq)]
enum Tok {
    Lit(String),
    Star,
    Sep,
    End,
}

#[derive(Debug, Clone)]
struct Filter {
    toks: Vec<Tok>,
    /// `||host` — the host part; matching then continues right after it.
    host_anchor: Option<String>,
    prefix_anchor: bool,
    case_sensitive: bool,
}

fn is_sep(c: char) -> bool {
    // Chrome: any character that is not a letter, digit, or one of _ - . %
    !(c.is_ascii_alphanumeric() || c == '_' || c == '-' || c == '.' || c == '%')
}

fn tokenize(pattern: &str) -> Vec<Tok> {
    let mut toks = Vec::new();
    let mut lit = String::new();
    for c in pattern.chars() {
        match c {
            '*' => {
                if !lit.is_empty() {
                    toks.push(Tok::Lit(std::mem::take(&mut lit)));
                }
                if toks.last() != Some(&Tok::Star) {
                    toks.push(Tok::Star);
                }
            }
            '^' => {
                if !lit.is_empty() {
                    toks.push(Tok::Lit(std::mem::take(&mut lit)));
                }
                toks.push(Tok::Sep);
            }
            _ => lit.push(c),
        }
    }
    if !lit.is_empty() {
        toks.push(Tok::Lit(lit));
    }
    toks
}

impl Filter {
    fn parse(pattern: &str, case_sensitive: bool) -> Filter {
        let mut p = if case_sensitive {
            pattern.to_string()
        } else {
            pattern.to_ascii_lowercase()
        };
        let mut host_anchor = None;
        let mut prefix_anchor = false;

        if let Some(rest) = p.strip_prefix("||") {
            // host part ends at the first special character
            let end = rest
                .find(|c| matches!(c, '^' | '/' | '*' | '|' | '?' | '&' | '='))
                .unwrap_or(rest.len());
            let (host, after) = rest.split_at(end);
            if !host.is_empty() {
                host_anchor = Some(host.to_string());
            }
            p = after.to_string();
        } else if let Some(rest) = p.strip_prefix('|') {
            prefix_anchor = true;
            p = rest.to_string();
        }

        let suffix_anchor = p.ends_with('|');
        if suffix_anchor {
            p.pop();
        }

        let mut toks = tokenize(&p);
        if suffix_anchor {
            toks.push(Tok::End);
        }
        Filter {
            toks,
            host_anchor,
            prefix_anchor,
            case_sensitive,
        }
    }

    fn normalise(&self, url: &str) -> String {
        if self.case_sensitive {
            url.to_string()
        } else {
            url.to_ascii_lowercase()
        }
    }

    fn matches(&self, url: &str) -> bool {
        let text = self.normalise(url);
        match &self.host_anchor {
            Some(host) => {
                let mut from = 0usize;
                while let Some(rel) = text[from..].find(host.as_str()) {
                    let at = from + rel;
                    let boundary_ok = at == 0
                        || matches!(
                            text.as_bytes()[at - 1] as char,
                            ':' | '/' | '.' | '@'
                        );
                    if boundary_ok {
                        let after = at + host.len();
                        if match_tokens(&self.toks, &text, after) {
                            return true;
                        }
                    }
                    from = at + 1;
                    if from >= text.len() {
                        break;
                    }
                }
                false
            }
            None if self.prefix_anchor => match_tokens(&self.toks, &text, 0),
            None => {
                for start in 0..=text.len() {
                    if match_tokens(&self.toks, &text, start) {
                        return true;
                    }
                }
                false
            }
        }
    }
}

fn match_tokens(toks: &[Tok], text: &str, start: usize) -> bool {
    fn go(toks: &[Tok], ti: usize, text: &str, si: usize) -> bool {
        if ti == toks.len() {
            return true;
        }
        match &toks[ti] {
            Tok::Lit(lit) => {
                if text[si..].starts_with(lit.as_str()) {
                    go(toks, ti + 1, text, si + lit.len())
                } else {
                    false
                }
            }
            Tok::End => si == text.len() && go(toks, ti + 1, text, si),
            Tok::Sep => {
                if si == text.len() {
                    // a trailing separator matches the end of the URL
                    go(toks, ti + 1, text, si)
                } else {
                    let c = text[si..].chars().next().unwrap_or('\0');
                    if is_sep(c) {
                        go(toks, ti + 1, text, si + c.len_utf8())
                    } else {
                        false
                    }
                }
            }
            Tok::Star => {
                let mut k = si;
                loop {
                    if go(toks, ti + 1, text, k) {
                        return true;
                    }
                    if k >= text.len() {
                        return false;
                    }
                    k += text[k..].chars().next().map(|c| c.len_utf8()).unwrap_or(1);
                }
            }
        }
    }
    if text.is_char_boundary(start) {
        go(toks, 0, text, start)
    } else {
        false
    }
}

/// Chrome allows `regexFilter`; we translate the common literal-with-wildcards
/// shape into our token matcher and refuse genuine regex constructs.
fn regex_to_filter(re: &str) -> Option<String> {
    let mut body = re;
    if let Some(b) = re.strip_prefix('^') {
        body = b;
    } else {
        // unanchored regex: treat as substring search
        let mut out = String::new();
        let anchored_end = body.ends_with('$');
        let core = body.trim_end_matches('$');
        let mut escaped = String::new();
        let mut chars = core.chars().peekable();
        while let Some(c) = chars.next() {
            match c {
                '\\' => {
                    if let Some(n) = chars.next() {
                        if n == '.' {
                            escaped.push('.');
                        } else {
                            return None;
                        }
                    }
                }
                '.' if chars.peek() == Some(&'*') => {
                    chars.next();
                    out.push_str(&escaped);
                    escaped.clear();
                    out.push('*');
                }
                '.' => return None,
                c if "()[]{}|+?$\\".contains(c) => return None,
                c => escaped.push(c),
            }
        }
        out.push_str(&escaped);
        if anchored_end {
            out.push('|');
        }
        return Some(out);
    }
    // anchored form: same treatment but keep the start anchor
    let anchored_end = body.ends_with('$');
    let core = body.trim_end_matches('$');
    let mut out = String::new();
    let mut escaped = String::new();
    let mut chars = core.chars().peekable();
    while let Some(c) = chars.next() {
        match c {
            '\\' => {
                if let Some(n) = chars.next() {
                    if n == '.' {
                        escaped.push('.');
                    } else {
                        return None;
                    }
                }
            }
            '.' if chars.peek() == Some(&'*') => {
                chars.next();
                out.push_str(&escaped);
                escaped.clear();
                out.push('*');
            }
            '.' => return None,
            c if "()[]{}|+?$\\".contains(c) => return None,
            c => escaped.push(c),
        }
    }
    out.push_str(&escaped);
    let mut full = String::from("|");
    full.push_str(&out);
    if anchored_end {
        full.push('|');
    }
    Some(full)
}

// ---------------------------------------------------------------------- rules

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum ActionKind {
    Block,
    Redirect,
    UpgradeScheme,
    Allow,
    /// matches like `allow` and additionally exempts subresources of that frame
    AllowAllRequests,
    Unsupported,
}

#[derive(Debug, Clone)]
pub struct Rule {
    pub id: i64,
    pub priority: i64,
    pub action: ActionKind,
    pub redirect: Option<String>,
    pub filter: Option<Filter>,
    pub resource_types: Vec<String>,
    pub request_domains: Vec<String>,
    pub excluded_request_domains: Vec<String>,
    pub initiator_domains: Vec<String>,
    pub excluded_initiator_domains: Vec<String>,
    pub ext_id: String,
}

fn host_of(url: &str) -> String {
    let s = url.trim();
    let after_scheme = s.split("://").nth(1).unwrap_or(s);
    let host_port = after_scheme.split('/').next().unwrap_or(after_scheme);
    let host_port = host_port.split('?').next().unwrap_or(host_port);
    let host = host_port.rsplit('@').next().unwrap_or(host_port);
    let host = host.split(':').next().unwrap_or(host);
    host.trim_matches(['[', ']']).to_ascii_lowercase()
}

fn strings(v: Option<&Value>) -> Vec<String> {
    match v {
        Some(Value::Array(a)) => a
            .iter()
            .filter_map(|x| x.as_str())
            .map(|s| s.to_ascii_lowercase())
            .collect(),
        _ => Vec::new(),
    }
}

fn domain_list_match(list: &[String], host: &str) -> bool {
    list.iter()
        .any(|d| host == d || host.ends_with(&format!(".{}", d)))
}

impl Rule {
    fn parse(v: &Value, ext_id: &str) -> Option<Rule> {
        let cond = v.get("condition")?;
        let action = v.get("action")?;
        let kind = match action.get("type").and_then(|t| t.as_str())? {
            "block" => ActionKind::Block,
            "redirect" => ActionKind::Redirect,
            "upgradeScheme" => ActionKind::UpgradeScheme,
            "allow" => ActionKind::Allow,
            "allowAllRequests" => ActionKind::AllowAllRequests,
            _ => ActionKind::Unsupported,
        };
        let redirect = action
            .get("redirect")
            .and_then(|r| r.get("url"))
            .and_then(|u| u.as_str())
            .map(|s| s.to_string());

        let case_sensitive = cond
            .get("isUrlFilterCaseSensitive")
            .and_then(|b| b.as_bool())
            .unwrap_or(false);

        let filter = if let Some(uf) = cond.get("urlFilter").and_then(|u| u.as_str()) {
            Some(Filter::parse(uf, case_sensitive))
        } else if let Some(rx) = cond.get("regexFilter").and_then(|r| r.as_str()) {
            regex_to_filter(rx).map(|p| Filter::parse(&p, case_sensitive))
        } else {
            // A rule with no URL condition applies to every request in its domains.
            Some(Filter::parse("", false))
        };

        let mut initiator_domains = strings(cond.get("initiatorDomains"));
        initiator_domains.extend(strings(cond.get("domains")));

        Some(Rule {
            id: v.get("id").and_then(|i| i.as_i64()).unwrap_or(0),
            priority: v.get("priority").and_then(|p| p.as_i64()).unwrap_or(1),
            action: if filter.is_none() && !matches!(kind, ActionKind::Unsupported) {
                // unsupported regex: keep the rule but never match it
                ActionKind::Unsupported
            } else {
                kind
            },
            redirect,
            filter,
            resource_types: strings(cond.get("resourceTypes")),
            request_domains: strings(cond.get("requestDomains")),
            excluded_request_domains: strings(cond.get("excludedRequestDomains")),
            initiator_domains,
            excluded_initiator_domains: strings(cond.get("excludedInitiatorDomains")),
            ext_id: ext_id.to_string(),
        })
    }

    fn matches(
        &self,
        url: &str,
        request_host: &str,
        resource_type: &str,
        initiator_host: &str,
    ) -> bool {
        if self.action == ActionKind::Unsupported {
            return false;
        }
        if !self.resource_types.is_empty()
            && !self.resource_types.iter().any(|t| t == resource_type)
        {
            return false;
        }
        if !self.request_domains.is_empty() && !domain_list_match(&self.request_domains, request_host)
        {
            return false;
        }
        if domain_list_match(&self.excluded_request_domains, request_host) {
            return false;
        }
        if !self.initiator_domains.is_empty()
            && !domain_list_match(&self.initiator_domains, initiator_host)
        {
            return false;
        }
        if domain_list_match(&self.excluded_initiator_domains, initiator_host) {
            return false;
        }
        match &self.filter {
            Some(f) => f.matches(url),
            None => false,
        }
    }
}

// -------------------------------------------------------------------- decision

#[derive(Debug, Clone, PartialEq)]
pub enum Decision {
    Allow,
    Block,
    Redirect(String),
}

/// Evaluate the compiled rule set for one request.
pub fn evaluate(rules: &[Rule], url: &str, resource_type: &str, initiator: &str) -> Decision {
    evaluate_opt(rules, url, resource_type, initiator).unwrap_or(Decision::Allow)
}

/// Like [`evaluate`], but `None` means *no rule matched* (so allow-by-default
/// can be distinguished from an explicit `allow` rule).
pub fn evaluate_opt(
    rules: &[Rule],
    url: &str,
    resource_type: &str,
    initiator: &str,
) -> Option<Decision> {
    let req_host = host_of(url);
    let init_host = host_of(initiator);
    let mut best: Option<&Rule> = None;
    for r in rules {
        if !r.matches(url, &req_host, resource_type, &init_host) {
            continue;
        }
        let better = match best {
            None => true,
            Some(b) => {
                r.priority > b.priority
                    || (r.priority == b.priority
                        && matches!(
                            r.action,
                            ActionKind::Allow | ActionKind::AllowAllRequests
                        )
                        && !matches!(
                            b.action,
                            ActionKind::Allow | ActionKind::AllowAllRequests
                        ))
            }
        };
        if better {
            best = Some(r);
        }
    }
    match best {
        None => None,
        Some(r) => Some(match r.action {
            ActionKind::Block => Decision::Block,
            ActionKind::Redirect => match &r.redirect {
                Some(u) if !u.is_empty() => Decision::Redirect(u.clone()),
                _ => Decision::Block,
            },
            ActionKind::UpgradeScheme => {
                if let Some(rest) = url.strip_prefix("http://") {
                    Decision::Redirect(format!("https://{}", rest))
                } else {
                    Decision::Allow
                }
            }
            _ => Decision::Allow,
        }),
    }
}

// ------------------------------------------------------------------ global state

struct Store {
    /// Rules declared by extensions (higher precedence).
    rules: Vec<Rule>,
    /// Rules compiled from the built-in EasyList/EasyPrivacy lists.
    filters: Vec<Rule>,
    unsupported: usize,
}

fn store() -> &'static Mutex<Store> {
    static S: OnceLock<Mutex<Store>> = OnceLock::new();
    S.get_or_init(|| {
        Mutex::new(Store {
            rules: Vec::new(),
            filters: Vec::new(),
            unsupported: 0,
        })
    })
}

/// Compile a JSON rule array (either from an extension or from the filter-list
/// translator) into rules. Returns the rules plus how many were unusable.
fn compile(json: &str) -> (Vec<Rule>, usize) {
    let parsed: Value = serde_json::from_str(json).unwrap_or(Value::Array(Vec::new()));
    let list = match &parsed {
        Value::Array(a) => a.clone(),
        Value::Object(o) => o
            .get("rules")
            .and_then(|r| r.as_array())
            .cloned()
            .unwrap_or_default(),
        _ => Vec::new(),
    };
    let mut rules = Vec::new();
    let mut unsupported = 0usize;
    for v in list.iter() {
        let ext = v.get("_ext").and_then(|e| e.as_str()).unwrap_or("");
        match Rule::parse(v, ext) {
            Some(r) => {
                if r.action == ActionKind::Unsupported {
                    unsupported += 1;
                }
                rules.push(r);
            }
            None => unsupported += 1,
        }
    }
    (rules, unsupported)
}

/// Replace the whole compiled rule set. `json` is a JSON array of rules; each
/// entry may carry `"_ext": "<extension id>"` for attribution.
/// Returns the number of active rules.
pub fn set_rules(json: &str) -> usize {
    let (rules, unsupported) = compile(json);
    let n = rules.len();
    if let Ok(mut s) = store().lock() {
        s.rules = rules;
        s.unsupported = unsupported;
    }
    n
}

/// Install the built-in filter-list rules (EasyList / EasyPrivacy compiled).
/// These run *below* extension rules: an extension `allow` still wins.
pub fn set_filters(json: &str) -> usize {
    let (rules, _) = compile(json);
    let n = rules.len();
    if let Ok(mut s) = store().lock() {
        s.filters = rules;
    }
    n
}

/// `""` (allow), `"block"`, or `"redirect:<url>"`.
pub fn decide(url: &str, resource_type: &str, initiator: &str) -> String {
    let guard = match store().lock() {
        Ok(g) => g,
        Err(_) => return String::new(),
    };
    if guard.rules.is_empty() && guard.filters.is_empty() {
        return String::new();
    }
    // 1. extension rules win; an explicit `allow` also overrides the built-in lists
    if let Some(ext) = evaluate_opt(&guard.rules, url, resource_type, initiator) {
        return match ext {
            Decision::Allow => String::new(),
            Decision::Block => "block".to_string(),
            Decision::Redirect(u) => format!("redirect:{}", u),
        };
    }
    // 2. built-in EasyList / EasyPrivacy rules
    match evaluate_opt(&guard.filters, url, resource_type, initiator) {
        Some(Decision::Block) => "block".to_string(),
        Some(Decision::Redirect(u)) => format!("redirect:{}", u),
        _ => String::new(),
    }
}

pub fn stats() -> String {
    let guard = match store().lock() {
        Ok(g) => g,
        Err(_) => return r#"{"rules":0,"unsupported":0}"#.to_string(),
    };
    format!(
        r#"{{"rules":{},"unsupported":{}}}"#,
        guard.rules.len(),
        guard.unsupported
    )
}

// ----------------------------------------------------------------------- tests

#[cfg(test)]
mod tests {
    use super::*;

    fn rule(json: &str) -> Rule {
        let v: Value = serde_json::from_str(json).unwrap();
        Rule::parse(&v, "test").unwrap()
    }

    #[test]
    fn host_anchor_blocks_subdomains() {
        let r = rule(r#"{"id":1,"action":{"type":"block"},
            "condition":{"urlFilter":"||doubleclick.net^"}}"#);
        assert!(r.matches(
            "https://ad.doubleclick.net/pixel?x=1",
            "ad.doubleclick.net",
            "image",
            "news.example"
        ));
        assert!(r.matches(
            "https://doubleclick.net/",
            "doubleclick.net",
            "script",
            "news.example"
        ));
        assert!(!r.matches(
            "https://notdoubleclick.net/x",
            "notdoubleclick.net",
            "script",
            "news.example"
        ));
    }

    #[test]
    fn separator_and_wildcards() {
        let r = rule(r#"{"id":2,"action":{"type":"block"},
            "condition":{"urlFilter":"/ads/*/banner^"}}"#);
        // `^` is a separator, and '.' is not one — so it needs the dot in the filter
        assert!(!r.matches(
            "https://x.example/ads/300x250/banner.gif",
            "x.example",
            "image",
            "x.example"
        ));
        assert!(r.matches(
            "https://x.example/ads/300x250/banner?x=1",
            "x.example",
            "image",
            "x.example"
        ));
        let r_ext = rule(r#"{"id":21,"action":{"type":"block"},
            "condition":{"urlFilter":"/ads/*/banner.gif^"}}"#);
        assert!(r_ext.matches(
            "https://x.example/ads/300x250/banner.gif?v=1",
            "x.example",
            "image",
            "x.example"
        ));
        assert!(!r_ext.matches(
            "https://x.example/ads/300x250/badge.gif",
            "x.example",
            "image",
            "x.example"
        ));
        // trailing separator also matches end of URL
        let r2 = rule(r#"{"id":3,"action":{"type":"block"},"condition":{"urlFilter":"||t.co^"}}"#);
        assert!(r2.matches("https://t.co", "t.co", "main_frame", ""));
    }

    #[test]
    fn prefix_and_suffix_anchors() {
        let pre = rule(r#"{"id":4,"action":{"type":"block"},
            "condition":{"urlFilter":"|https://ads.example/"}}"#);
        assert!(pre.matches("https://ads.example/x", "ads.example", "script", ""));
        assert!(!pre.matches("https://x.example/?u=https://ads.example/", "x.example", "script", ""));

        let suf = rule(r#"{"id":5,"action":{"type":"block"},
            "condition":{"urlFilter":".gif|"}}"#);
        assert!(suf.matches("https://x.example/a.gif", "x.example", "image", ""));
        assert!(!suf.matches("https://x.example/a.gif?x", "x.example", "image", ""));
    }

    #[test]
    fn resource_type_and_domain_filters() {
        let r = rule(r#"{"id":6,"action":{"type":"block"},
            "condition":{"urlFilter":"tracker","resourceTypes":["script"],
            "initiatorDomains":["news.example"]}}"#);
        assert!(r.matches("https://t.example/tracker.js", "t.example", "script", "news.example"));
        assert!(!r.matches("https://t.example/tracker.js", "t.example", "image", "news.example"));
        assert!(!r.matches("https://t.example/tracker.js", "t.example", "script", "other.example"));
    }

    #[test]
    fn allow_beats_block_at_equal_priority() {
        let rules = vec![
            rule(r#"{"id":10,"priority":1,"action":{"type":"block"},
                "condition":{"urlFilter":"||cdn.example^"}}"#),
            rule(r#"{"id":11,"priority":1,"action":{"type":"allow"},
                "condition":{"urlFilter":"||cdn.example/ok^"}}"#),
        ];
        assert_eq!(
            evaluate(&rules, "https://cdn.example/ok/x.js", "script", ""),
            Decision::Allow
        );
        assert_eq!(
            evaluate(&rules, "https://cdn.example/ad/x.js", "script", ""),
            Decision::Block
        );
    }

    #[test]
    fn higher_priority_wins() {
        let rules = vec![
            rule(r#"{"id":12,"priority":5,"action":{"type":"block"},
                "condition":{"urlFilter":"x.example"}}"#),
            rule(r#"{"id":13,"priority":1,"action":{"type":"allow"},
                "condition":{"urlFilter":"x.example"}}"#),
        ];
        assert_eq!(evaluate(&rules, "https://x.example/a", "image", ""), Decision::Block);
    }

    #[test]
    fn redirect_and_upgrade_scheme() {
        let rules = vec![rule(r#"{"id":14,"action":{"type":"redirect",
            "redirect":{"url":"https://safe.example/blocked"}},
            "condition":{"urlFilter":"||bad.example^"}}"#)];
        assert_eq!(
            evaluate(&rules, "https://bad.example/x", "main_frame", ""),
            Decision::Redirect("https://safe.example/blocked".to_string())
        );

        let up = vec![rule(r#"{"id":15,"action":{"type":"upgradeScheme"},
            "condition":{"resourceTypes":["main_frame"]}}"#)];
        assert_eq!(
            evaluate(&up, "http://plain.example/", "main_frame", ""),
            Decision::Redirect("https://plain.example/".to_string())
        );
        assert_eq!(evaluate(&up, "https://plain.example/", "main_frame", ""), Decision::Allow);
    }

    #[test]
    fn excluded_domains_win() {
        let r = rule(r#"{"id":16,"action":{"type":"block"},
            "condition":{"urlFilter":"ads","excludedRequestDomains":["keep.example"]}}"#);
        assert!(r.matches("https://ads.example/x", "ads.example", "script", ""));
        assert!(!r.matches("https://ads.keep.example/x", "ads.keep.example", "script", ""));
    }

    #[test]
    fn regex_filter_literal_subset() {
        assert_eq!(regex_to_filter("^https://ads\\..*").as_deref(), Some("|https://ads.*"));
        assert_eq!(regex_to_filter("tracker.*\\.gif$").as_deref(), Some("tracker*.gif|"));
        assert_eq!(regex_to_filter("(a|b)"), None);
    }

    #[test]
    fn extension_allow_overrides_builtin_filters() {
        set_filters(
            r#"[{"id":1,"action":{"type":"block"},"condition":{"urlFilter":"||ads.example^"}}]"#,
        );
        set_rules(
            r#"[{"id":2,"action":{"type":"allow"},"condition":{"urlFilter":"||ads.example/ok^"}}]"#,
        );
        assert_eq!(decide("https://ads.example/x", "script", "news.example"), "block");
        assert_eq!(decide("https://ads.example/ok/y", "script", "news.example"), "");
        // filter lists alone still block after the extension set is cleared
        set_rules("[]");
        assert_eq!(decide("https://ads.example/x", "script", "news.example"), "block");
        set_filters("[]");
        assert_eq!(decide("https://ads.example/x", "script", "news.example"), "");
    }

    #[test]
    fn set_rules_replaces_and_counts() {
        let n = set_rules(r#"[{"_ext":"a","id":1,"action":{"type":"block"},
            "condition":{"urlFilter":"||nope.example^"}}]"#);
        assert_eq!(n, 1);
        assert_eq!(decide("https://nope.example/x", "script", "x.example"), "block");
        assert_eq!(decide("https://fine.example/x", "script", "x.example"), "");
        let n2 = set_rules("[]");
        assert_eq!(n2, 0);
        assert_eq!(decide("https://nope.example/x", "script", "x.example"), "");
    }
}
