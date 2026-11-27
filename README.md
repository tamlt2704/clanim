# clanim

Manim-style math animation for ClojureScript, in 2D and 3D, with a live REPL.
Rendered with three.js in the browser; export straight to video.

```clojure
(ns my.scenes
  (:require [clanim.core :refer [defscene]]))

(defscene hello
  (play (write :t (title "Hello, clanim")))
  (play (create :c (circle {:radius 1.5 :color :blue :fill-opacity 0.5})))
  (play (transform :c (square {:color :green :fill-opacity 0.5})))
  (play (rotate :c (/ tau 4)) (shift :c [2 0]))
  (play (indicate :c)))
```

Save the file and the scene updates in the browser at the current time.
Inside `defscene` the whole API is in scope; elsewhere use `(:require [clanim.core :as m])`.

New to Clojure? [docs/learn-clojure.md](docs/learn-clojure.md) goes from Hello World to your
own clanim scenes, for Java developers, using Emacs and CIDER.

Don't want to program? [docs/script.md](docs/script.md) describes **clanim script**: animations
written in plain text, one action per line (`plot f(x) = x^2`, `dot on f at x = 1`,
`move p to x = 3`), run in the playground or loaded with `defscript`.

## Set up a new machine (Linux)

```
git clone <this repo> clanim && cd clanim
./setup.sh        # Java 17, Node 22, Python 3, Chromium, Clojure CLI, npm + Clojure deps, tests, docs
./dev.sh          # dev server on http://localhost:8080, docs on :8081, nREPL on 7888
```

[`setup.sh`](setup.sh) uses apt (Debian/Ubuntu) and sudo, and only installs what is missing.
On another distro install those packages yourself and run `./setup.sh --no-apt`.
`./dev.sh compile test` runs the tests, `./build-static.sh` builds the site in `dist/`.
Prefer a container? [`docker/README.md`](docker/README.md) has an image with all of it plus Emacs.

## Run

From a Windows terminal in this folder:

```
shadow.cmd watch app
```

Open http://localhost:8080/index.html. Example scenes are in `src/demo/`;
pick one in the control bar, or open `index.html#three-d`.

| Page | |
|---|---|
| http://localhost:8080/index.html | Player: every registered scene, controls, export |
| http://localhost:8080/playground.html | Playground: edit code on the left, it runs on the right (no compile step) |
| http://localhost:8081/ | Docs: features with code and live demos side by side |

## Use clanim in your own project

Depend on this folder (`clanim/clanim {:local/root "path/to/clanim"}`; it brings `src/` only),
install the JavaScript packages (`npm install three@0.170.0 mathjax-full@3.2.2
polygon-clipping@0.15.7 process@0.11.10`) and point a shadow-cljs build at
`clanim.boot/init!`. Step by step, with editor recommendations: `docs/setup.html`
(http://localhost:8081/setup.html).

## Jars and releases

`clojure -T:build all` (or `java -jar .tools\deps.jar -T:build all` here) writes
`target/clanim-<version>.jar` and one jar per plugin (`chess`, `ds`, `geo`, `physics`); the
version comes from `VERSION`. The jars hold ClojureScript sources plus `deps.cljs`, so
shadow-cljs installs the npm packages (three.js, MathJax, ...) by itself. Use a jar with
`{:local/root "clanim-0.1.0.jar"}` (then also add `org.babashka/sci`), or install it with
`clojure -X:deps mvn-install :jar '"clanim-0.1.0.jar"'` and depend on `clanim/clanim {:mvn/version "0.1.0"}`.

`.github/workflows/build.yml` runs on GitHub: tests, jars and the static site on every push;
a tag like `v0.1.0` creates a Release with the jars and the site zip, and publishes the docs to
GitHub Pages (enable *Settings > Pages > Source: GitHub Actions* once).

## Plugins

Optional extras you add after clanim, each its own dependency:
[`plugins/README.md`](plugins/README.md). Available: **chess** (`clanim.plugin.chess`: board, FEN,
animated moves with captures, castling, promotion). Also **ds** (data structures), **algo** (algorithm walkthroughs),
**physics**, **geo** (GeoJSON maps), **cloud** (AWS/Kubernetes diagrams) and **hanzi** (Chinese characters).

## Docker

`docker build -f docker/Dockerfile -t clanim .` then
`docker run -it --rm -p 127.0.0.1:8080:8080 -p 127.0.0.1:8081:8081 -p 127.0.0.1:7888:7888 clanim`: Java, Clojure, Node, Chromium and
Emacs with CIDER in one image; the container starts the build and opens Emacs already connected to the
ClojureScript REPL. See [docker/README.md](docker/README.md).

## Render scripts from the command line

```
build-static.cmd                              # once (or ./build-static.sh): makes dist/
node render.mjs lesson1.txt                   # lesson1.mp4 + lesson1.srt
node render.mjs lessons/ --out videos --workers 3   # a whole folder, 3 at a time
```

While a video is made, a progress line shows the frame, the percentage, frames per second
and the time left (one line per 5 s when the output is not a terminal).
Short films to look at or export: `movie-3d` (lights, textures, surfaces, physics),
`rubik-cube` (scrambled and solved) and `cube-story` (`src/demo/story.cljs`: a cube hops on stage,
a spotlight finds it, it solves itself, visits animation, physics, chess and Chinese, then breaks
into particles that spell clanim).

`render.mjs` serves `dist/app/` itself and drives headless Chrome; `--url http://localhost:8080/index.html`
uses a running dev server instead. It draws with the graphics card (`--software` without; about 5x slower).
Options: `--fps`, `--size 1080x1920`, `--workers N`, `--chrome PATH`, and
`--intro intro.txt --outro outro.txt --watermark "My channel"` to brand every video.

## Playground

`playground.html` evaluates clanim code (or a [clanim script](docs/script.md)) in the page with
[SCI](https://github.com/babashka/sci), so you can try things without an editor or the build. The last
form should be a `(scene ...)`; `def`s before it work.

- The editor colours code, numbers lines, marks the line with a mistake, and (for scripts) the line that
  is playing. Click a line number to jump the animation there.
- Autocomplete for script commands, your names, and the clanim API.
- **Grid**: coordinates over the animation and the mouse position; click an object to see its properties and highlight its code.
- A **timeline** of the script's lines under the editor: click to jump, drag an edge to change a duration.
- **New** from templates (maths lesson, algorithm, Chinese lesson, vertical short); **Open / Save**
  (Ctrl+O, Ctrl+S) on files on your disk; the text is kept between visits.
- **Voice**: record the narration in your voice; exported videos then have sound.
- **Help** (F1): every command, searchable; click to insert.
- **REPL** (``Ctrl+` ``): a Clojure prompt that sees what your code defined; Ctrl+Shift+Enter sends the selection.
  `(doc star)` shows usage and examples, `(names "circ")` finds functions, `(objects)` lists what is on screen.
- Every API function's docstring has its usage and examples (`src/clanim/examples.edn`), in Help, `(doc ...)` and CIDER.
- Ctrl+Enter runs (edits auto-run after a pause), the menu loads every example, **Share** puts the code in the URL.

## Manim gallery

`src/demo/gallery.cljs` ports all 27 examples of the
[Manim Community gallery](https://docs.manim.community/en/stable/examples.html): ManimCELogo,
BraceAnnotation, VectorArrow, GradientImageFromArray, BooleanOperations, PointMovingOnShapes,
MovingAround, MovingAngle, MovingFrameBox, PointWithTrace, ArgMinExample, PolygonOnAxes,
GraphAreaPlot, HeatDiagramPlot, FollowingGraphCamera, MovingZoomedSceneAround, OpeningManim, MovingDots, MovingGroupToDestination, RotationUpdater,
SinAndCosFunctionPlot, SineCurveUnitCircle, FixedInFrameMObjectTest, ThreeDLightSourcePosition,
ThreeDCameraRotation, ThreeDCameraIllusionRotation, ThreeDSurfacePlot.


## Static site (no server code)

```
build-static.cmd
```

Writes `dist/`: docs at `dist/index.html`, player and playground in `dist/app/`. Host it on any
static web server (GitHub Pages, S3, nginx, IIS), or locally `python -m http.server -d dist 8000`.
Opening the files straight from disk (`file://`) is not enough: browsers block texture loading there.

| Control | |
|---|---|
| space / button | play, pause (replays at the end) |
| slider, left / right | scrub, step 0.25 s |
| r | restart |
| drag, wheel, double-click | orbit, zoom, reset the preview view (v) |
| e / "export video" | render the scene to `<name>.mp4` + `.srt`, 1920x1080 (1080x1920 vertical, 1080x1080 square), 60 fps, frame by frame |

## Docs

`docs/` explains the library on four pages (overview, features, Manim gallery, reference),
each feature with its code on the left and the scene on the right. With `watch` running, open
http://localhost:8081/. Demos show a still picture and load the live scene only when clicked,
one at a time, so slower PCs stay responsive.

- The code blocks come from the scene sources in `src/demo/`. After changing a scene,
  regenerate the pages: `python3 docs/build.py`. Add `--thumbs` to retake the still pictures
  (needs `watch` running and Chrome; about 2 minutes).
- To show a recorded video instead of a live demo, export the scene and save it as
  `docs/media/<scene>.mp4`.

## The model

A scene is a list of steps. `play` runs animations in parallel; steps run in order.
Mobjects are plain maps with an id (`:c`). Animations are pure functions of time, so
`(state-at hello 2.5)` gives the exact scene at 2.5 s and you can jump anywhere.

## API

| | |
|---|---|
| Steps | `play` (`{:run-time 2 :rate :linear}` first arg optional), `wait`, `add`, `remove-mob`, `set-camera` |
| Create / remove | `create`, `write`, `uncreate`, `fade-in` (`{:shift [0 -1]}`), `fade-out`, `grow-from-center` |
| Change | `transform`, `shift`, `move-to`, `rotate` (`{:axis :x}`), `scale`, `set-color`, `indicate` |
| Camera | `move-camera` (`{:phi :theta :zoom :center :projection :persp}`), `orbit-camera` |
| 2D | `circle`, `square`, `rectangle`, `triangle`, `regular-polygon`, `polygon`, `star`, `dot` |
| Paths | `line`, `path`, `graph`, `parametric-curve` (3D too), `axes` (`{:z [-3 3]}` for 3D) |
| Text | `text`, `title` (pinned to the screen), `code` (`{:language :python}`), `tex-text` (Manim's Tex), `tex` (LaTeX via MathJax, no install; a vector of strings gives parts, see `part`) |
| Annotate | `arc`, `axis-labels`, `arrow`, `double-arrow`, `vector-arrow`, `number-plane`, `brace`, `brace-between`, `brace-label`, `surrounding-rect` |
| Layout | `next-to`, `arrange`, `to-edge`, `to-corner`, `align-to`, `centered-at`, `shifted`, `bbox`, `edge-point`, `center`, `width`, `height` (return moved mobjects) |
| 3D | `sphere`, `torus`, `cube`, `surface` (any `(fn [u v] [x y z])`), `image`; all morph into each other |
| Textures | `:texture "textures/planet.png"`, `{:checker [:blue :teal] :n [16 8]}` or `{:pixels (fn [u v] [r g b]) :size [256 256]}` on any surface; `:unlit true` |
| Updaters | `always` (recompute a mobject from `(fn [state t] ...)` every frame), `stop-always`, `tracker`, `set-value`, `value` |
| Lights | `set-light` / `move-light`: the main light (`:pos`, `:target`, `:intensity`), `:ambient`, and a stage spotlight `:spot {:pos :target :intensity :angle}` |
| Motion | `move-along-path`, `rotate` with `{:about [x y]}`, `set-fill`, `set-background`, `apply-function` (bend points), `trace` (traced path) |
| Voice and sound | `say` (ManimGX style: animations on `[bracketed]` words), `voiceover` + `wait-until-bookmark` (Manim Voiceover style), `sound`, `add-sound`. Browser speech, `:audio` files, or lines recorded in your voice (playground **Voice** panel); recordings go into exported video; captions in the scene and a `.srt` on export |
| Early maths | `number-line` (c2p works on it), `fraction` (pie or bar), `bar-chart` (transform it to new values); scripts: `number line from 0 to 10`, `fraction 3/4`, `bar chart A 3, B 5` |
| Composition | `lagged-start`, `in-part` (animate one child of a group), `always` with `camera-id` (camera updater) |
| Shapes+ | `ellipse`, `dashed-line`, `union`, `intersection`, `difference`, `exclusion` |
| Plot extras | `vertical-line`, `riemann-rects`, `area` |
| Zoom | `zoomed-view`, `pop-out-from` (Manim's ZoomedScene inset) |
| Cameras | `camera-view` (a second camera drawn into part of the screen: close-up next to an overview, or split screen), `screen-rect`, `follow`, `move-view` |
| Axes | `axes` (`:x-length :y-length :numbers`), `plot-on`, `c2p` |
| Grouping | `group` |
| Helpers | `deg`, `tau`, `pi`, `rgb`, `animation` (custom `(fn [state alpha] state')`) |

Common shape options: `:color :stroke :fill :fill-opacity :stroke-width :at :rot :scale :opacity :z :fixed`.
Colours: `:blue :teal :green :yellow :gold :orange :red :maroon :pink :purple :white :grey`, or `"#RRGGBB"`.
Easing (`:rate`): `:smooth` (default), `:linear`, `:smoother`, `:ease-in`, `:ease-out`,
`:rush-into`, `:rush-from`, `:there-and-back`, `:wiggle`, or any fn.

## REPL

Connect to the nREPL port in `.shadow-cljs/nrepl.port` (Calva, CIDER: `cider-connect-cljs`,
type `shadow`, build `:app`). Keep the browser tab open.

Without an editor: run `clojure -M:repl` (Windows: `java -jar .tools\deps.jar -M:repl`) in a second
terminal while the watch runs and the page is open, then `(shadow.cljs.devtools.api/repl :app)`; each line
you type then runs in the browser tab. Or use the REPL panel in the playground.
Chrome's DevTools console only takes JavaScript (`clanim.player.seek_BANG_(2)` in the dev build).

```clojure
(require '[clanim.core :as m])
(m/show! "three-d")                        ; switch scene
(m/seek! 7.5)                              ; jump and pause
(m/state-at demo.scenes/three-d 7.5)       ; the data at that moment
(m/show! (m/scene (m/play (m/create :s (m/star {:outer 2})))))   ; try something
(m/export!)                                ; frame-exact MP4 + .srt; or (m/export! {:fps 30 :width 1280 :height 720})
```

## Layout

| Path | |
|---|---|
| `src/clanim/core.cljs` | Public API (re-exports) |
| `src/clanim/core.clj` | `defscene` macro |
| `src/clanim/shapes.cljs`, `solids.cljs` | Mobject constructors |
| `src/clanim/anim.cljs` | Animations, steps, `scene`, `state-at` (pure) |
| `src/clanim/geom.cljs`, `rate.cljs`, `color.cljs`, `code.cljs` | Helpers (pure) |
| `src/clanim/render.cljs` | three.js renderer |
| `src/clanim/player.cljs` | Playback, controls, mouse orbit, export, scene registry |
| `src/demo/scenes.cljs` | Example scenes (user code) |
| `src/demo/docs.cljs` | One short scene per feature, used by the docs page |
| `src/demo/gallery.cljs` | Ports of the Manim Community gallery |
| `src/clanim/sandbox.cljs`, `playground.cljs` | In-browser evaluation (SCI) and the playground page |
| `docs/build.py`, `docs/index.html` | Docs page generator and output |
| `plugins/` | Optional plugins (chess), each with its own `deps.edn` |
| `test/clanim/` | Tests: `shadow.cmd compile test` (Node, no browser) |

## Performance

The pure part of a frame (`state-at`) takes about 0.2 to 2 ms in Node for the example scenes
(`shadow.cmd compile test` prints it); a frame at 60 fps has 16.7 ms. Drawing cost depends on the
GPU; the control bar shows the live frame rate. Curves rebuild their line geometry every frame,
so scenes with many hundreds of curves will be the first to slow down.

## Setup notes

- Java 17 (Windows, Temurin). shadow-cljs 3.x needs Java 21, so this pins 2.28.20.
- `deps.edn` is the library (`src/` and SCI); the `:dev` alias adds tests, plugins and
  shadow-cljs for working on clanim itself (`shadow.cmd` uses it).
- shadow-cljs comes from Clojars via `deps.edn`, run by `.tools/deps.jar`
  ([deps.clj](https://github.com/borkdude/deps.clj) v1.12.7.1681), so it works even if your
  npm registry blocks the `shadow-cljs` npm package.
- `three` pinned to 0.170.0; newer builds fail to resolve in shadow-cljs 2.28.
- `JAVA_TOOL_OPTIONS=-Djavax.net.ssl.trustStoreType=WINDOWS-ROOT` (set in `shadow.cmd`)
  makes Java use the Windows certificate store (needed behind an HTTPS proxy, harmless otherwise).
- Screenshots for checking: `index.html?t=2.5#scene` opens a scene paused at 2.5 s; headless Chrome
  (`--headless=new --use-angle=swiftshader --screenshot=...`) renders it without a GPU.
- Video export uses WebCodecs and [mp4-muxer](https://github.com/Vanilagy/mp4-muxer) (Chrome/Edge); browsers without WebCodecs fall back to real-time MediaRecorder.
  Convert with `ffmpeg -i scene.webm scene.mp4` if needed.
