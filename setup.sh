#!/usr/bin/env bash
# Set up clanim on a fresh Linux machine (Debian/Ubuntu with apt; other distros: install the
# same packages yourself, then run this with --no-apt).
#
#   ./setup.sh            install what is missing, download the dependencies, build and test
#   ./setup.sh --no-apt   skip the system packages (Java 17+, Node 22+, Python 3, Chromium, curl)
#
# Then:  ./dev.sh  (dev server on http://localhost:8080, docs on :8081, nREPL on 7888)
# Safe to run again: it only installs what is missing.
set -euo pipefail
cd "$(dirname "$0")"

say() { printf '\n\033[1;34m== %s\033[0m\n' "$*"; }
have() { command -v "$1" >/dev/null 2>&1; }
SUDO=$([ "$(id -u)" = 0 ] && echo "" || echo sudo)

java_ok() { have java && [ "$(java -version 2>&1 | sed -nE 's/.*version "([0-9]+).*/\1/p' | head -1)" -ge 17 ]; }
node_ok() { have node && [ "$(node -p 'process.versions.node.split(".")[0]')" -ge 22 ]; }

# --- 1. system packages ---------------------------------------------------------------------
if [ "${1:-}" != "--no-apt" ]; then
  if ! have apt-get; then
    echo "No apt-get here. Install Java 17+, Node 22+, Python 3, Chromium and curl, then run: ./setup.sh --no-apt"
    exit 1
  fi
  say "System packages"
  $SUDO apt-get update -q
  pkgs=(curl ca-certificates git python3 rlwrap)
  java_ok || pkgs+=(openjdk-17-jdk-headless)
  have chromium || have chromium-browser || have google-chrome || pkgs+=(chromium)
  pkgs+=(fonts-noto-cjk)                                   # Chinese characters in the browser
  $SUDO apt-get install -y -q "${pkgs[@]}" || $SUDO apt-get install -y -q "${pkgs[@]/chromium/chromium-browser}"
  if ! node_ok; then
    say "Node 22 (NodeSource)"
    curl -fsSL https://deb.nodesource.com/setup_22.x | $SUDO bash -
    $SUDO apt-get install -y -q nodejs
  fi
fi
java_ok || { echo "Java 17 or newer is needed (java -version)."; exit 1; }
node_ok || { echo "Node 22 or newer is needed (node --version)."; exit 1; }

# --- 2. Clojure CLI -------------------------------------------------------------------------
if ! have clojure; then
  say "Clojure CLI"
  curl -fsSL -o /tmp/clojure-install.sh https://github.com/clojure/brew-install/releases/latest/download/linux-install.sh
  $SUDO bash /tmp/clojure-install.sh
  rm -f /tmp/clojure-install.sh
fi

# --- 3. project dependencies ----------------------------------------------------------------
say "npm packages"
npm ci --no-audit --no-fund
say "Clojure dependencies (shadow-cljs from Clojars)"
clojure -P -M:dev && clojure -P -M:repl

# --- 4. build and check ---------------------------------------------------------------------
say "Tests (also writes docs/api.json)"
clojure -M:dev -m shadow.cljs.devtools.cli compile test
say "Docs and static site (dist/)"
python3 docs/build.py
./build-static.sh

cat <<'EOF'

Done. Next:
  ./dev.sh                                      dev server: http://localhost:8080 (docs :8081, nREPL 7888)
  node render.mjs src/demo/scripts/movie.txt    a script to video (uses dist/)
  node docs/export-scenes.mjs cube-story out/movie --fps 30    a scene to video (dev server running)
EOF
