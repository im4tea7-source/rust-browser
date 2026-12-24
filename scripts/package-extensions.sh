#!/usr/bin/env bash
# Zip each sample extension into a Chrome-Web-Store-style .zip (manifest at root).
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p dist/extensions
for d in extensions/sample-*; do
  name=$(basename "$d")
  (cd "$d" && zip -r "../../dist/extensions/${name}.zip" . -x "*.DS_Store" >/dev/null)
  echo "packed dist/extensions/${name}.zip"
done
ls -lh dist/extensions/
