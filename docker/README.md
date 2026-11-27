# clanim in Docker

One image with everything: Java 17, the Clojure CLI, Node, headless Chromium, Emacs with
CIDER, clojure-mode and paredit, and clanim with all its dependencies downloaded.

## Build

```
docker build -f docker/Dockerfile -t clanim .
```

Behind a company proxy that re-signs HTTPS, put its root CA certificates in `docker/certs/`
first (see `docker/certs/README.md`). To use a company npm registry:
`--build-arg NPM_REGISTRY=https://your.nexus/repository/npm-proxy/`.

## Run

```
docker run -it --rm -p 127.0.0.1:8080:8080 -p 127.0.0.1:8081:8081 -p 127.0.0.1:9630:9630 -p 127.0.0.1:7888:7888 clanim
```

The container builds clanim, opens the app in a headless Chromium (the ClojureScript REPL needs
a browser to run in) and starts **Emacs, already connected** to the REPL, with
`src/demo/scenes.cljs` open. Try `C-x C-e` after `(clanim.core/seek! 2)`.

| Open on your computer | |
|---|---|
| http://localhost:8080/index.html | the player (it also becomes a REPL runtime) |
| http://localhost:8080/playground.html | the editor and playground |
| http://localhost:8081/ | the docs |
| localhost:7888 | nREPL: connect an editor on your computer (shadow, build `:app`) |

Other commands, after the image name:

| | |
|---|---|
| `clanim` (or `clanim emacs`) | Emacs connected to the REPL (the default) |
| `clanim shell` | a bash prompt; `clojure -M:repl`, then `(shadow.cljs.devtools.api/repl :app)` for a terminal REPL |
| `clanim serve` | only the servers, for an editor or browser on your computer |

In Emacs, `M-x clanim-connect` reconnects. `C-c C-k` loads a file, `C-M-x` evaluates a form,
`C-c C-z` switches to the REPL, `C-x C-c` quits (and stops the container).

Ports are published on `127.0.0.1` only: nREPL (7888) runs any code it receives, so keep it off
the network. From WSL, Emacs connects to `localhost:7888` (see `M-x clanim-connect`).

## Your own files

Mount a folder to keep your work outside the container:

```
docker run -it --rm -p 127.0.0.1:8080:8080 -p 127.0.0.1:8081:8081 -p 127.0.0.1:7888:7888 \
  -v "$PWD/my-scenes:/work/clanim/src/my" clanim
```

Files in `src/my/` are compiled with the rest (add `my.scenes` to the `:entries` of the `:app`
build in `shadow-cljs.edn`, or require it from `demo.scenes`), and saving them hot-reloads the page.
To render a script to video inside the container: `clanim shell`, then
`node render.mjs lesson.txt --url http://localhost:8080/index.html` (Chromium is already there).
