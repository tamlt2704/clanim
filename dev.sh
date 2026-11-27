#!/usr/bin/env bash
# Linux/macOS: shadow-cljs (shadow.cmd does the same on Windows). With no arguments: watch the app,
# dev server on http://localhost:8080, docs on :8081, nREPL on 7888.
#   ./dev.sh                 ./dev.sh compile test          ./dev.sh release site
set -euo pipefail
cd "$(dirname "$0")"
[ $# -eq 0 ] && set -- watch app
exec clojure -M:dev -m shadow.cljs.devtools.cli "$@"
