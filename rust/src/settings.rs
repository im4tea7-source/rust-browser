//! Browser settings model (mirrored in DataStore on Android).

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Settings {
    pub search_template: String,
    pub homepage: String,
    pub js_enabled: bool,
    pub desktop_ua: bool,
    pub blocker_enabled: bool,
    pub cosmetic_hiding: bool,
    pub https_first: bool,
    pub dark_mode: String, // "system" | "light" | "dark"
    pub accent_seed: String,
    pub clear_history_on_exit: bool,
    pub extension_injection: bool,
}

impl Default for Settings {
    fn default() -> Self {
        Self {
            search_template: crate::url_engine::DEFAULT_SEARCH_TEMPLATE.into(),
            homepage: crate::url_engine::DEFAULT_HOMEPAGE.into(),
            js_enabled: true,
            desktop_ua: false,
            blocker_enabled: true,
            cosmetic_hiding: true,
            https_first: true,
            dark_mode: "system".into(),
            accent_seed: "ferris".into(),
            clear_history_on_exit: false,
            extension_injection: true,
        }
    }
}

impl Settings {
    pub fn to_json(&self) -> String {
        serde_json::to_string(self).unwrap_or_else(|_| "{}".into())
    }

    pub fn from_json(json: &str) -> Self {
        serde_json::from_str(json).unwrap_or_default()
    }

    /// Validate a user-supplied search template (must contain %s and be https).
    pub fn validate_search_template(tpl: &str) -> Result<(), String> {
        let t = tpl.trim();
        if !t.contains("%s") {
            return Err("Search template must contain %s".into());
        }
        if !(t.starts_with("https://") || t.starts_with("http://")) {
            return Err("Search template must start with http:// or https://".into());
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn defaults_and_roundtrip() {
        let s = Settings::default();
        assert!(s.js_enabled);
        assert_eq!(s.dark_mode, "system");
        let back = Settings::from_json(&s.to_json());
        assert_eq!(back.search_template, s.search_template);
        assert_eq!(Settings::from_json("not json").homepage, s.homepage);
    }

    #[test]
    fn validates_template() {
        assert!(Settings::validate_search_template("https://x.com/?q=%s").is_ok());
        assert!(Settings::validate_search_template("https://x.com/").is_err());
        assert!(Settings::validate_search_template("ftp://x/%s").is_err());
    }
}
