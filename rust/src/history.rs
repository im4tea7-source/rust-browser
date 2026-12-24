//! History + bookmark domain logic (persistence is Room/SQLite on Android;
//! this module holds the ranking/search rules so they are testable in Rust).

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HistoryEntry {
    pub url: String,
    pub title: String,
    pub visit_count: u32,
    pub last_visit_ms: u64,
    pub is_private: bool,
}

#[derive(Debug, Default)]
pub struct HistoryStore {
    entries: Vec<HistoryEntry>,
}

impl HistoryStore {
    pub fn new() -> Self {
        Self { entries: Vec::new() }
    }

    /// Record a visit. Private visits are never stored.
    pub fn record(&mut self, url: &str, title: &str, now_ms: u64, is_private: bool) {
        if is_private || url.starts_with("about:") || url.starts_with("data:") {
            return;
        }
        if let Some(e) = self.entries.iter_mut().find(|e| e.url == url) {
            e.visit_count += 1;
            e.last_visit_ms = now_ms;
            if !title.is_empty() {
                e.title = title.to_string();
            }
        } else {
            self.entries.push(HistoryEntry {
                url: url.to_string(),
                title: title.to_string(),
                visit_count: 1,
                last_visit_ms: now_ms,
                is_private: false,
            });
        }
    }

    /// Omnibox suggestions: prefix/substring match, ranked by visits then recency.
    pub fn suggest(&self, query: &str, limit: usize) -> Vec<HistoryEntry> {
        let q = query.trim().to_ascii_lowercase();
        if q.is_empty() {
            let mut all = self.entries.clone();
            all.sort_by(|a, b| b.last_visit_ms.cmp(&a.last_visit_ms));
            all.truncate(limit);
            return all;
        }
        let mut hits: Vec<&HistoryEntry> = self
            .entries
            .iter()
            .filter(|e| {
                e.url.to_ascii_lowercase().contains(&q) || e.title.to_ascii_lowercase().contains(&q)
            })
            .collect();
        hits.sort_by(|a, b| {
            b.visit_count
                .cmp(&a.visit_count)
                .then(b.last_visit_ms.cmp(&a.last_visit_ms))
        });
        hits.into_iter().take(limit).cloned().collect()
    }

    pub fn remove(&mut self, url: &str) -> bool {
        let before = self.entries.len();
        self.entries.retain(|e| e.url != url);
        self.entries.len() != before
    }

    pub fn clear(&mut self) {
        self.entries.clear();
    }

    /// Remove entries older than `cutoff_ms`.
    pub fn prune_older_than(&mut self, cutoff_ms: u64) {
        self.entries.retain(|e| e.last_visit_ms >= cutoff_ms);
    }

    pub fn len(&self) -> usize {
        self.entries.len()
    }

    pub fn is_empty(&self) -> bool {
        self.entries.is_empty()
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Bookmark {
    pub id: u64,
    pub url: String,
    pub title: String,
    pub folder: String,
    pub created_ms: u64,
}

/// Export bookmarks as a Netscape HTML file (importable by Chrome/Firefox).
pub fn bookmarks_to_html(bookmarks: &[Bookmark]) -> String {
    let mut html = String::from(
        "<!DOCTYPE NETSCAPE-Bookmark-file-1>\n<!-- This is an automatically generated file. -->\n\
         <META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n\
         <TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n",
    );
    for b in bookmarks {
        let title = b.title.replace('&', "&amp;").replace('<', "&lt;");
        html.push_str(&format!(
            "    <DT><A HREF=\"{}\" ADD_DATE=\"{}\">{}</A>\n",
            b.url,
            b.created_ms / 1000,
            title
        ));
    }
    html.push_str("</DL><p>\n");
    html
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn records_and_suggests() {
        let mut h = HistoryStore::new();
        h.record("https://rust-lang.org", "Rust", 100, false);
        h.record("https://rust-lang.org", "Rust", 200, false);
        h.record("https://example.com", "Example", 300, false);
        h.record("https://secret.com", "Secret", 400, true); // private: ignored
        assert_eq!(h.len(), 2);
        let s = h.suggest("rust", 5);
        assert_eq!(s.len(), 1);
        assert_eq!(s[0].visit_count, 2);
        assert_eq!(h.suggest("", 5).len(), 2);
    }

    #[test]
    fn prune_and_remove() {
        let mut h = HistoryStore::new();
        h.record("https://a.com", "A", 100, false);
        h.record("https://b.com", "B", 900, false);
        h.prune_older_than(500);
        assert_eq!(h.len(), 1);
        assert!(h.remove("https://b.com"));
        assert!(h.is_empty());
    }

    #[test]
    fn html_export() {
        let b = vec![Bookmark { id: 1, url: "https://x.com".into(), title: "X & Y".into(), folder: "".into(), created_ms: 1_700_000_000_000 }];
        let html = bookmarks_to_html(&b);
        assert!(html.contains("HREF=\"https://x.com\""));
        assert!(html.contains("X &amp; Y"));
    }
}
