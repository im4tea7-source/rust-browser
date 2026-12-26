#!/usr/bin/env python3
"""Carve panel composables out of MainActivity.BrowserScreen into MainActivity
extension composables (one file each).

Brace scanning is unreliable on Kotlin with strings/char literals in this file, so
blocks are found by indentation: a panel opens with `if (cond...) {` at 12 spaces and
closes at the first line that is exactly 12 spaces + `}`. Every block is then verified
with a naive brace count so a mid-string `}` would be caught rather than silently cut.
"""
import re, sys, pathlib

SRC = pathlib.Path("android/app/src/main/java/com/ferris/browser/MainActivity.kt")
CLOSE = " " * 12 + "}"
PANEL_INDENT = 12

LOCALS = {
    "context": "val context = androidx.compose.ui.platform.LocalContext.current",
    "scope": "val scope = androidx.compose.runtime.rememberCoroutineScope()",
    "p": "val p = com.ferris.browser.ui.aero.LocalAero.current",
    "clipboard": "val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current",
    "keyboard": "val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current",
    "focusManager": "val focusManager = androidx.compose.ui.platform.LocalFocusManager.current",
}
ALL_LOCALS = ["context", "scope", "p", "omniboxFocus", "interaction", "pageAnim", "keyboard",
              "focusManager", "hideKeyboard", "startPageVisible", "setStartPage", "overlayOpen",
              "quickLinks", "clipboard", "extPicker"]
PARAMS = {
    "hideKeyboard": "hideKeyboard: () -> Unit",
    "setStartPage": "setStartPage: (Boolean) -> Unit",
    "startPageVisible": "startPageVisible: Boolean",
    "omniboxFocus": "omniboxFocus: androidx.compose.ui.focus.FocusRequester",
    "pageAnim": "pageAnim: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>",
    "quickLinks": "quickLinks: List<com.ferris.browser.ui.aero.AeroQuickLink>",
    "interaction": "interaction: com.ferris.browser.ui.aero.AeroInteraction",
    "overlayOpen": "overlayOpen: Boolean",
    "extPicker": "extPicker: androidx.activity.result.ActivityResultLauncher<Array<String>>",
}


def find_block(lines, cond, lo, hi):
    pat = re.compile(r"^" + " " * PANEL_INDENT + r"if \(" + re.escape(cond) + r"[ )].*\{\s*$")
    hits = [i for i in range(lo, hi) if pat.match(lines[i])]
    if len(hits) != 1:
        return None, f"found {len(hits)} openings"
    s = hits[0]
    e = next((j for j in range(s + 1, hi) if lines[j] == CLOSE), None)
    if e is None:
        return None, "no closing line"
    block = lines[s:e + 1]
    text = "\n".join(block)
    if text.count("{") != text.count("}"):
        return None, f"brace mismatch {text.count('{')}/{text.count('}')}"
    return (s, e), None


def main(panels, dry=True):
    lines = SRC.read_text().split("\n")
    bs = next(i for i, l in enumerate(lines) if re.match(r"^    fun BrowserScreen\(\) \{", l))
    be = len(lines)
    report, edits, files = [], [], {}
    for pname, cond, fname in panels:
        rng, err = find_block(lines, cond, bs, be)
        if rng is None:
            report.append(f"{pname:20s} SKIP {cond}: {err}")
            continue
        s, e = rng
        body = lines[s:e + 1]
        blob = "\n".join(body)
        used_locals = [n for n in LOCALS if re.search(r"\b" + n + r"\b", blob)]
        used_params = [n for n in PARAMS if re.search(r"\b" + n + r"\b", blob)]
        unhandled = [n for n in ALL_LOCALS
                     if n not in LOCALS and n not in PARAMS and re.search(r"\b" + n + r"\b", blob)]
        if unhandled:
            report.append(f"{pname:20s} SKIP {cond}: unhandled locals {unhandled}")
            continue
        inner = body[1:-1]
        dedented = [l[8:] if l.startswith(" " * 8) else l for l in inner]
        negate = cond.startswith("!")
        base = cond[1:] if negate else cond
        guard = f"    if ({base}) return" if negate else f"    if (!{base}) return"
        fn = ["@androidx.compose.runtime.Composable",
              f"internal fun MainActivity.{pname}(" + ", ".join(PARAMS[n] for n in used_params) + ") {",
              guard]
        fn += ["    " + LOCALS[n] for n in used_locals]
        fn.append("")
        fn += [("    " + l) if l.strip() else "" for l in dedented]
        fn.append("}")
        files[fname] = fn
        args = ", ".join(used_params)
        edits.append((s, e + 1, [" " * PANEL_INDENT + f"{pname}({args})"]))
        report.append(f"{pname:20s} L{s+1}-{e+1} {e-s:4d} lines | locals={used_locals} params={used_params}")
    print("\n".join(report))
    if dry:
        print("\n[dry run]")
        return
    for s, e, new in sorted(edits, reverse=True):
        lines[s:e] = new
    SRC.write_text("\n".join(lines))
    src_text = SRC.read_text().split("\n")
    imports = [l for l in src_text if l.startswith("import ")]
    for fname, content in files.items():
        path = pathlib.Path("android/app/src/main/java/com/ferris/browser/ui/panels") / fname
        path.parent.mkdir(parents=True, exist_ok=True)
        head = ["package com.ferris.browser.ui.panels", "", "import com.ferris.browser.MainActivity"]
        head += imports
        path.write_text("\n".join(head + [""] + content) + "\n")
    print(f"\nwrote {len(files)} files")


PANELS = [
    ("FindPanel", "showFind", "FindPanel.kt"),
    ("HistoryPanel", "showHistory", "HistoryPanel.kt"),
    ("BookmarksPanel", "showBookmarks", "BookmarksPanel.kt"),
    ("ThemesPanel", "showThemes", "ThemesPanel.kt"),
    ("TabSwitcherPanel", "showTabSwitcher", "TabSwitcherPanel.kt"),
    ("MenuPanel", "showMenu", "MenuPanel.kt"),
    ("PalettePanel", "showPalette", "PalettePanel.kt"),
    ("SiteSettingsPanel", "showSiteSettings", "SiteSettingsPanel.kt"),
    ("DownloadsPanel", "showDownloads", "DownloadsPanel.kt"),
    ("ExtensionsPanel", "showExtensions", "ExtensionsPanel.kt"),
    ("SettingsPanel", "showSettings", "SettingsPanel.kt"),
]

if __name__ == "__main__":
    main(PANELS, dry="--write" not in sys.argv)
