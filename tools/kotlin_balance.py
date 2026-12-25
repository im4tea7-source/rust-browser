#!/usr/bin/env python3
"""Brace/paren/bracket balance check for Kotlin sources.

There is no Kotlin compiler in this sandbox, so this guards against the most
common class of syntax slip when patching files programmatically. It understands
string templates (${...}), raw strings, chars and comments.

    python3 tools/kotlin_balance.py app/src/main/java/...  (dirs or files)
"""
import sys
import pathlib


def balance(path):
    s = pathlib.Path(path).read_text()
    i, n = 0, len(s)
    depth = {'{': 0, '(': 0, '[': 0}
    mode = 'code'
    tmpl = 0
    while i < n:
        c = s[i]
        nxt = s[i + 1] if i + 1 < n else ''
        if mode == 'code':
            if c == '/' and nxt == '/':
                mode = 'line'; i += 2; continue
            if c == '/' and nxt == '*':
                mode = 'block'; i += 2; continue
            if s.startswith('"""', i):
                mode = 'raw'; i += 3; continue
            if c == '"':
                mode = 'str'; i += 1; continue
            if c == "'":
                mode = 'chr'; i += 1; continue
            if c in '{([':
                depth[c] += 1
            elif c == '}':
                if tmpl > 0:
                    tmpl -= 1
                    mode = 'str' if tmpl == 0 else 'code'
                    i += 1; continue
                depth['{'] -= 1
            elif c in ')]':
                depth[{')': '(', ']': '['}[c]] -= 1
            i += 1; continue
        if mode == 'line':
            if c == '\n':
                mode = 'code'
            i += 1; continue
        if mode == 'block':
            if c == '*' and nxt == '/':
                mode = 'code'; i += 2; continue
            i += 1; continue
        if mode == 'str':
            if c == '\\':
                i += 2; continue
            if c == '$' and nxt == '{':
                tmpl += 1; mode = 'code'; i += 2; continue
            if c == '"':
                mode = 'code'; i += 1; continue
            i += 1; continue
        if mode == 'raw':
            if s.startswith('"""', i):
                mode = 'code'; i += 3; continue
            i += 1; continue
        if mode == 'chr':
            if c == '\\':
                i += 2; continue
            if c == "'":
                mode = 'code'; i += 1; continue
            i += 1; continue
    return depth


def main(args):
    files = []
    for a in args:
        p = pathlib.Path(a)
        files.extend(p.rglob('*.kt') if p.is_dir() else [p])
    bad = 0
    for f in sorted(files):
        d = balance(f)
        ok = all(v == 0 for v in d.values())
        print(f"{f}: {d}" + ("" if ok else "  <-- UNBALANCED"))
        if not ok:
            bad += 1
    return 1 if bad else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
