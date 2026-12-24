//! Adaptive palette extraction: dominant color from raw RGBA pixels.
//! Used to tint the browser chrome to match wallpaper / page favicons.

/// Quantize pixels into 5-bit-per-channel buckets and return the most
/// frequent bucket as `#RRGGBB`. Input is packed RGBA bytes.
pub fn dominant_hex(rgba: &[u8]) -> String {
    if rgba.len() < 4 {
        return "#6750A4".into(); // Material baseline seed
    }
    use std::collections::HashMap;
    let mut counts: HashMap<u32, u32> = HashMap::new();
    for px in rgba.chunks_exact(4) {
        let (r, g, b, a) = (px[0], px[1], px[2], px[3]);
        if a < 128 {
            continue; // skip transparent
        }
        let key = ((r as u32 >> 3) << 10) | ((g as u32 >> 3) << 5) | (b as u32 >> 3);
        *counts.entry(key).or_insert(0) += 1;
    }
    let Some((&best, _)) = counts.iter().max_by_key(|(_, c)| *c) else {
        return "#6750A4".into();
    };
    let r = (((best >> 10) & 0x1F) << 3) as u8;
    let g = (((best >> 5) & 0x1F) << 3) as u8;
    let b = ((best & 0x1F) << 3) as u8;
    format!("#{r:02X}{g:02X}{b:02X}")
}

/// Relative luminance (WCAG) of a `#RRGGBB` color — for picking light/dark chrome.
pub fn luminance(hex: &str) -> f64 {
    let h = hex.trim_start_matches('#');
    if h.len() != 6 {
        return 0.0;
    }
    let Ok(v) = u32::from_str_radix(h, 16) else { return 0.0 };
    let (r, g, b) = (((v >> 16) & 0xFF) as f64 / 255.0, ((v >> 8) & 0xFF) as f64 / 255.0, (v & 0xFF) as f64 / 255.0);
    let f = |c: f64| if c <= 0.03928 { c / 12.92 } else { ((c + 0.055) / 1.055).powf(2.4) };
    0.2126 * f(r) + 0.7152 * f(g) + 0.0722 * f(b)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dominant_color() {
        // 3 red pixels, 1 blue pixel -> red wins
        let rgba = [255, 0, 0, 255, 255, 0, 0, 255, 255, 0, 0, 255, 0, 0, 255, 255];
        let hex = dominant_hex(&rgba);
        assert!(hex.starts_with("#F8"), "{hex}"); // quantized 248
        assert_eq!(dominant_hex(&[]), "#6750A4");
    }

    #[test]
    fn luminance_range() {
        assert!(luminance("#FFFFFF") > 0.9);
        assert!(luminance("#000000") < 0.1);
    }
}
