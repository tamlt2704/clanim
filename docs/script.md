# clanim script: animations in plain text

A clanim script describes an animation in plain text, one action per line, without
any programming. clanim turns it into the same animation it would make from Clojure
code, so preview, narration and video export all work.

```
title "Area under a curve"

axes x from 0 to 5, y from 0 to 6
plot f(x) = x^2/4 + 1
label f

rectangles under f from 1 to 4 width 0.5 as r
say "We can estimate the area with rectangles."
change r width 0.1

together:
  hide r
  area under f from 1 to 4
```

It covers maths (graphs, formulas, shapes on a grid), shapes and groups, narration,
code, and the **ds** (data structures) and **hanzi** (Chinese characters) plugins.
For anything else, such as 3D or a camera move, a script can include a few lines of
Clojure (see [Clojure blocks](#clojure-blocks)).

## Try it

Open the **playground** (`playground.html`; from the static build, `dist/app/playground.html`
works straight from disk). The editor:

- colours the script, numbers the lines, and marks the line with a mistake in red;
- suggests commands and names as you type (arrow keys, then Enter or Tab);
- runs as you type (or Ctrl+Enter), and marks the line that is playing;
- jumps the animation to a line when you click its number;
- **Grid** draws coordinates over the animation and shows where the mouse is; **click an object**
  to see its properties and the lines of the script that make and use it;
- shows a **timeline** under the editor: a block per line, as wide as it takes. Click a block to
  jump there; drag its right edge to make it shorter or longer (the line gets `over 2.5s`, or a
  new number after `wait`);
- **New** starts from a template: blank, maths lesson, algorithm walkthrough, Chinese lesson,
  vertical short, or a Clojure scene;
- **Voice** records each `say` line in your voice, for the video's sound;
- **Open** / **Save** (Ctrl+O / Ctrl+S) work on files on your disk, and the text is kept
  in the browser between visits;
- **Help** (F1) lists every command; click one to insert it;
- **REPL** (``Ctrl+` ``) runs Clojure next to the animation: `(seek! 2)`, `(+ 1 2)`, or anything
  your code defined. Ctrl+Shift+Enter in the editor sends the selection (or the line) there;
- **export video** under the animation saves it as a video file, and **Share** copies a link
  that contains your script.

## Turn a script into a video

From a terminal, without the editor (needs Node and Chrome; run `build-static` once):

```
node render.mjs lesson1.txt                   # lesson1.mp4 and lesson1.srt next to it
node render.mjs lessons/ --out videos         # every .txt in a folder
node render.mjs lesson1.txt --fps 30 --size 1280x720
node render.mjs lessons/ --workers 3           # several videos at the same time
```

A mistake in a script is reported with its line number and the other files still render.
Rendering uses the graphics card (about 2.5 times faster than real time at 1080p on an Intel UHD 750:
most of the time is the H.264 encoding). `--software` draws without it, about five times slower;
that is the default on Linux and in Docker. `--workers N` helps a batch when the computer has
power to spare; with one integrated graphics chip the videos mostly wait for the same encoder.

## The rules

- One action per line. Actions run **one after another**.
- `#` starts a comment, so you can leave notes for yourself.
- Things you make get a **name** with `as`: `circle as sun`. Without one, clanim picks
  one (`circle1`, `f`, `eq1`, ...). `it` means the last thing you made.
- Text goes in quotes: `"Hello"`.
- Each action takes about a second. Add `over 3s` to make it take 3 seconds,
  or write `slowly` (2 s) or `quickly` (0.4 s).
- **Positions** are `x, y`. Once you have drawn `axes`, positions are in the
  graph's numbers. Without axes, the screen is 14 wide and 8 tall, with 0, 0 in
  the middle (like the `grid`).
  You can also say `at top`, `at bottom-left`, `at center`, ..., or
  `above eq`, `below c`, `left of c`, `right of c`, `next to c`.
- **Colours**: `white grey blue teal green yellow gold orange red maroon pink purple`,
  or a code like `#FF8800`. Write `red` or `color red`.

## Video shape

Put `format vertical` (9:16, for YouTube Shorts and phones) or `format square` (1:1) on the
first line. Positions like `top`, titles and axes follow the shape, and **export video** and
`render.mjs` make a 1080x1920 or 1080x1080 file. Without it a script is 16:9.

## Intro, outro and watermark

```
intro script-channel-intro       # a scene played before this one (a defscript, or any registered scene)
outro script-channel-outro       # and after it
watermark "Hanzi with Tam"       # in the corner while the lesson plays (or "logo.png"; at top-left ...)
```

Make the intro and outro once, as scripts of their own. `render.mjs` can add them to every
file instead: `node render.mjs lessons/ --intro intro.txt --outro outro.txt --watermark "My channel"`.

## Timing

```
together:                 # these run at the same time
  move a to 3, 0
  color a red

together over 3s:         # ... and take 3 seconds
  ...

at 20s: hide everything   # start exactly 20 seconds into the video
at 25s:
  say "Thanks for watching!"
```

Indent the lines under `together:` or `at ...:` with spaces.

## Narration

```
say "The tangent line touches the curve at one point."

together:
  say "Now watch the point move."
  move p to x = 4         # moves while the sentence is spoken
```

`say` speaks the sentence (in the browser) and shows it as a caption. The script waits
until the sentence ends.

**Your own voice in the video.** Browser speech can't be recorded, so open **Voice** in the
playground: it lists every line of the script; press **record**, read the line, press **stop**.
The timing then follows your recording, and **export video** puts it in the sound track.
**Save to folder** (choose `public/voice/`) shares the clips with every page and the batch
export. A recording belongs to its words, so a line used in many videos is recorded once. Inside `together`, the other actions are stretched to last as
long as the sentence.

To start actions on particular words, put the words in [brackets], end the line with
`:` and indent one action per bracketed part:

```
say "The derivative of [x squared] is [two x].":
  highlight sq
  formula "2x" at 2, 0
```

## Graphs

| Write | What you get |
|---|---|
| `axes x from -1 to 5, y from 0 to 10` | axes with numbers (`x -1..5` also works; add `plain` for no numbers) |
| `grid` | a background grid in screen positions |
| `plot f(x) = x^2 - 2x` | the graph of f, named `f`. Also `plot y = sin(x)` |
| `plot g(x) = 1/x from 0.2 to 5 red` | only part of the x range |
| `label f` | the formula of f, beside the end of the graph |
| `label f "f"` | your own label |
| `dot on f at x = 1 as p` | a dot that sits on the graph |
| `move p to x = 4` | slide it along the graph |
| `tangent to f at p` | the tangent line, which moves with p |
| `tangent to f at x = 2` | a tangent at one place |
| `label p "P"` | a label that moves with p |
| `area under f from 1 to 3` | shaded area |
| `area between f and g from 0 to 2` | the area between two graphs |
| `rectangles under f from 0 to 4 width 0.5 as r` | Riemann rectangles |
| `change r width 0.1` | thinner rectangles |
| `change f to f(x) = x^3` | the graph morphs into the new one (its label too) |
| `vertical line to f at x = 2` | a dashed line from the x axis up to f (`solid` for a full line) |
| `vertical line to p`, `horizontal line to p` | lines to a dot on a graph; they move with it |

If there are no axes yet, `plot` draws some first.

**Formulas** in `plot` use `x`, numbers, `+ - * / ^`, brackets, `pi`, `e`, and
`sin cos tan asin acos atan sqrt abs exp ln log floor ceil`. Writing `2x` and
`3sin(x)` works, and `|x|` means `abs(x)`.

## Early maths

| Write | What you get |
|---|---|
| `number line from 0 to 10` | a number line; after it, positions are on the line: `dot at 3, 0`, `move d to 5, 0` (`gap 2` for ticks every 2, `length 12`) |
| `fraction 3/4 as f` | a pie with 3 of 4 parts filled; `fraction 3/4 bar` for a bar |
| `change f to 1/2` | the fraction changes |
| `bar chart apples 3, pears 5, plums 2 as c` | a bar chart (`height 4`, `width 8`) |
| `change c to apples 6, pears 4, plums 7` | the bars grow and shrink to the new numbers |

## Formulas and text

| Write | What you get |
|---|---|
| `title "Pythagoras"` | a heading at the top |
| `text "Hello" at top-left size 32` | plain text |
| `formula "a^2 + b^2 = c^2" as eq` | a LaTeX formula (also `math "..."`) |
| `change eq to "c = 5"` | change the formula: symbols in both (an `=`, an `x`) slide to their new place, the rest fade |
| `brace eq below "sum"` | a curly brace under something, with a label |

Formulas use [LaTeX](https://en.wikibooks.org/wiki/LaTeX/Mathematics):
`x^2` (power), `x_1` (index), `\frac{a}{b}`, `\sqrt{x}`, `\pi`, `\int_0^1`, `\vec v`,
`\text{words}`.

## Shapes

| Write | What you get |
|---|---|
| `circle at 1, 2 radius 1.5 blue filled` | a circle |
| `square size 2`, `rectangle width 4 height 2` | squares and rectangles |
| `triangle`, `star`, `heart` | (with `size`) |
| `dot at 2, 3 yellow` | a dot |
| `polygon 0,0 4,0 4,3 filled` | corners in order |
| `line from 0,0 to 3,4`, `line ... dashed` | a line |
| `arrow from 0,0 to 3,4` | an arrow |
| `vector 3, 1` | an arrow from 0, 0 |
| `change c to star size 3 gold` | morph a shape into another one |
| `group a, b and c as g` | treat several things as one |
| `arrange a, b and c in a row gap 0.5` | line them up (`in a column`; `arrange g` for a group) |

New things are drawn on. Add `fading`, `growing` or `spinning` to bring them in another
way: `star spinning`.

## Code

```
code python at 0, 0.5 as f:
  def double(x):
      return x * 2      # comments are kept
```

Languages: `python`, `java`, `kotlin`, `javascript`, `clojure`. The indented lines are
shown as they are.

## From the Manim tutorials

The playground's examples menu has the two Manim Community tutorials, step by step, in both
styles: **Tutorial: Quickstart** and **Tutorial: Building blocks** (Clojure), and the same with
**(script)**. They use a few more words:

| Write | What it does |
|---|---|
| `replace a with square as b` | `a` becomes a square, which is `b` from then on (Manim's ReplacementTransform) |
| `color s pink filled` | change only the fill (keeps a solid fill solid); `opaque` makes a new shape's fill solid |
| `circle green stroke 20` | a thick outline |
| `square yellow z 1` | drawing order: a higher `z` is in front |
| `align t left with c` | line up t's left edge with c's (`right`, `top`, `bottom`) |
| `circle instantly`, `hide c instantly`, `rotate s 45 instantly` | no animation: it just happens (Manim's `self.add`) |
| `counter from 0 to 100 over 4s` | a number that counts (`whole` for whole numbers) |
| `background white` | the background colour |
| `path -1,-1 1,-1 1,1` | an open path through the points |

## Doing things to what you made

| Write | What it does |
|---|---|
| `move c to 2, 1` / `move c by 1, 0` / `move c to top` / `move c below eq` | move |
| `scale c 2`, `rotate c 90` (degrees), `color c red` | change |
| `highlight c`, `box c`, `flash c`, `wiggle c`, `focus c`, `wave c`, `sweep f` | draw attention |
| `move d along ring`, `move d along f` | follow a shape or graph |
| `trace d` | draw the path d leaves from now on (`hide d-path` removes it) |
| `hide c`, `hide a and b`, `hide everything` (or `clear`) | fade out |
| `show c` | bring it back |
| `wait 2` | pause for 2 seconds |

Movement eases in and out. Add `linear` for a steady speed, or `ease` and one of
`smooth smoother ease-in ease-out rush-into rush-from there-and-back wiggle`.

## Data structures (ds plugin)

| Write | What it does |
|---|---|
| `array 5 2 8 1 4 as a` | boxes with values and their positions under them (`at 0, 1`, `size 1`) |
| `highlight a 0 and 1 green`, `unhighlight a 0 and 1` | colour boxes |
| `swap a 0 and 3`, `set a 2 to 7` | change the array |
| `sort a` | bubble sort, step by step |
| `pointer j on a at 0`, `move j to 3` | an arrow over a box |
| `stack 3 7 as s`, `push 9 onto s`, `pop s` | a stack |
| `graph A-B 4, A-C 2, B-D as g` | a graph; a number after an edge is its weight, `A->B` points one way |
| `highlight g A`, `highlight g A-B` | a node or an edge |
| `connect g C-D 3`, `weight g A-B 9` | add an edge, change a weight |
| `walk g A C D` | light up a path |
| `heap 5 3 8 1 then pop, push 2 as h` | a min-heap, with each push and pop animated |

A tree is written with indentation:

```
tree as t:
  root
    left
      a
      b
    right
walk t root left b
```

## Chinese characters (hanzi plugin)

| Write | What it does |
|---|---|
| `write 目 at 3, 0 as mu` | write it stroke by stroke (`stroke 0.4s` sets the speed, `size 3`) |
| `character 目 at 3, 0` | the whole character at once |
| `picture eye as pic` | a drawing: `eye mouth sun mountain person tree moon`, or a character with a lesson drawing, such as `picture 马` |
| `change pic to 目 yellow` | the picture morphs into the character |
| `highlight mu stroke 2` | colour one stroke |
| `lesson 日` | a whole ready-made lesson (106 of them) |
| `pinyin "shān" below shan` | pinyin in tone colours (1 red, 2 orange, 3 green, 4 blue, neutral grey) with each tone's pitch drawn above; `plain` leaves the drawing out |
| `count strokes of shan` | stroke numbers appear, one by one, at the start of each stroke |
| `compare 日 and 目` | both written side by side, with pinyin and meaning |
| `radical 好` | write it, colour the radical's strokes, show its parts (好 = 女 + 子) |
| `write along 人` | a faint guide, then each stroke numbered and drawn slowly with a pause, to copy |
| `quiz 木` | the character, "What does it mean?", a 3-2-1 countdown, then the answer (`quiz 目 "mù" "eye"` for a character without lesson data) |

## Clojure blocks

When the script language can't say something, write those lines in Clojure:

````
title "A sphere"

```clojure
(set-camera {:phi (deg 70) :theta (deg -45) :projection :persp})
(play {:run-time 2} (create :s (sphere {:radius 2 :color :blue})))
(play {:run-time 3} (orbit-camera (deg 90)))
```

hide title
````

The block runs at its place in the script. Its `(play ...)` and `(wait ...)` steps
become part of the animation. In a block:

- The whole clanim library is available. In the playground, plugins are too (`ds/array`).
- Things the script made are reached by name as keywords, so `:title` is the script's
  title. `(obj "axes")` gives the thing itself, for example `(c2p (obj "axes") [1 2])`.
- A `def` in one block can be used in later blocks.
- Things made in Clojure are not known to script lines. Change them in Clojure.

[learn-clojure.md](learn-clojure.md) teaches the Clojure you need.

## Errors

A mistake stops the script and says where it is:

```
line 4: I don't know 'cirlce'. Did you mean 'circle'?
line 7: there is nothing called 'q' (made so far: c, f)
line 9: 'p' sits on a graph; move it with: move p to x = 3
```

## Scripts in a project

If you use clanim from code, put a script in a file and register it as a scene:

```clojure
(ns my.lessons
  (:require [clanim.core :refer [defscript]]))

(defscript derivative "lessons/derivative.txt")   ; a file on the classpath
```

`defscript` compiles the Clojure blocks along with your code; require the plugins
the script uses (`[clanim.plugin.ds]`) in that namespace. `(clanim.core/script text)`
turns text into a scene at runtime (Clojure blocks then need the playground).
The examples are in `src/demo/scripts/`.

## Adding commands (for plugin authors)

`clanim.script/register-command!` adds a verb and `register-noun!` adds a thing that can
be made and changed into. Objects may carry `:verbs`, so `swap a 0 and 1` reaches the
array `a`. See the end of `plugins/ds/src/clanim/plugin/ds.cljs`.
