#!/bin/sh
# Start the clanim build, a browser runtime for the REPL, and then the chosen tool:
#   emacs (default) | shell | serve
set -e
cd /work/clanim
LOG=/tmp/shadow.log

echo "clanim: starting the build (log: $LOG) ..."
clojure -M:dev:cider -m shadow.cljs.devtools.cli watch app \
  > "$LOG" 2>&1 &

i=0
until grep -q "Build completed" "$LOG" 2>/dev/null; do
  i=$((i + 1))
  if [ $i -gt 600 ] || grep -q "Build failure" "$LOG"; then tail -40 "$LOG"; exit 1; fi
  sleep 1
done
echo "clanim: build ready"

# The REPL evaluates in a browser: keep one open (headless). Your own browser works too.
chromium --headless=new --no-sandbox --disable-dev-shm-usage --use-angle=swiftshader --enable-unsafe-swiftshader \
  --autoplay-policy=no-user-gesture-required --remote-debugging-port=9222 \
  http://localhost:8080/index.html > /tmp/chromium.log 2>&1 &
sleep 3

cat <<MSG
clanim is running:
  app         http://localhost:8080/index.html   (playground: /playground.html)
  docs        http://localhost:8081/
  nREPL       localhost:7888  (shadow, build :app)
MSG

case "${1:-emacs}" in
  emacs) CLANIM_CONNECT=1 exec emacs ;;
  shell) exec bash ;;
  serve) echo "Ctrl+C to stop."; tail -f "$LOG" ;;
  *)     exec "$@" ;;
esac
