#!/usr/bin/env python3
"""Move member functions out of MainActivity.kt into MainActivity extension
functions in their own files. Indentation-based block detection; verifies braces.
Usage: move_member.py [--write]"""
import re, sys, pathlib

SRC = pathlib.Path("android/app/src/main/java/com/ferris/browser/MainActivity.kt")
CLOSE = "    }"

JOBS = [
    # (function name, target package dir, target file, imports extra)
    ("attachClients", "web", "WebViewClients.kt"),
    ("BrowserScreen", "ui/screens", "BrowserScreen.kt"),
]


def find_fn(lines, name):
    pat = re.compile(r"^    (?:@\w+\s*)?(?:internal |public )?fun " + re.escape(name) + r"\(")
    hits = [i for i, l in enumerate(lines) if pat.match(l)]
    if len(hits) != 1:
        return None
    s = hits[0]
    # include preceding annotations (@Composable etc.) directly above
    while s > 0 and lines[s - 1].strip().startswith("@"):
        s -= 1
    e = next((j for j in range(s + 1, len(lines)) if lines[j] == CLOSE), None)
    return (s, e)


def main(write=False):
    lines = SRC.read_text().split("\n")
    imports = [l for l in lines if l.startswith("import ")]
    report, edits, files = [], [], {}
    for name, pkgdir, fname in JOBS:
        rng = find_fn(lines, name)
        if rng is None:
            report.append(f"{name}: not found / ambiguous")
            continue
        s, e = rng
        block = lines[s:e + 1]
        text = "\n".join(block)
        if text.count("{") != text.count("}"):
            report.append(f"{name}: brace mismatch")
            continue
        # first non-annotation line carries the signature
        sig_i = next(k for k, l in enumerate(block) if re.search(r"\bfun " + re.escape(name) + r"\(", l))
        sig = block[sig_i].strip()
        new_sig = re.sub(r"(?:internal |public )?fun " + re.escape(name) + r"\(",
                         "internal fun MainActivity." + name + "(", sig)
        body = block[sig_i + 1:]
        dedented = [l[4:] if l.startswith("    ") else l for l in body]
        out = ["@androidx.compose.runtime.Composable"] if any(
            l.strip() == "@Composable" for l in block[:sig_i + 1]) else []
        out.append(new_sig)
        out += dedented
        blob = "\n".join(out)
        blob = blob.replace("this@MainActivity", "this@" + name)
        files[fname] = (pkgdir, blob)
        edits.append((s, e + 1, []))
        report.append(f"{name:16s} L{s+1}-{e+1} {e-s:4d} lines -> {pkgdir}/{fname}")
    print("\n".join(report))
    if not write:
        print("[dry run]")
        return
    for s, e, new in sorted(edits, reverse=True):
        lines[s:e] = new
    SRC.write_text("\n".join(lines))
    for fname, (pkgdir, blob) in files.items():
        pkg = "com.ferris.browser." + pkgdir.replace("/", ".")
        path = pathlib.Path("android/app/src/main/java/com/ferris/browser") / pkgdir / fname
        path.parent.mkdir(parents=True, exist_ok=True)
        head = [f"package {pkg}", "", "import com.ferris.browser.MainActivity",
                "import com.ferris.browser.*"] + imports
        path.write_text("\n".join(head + [""] + [blob]) + "\n")
    # MainActivity needs the new packages
    t = SRC.read_text()
    for pkg in {p for p, _ in files.values()}:
        imp = "import com.ferris.browser." + pkg.replace("/", ".") + ".*"
        if imp not in t:
            i = t.index("\nimport ")
            t = t[:i] + "\n" + imp + t[i:]
    SRC.write_text(t)
    print(f"wrote {len(files)} files")


if __name__ == "__main__":
    main(write="--write" in sys.argv)
