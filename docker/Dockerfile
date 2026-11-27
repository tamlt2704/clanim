# clanim development image: Java 17, Clojure CLI, Node, headless Chromium, and Emacs with
# CIDER, clojure-mode and paredit, with the project's dependencies already downloaded.
#
#   docker build -f docker/Dockerfile -t clanim .
#   docker run -it --rm -p 127.0.0.1:8080:8080 -p 127.0.0.1:8081:8081 -p 127.0.0.1:7888:7888 clanim
#
# The container starts the build, opens the app in headless Chromium (the REPL's runtime)
# and starts Emacs connected to the ClojureScript REPL. See docker/README.md.
FROM node:22-bookworm-slim AS node
FROM debian:bookworm-slim

# Behind a company proxy: put its root CAs in docker/certs/ (see docker/certs/README.md).
ARG NPM_REGISTRY=https://registry.npmjs.org/
COPY docker/certs/ /usr/local/share/ca-certificates/extra/
RUN apt-get update \
 && apt-get install -y --no-install-recommends ca-certificates \
 && update-ca-certificates \
 && apt-get install -y --no-install-recommends \
      openjdk-17-jdk-headless emacs-nox git curl rlwrap procps \
      chromium fonts-noto-cjk fonts-dejavu-core \
 && update-ca-certificates --fresh \
 && rm -rf /var/lib/apt/lists/*
# Node 22 (render.mjs needs its built-in WebSocket), from the official image
COPY --from=node /usr/local/bin/node /usr/local/bin/node
COPY --from=node /usr/local/lib/node_modules /usr/local/lib/node_modules
RUN ln -s /usr/local/lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm \
 && ln -s /usr/local/lib/node_modules/npm/bin/npx-cli.js /usr/local/bin/npx
ENV NODE_EXTRA_CA_CERTS=/etc/ssl/certs/ca-certificates.crt \
    CHROME=/usr/bin/chromium \
    TERM=xterm-256color \
    LANG=C.UTF-8

# Clojure CLI (official installer)
RUN curl -fsSL -o /tmp/linux-install.sh https://github.com/clojure/brew-install/releases/latest/download/linux-install.sh \
 && bash /tmp/linux-install.sh && rm /tmp/linux-install.sh && clojure -Sdescribe > /dev/null

# Emacs: CIDER, clojure-mode, paredit (installed now, so the container works offline)
COPY docker/init.el /root/.emacs.d/init.el
RUN emacs --batch -l /root/.emacs.d/init.el --eval '(message "emacs packages ready")'

# The project and its dependencies
WORKDIR /work/clanim
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund --registry "$NPM_REGISTRY"
COPY deps.edn ./
RUN clojure -P -M:dev:cider && clojure -P -M:repl
COPY . .
# Inside the container nREPL must listen on all interfaces so a published port reaches it.
# Publish it on 127.0.0.1 only (see docker/README.md): nREPL runs any code it is sent.
RUN sed -i 's/:nrepl        {:port 7888}/:nrepl        {:port 7888 :host "0.0.0.0"}/' shadow-cljs.edn \
 && grep -q ':host "0.0.0.0"' shadow-cljs.edn
RUN clojure -M:dev:cider -m shadow.cljs.devtools.cli compile app > /tmp/first-build.log 2>&1 || (tail -40 /tmp/first-build.log; exit 1)

EXPOSE 8080 8081 9630 7888
ENTRYPOINT ["/work/clanim/docker/start.sh"]
CMD ["emacs"]
