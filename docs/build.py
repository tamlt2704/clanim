#!/usr/bin/env python3
"""Generate the docs pages: index.html, features.html, gallery.html, reference.html.

Code blocks are copied from the real scene sources (src/demo/*.cljs), so the
code on the left is exactly what runs in the demo on the right.

Demos show a still picture with a play button; the live scene loads only when
clicked, and only one runs at a time (each one is a full WebGL app).

    python3 docs/build.py            # write the pages
    python3 docs/build.py --thumbs   # also take the still pictures (needs the
                                     # watch server on :8080 and Chrome)
"""
import html
import re
import pathlib
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SOURCES = [ROOT / "src/demo/scenes.cljs", ROOT / "src/demo/docs.cljs", ROOT / "src/demo/gallery.cljs",
           ROOT / "plugins/chess/src/demo/chess.cljs", ROOT / "plugins/ds/src/demo/ds.cljs",
           ROOT / "plugins/physics/src/demo/physics.cljs", ROOT / "plugins/geo/src/demo/geo.cljs",
           ROOT / "plugins/hanzi/src/demo/hanzi.cljs", ROOT / "plugins/cloud/src/demo/cloud.cljs",
           ROOT / "plugins/algo/src/demo/algo.cljs", ROOT / "src/demo/tutorial.cljs"]

MANIM = "https://docs.manim.community/en/stable/examples.html#"
# (scene, Manim class) ported from the Manim Community example gallery
# The Manim Community example gallery, in its own sections and order:
# https://docs.manim.community/en/stable/examples.html
GALLERY_SECTIONS = [
    ("basic-concepts", "Basic Concepts",
     "Shapes, LaTeX, braces, vectors, images and boolean operations.",
     [("manim-ce-logo", "ManimCELogo"), ("brace-annotation", "BraceAnnotation"),
      ("vector-arrow", "VectorArrow"), ("gradient-image-from-array", "GradientImageFromArray"),
      ("boolean-operations", "BooleanOperations")]),
    ("animations", "Animations",
     "Moving along paths, value trackers, updaters and traced paths.",
     [("point-moving-on-shapes", "PointMovingOnShapes"), ("moving-around", "MovingAround"),
      ("moving-angle", "MovingAngle"), ("moving-dots", "MovingDots"),
      ("moving-group-to-destination", "MovingGroupToDestination"), ("moving-frame-box", "MovingFrameBox"),
      ("rotation-updater", "RotationUpdater"), ("point-with-trace", "PointWithTrace")]),
    ("plotting", "Plotting with Manim",
     "Axes, function graphs, labels, areas and line graphs.",
     [("sin-and-cos-function-plot", "SinAndCosFunctionPlot"), ("arg-min-example", "ArgMinExample"),
      ("graph-area-plot", "GraphAreaPlot"), ("polygon-on-axes", "PolygonOnAxes"),
      ("heat-diagram-plot", "HeatDiagramPlot")]),
    ("special-camera-settings", "Special Camera Settings",
     "A moving 2D camera, a zoomed inset, and 3D cameras, lights and surfaces.",
     [("following-graph-camera", "FollowingGraphCamera"), ("moving-zoomed-scene-around", "MovingZoomedSceneAround"),
      ("fixed-in-frame-mobject-test", "FixedInFrameMObjectTest"),
      ("three-d-light-source-position", "ThreeDLightSourcePosition"),
      ("three-d-camera-rotation", "ThreeDCameraRotation"),
      ("three-d-camera-illusion-rotation", "ThreeDCameraIllusionRotation"),
      ("three-d-surface-plot", "ThreeDSurfacePlot")]),
    ("advanced-projects", "Advanced Projects",
     "Longer scenes that combine many features.",
     [("opening-manim", "OpeningManim"), ("sine-curve-unit-circle", "SineCurveUnitCircle")]),
]
GALLERY = [g for _, _, _, items in GALLERY_SECTIONS for g in items]


def extract_form(src: str, start: int) -> str:
    """Return the balanced s-expression starting at src[start] == '('."""
    depth, i, n = 0, start, len(src)
    while i < n:
        c = src[i]
        if c == '"':                                   # string literal
            i += 1
            while src[i] != '"':
                i += 2 if src[i] == "\\" else 1
        elif c == ";":                                 # comment to end of line
            while i < n and src[i] != "\n":
                i += 1
            continue
        elif c == "\\":                                # character literal
            i += 1
        elif c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
            if depth == 0:
                return src[start:i + 1]
        i += 1
    raise ValueError("unbalanced form")


LESSON_SNIPPETS = {
    "zh-004-shui": """;; one entry of clanim.plugin.hanzi-lessons (drawing data in a -1.5..1.5 box)
{:char "水" :pinyin "shuǐ" :meaning "water"
 :pic [[:curve [[0 1.4] [0.25 0.7] [-0.25 0] [0.25 -0.7] [0 -1.4]]]
       [:curve [[-0.8 0.9] [-0.6 0.4] [-0.9 -0.1] [-0.7 -0.6]]]
       [:curve [[0.8 0.9] [0.6 0.4] [0.9 -0.1] [0.7 -0.6]]]]}

;; the lesson scene: picture, morph, stroke order, pinyin, narration
(m/scene (zh/lesson (nth lessons/all 3) lesson-zi {:number 4 :voice true}))""",
    "zh-093-xiu": """;; a compound lesson: parts are written, then join into one character
{:char "休" :pinyin "xiū" :meaning "rest" :parts ["人" "木"]
 :story "a person leaning on a tree"}

(m/scene (zh/lesson (nth lessons/all 92) lesson-zi {:number 93 :voice true}))

;; record every lesson to MP4 + .srt (needs the app running)
;;   node docs/export-scenes.mjs zh- videos --gpu""",
}


def scene_source(name: str) -> str:
    if name in LESSON_SNIPPETS:
        return LESSON_SNIPPETS[name]
    for path in SOURCES:
        src = path.read_text(encoding="utf-8")
        idx = src.find(f"(defscene {name}\n")
        if idx >= 0:
            return extract_form(src, idx)
    raise KeyError(f"defscene {name} not found")


# (scene, title, description) shown as code-left / demo-right sections
FEATURES = [
    ("gallery", "Shapes",
     "Circles, polygons, stars, dots and lines. Every shape is a plain map; "
     "options like <code>:color</code>, <code>:fill-opacity</code> and <code>:at</code> style and place it. "
     "Animations in one <code>play</code> run together."),
    ("morph", "Transform",
     "<code>transform</code> morphs any shape into any other: outline, colour, size and position. "
     "Every curve has the same number of points, and the start point is chosen so shapes don't twist. "
     "<code>transform-matching</code> is for formulas and groups: parts with the same shape (an <code>=</code>, an "
     "<code>x</code>) slide to their new place and the rest fade, like Manim's TransformMatchingTex."),
    ("animate", "Animations",
     "<code>fade-in</code> (with an optional slide), <code>shift</code>, <code>rotate</code>, "
     "<code>scale</code>, <code>set-color</code>, <code>indicate</code>, <code>move-to</code>, "
     "<code>fade-out</code>. Combine any of them in one <code>play</code>."),
    ("attention", "Attention",
     "Manim's indication animations: <code>indicate</code>, <code>circumscribe</code> (box or circle), "
     "<code>flash</code>, <code>wiggle</code>, <code>focus-on</code>, <code>show-passing-flash</code>, "
     "<code>apply-wave</code>, <code>spin-in</code>, and <code>succession</code> to run animations in turn."),
    ("easing", "Easing",
     "Every animation has a rate function. Set it for a whole step with "
     "<code>{:rate :linear}</code>, or per animation with <code>with-rate</code>. "
     "Plain Clojure (<code>for</code>, <code>let</code>) builds steps too."),
    ("graphs", "Graphs and axes",
     "<code>axes</code> and <code>graph</code> plot any function; "
     "<code>transform</code> morphs one curve into another. "
     "<code>title</code> pins a heading to the screen."),
    ("math", "LaTeX",
     "<code>tex</code> renders a formula with MathJax (no LaTeX install) into real glyph outlines, like Manim's "
     "<code>MathTex</code>: <code>write</code> traces then fills it, <code>transform</code> morphs one "
     "formula into another. Backslashes are doubled in Clojure strings."),
    ("text-and-code", "Text and code",
     "<code>write</code> types text on. <code>code</code> draws a syntax-highlighted panel "
     "for Clojure, Python, Kotlin, Java or JavaScript."),
    ("layout", "Layout, arrows and braces",
     "Position things the Manim way: <code>arrange</code>, <code>next-to</code>, <code>to-edge</code>, "
     "<code>to-corner</code>, <code>align-to</code>. Annotate with <code>arrow</code>, <code>brace</code>, "
     "<code>brace-label</code>, <code>surrounding-rect</code> and <code>number-plane</code>. "
     "These return moved mobjects, so they compose with plain Clojure."),
    ("groups", "Groups",
     "<code>group</code> treats several mobjects as one: move, rotate, recolour or create them together."),
    ("solids", "3D solids",
     "Lit <code>sphere</code>, <code>torus</code>, <code>cube</code> and any parametric "
     "<code>surface</code>. They share one grid, so they morph into each other. Drag to orbit."),
    ("textures", "Textures",
     "Any surface takes <code>:texture</code>: an image URL, or a generated checkerboard "
     "<code>{:checker [:blue :teal] :n [24 12]}</code>. <code>image</code> is a textured plane on the "
     "same grid, so pictures morph into solids too."),
    ("camera", "Camera",
     "Manim-style camera angles: <code>phi</code> tilts down from the z axis, <code>theta</code> turns around it. "
     "<code>move-camera</code> animates them, <code>orbit-camera</code> spins."),
    ("voice", "Voice and sound",
     "Narration drives the timing. <code>say</code> works like ManimGX's <code>self.say</code>: each animation "
     "starts on its <code>[bracketed]</code> words. <code>voiceover</code> works like Manim Voiceover: the block "
     "waits for the narration, and <code>wait-until-bookmark</code> waits for a word. The browser speaks the text "
     "(free, offline, the computer's voices; <code>:lang</code>, <code>:rate</code>, <code>:voice</code>), or give "
     "<code>:audio</code> a recorded file. Captions are drawn into the scene and exported as <code>.srt</code>. "
     "<code>sound</code> plays a file with an animation, <code>add-sound</code> starts music. "
     "Exported video gets the sound of audio files; browser speech cannot be recorded. Click the demo, then "
     "<b>sound on</b>."),
    ("multi-camera", "Multiple cameras",
     "<code>camera-view</code> adds a second camera, drawn into part of the screen: a close-up next to a high "
     "overview, or a split screen. Each view has its own full camera (<code>phi</code>, <code>theta</code>, zoom, "
     "perspective), <code>follow</code> keeps it on a moving object, and <code>move-view</code> animates its "
     "place on screen and its camera. <code>screen-rect</code> gives halves and quarters of the screen."),
    ("custom", "Your own animations",
     "An animation is just <code>(fn [state alpha] state')</code>. "
     "<code>state</code> is <code>{:mobs {id mobject} :camera {...}}</code> and "
     "<code>alpha</code> runs 0 &rarr; 1."),
]

API = [
    ("Steps", "play wait add remove-mob set-camera"),
    ("Create / remove", "create write uncreate fade-in fade-out grow-from-center"),
    ("Change", "transform shift move-to rotate scale set-color set-fill"),
    ("Attention", "indicate circumscribe flash wiggle focus-on show-passing-flash apply-wave spin-in succession"),
    ("Camera", "move-camera orbit-camera camera-view screen-rect follow move-view"),
    ("2D shapes", "circle square rectangle triangle regular-polygon polygon star dot"),
    ("Paths", "line path graph parametric-curve arc axes plot-on c2p axis-labels"),
    ("Text", "text title code tex tex-text"),
    ("Annotate", "arrow double-arrow vector-arrow number-plane brace brace-between brace-label surrounding-rect"),
    ("Layout", "part next-to arrange to-edge to-corner align-to centered-at shifted bbox edge-point center width height"),
    ("3D", "sphere torus cube surface"),
    ("Grouping", "group lagged-start in-part"),
    ("More shapes", "ellipse dashed-line union intersection difference exclusion"),
    ("Plot extras", "vertical-line riemann-rects area"),
    ("Effects", "trace apply-function set-background set-light zoomed-view pop-out-from camera-id"),
    ("Easing", "with-rate &nbsp; :smooth :linear :smoother :ease-in :ease-out :rush-into :rush-from :there-and-back :wiggle"),
    ("Helpers", "deg tau pi rgb animation state-at"),
    ("Voice", "say voiceover wait-until-bookmark sound add-sound"),
    ("Player", "show! seek! restart! toggle! export!"),
]



# Still-picture time per scene (default 60% through); some scenes end empty.
THUMB_AT = {"hello": "45%", "script-derivative": "55%", "shapes": "55%", "graphs": "55%", "code-block": "45%",
            "three-d": "35%", "morph": "30%", "animate": "40%", "camera": "40%",
            "math": "80%", "chess-opening": "92%", "ds-graph": "80%", "ds-array": "30%", "ds-heap": "55%", "ds-tree": "90%", "ds-stack": "45%",
            "physics-balls": "55%", "physics-pendulum": "45%", "physics-orbits": "80%", "geo-map": "75%", "hanzi-eye": "60%", "hanzi-pictograms": "99%", "eks": "93%",
            "binary-search": "70%", "bfs-grid": "99%", "zh-004-shui": "45%", "zh-093-xiu": "99%", "voice": "35%", "attention": "8%", "multi-camera": "75%", "textures": "15%", "layout": "99%",
            "manim-ce-logo": "50%", "boolean-operations": "99%", "point-with-trace": "80%",
            "graph-area-plot": "50%", "following-graph-camera": "50%",
            "moving-zoomed-scene-around": "40%", "opening-manim": "75%"}

CHROME = "/mnt/c/Program Files/Google/Chrome/Application/chrome.exe"


def all_scenes():
    return (["three-d", "hello", "script-derivative"] + [s for _, s, *_ in tutorial_steps()] + [n for *_x, sc in PLUGINS for n in sc] + [n for n, _, _ in FEATURES] + [n for n, _ in GALLERY])


def take_thumbs():
    out = ROOT / "docs/media/thumbs"
    out.mkdir(parents=True, exist_ok=True)
    profile = subprocess.run(["wslpath", "-w", str(ROOT / "out/chrome-profile")], capture_output=True, text=True).stdout.strip()
    for name in all_scenes():
        png = subprocess.run(["wslpath", "-w", str(out / f"{name}.png")], capture_output=True, text=True).stdout.strip()
        t = THUMB_AT.get(name, "60%").replace("%", "%25")
        url = f"http://localhost:8080/index.html?embed&t={t}#{name}"   # embed: no control bar
        subprocess.run([CHROME, "--headless=new", "--use-angle=swiftshader", "--enable-unsafe-swiftshader",
                        f"--user-data-dir={profile}", "--window-size=960,540", "--hide-scrollbars",
                        "--virtual-time-budget=3000", f"--screenshot={png}", url],
                       capture_output=True, timeout=120)
        print("thumb", name)


def script_source(name: str) -> str:
    """A clanim script from src/demo/scripts/, without its leading comment lines."""
    lines = (ROOT / "src/demo/scripts" / f"{name}.txt").read_text(encoding="utf-8").splitlines()
    while lines and lines[0].startswith("#"):
        lines.pop(0)
    return "\n".join(lines).strip()


def code_block(src: str) -> str:
    return f'<pre class="code"><code class="clj">{html.escape(src)}</code></pre>'


def demo_block(name: str, tall: bool = False) -> str:
    cls = "demo tall" if tall else "demo"
    return (f'<div class="{cls}" data-scene="{name}" style="background-image:url(media/thumbs/{name}.png)">'
            f'<button class="play" title="play {name}">&#9654;</button></div>')


def section(name, title, desc, extra=""):
    return f"""
<section class="feature" id="{name}">
  <h3>{title}{extra}</h3>
  {f"<p>{desc}</p>" if desc else ""}
  <div class="split">
    {code_block(scene_source(name))}
    {demo_block(name)}
  </div>
</section>"""


PAGES = [("index.html", "Overview"), ("setup.html", "Getting started"), ("tutorial.html", "Tutorial"), ("script.html", "Scripts"), ("features.html", "Features"),
         ("gallery.html", "Manim gallery"), ("plugins.html", "Plugins"), ("reference.html", "Reference"), ("api.html", "API")]

# (id, title, namespace, alias, install name, description, [example scenes])
PLUGINS = [
    ("ds", "Data structures", "clanim.plugin.ds", "ds", "ds",
     "Arrays, stacks, heaps, trees and graphs for teaching algorithms. Arrays: <code>highlight</code>, "
     "<code>swap</code> (elements arc past each other), <code>set-value</code>, a moving <code>pointer</code>. "
     "Stacks: <code>push</code>, <code>pop</code>. Heaps animate every sift up and down. Graphs: "
     "<code>highlight-node</code>, <code>highlight-edge</code>, <code>show-edge</code>, weights "
     "(<code>set-weight</code>), <code>traverse</code> a path; directed or not. Trees lay themselves out. "
     "Plain Clojure drives them, so an algorithm written as a loop becomes its own animation.",
     ["ds-array", "ds-graph", "ds-heap", "ds-tree", "ds-stack"]),
    ("physics", "Physics", "clanim.plugin.physics", "phys", "physics",
     "Simulations that stay exact when you scrub: <code>balls</code> with gravity, walls and collisions, "
     "<code>pendulum</code> (the full equation, with damping), <code>spring</code>, and <code>orbits</code> "
     "(bodies pulling on each other). A system is simulated once when the scene is built and moves only "
     "while <code>(phys/run id seconds)</code> plays, so you can pause it, narrate over it, "
     "<code>trace</code> a body or follow it with the camera.",
     ["physics-balls", "physics-pendulum", "physics-orbits"]),
    ("geo", "Maps (GeoJSON)", "clanim.plugin.geo", "geo", "geo",
     "Maps from GeoJSON data: regions (Polygon and MultiPolygon, with holes), lines (LineString, e.g. routes) "
     "and points (cities). Fitted into a box with an equirectangular or Mercator projection. Colour regions "
     "from their properties with <code>:style</code> and <code>scale</code>, label them, "
     "<code>highlight</code> one, and use any animation on a feature (<code>feature-id</code>). Load a file at "
     "compile time with <code>(shadow.resource/inline \"data/world.geojson\")</code>.",
     ["geo-map"]),
    ("algo", "Algorithms (LeetCode)", "clanim.plugin.algo", "algo", "algo",
     "Algorithm walkthroughs: a <code>code-panel</code> whose highlight follows the line being run "
     "(<code>line</code>, <code>step</code>), a <code>vars</code> box whose values update "
     "(<code>set-var</code>), and grids with walls where <code>bfs</code> lights each layer and then the "
     "shortest path. With the data-structures plugin for arrays and pointers. The binary search below is "
     "driven by a plain Clojure loop that runs the algorithm and emits one step per executed line.",
     ["binary-search", "bfs-grid"]),
    ("cloud", "AWS and Kubernetes", "clanim.plugin.cloud", "cloud", "cloud",
     "Diagrams for teaching cloud architecture: <code>frame</code>s for a region, VPC, availability zone, "
     "subnet, EKS cluster, node or namespace, and <code>component</code>s for pods, containers, load balancers, "
     "databases, S3, users, Lambda. <code>schedule</code> puts a pod in a node's next free slot, <code>fail</code> "
     "marks a failure, <code>link</code> keeps an arrow between moving parts, <code>request</code> sends traffic "
     "through them, and <code>terminal</code> shows <code>kubectl</code> commands. Shapes are drawn by clanim in "
     "AWS-like colours, not AWS's official icons.",
     ["eks"]),
    ("hanzi", "Chinese characters", "clanim.plugin.hanzi", "zh", "hanzi",
     "Teach Chinese characters. <b>106 ready-made lessons</b> (scenes <code>zh-001-ri</code> to "
     "<code>zh-106-mo</code>): 92 pictographs, where a drawing becomes the character, and 14 compounds like "
     "人 + 木 = 休, each with stroke-order writing, pinyin, meaning, captions and English plus Mandarin narration. "
     "<code>node docs/export-scenes.mjs zh- videos</code> records them all to MP4 + .srt for a video channel. "
     "Pinyin is shown in tone colours with each tone's pitch drawn (<code>pinyin</code>), and <code>stroke-numbers</code> "
     "numbers a character's strokes. Scripts add lesson templates: <code>compare 日 and 目</code>, <code>radical 好</code>, "
     "<code>write along 人</code>, <code>quiz 木</code>, <code>count strokes of zi</code> (see <a href=\"script.html\">Scripts</a>). "
     "Build your own with <code>write</code> draws a character stroke by stroke, in the right stroke order, "
     "with a brush moving along each stroke; <code>pictogram</code> draws what early characters showed (eye, sun, "
     "mountain, person, tree, mouth, moon) and <code>transform</code> morphs it into the character. Stroke data "
     "comes from <code>npm install hanzi-writer-data@2.0.1</code> (Make Me a Hanzi, Arphic Public License) and is "
     "read at compile time with <code>(zh/data \"目\")</code>.",
     ["hanzi-eye", "hanzi-pictograms", "zh-004-shui", "zh-093-xiu"]),
    ("chess", "Chess", "clanim.plugin.chess", "chess", "chess",
     "A board, positions from FEN, and moves like <code>\"e2e4\"</code> that slide pieces, with captures, "
     "castling and promotion.",
     ["chess-opening"]),
]


def nav(current, local_links):
    pages = "\n".join(f'<a class="page{" on" if f == current else ""}" href="{f}">{t}</a>' for f, t in PAGES)
    sub = "\n".join(f'<a href="#{i}">{t}</a>' for i, t in local_links)
    return f"""<nav>
  <a class="logo" href="index.html">clan<span>im</span></a>
  {pages}
  <a class="page" id="pg-link" href="#">Playground &#8599;</a>
  {f'<div class="group">On this page</div>{sub}' if sub else ''}
</nav>"""


def index_page():
    quick = '(ns my.scenes\n  (:require [clanim.core :refer [defscene]]))\n\n' + scene_source("hello")
    body = f"""
<header>
  <h1>clan<span>im</span></h1>
  <p class="tag">Manim-style math animation for ClojureScript. 2D and 3D, live in the browser, driven from the REPL.</p>
  <div class="badges"><span>Manim-like API</span><span>LaTeX</span><span>Full 3D, lit and textured</span><span>Hot reload + REPL</span><span>Scrub to any time</span><span>Export to MP4</span><span>Playground</span><span>Plain-text scripts</span></div>
  {demo_block("three-d", tall=True)}
</header>

<h2 id="quick-start">Quick start</h2>
<p>Require one namespace and write a <code>defscene</code>. Inside it the whole API is in scope.
Save the file: the scene updates in the browser at the current time.</p>
<div class="split">
  {code_block(quick)}
  {demo_block("hello")}
</div>
<p class="dim">New project, plugins and editor setup: <a href="setup.html">Getting started</a>.</p>

<h2 id="script">Or write a script</h2>
<p>Not a programmer? A <b>clanim script</b> describes the animation in plain text, one action per
line: what to draw, what to move, what to say. Paste it into the playground and it plays as you type,
with mistakes shown by line number. Maths, shapes, narration, code, data structures and Chinese characters
are built in; a <code>```clojure</code> block covers anything else.</p>
<div class="split">
  <pre class="code"><code class="script">{html.escape(script_source("derivative"))}</code></pre>
  {demo_block("script-derivative")}
</div>
<p class="dim">Every command: <a href="script.html">the script language guide</a>. Load a script file in a project with
<code>(defscript lesson "lessons/derivative.txt")</code>, or try the <i>Script</i> examples in the
<a class="pg" href="#">playground</a>.</p>

<h2 id="how">How it works</h2>
<div class="cards">
  <div class="card"><b>A scene is a list of steps</b><p><code>play</code> runs its animations in parallel; steps run one after another; <code>wait</code> holds.</p></div>
  <div class="card"><b>Mobjects are plain maps</b><p>Each has an id like <code>:c</code>. Inspect them, build them with <code>for</code>, store them in vars.</p></div>
  <div class="card"><b>Time is a pure function</b><p><code>(state-at scene 2.5)</code> returns the exact frame at 2.5 s. Scrub, jump and test without replaying.</p></div>
  <div class="card"><b>The REPL drives the browser</b><p>Redefine a scene, <code>(seek! 3)</code>, <code>(show! "solids")</code>, <code>(export!)</code>, all without reloading.</p></div>
</div>

<h2 id="more">Explore</h2>
<div class="cards">
  <a class="card" href="setup.html"><b>Getting started &rarr;</b><p>Create a project, install plugins, choose an editor.</p></a>
  <a class="card" href="tutorial.html"><b>Tutorial &rarr;</b><p>Manim's Quickstart and building blocks, step by step, in Clojure and as scripts.</p></a>
  <a class="card" href="features.html"><b>Features &rarr;</b><p>{len(FEATURES)} short demos: shapes, transform, easing, LaTeX, layout, 3D, textures, camera.</p></a>
  <a class="card" href="gallery.html"><b>Manim gallery &rarr;</b><p>{len(GALLERY)} examples from the Manim Community gallery, ported side by side.</p></a>
  <a class="card" href="plugins.html"><b>Plugins &rarr;</b><p>Data structures, algorithms, physics, maps, AWS/Kubernetes, Chinese characters, chess.</p></a>
  <a class="card" href="reference.html"><b>Reference &rarr;</b><p>REPL, playground, video export, controls.</p></a>
  <a class="card" href="api.html"><b>API &rarr;</b><p>Every function, with how to call it and examples in Clojure and as a script.</p></a>
  <a class="card" href="script.html"><b>Script language &rarr;</b><p>Animations in plain text, for people who don't write Clojure.</p></a>
  <a class="card" id="pg-card" href="#"><b>Playground &#8599;</b><p>Write code or a script in the browser and run it, no install.</p></a>
</div>"""
    return "index.html", "clanim", body, [("quick-start", "Quick start"), ("script", "Scripts"), ("how", "How it works"), ("more", "Explore")]


def setup_page():
    body = """
<h2 id="requirements" style="border:0;margin-top:40px">Getting started</h2>
<p class="dim">Set up a project, add plugins, and pick an editor. Everything runs in the browser;
there is no server code. New to Clojure? <a href="learn-clojure.md">Learn Clojure</a> starts at Hello World,
for Java developers, with Emacs. Don't want to program? <a href="script.html">clanim script</a> describes
an animation in plain text (<code>plot f(x) = x^2</code>, <code>move p to x = 3</code>) and runs in the playground.</p>

<h3>Requirements</h3>
<ul class="plain">
  <li><b>Java 17 or newer</b> (shadow-cljs runs on the JVM). Java 21+ lets you use shadow-cljs 3.x.</li>
  <li><b>Node.js 18+ with npm</b>, for the JavaScript packages (three.js, MathJax, ...).</li>
  <li><b>Chrome or Edge</b> (any browser with WebGL works; MP4 export needs Chrome/Edge).</li>
  <li><b>The <a href="https://clojure.org/guides/install_clojure" target="_blank">Clojure CLI</a></b>: it
      resolves <code>deps.edn</code> (clanim and plugins are local or git dependencies). shadow-cljs from npm
      uses it too, through <code>:deps true</code>.</li>
</ul>

<h2 id="project">Create a project</h2>
<p>Four small files and your scenes. clanim is not on Clojars yet, so depend on a local checkout
(or on the git repository, see <a href="#plugins">plugins</a>).</p>
<pre class="code"><code>my-anim/
  deps.edn            clanim and plugins
  package.json        JavaScript packages
  shadow-cljs.edn     the build
  public/index.html   copy from clanim/public (and playground.html, textures/ if you want them)
  src/my/scenes.cljs  your scenes</code></pre>

<p><b>deps.edn</b></p>
<pre class="code"><code class="clj">{:paths ["src"]
 :deps  {clanim/clanim        {:local/root "../clanim"}
         thheller/shadow-cljs {:mvn/version "2.28.20"}}}</code></pre>

<p><b>package.json</b>: clanim's JavaScript dependencies. <code>process</code> is a tiny browser
stand-in that the boolean operations need.</p>
<pre class="code"><code>npm install three@0.170.0 mathjax-full@3.2.2 polygon-clipping@0.15.7 process@0.11.10</code></pre>

<p><b>shadow-cljs.edn</b></p>
<pre class="code"><code class="clj">{:deps     true                          ; use deps.edn for the classpath
 :dev-http {8080 "public"}
 :builds
 {:app {:target     :browser
        :output-dir "public/js"
        :asset-path "js"
        :modules    {:main {:entries [my.scenes] :init-fn clanim.boot/init!}}
        :devtools   {:after-load clanim.player/reload!}}}}</code></pre>

<p><b>src/my/scenes.cljs</b></p>
<pre class="code"><code class="clj">(ns my.scenes
  (:require [clanim.core :refer [defscene]]))

(defscene hello
  (play (create :c (circle {:radius 1.5 :color :blue :fill-opacity 0.5})))
  (play (transform :c (tex "e^{i\\pi} + 1 = 0" {:font-size 72}))))</code></pre>

<p><b>Run</b>, then open <code>http://localhost:8080/index.html</code> (or <code>playground.html</code>):</p>
<pre class="code"><code>clojure -M -m shadow.cljs.devtools.cli watch app      # or: npm install -D shadow-cljs && npx shadow-cljs watch app</code></pre>
<p class="dim">The first command needs no shadow-cljs npm package: it comes from Clojars through
<code>deps.edn</code>, which helps behind a corporate npm proxy that blocks it. This repository's <code>shadow.cmd</code> does that with a
bundled single-file CLI and the Windows certificate store.</p>

<p><b>Publish</b>: <code>npx shadow-cljs release app</code>, then host <code>public/</code> on any static
web server (GitHub Pages, S3, nginx, IIS). Serve it over http; opening the files from disk blocks textures.</p>

<h2 id="repl">The REPL</h2>
<p>The REPL is what makes clanim different: your editor talks to the running page, so you change a scene
and see it without reloading, jump to any moment, and inspect the scene as data.</p>
<ol class="plain">
  <li>Start the build (<code>clojure -M -m shadow.cljs.devtools.cli watch app</code>) and open the page.
      The browser tab is the REPL's runtime: keep it open.</li>
  <li>Connect your editor to the nREPL port in <code>.shadow-cljs/nrepl.port</code> and pick the build
      <code>:app</code> (see <a href="#ide">Editors</a>). Calva's "Jack-in" does both steps for you.</li>
  <li>Evaluate forms from your file or the REPL prompt:</li>
</ol>
<pre class="code"><code class="clj">(require '[clanim.core :as m])

;; play, scrub, inspect
(m/show! "hello")                 ; switch scene (also the picker in the control bar)
(m/seek! 2.5)                     ; jump to 2.5 s, paused
(m/state-at my.scenes/hello 2.5)  ; the whole frame as data: every mobject, the camera
(get-in (m/state-at my.scenes/hello 2.5) [:mobs :c :pos])

;; try an idea without touching the file
(m/show! (m/scene
          (m/play (m/create :s (m/star {:outer 2 :fill-opacity 0.6})))
          (m/play (m/transform :s (m/tex "e^{i\\pi}+1=0" {:font-size 80})))))

;; re-evaluate a defscene (Ctrl+Alt+Enter in Calva, C-M-x in CIDER): it updates in place
;; export, benchmark
(m/export!)                       ; MP4 (plus .srt captions)
(m/bench!)                        ; time each frame of this scene</code></pre>
<p class="dim">Saving the file also hot-reloads it. The REPL adds evaluating one form at a time and asking
questions of the running scene.</p>

<h3>Other ways to reach the REPL</h3>
<table class="api">
  <tr><th>Your editor</th><td>As above: connect to the nREPL port, build <code>:app</code>. Best for real projects.</td></tr>
  <tr><th>A terminal</th><td>With the watch running and the page open, run <code>clojure -M:repl</code>
      (Windows: <code>java -jar .tools\\deps.jar -M:repl</code>) in a second terminal: it connects to the build's nREPL
      on port 7888. Type <code>(shadow.cljs.devtools.api/repl :app)</code>, and from then on each line runs in the browser tab:
      <code>(clanim.core/seek! 2)</code>. <code>:cljs/quit</code> goes back to Clojure.</td></tr>
  <tr><th>Docker</th><td><code>docker run -it -p 127.0.0.1:8080:8080 -p 127.0.0.1:7888:7888 clanim</code> starts everything, with Emacs already
      connected (see <code>docker/README.md</code>).</td></tr>
  <tr><th>The playground</th><td>The <b>REPL</b> button (<kbd>Ctrl</kbd>+<kbd>`</kbd>) opens a REPL panel under the editor,
      in the page itself: no build, no editor. It sees what your code defined on its last Run, and
      <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Enter</kbd> in the editor sends the selection or the line.</td></tr>
  <tr><th>Chrome DevTools</th><td>The console takes JavaScript, not Clojure. In the dev build you can still call
      compiled functions: <code>clanim.player.seek_BANG_(2)</code>.</td></tr>
</table>

<h2 id="jars">Install from jars</h2>
<p>Releases contain <code>clanim-&lt;version&gt;.jar</code> and one jar per plugin. The jars hold ClojureScript
sources and a <code>deps.cljs</code>, so shadow-cljs installs the npm packages for you. Either depend on the
files, or install them into your local Maven repository:</p>
<pre class="code"><code class="clj">;; deps.edn, using the files
{:deps {clanim/clanim    {:local/root "libs/clanim-0.1.0.jar"}
        clanim/ds        {:local/root "libs/ds-0.1.0.jar"}
        org.babashka/sci {:mvn/version "0.15.60"}}}   ; a plain jar does not bring its dependencies

;; or install once:  clojure -X:deps mvn-install :jar '"clanim-0.1.0.jar"'
{:deps {clanim/clanim {:mvn/version "0.1.0"}}}</code></pre>
<p class="dim">Build the jars yourself with <code>clojure -T:build all</code>. The GitHub workflow in
<code>.github/workflows/build.yml</code> builds them on every push and attaches them to a release when you push
a tag like <code>v0.1.0</code>.</p>

<h2 id="plugins">Plugins</h2>
<p>Plugins are optional extras on top of clanim. Add only the ones you want, next to clanim in
<code>deps.edn</code>, then require the namespace.</p>
<table class="api">
  <tr><th>Plugin</th><td><b>What it adds</b></td></tr>
  <tr><th>chess</th><td><code>clanim.plugin.chess</code>: board, FEN positions, animated moves with captures,
      castling and promotion. Example: <code>plugins/chess/src/demo/chess.cljs</code></td></tr>
  <tr><th>physics</th><td><code>clanim.plugin.physics</code>: bouncing balls with collisions, pendulum, spring,
      orbits. Example: <code>plugins/physics/src/demo/physics.cljs</code></td></tr>
  <tr><th>geo</th><td><code>clanim.plugin.geo</code>: maps from GeoJSON (regions, lines, points), projections,
      colour scales. Example: <code>plugins/geo/src/demo/geo.cljs</code></td></tr>
  <tr><th>ds</th><td><code>clanim.plugin.ds</code>: data structures. Array (highlight, swap, set-value, pointer),
      stack (push, pop), heap (animated sift up and down), tree, and graph (highlight nodes and edges, add edges,
      weights, traverse a path). Example: <code>plugins/ds/src/demo/ds.cljs</code></td></tr>
</table>
<pre class="code"><code class="clj">;; deps.edn
{:deps {clanim/clanim {:local/root "../clanim"}
        clanim/chess  {:local/root "../clanim/plugins/chess"}}}

;; or, once clanim is in a git repository
{:deps {clanim/clanim {:git/url "https://your.git/host/clanim.git" :git/sha "..."}
        clanim/chess  {:git/url "https://your.git/host/clanim.git" :git/sha "..."
                       :deps/root "plugins/chess"}}}</code></pre>
<pre class="code" style="margin-top:12px"><code class="clj">(ns my.scenes
  (:require [clanim.core :refer [defscene]]
            [clanim.plugin.chess :as chess]))

(defscene opening
  (chess/setup chess/start)
  (chess/moves chess/start ["e2e4" "e7e5" "g1f3" "b8c6" "f1b5"]))</code></pre>
<p class="dim">All plugins, with demos: <a href="plugins.html">Plugins</a>. Installed plugins work in the playground too (<code>chess/board</code>).
To write one, see <code>plugins/README.md</code>: a folder with <code>deps.edn</code>, a
<code>clanim.plugin.&lt;name&gt;</code> namespace that returns mobjects, animations or steps,
and a <code>register-plugin!</code> call.</p>
<div class="split">
  """ + code_block(scene_source("chess-opening")) + """
  """ + demo_block("chess-opening") + """
</div>
<h3 style="margin-top:28px">ds: a weighted graph</h3>
<div class="split">
  """ + code_block(scene_source("ds-graph")) + """
  """ + demo_block("ds-graph") + """
</div>
<h3 style="margin-top:28px">ds: bubble sort on an array</h3>
<div class="split">
  """ + code_block(scene_source("ds-array")) + """
  """ + demo_block("ds-array") + """
</div>

<h2 id="ide">Editors</h2>
<p>Any editor with a ClojureScript REPL works. Connect it to the nREPL port in
<code>.shadow-cljs/nrepl.port</code>, choose build <code>:app</code>, and keep the browser tab open
(the tab is where the code runs).</p>
<table class="api">
  <tr><th>VS Code + Calva</th><td><b>Recommended to start.</b> Free. "Jack-in" picks shadow-cljs and the
      <code>:app</code> build for you; <kbd>Alt</kbd>+<kbd>Enter</kbd> evaluates the top-level form at the cursor and
      shows the result inline.</td></tr>
  <tr><th>IntelliJ + Cursive</th><td>Strong refactoring and navigation. Free for non-commercial use, paid licence
      for commercial work. Use a Remote nREPL run configuration, then
      <code>(require '[shadow.cljs.devtools.api :as shadow]) (shadow/repl :app)</code>.</td></tr>
  <tr><th>Emacs + CIDER</th><td><code>M-x cider-connect-cljs</code>, REPL type <code>shadow</code>, build
      <code>:app</code>. <code>C-M-x</code> evaluates a top-level form, <code>C-c C-k</code> the file.</td></tr>
  <tr><th>Neovim + Conjure</th><td>Connects over nREPL; run <code>:ConjureShadowSelect app</code>.</td></tr>
  <tr><th>No editor</th><td>The <a class="pg" href="#">playground</a> runs code in the page, nothing to install.</td></tr>
</table>
<p class="dim">Saving a file hot-reloads it whatever the editor; the REPL adds evaluating one form at a time,
<code>(seek! 3)</code>, <code>(show! "name")</code> and <code>(export!)</code>.</p>
"""
    return "setup.html", "clanim: getting started", body, [("requirements", "Requirements"), ("project", "Create a project"),
                                                           ("repl", "The REPL"), ("jars", "Install from jars"),
                                                           ("plugins", "Plugins"), ("ide", "Editors")]


def features_page():
    body = ('<h2 id="top" style="border:0;margin-top:40px">Features</h2>'
            '<p class="dim">Code on the left is the exact source of the demo on the right '
            '(<code>src/demo/docs.cljs</code>). Click a picture to run it.</p>'
            + "\n".join(section(*f) for f in FEATURES))
    return "features.html", "clanim: features", body, [(n, t) for n, t, _ in FEATURES]


def gallery_page():
    parts = []
    for sid, title, intro, items in GALLERY_SECTIONS:
        parts.append(f'<h2 id="{sid}">{title}</h2><p class="dim">{intro}</p>')
        parts += [section(n, c, "", f' <a class="src" href="{MANIM}{c.lower()}" target="_blank">Manim original &#8599;</a>')
                  for n, c in items]
    body = (f'<h2 id="top" style="border:0;margin-top:40px">Manim gallery</h2>'
            f'<p class="dim">Ports of the <a href="https://docs.manim.community/en/stable/examples.html" target="_blank">'
            f'Manim Community example gallery</a> (<code>src/demo/gallery.cljs</code>), in the same sections and order. '
            f'Updaters become <code>always</code>, <code>ValueTracker</code> becomes <code>tracker</code>. {GALLERY_NOTE}</p>'
            + "\n".join(parts))
    links = []
    for sid, title, _, items in GALLERY_SECTIONS:
        links.append((sid, f"<b>{title}</b>"))
        links += [(n, f"&nbsp;&nbsp;{c}") for n, c in items]
    return "gallery.html", "clanim: Manim gallery", body, links


def plugins_page():
    parts = []
    for pid, title, ns, alias, inst, desc, scenes in PLUGINS:
        parts.append(f'''<h2 id="{pid}">{title}</h2>
<p class="dim">{desc}</p>
<pre class="code"><code class="clj">;; deps.edn: next to clanim
clanim/{inst} {{:local/root "path/to/clanim/plugins/{inst}"}}

;; your namespace
(:require [{ns} :as {alias}])</code></pre>''')
        parts += [section(n, n, "") for n in scenes]
    body = ('<h2 id="top" style="border:0;margin-top:40px">Plugins</h2>'
            '<p class="dim">Optional extras on top of clanim: install the library, then add only the plugins you need. '
            'Each plugin builds on the same mobjects and animations, so everything mixes: narrate a sort with '
            '<code>voiceover</code>, <code>trace</code> a physics body, follow a map route with the camera. '
            'They also work in the playground. To write your own, see <code>plugins/README.md</code>: a folder with '
            '<code>deps.edn</code> and a namespace that returns mobjects, animations or steps.</p>'
            + "\n".join(parts))
    links = []
    for pid, title, *_rest, scenes in PLUGINS:
        links.append((pid, f"<b>{title}</b>"))
        links += [(n, f"&nbsp;&nbsp;{n}") for n in scenes]
    return "plugins.html", "clanim: plugins", body, links


# --- markdown (the subset docs/*.md use) -> HTML --------------------------------------
def md_inline(t: str) -> str:
    codes = []
    def keep(m):
        codes.append(m.group(2).strip())
        return f"\x00{len(codes) - 1}\x00"
    t = re.sub(r"(`+)(.+?)\1", keep, t)
    t = html.escape(t, quote=False)
    t = re.sub(r"\*\*(.+?)\*\*", r"<b>\1</b>", t)
    t = re.sub(r"(?<![\w*])\*([^*]+)\*(?![\w*])", r"<i>\1</i>", t)
    t = re.sub(r"\[([^\]]+)\]\(([^)]+)\)",
               lambda m: f'<a href="{m.group(2).replace("script.md", "script.html")}">{m.group(1)}</a>', t)
    return re.sub("\x00(\\d+)\x00", lambda m: f"<code>{html.escape(codes[int(m.group(1))])}</code>", t)


def slug(title: str) -> str:
    return re.sub(r"[^a-z0-9 \-]", "", title.lower()).strip().replace(" ", "-")


def md_to_html(src: str):
    """Markdown -> (html, [(id, title)] of the ## headings)."""
    lines, out, heads, i = src.splitlines(), [], [], 0
    while i < len(lines):
        line = lines[i]
        fence = re.match(r"^(`{3,})(\w*)\s*$", line)
        if fence:
            ticks, lang = fence.group(1), fence.group(2)
            j = i + 1
            while j < len(lines) and lines[j].strip() != ticks:
                j += 1
            code = "\n".join(lines[i + 1:j])
            cls = "clj" if lang in ("clojure", "clj") else "script" if lang == "" and not code.lstrip().startswith(("(", ";")) else "clj"
            out.append(f'<pre class="code"><code class="{cls}">{html.escape(code)}</code></pre>')
            i = j + 1
        elif m := re.match(r"^(#{1,3}) (.*)", line):
            level, title = len(m.group(1)), m.group(2)
            if level == 2:
                heads.append((slug(title), re.sub(r"[`*]", "", title)))
                out.append(f'<h2 id="{slug(title)}">{md_inline(title)}</h2>')
            elif level == 3:
                out.append(f"<h3>{md_inline(title)}</h3>")
            i += 1
        elif line.startswith("|"):
            rows = []
            while i < len(lines) and lines[i].startswith("|"):
                if not re.match(r"^\|[-| :]+\|\s*$", lines[i]):
                    rows.append([c.strip() for c in lines[i].strip().strip("|").split("|")])
                i += 1
            head, *body = rows
            out.append('<table class="md"><tr>' + "".join(f"<th>{md_inline(c)}</th>" for c in head) + "</tr>"
                       + "".join("<tr>" + "".join(f"<td>{md_inline(c)}</td>" for c in r) + "</tr>" for r in body)
                       + "</table>")
        elif re.match(r"^- ", line):
            items = []
            while i < len(lines) and (lines[i].startswith("- ") or (lines[i].startswith("  ") and items)):
                if lines[i].startswith("- "):
                    items.append(lines[i][2:])
                else:
                    items[-1] += " " + lines[i].strip()
                i += 1
            out.append('<ul class="plain">' + "".join(f"<li>{md_inline(x)}</li>" for x in items) + "</ul>")
        elif line.strip() == "":
            i += 1
        else:
            para = []
            while i < len(lines) and lines[i].strip() and not re.match(r"^(#|\||- |```)", lines[i]):
                para.append(lines[i].strip())
                i += 1
            out.append(f"<p>{md_inline(' '.join(para))}</p>")
    return "\n".join(out), heads


def script_page():
    src = (ROOT / "docs/script.md").read_text(encoding="utf-8")
    src = re.sub(r"^# .*\n", "", src, count=1)                      # the page has its own heading
    body, heads = md_to_html(src)
    top = f"""
<h1 style="margin-bottom:6px">clanim script</h1>
<p class="tag">Animations in plain text, one action per line. No programming needed; Clojure when you want it.</p>
<div class="split">
  <pre class="code"><code class="script">{html.escape(script_source("derivative"))}</code></pre>
  {demo_block("script-derivative")}
</div>
<p class="dim">The source of this page is <code>docs/script.md</code>. Examples to copy: the <i>Script</i> menus in the
<a class="pg" href="#">playground</a>, or <code>src/demo/scripts/</code>.</p>"""
    return "script.html", "clanim: scripts", top + body, heads


def tutorial_steps():
    """[(section, scene, script file, title, explanation)] from src/demo/tutorial.cljs: each defscene
    with the ;; comment above it, in the order of the file; the script of the same step by position."""
    src = (ROOT / "src/demo/tutorial.cljs").read_text(encoding="utf-8").splitlines()
    scripts = sorted((ROOT / "src/demo/scripts/tutorial").glob("*.txt"))
    out, section, comment = [], None, []
    for line in src:
        if m := re.match(r";; --- (.+?) ---", line):
            section, comment = m.group(1).strip(), []
        elif line.startswith(";;"):
            comment.append(line[2:].strip())
        elif m := re.match(r"\(defscene ([\w\-]+)", line):
            text = " ".join(comment)
            title, _, rest = text.partition(". ")
            out.append((section, m.group(1), scripts[len(out)].name if len(out) < len(scripts) else None,
                        title if rest else m.group(1).replace("-", " "), rest or text))
            comment = []
        elif not line.strip():
            pass
        else:
            comment = [] if not line.startswith(" ") else comment
    return out


def tutorial_page():
    steps = tutorial_steps()
    parts, links, last = [], [], None
    intro = {"Quickstart": ("The Manim Community <a href=\"https://docs.manim.community/en/stable/tutorials/quickstart.html\">Quickstart</a>: "
                            "draw a circle, turn a square into a circle, place shapes, animate changes, and two kinds of transform."),
             "Building blocks": ("Manim's <a href=\"https://docs.manim.community/en/stable/tutorials/building_blocks.html\">building blocks</a>: "
                                 "mobjects (making, placing, styling, drawing order), animations (run time, a custom one, coordinates) and transforms.")}
    for i, (section, scene, script, title, text) in enumerate(steps, 1):
        if section != last:
            parts.append(f'<h2 id="{slug(section)}">{html.escape(section)}</h2><p class="dim">{intro.get(section, "")}</p>')
            links.append((slug(section), section)); last = section
        sc = ("".join(l for l in (ROOT / "src/demo/scripts/tutorial" / script).read_text(encoding="utf-8").splitlines(True)
                      if not l.startswith("#")).strip() if script else "")
        parts.append(f"""
<section class="feature" id="{scene}">
  <h3>{i}. {html.escape(title[0].upper() + title[1:])}</h3>
  <p>{html.escape(text)}</p>
  <div class="split">
    <div><div class="lbl">Clojure</div>{code_block(scene_source(scene))}
         <div class="lbl">Script</div><pre class="code"><code class="script">{html.escape(sc)}</code></pre></div>
    {demo_block(scene)}
  </div>
</section>""")
    body = ("""<h1>Tutorial</h1>
<p class="tag">The two Manim Community tutorials, step by step, each in Clojure and as a <a href="script.html">script</a>.
Click a picture to play it; open the <a class="pg" href="#">playground</a> and pick <i>Tutorial</i> in the examples menu to change them.</p>
<p class="dim">New to Clojure? <a href="learn-clojure.md">Learn Clojure</a>. Every function used here is on the <a href="api.html">API</a> page.</p>
<style>.feature .lbl{color:var(--dim);font:600 11px sans-serif;text-transform:uppercase;letter-spacing:.06em;margin:6px 0 4px}</style>"""
            + "".join(parts))
    return "tutorial.html", "clanim: tutorial", body, links


def api_page():
    """Every clanim.core function: usage, description, Clojure and script examples (from docs/api.json,
    written by the tests), grouped like clanim/core.cljs."""
    import json
    entries = {e["name"]: e["doc"] for e in json.loads((ROOT / "docs/api.json").read_text(encoding="utf-8"))}
    sections, current = [], None
    for line in (ROOT / "src/clanim/core.cljs").read_text(encoding="utf-8").splitlines():
        if m := re.match(r";; --- (.+?) -{3,}", line):
            t = re.sub(r"\s*\(.*\)$", "", m.group(1).strip().rstrip("-").strip())
            current = (t[0].upper() + t[1:], []); sections.append(current)
        elif (m := re.match(r"\((?:defapi|def|defn|defonce) ([\w!?\-]+)", line)) and current and m.group(1) in entries:
            current[1].append(m.group(1))
    listed = {n for _, ns in sections for n in ns}
    rest = [n for n in sorted(entries) if n not in listed and not n.startswith("-")]
    if rest: sections.append(("Other", rest))

    def entry(n):
        doc = entries[n]
        text, script = (doc.split("\n\nIn a script:\n", 1) + [""])[:2]
        text, clj = (text.split("\n\nExamples:\n", 1) + [""])[:2]
        usage = ""
        if text.startswith("("):
            usage, _, text = text.partition("\n\n")
        dedent = lambda b: "\n".join(l[2:] if l.startswith("  ") else l for l in b.splitlines())
        desc = " ".join(x.strip() for x in text.splitlines()).strip()
        out = [f'<section class="api-e" id="{n}" data-search="{html.escape((n + " " + desc + " " + clj + " " + script).lower())}">',
               f'<h3><a href="#{n}">{html.escape(n)}</a></h3>']
        if usage: out.append(f'<p class="usage"><code>{html.escape(usage)}</code></p>')
        if desc: out.append(f"<p>{html.escape(desc)}</p>")
        if clj or script:
            out.append('<div class="split">')
            out.append(f'<div><div class="lbl">Clojure</div><pre class="code"><code class="clj">{html.escape(dedent(clj))}</code></pre></div>' if clj
                       else '<div><div class="lbl">Clojure</div><p class="dim">(no example yet)</p></div>')
            out.append(f'<div><div class="lbl">Script</div><pre class="code"><code class="script">{html.escape(dedent(script))}</code></pre></div>' if script
                       else '<div><div class="lbl">Script</div><p class="dim">(Clojure only; use a <code>```clojure</code> block in a script)</p></div>')
            out.append("</div>")
        out.append("</section>")
        return "\n".join(out)

    body = (f"""<h1>API</h1>
<p class="tag">Every function in <code>clanim.core</code> ({len(entries)}), with how to call it and examples in Clojure and as a
<a href="script.html">script</a>. The same text is in your editor (CIDER: <kbd>C-c C-d C-d</kbd>), the playground's Help and
the REPL's <code>(doc name)</code>.</p>
<input id="api-q" placeholder="search: square, colour, move, fade ..." autocomplete="off"
  style="width:100%;max-width:520px;padding:8px 12px;margin:8px 0 4px;background:#0d0f12;color:#ddd;border:1px solid var(--line);border-radius:6px;font:15px sans-serif">
<p class="dim" id="api-n"></p>"""
            + "".join(f'<h2 id="sec-{slug(t)}">{html.escape(t)}</h2>' + "".join(entry(n) for n in ns) for t, ns in sections if ns)
            + """<style>.api-e{margin:18px 0 26px}.api-e h3{margin-bottom:2px}.api-e h3 a{color:#fff}.api-e .usage code{color:#dcdcaa}
.api-e .lbl{color:var(--dim);font:600 11px sans-serif;text-transform:uppercase;letter-spacing:.06em;margin:4px 0}</style>
<script>
const q = document.getElementById("api-q"), all = [...document.querySelectorAll(".api-e")];
function filter() {
  const v = q.value.trim().toLowerCase(); let n = 0;
  for (const e of all) { const on = !v || e.dataset.search.includes(v); e.style.display = on ? "" : "none"; n += on; }
  document.querySelectorAll("h2[id^=sec-]").forEach(h => { let x = h.nextElementSibling, any = false;
    while (x && x.tagName !== "H2") { if (x.style.display !== "none") any = true; x = x.nextElementSibling; }
    h.style.display = any ? "" : "none"; });
  document.getElementById("api-n").textContent = v ? n + " found" : "";
}
q.addEventListener("input", filter);
if (location.hash.startsWith("#q=")) { q.value = decodeURIComponent(location.hash.slice(3)); filter(); }
</script>""")
    return "api.html", "clanim: API", body, [(f"sec-{slug(t)}", t) for t, ns in sections if ns]


def reference_page():
    api = "\n".join(
        f"<tr><th>{k}</th><td>{' '.join(f'<code>{w}</code>' if not w.startswith('&') else w for w in v.split(' '))}</td></tr>"
        for k, v in API)
    body = f"""
<h2 id="api" style="border:0;margin-top:40px">API</h2>
<p class="dim">Everything comes from <code>clanim.core</code>.
Common shape options: <code>:color :stroke :fill :fill-opacity :stroke-width :at :rot :scale :opacity :z :fixed</code>.
Colours: <code>:blue :teal :green :yellow :gold :orange :red :maroon :pink :purple :white :grey</code> or <code>"#RRGGBB"</code>.</p>
<table class="api">{api}</table>

<h2 id="repl">REPL</h2>
<p>Connect your editor to the nREPL port in <code>.shadow-cljs/nrepl.port</code>
(Calva, or CIDER: <code>cider-connect-cljs</code>, type <code>shadow</code>, build <code>:app</code>). Keep the browser tab open; it is the runtime.
Without an editor: <code>clojure -M:repl</code> in a terminal, then <code>(shadow.cljs.devtools.api/repl :app)</code>; or the REPL panel in the playground.</p>
<pre class="code"><code class="clj">(require '[clanim.core :as m])

(m/show! "solids")                    ; switch scene
(m/seek! 3.5)                         ; jump there and pause
(m/state-at demo.docs/solids 3.5)     ; the data at that moment

;; try something without touching a file
(m/show! (m/scene
          (m/play (m/create :s (m/star {{:outer 2 :fill-opacity 0.6}})))
          (m/play (m/transform :s (m/circle)))))</code></pre>

<h2 id="playground">Playground</h2>
<p>Write and run clanim code or a <a href="script.html">clanim script</a> in the browser, no install: open
<a class="pg" href="#">playground.html</a> (the static build's <code>dist/app/playground.html</code> also works
from disk). SCI, a Clojure interpreter, runs the code in the page; scripts are recognised by themselves.</p>
<ul class="plain">
  <li><b>Editor</b>: colours code and scripts, numbers the lines, marks the line with a mistake in red and,
      for scripts, the line that is playing.</li>
  <li><b>Autocomplete</b>: commands at the start of a script line, then your names, options and colours;
      the clanim API and plugin functions in Clojure. Arrow keys, then <kbd>Enter</kbd> or <kbd>Tab</kbd>.</li>
  <li><b>Jump to a line</b>: click a line number and the animation goes to the moment that line starts (scripts).</li>
  <li><b>Grid and inspector</b>: <b>Grid</b> draws a coordinate grid over the animation and shows the mouse position.
      Click an object (grid on or off) to box it and see its id, kind, position, size, colours and opacity; its code is
      highlighted: the line that made it (scripts) and every line that uses it.</li>
  <li><b>Timeline</b> (scripts): a block per line under the editor, as wide as the time it takes. Click to jump;
      drag a block's right edge to change how long it takes (the line is rewritten with <code>over</code>).</li>
  <li><b>Voice</b>: record the scene's narration lines with the microphone (see Export video).</li>
  <li><b>New</b> starts from a template: maths lesson, algorithm walkthrough, Chinese lesson, vertical short, Clojure scene.</li>
  <li><b>Files</b>: <b>Open</b>, <b>Save</b> work on files on your disk (Chrome writes them directly;
      other browsers download). The text is also kept in the browser between visits.</li>
  <li><b>Help</b>: every script command, or the clanim API, with search. Click an entry to insert it.</li>
  <li><b>API docs everywhere</b>: every function's docstring starts with how to call it and ends with examples
      in Clojure (<code>src/clanim/examples.edn</code>) and as a script (<code>src/clanim/script-examples.edn</code>).
      A Help search shows both, for every match. They show in Help (click an entry to insert its example),
      in the REPL with <code>(doc circle)</code>, and in your editor (CIDER: <kbd>C-c C-d C-d</kbd>).</li>
  <li><b>REPL</b>: a Clojure prompt under the editor. <code>(help)</code> lists its commands: <code>(names)</code> or
      <code>(names "circ")</code> for the functions, <code>(objects)</code> for what is on screen, <code>(doc star)</code>. It sees what your code defined on its last Run;
      <code>(seek! 2)</code>, <code>(toggle!)</code> and <code>(export!)</code> control the player, and a scene it returns plays.
      Output from <code>println</code> is shown; <kbd>&uarr;</kbd> <kbd>&darr;</kbd> go through history.</li>
  <li><b>Share</b> puts your code in the URL; <b>export video</b> under the animation saves it.</li>
</ul>
<table class="api">
  <tr><th><kbd>Ctrl</kbd>+<kbd>Enter</kbd></th><td>run (edits also run by themselves after a pause, unless <b>auto</b> is off)</td></tr>
  <tr><th><kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Enter</kbd></th><td>send the selection, or the line, to the REPL</td></tr>
  <tr><th><kbd>Ctrl</kbd>+<kbd>S</kbd> / <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>S</kbd></th><td>save / save as</td></tr>
  <tr><th><kbd>Ctrl</kbd>+<kbd>O</kbd></th><td>open a file</td></tr>
  <tr><th><kbd>F1</kbd></th><td>help</td></tr>
  <tr><th><kbd>Ctrl</kbd>+<kbd>`</kbd></th><td>show or hide the REPL</td></tr>
  <tr><th><kbd>Tab</kbd></th><td>two spaces (or accept a suggestion); <kbd>Enter</kbd> keeps the indentation</td></tr>
</table>

<h2 id="export">Export video</h2>
<p>Press <kbd>e</kbd>, click <b>export video</b>, or call <code>(m/export!)</code>. Each frame is drawn at its
exact time and encoded by the browser (WebCodecs), so the video is smooth however slow the computer, and it
downloads as <code>&lt;scene&gt;.mp4</code> with <code>&lt;scene&gt;.srt</code> captions. Sound files and recorded
narration are mixed into the sound track; lines without a recording are silent (browser speech can't be captured).</p>
<p><b>From the command line</b>: <code>node render.mjs lesson1.txt</code> turns a <a href="script.html">script</a> into
<code>lesson1.mp4</code> and <code>.srt</code>; give a folder to render every <code>.txt</code> in it
(<code>--out videos --fps 30 --size 1280x720 --workers 3</code>). It uses the graphics card: at 1080p on an Intel UHD 750
a frame takes about 0.2 ms to compute, 5 ms to draw and 19 ms to encode as H.264, so encoding sets the pace
(about 2.5 times faster than real time); <code>--software</code> is about five times slower. <code>--workers N</code> makes
several videos at once, which helps when the computer has power to spare. It serves <code>dist/app/</code> (run <code>build-static</code> once) and
drives headless Chrome, so no editor or build server is needed. Registered scenes: <code>node docs/export-scenes.mjs &lt;prefix&gt;</code>.</p>
<p><b>Channel branding</b>: <code>(m/brand lesson {{:intro channel-intro :outro channel-outro :watermark "My channel"}})</code>
plays an intro and an outro around a scene (the screen is cleared between them) with a watermark in the corner;
<code>(m/join a b c)</code> just plays scenes in a row. Scripts: <code>intro NAME</code>, <code>outro NAME</code>, <code>watermark "text"</code>.
<code>render.mjs --intro intro.txt --outro outro.txt --watermark "text"</code> and
<code>export-scenes.mjs ... --intro NAME --outro NAME --watermark "text"</code> brand every video of a batch.</p>
<p><b>Recording narration</b>: the playground's <b>Voice</b> panel lists the scene's <code>say</code> / <code>voiceover</code>
lines; record each one with the microphone. The scene's timing then uses the recording's length. Clips stay in the browser;
<b>Save to folder</b> (choose <code>public/voice/</code>) writes <code>&lt;key&gt;.webm</code> files and <code>durations.json</code>,
which every page loads at start, so <code>node docs/export-scenes.mjs</code> uses them too. A clip is keyed by its words and
language: a line shared by many lessons is recorded once. In code, <code>(voice/register-clip! key url seconds)</code> does the same.</p>
<p>
Options: <code>(m/export! {{:fps 30 :width 1280 :height 720}})</code>.
<b>Vertical and square video</b>: in a script, <code>format vertical</code> or <code>format square</code> on the first line;
in Clojure, <code>(m/use-format! :vertical)</code> before the scene (so edges and titles are laid out for it) and
<code>(set-format :vertical)</code> as a step. The player letterboxes the frame to fit any window, and export makes
1080x1920 (or 1080x1080) by default.
Put a recorded file in <code>docs/media/&lt;scene&gt;.mp4</code> and the docs play the video instead of the live scene.</p>

<h2 id="bench">Benchmark</h2>
<p>Open <code>index.html?bench=all</code> (or call <code>(m/bench!)</code>) to time every frame of every scene:
<b>state</b> is computing the frame (pure Clojure), <b>render</b> is drawing it, waiting for the GPU to finish.
<code>node docs/bench.mjs</code> runs it in headless Chrome and prints the table. Results on an Intel UHD 750
(integrated graphics), 120 frames per scene:</p>
<pre class="code"><code>""" + (ROOT / "docs/bench-results.txt").read_text(encoding="utf-8").replace("<", "&lt;") + """</code></pre>
<p class="dim">Most scenes draw in 1 to 5 ms (hundreds of frames per second). Shapes that don't change keep
their GPU geometry; the slowest scenes are the ones whose shapes change every frame (traced physics paths,
an animated grid of many lines, many morphing glyphs). Video export runs in real time.</p>

<h2 id="controls">Controls</h2>
<ul class="plain">
  <li><kbd>space</kbd> play / pause (replays at the end) &nbsp; <kbd>&larr;</kbd> <kbd>&rarr;</kbd> step 0.25 s &nbsp; <kbd>r</kbd> restart</li>
  <li>drag to orbit, wheel to zoom, double-click or <kbd>v</kbd> to reset the view (preview only, not exported)</li>
  <li>scene picker in the control bar; <code>index.html#scene</code> opens one, <code>?t=2.5</code> or <code>?t=60%</code> opens it paused there</li>
</ul>"""
    return "reference.html", "clanim: reference", body, [("api", "API"), ("repl", "REPL"), ("playground", "Playground"),
                                                         ("export", "Export video"), ("bench", "Benchmark"),
                                                         ("controls", "Controls")]


GALLERY_NOTE = f"All {len(GALLERY)} examples are ported."


def render(page):
    fname, title, body, links = page
    return TEMPLATE.replace("{{TITLE}}", title).replace("{{NAV}}", nav(fname, links)).replace("{{BODY}}", body)


TEMPLATE = """<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{{TITLE}}</title>
<!-- Generated by docs/build.py. Edit that file, not this one. -->
<style>
  :root { --bg:#0d0f12; --panel:#15181d; --line:#252a31; --text:#d7dbe0; --dim:#8a929c; --blue:#58C4DD; }
  * { box-sizing: border-box; }
  html { scroll-behavior: smooth; }
  body { margin:0; background:var(--bg); color:var(--text); font:16px/1.6 -apple-system, "Segoe UI", Roboto, sans-serif; }
  a { color: var(--blue); text-decoration: none; }
  code { font-family: Menlo, Consolas, "Courier New", monospace; font-size: .9em; background: #1c2026; padding: 1px 5px; border-radius: 4px; }
  nav { position: fixed; top: 0; left: 0; bottom: 0; width: 220px; padding: 24px 18px; border-right: 1px solid var(--line); background: var(--panel); overflow-y: auto; }
  nav .logo { font-size: 22px; font-weight: 700; color: #fff; display: block; margin-bottom: 18px; }
  nav .logo span, header h1 span { color: var(--blue); }
  nav a { display: block; color: var(--dim); padding: 3px 0; font-size: 14px; }
  nav a.page { color: #c8ced6; font-size: 15px; padding: 4px 0; }
  nav a.on { color: #fff; font-weight: 600; }
  nav a:hover { color: #fff; }
  nav .group { margin: 18px 0 4px; font-size: 12px; text-transform: uppercase; letter-spacing: .08em; color: #5d6670; }
  main { margin-left: 220px; max-width: 1280px; padding: 0 40px 80px; }
  header { padding: 48px 0 20px; }
  header h1 { font-size: 52px; margin: 0; color: #fff; letter-spacing: -1px; }
  header p.tag { font-size: 20px; color: var(--dim); margin: 8px 0 22px; }
  .badges span { display: inline-block; margin: 0 8px 8px 0; padding: 4px 12px; border-radius: 999px; background: #1c2026; border: 1px solid var(--line); font-size: 13px; }
  h2 { font-size: 30px; color: #fff; margin: 56px 0 8px; padding-top: 12px; border-top: 1px solid var(--line); }
  h3 { font-size: 22px; color: #fff; margin: 0 0 4px; }
  h3 a.src { font-size: 13px; font-weight: 400; margin-left: 10px; }
  .dim, section.feature > p { color: var(--dim); max-width: 860px; }
  section.feature { margin: 40px 0; }
  section.feature > p { margin: 0 0 14px; }
  .split { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); gap: 18px; align-items: stretch; }
  @media (max-width: 1100px) { .split { grid-template-columns: 1fr; } nav { display:none; } main { margin-left: 0; } }
  pre.code { margin: 0; padding: 18px 20px; background: #1e1e1e; border: 1px solid var(--line); border-radius: 10px; overflow: auto; font: 13.5px/1.55 Menlo, Consolas, monospace; color: #D4D4D4; }
  pre.code code { background: none; padding: 0; font-size: inherit; }
  .demo { position: relative; background: #000 center / cover no-repeat; border: 1px solid var(--line); border-radius: 10px; overflow: hidden; aspect-ratio: 16 / 9; }
  .demo.tall { aspect-ratio: 16 / 9; max-height: 62vh; margin-top: 8px; }
  .split > .demo { align-self: start; }   /* keep 16:9 next to a long code block */
  .demo iframe, .demo video { position: absolute; inset: 0; width: 100%; height: 100%; border: 0; display: block; }
  .demo button.play { position: absolute; inset: 0; margin: auto; width: 76px; height: 76px; border-radius: 50%; border: 0;
                      background: rgba(88,196,221,.85); color: #001; font-size: 30px; padding-left: 8px; cursor: pointer;
                      box-shadow: 0 4px 24px rgba(0,0,0,.6); transition: transform .15s; }
  .demo:hover button.play { transform: scale(1.08); }
  .demo .bar { position: absolute; right: 10px; top: 8px; display: flex; gap: 8px; z-index: 2; }
  .demo .bar a { font-size: 12px; color: #ddd; background: rgba(0,0,0,.6); padding: 2px 8px; border-radius: 4px; cursor: pointer; }
  .cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 14px; margin-top: 16px; }
  .card { display: block; background: var(--panel); border: 1px solid var(--line); border-radius: 10px; padding: 16px 18px; color: inherit; }
  a.card:hover { border-color: var(--blue); }
  .card b { color: #fff; display: block; margin-bottom: 4px; }
  .card p { margin: 0; color: var(--dim); font-size: 14.5px; }
  table.api { border-collapse: collapse; width: 100%; margin-top: 12px; }
  table.api th { text-align: left; vertical-align: top; color: #fff; font-weight: 600; padding: 9px 16px 9px 0; white-space: nowrap; border-bottom: 1px solid var(--line); width: 150px; }
  table.api td { padding: 9px 0; border-bottom: 1px solid var(--line); }
  table.api td code { display: inline-block; margin: 2px 4px 2px 0; color: var(--blue); }
  table.md { border-collapse: collapse; width: 100%; margin: 12px 0 4px; }
  table.md th { text-align: left; color: #fff; font-weight: 600; padding: 8px 16px 8px 0; border-bottom: 1px solid var(--line); }
  table.md td { padding: 7px 16px 7px 0; border-bottom: 1px solid var(--line); vertical-align: top; color: var(--dim); }
  table.md td:first-child { width: 52%; }
  table.md td code { color: #dcdcaa; }
  kbd { background:#1c2026; border:1px solid var(--line); border-bottom-width:2px; border-radius:4px; padding:0 6px; font: 13px Menlo, Consolas, monospace; }
  ul.plain { color: var(--dim); } ul.plain li { margin: 4px 0; }
  .t-comment { color:#6A9955 } .t-string { color:#CE9178 } .t-kw { color:#569CD6 } .t-sym { color:#9CDCFE } .t-num { color:#B5CEA8 } .t-fn { color:#DCDCAA }
</style>
</head>
<body>
{{NAV}}
<main>
{{BODY}}
</main>
<script>
// Where the clanim app runs: the dev server serves it on :8080 and these docs on :8081;
// the static site (build-static.cmd) puts it in app/.
const APP_URL = location.port === "8081"
  ? `${location.protocol}//${location.hostname}:8080/index.html`
  : "app/index.html";
const PLAYGROUND = APP_URL.replace("index.html", "playground.html");
document.querySelectorAll("#pg-link, #pg-card, a.pg").forEach(a => { a.href = PLAYGROUND; a.target = "_blank"; });

// --- tiny Clojure highlighter for the code blocks ---------------------------
const KW = new Set("def defn defn- defonce defscene let fn if when cond do loop recur ns case and or not nil true false for require".split(" "));
function highlight(el) {
  const src = el.textContent;
  const re = /(;[^\\n]*)|("(?:[^"\\\\]|\\\\.)*")|(:[\\w\\-?!*>/.]+)|(\\b-?\\d+(?:\\.\\d+)?\\b)|(\\(\\s*)([\\w\\-?!*>/.]+)|([\\s\\S])/g;
  let out = "", m;
  const esc = s => s.replace(/&/g, "&amp;").replace(/</g, "&lt;");
  while ((m = re.exec(src))) {
    if (m[1]) out += `<span class="t-comment">${esc(m[1])}</span>`;
    else if (m[2]) out += `<span class="t-string">${esc(m[2])}</span>`;
    else if (m[3]) out += `<span class="t-sym">${esc(m[3])}</span>`;
    else if (m[4]) out += `<span class="t-num">${m[4]}</span>`;
    else if (m[5]) out += esc(m[5]) + `<span class="${KW.has(m[6]) ? "t-kw" : "t-fn"}">${esc(m[6])}</span>`;
    else out += esc(m[7]);
  }
  el.innerHTML = out;
}
document.querySelectorAll("code.clj").forEach(highlight);

// --- and one for clanim scripts: comments, text, the verb that starts a line, numbers
function highlightScript(el) {
  const src = el.textContent;
  const re = /(#[^\\n]*)|("[^"\\n]*")|(^[ \\t]*)([A-Za-z]+)|(\\b-?\\d+(?:\\.\\d+)?s?\\b)|([\\s\\S])/gm;
  let out = "", m;
  const esc = s => s.replace(/&/g, "&amp;").replace(/</g, "&lt;");
  while ((m = re.exec(src))) {
    if (m[1]) out += `<span class="t-comment">${esc(m[1])}</span>`;
    else if (m[2]) out += `<span class="t-string">${esc(m[2])}</span>`;
    else if (m[4]) out += esc(m[3]) + `<span class="t-kw">${esc(m[4])}</span>`;
    else if (m[5]) out += `<span class="t-num">${m[5]}</span>`;
    else out += esc(m[6]);
  }
  el.innerHTML = out;
}
document.querySelectorAll("code.script").forEach(highlightScript);

// --- demos: click to play; only one live scene at a time ----------------------
// A recorded docs/media/<scene>.mp4 is used instead of the live scene when present.
let active = null;
function stop(box) {
  box.innerHTML = `<button class="play" title="play ${box.dataset.scene}">&#9654;</button>`;
  box.querySelector("button").onclick = () => play(box);
}
async function play(box) {
  if (active && active !== box) stop(active);
  active = box;
  const name = box.dataset.scene;
  let video = false;
  try { video = (await fetch(`media/${name}.mp4`, { method: "HEAD" })).ok; } catch {}
  box.innerHTML = (video
      ? `<video src="media/${name}.mp4" autoplay muted loop playsinline controls></video>`
      : `<iframe src="${APP_URL}?embed#${name}" title="${name}"></iframe>`)
    + `<div class="bar"><a class="x">stop</a><a href="${APP_URL}#${name}" target="_blank">full screen &#8599;</a></div>`;
  box.querySelector(".x").onclick = () => { stop(box); active = null; };
}
document.querySelectorAll(".demo").forEach(stop);
// stop the running scene when it scrolls out of view (frees the GPU)
const away = new IntersectionObserver(es => es.forEach(e => {
  if (!e.isIntersecting && e.target === active) { stop(active); active = null; }
}));
document.querySelectorAll(".demo").forEach(box => away.observe(box));
</script>
</body>
</html>
"""

if __name__ == "__main__":
    if "--thumbs" in sys.argv:
        take_thumbs()
    for page in (index_page(), setup_page(), tutorial_page(), script_page(), features_page(), gallery_page(), plugins_page(), reference_page(), api_page()):
        (ROOT / "docs" / page[0]).write_text(render(page), encoding="utf-8")
        print("wrote docs/" + page[0])
