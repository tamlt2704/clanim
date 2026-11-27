#!/usr/bin/env bash
# Build the static site in dist/: docs at dist/index.html, app at dist/app/.
# (build-static.cmd does the same on Windows.)
set -euo pipefail
cd "$(dirname "$0")"
clojure -M:dev -m shadow.cljs.devtools.cli release site
mkdir -p dist/app
cp public/*.html dist/app/
cp -r public/textures dist/app/
[ -d public/voice ] && cp -r public/voice dist/app/      # recorded narration
cp docs/*.html dist/
[ -d docs/media ] && cp -r docs/media dist/
echo "Built dist/"
