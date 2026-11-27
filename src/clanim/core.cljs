(ns clanim.core
  "clanim: Manim-style math animation for ClojureScript, in 2D and 3D, with a REPL.

    (ns my.scenes
      (:require [clanim.core :refer [defscene]]))

    (defscene hello
      (play (create :c (circle {:color :blue :fill-opacity 0.5})))
      (play (transform :c (square)))
      (play (rotate :c (/ tau 4)) (shift :c [2 0])))

  Inside `defscene` the whole API below is available without a prefix.
  Elsewhere use an alias: (m/circle), (m/play ...).

  Scenes register themselves; pick one in the control bar or with (show! \"hello\")."
  (:require-macros [clanim.core :refer [defapi]])
  (:require [clanim.geom :as geom]
            [clanim.color :as color]
            [clanim.rate :as rate]
            [clanim.shapes :as shapes]
            [clanim.solids :as solids]
            [clanim.anim :as anim]
            [clanim.tex :as tex]
            [clanim.layout :as layout]
            [clanim.boolean :as boolean]
            [clanim.zoom :as zoom]
            [clanim.voice :as voice]
            [clanim.fx :as fx]
            [clanim.views :as views]
            [clanim.annotate :as annotate]
            [clanim.script :as script]
            [clanim.brand :as brand]
            [clanim.charts :as charts]
            [clanim.player :as player]))

;; --- math ----------------------------------------------------------------
(defapi pi geom/pi)
(defapi tau geom/tau)
(defapi deg geom/deg "Degrees -> radians: (deg 45).")
(defapi lerp geom/lerp)

;; --- colours & easing ------------------------------------------------------
(defapi palette color/palette)
(defapi rgb color/->rgb "Colour from :blue, \"#58C4DD\" or [r g b].")
(defapi rates rate/by-name)

;; --- 2D shapes -------------------------------------------------------------
(defapi circle shapes/circle)
(defapi square shapes/square)
(defapi rectangle shapes/rectangle)
(defapi triangle shapes/triangle)
(defapi regular-polygon shapes/regular-polygon)
(defapi polygon shapes/polygon)
(defapi ellipse shapes/ellipse)
(defapi star shapes/star)
(defapi heart shapes/heart)
(defapi dot shapes/dot)

;; --- paths -----------------------------------------------------------------
(defapi line shapes/line)
(defapi dashed-line shapes/dashed-line)
(defapi path shapes/path)
(defapi graph shapes/graph)
(defapi parametric-curve shapes/parametric-curve)
(defapi arc shapes/arc)
(defapi axes shapes/axes)
(defapi plot-on shapes/plot-on)
(defapi c2p shapes/c2p)

;; --- text, code, groups ----------------------------------------------------
(defapi text shapes/text)
(defapi code shapes/code)
(defapi tex-text tex/tex-text "Text set by LaTeX, like Manim's Tex.")
(defapi tex tex/tex "LaTeX formula, like Manim's MathTex: (tex \"x^2 + y^2 = r^2\").")
(defapi group shapes/group)

(defn title
  "A heading pinned to the top of the screen (stays put when the camera moves)."
  ([s] (title s {}))
  ([s opts] (text s (merge {:font-size 52 :at [0 (- (/ (second (layout/frame-size)) 2) 0.7)] :fixed true} opts))))

;; --- arrows, braces, planes ------------------------------------------------
(defapi arrow annotate/arrow)
(defapi double-arrow annotate/double-arrow)
(defapi vector-arrow annotate/vector-arrow)
(defapi number-plane annotate/number-plane)
(defapi surrounding-rect annotate/surrounding-rect)
(defapi brace annotate/brace)
(defapi brace-between annotate/brace-between)
(defapi brace-label annotate/brace-label)
(defapi axis-labels annotate/axis-labels)
(defapi vertical-line annotate/vertical-line)
(defapi riemann-rects annotate/riemann-rects)
(defapi area annotate/area)

;; --- boolean operations and zoom ---------------------------------------------
(defapi union boolean/union)
(defapi intersection boolean/intersection)
(defapi difference boolean/difference)
(defapi exclusion boolean/exclusion)
(defapi zoomed-view zoom/zoomed-view)
(defapi camera-view views/camera-view)
(defapi screen-rect views/screen-rect)
(defapi follow views/follow)
(defapi move-view views/move-view)
(defapi pop-out-from zoom/pop-out-from)

;; --- layout (return moved mobjects) -----------------------------------------
(defapi next-to layout/next-to)
(defapi arrange layout/arrange)
(defapi to-edge layout/to-edge)
(defapi to-corner layout/to-corner)
(defapi align-to layout/align-to)
(defapi centered-at layout/centered-at)
(defapi shifted layout/shifted)
(defapi bbox layout/bbox)
(defapi part layout/part)
(defapi edge-point layout/edge-point)
(defapi center layout/center)
(defapi width layout/width)
(defapi height layout/height)

;; --- 3D --------------------------------------------------------------------
(defapi surface solids/surface)
(defapi sphere solids/sphere)
(defapi torus solids/torus)
(defapi cube solids/cube)
(defapi image solids/image)

;; --- animations ------------------------------------------------------------
(defapi create anim/create)
(defapi write anim/write)
(defapi uncreate anim/uncreate)
(defapi fade-in anim/fade-in)
(defapi fade-out anim/fade-out)
(defapi grow-from-center anim/grow-from-center)
(defapi transform anim/transform)
(defapi replacement-transform anim/replacement-transform)
(defapi transform-matching anim/transform-matching "Transform where same-shaped parts (an =, an x^2) move to their new place.")
(defapi shift anim/shift)
(defapi move-to anim/move-to)
(defapi rotate anim/rotate)
(defapi scale anim/scale)
(defapi set-color anim/set-color)
(defapi set-fill anim/set-fill)
(defapi indicate anim/indicate)
(defapi move-camera anim/move-camera)
(defapi orbit-camera anim/orbit-camera)
;; attention (Manim's indication family)
(defapi circumscribe fx/circumscribe)
(defapi flash fx/flash)
(defapi wiggle fx/wiggle)
(defapi focus-on fx/focus-on)
(defapi show-passing-flash fx/show-passing-flash)
(defapi apply-wave fx/apply-wave)
(defapi spin-in fx/spin-in)
(defapi succession fx/succession)
(defapi animation anim/anim "Custom animation from (fn [state alpha] state').")
(defapi with-rate anim/with-rate)
(defapi apply-function anim/apply-function)
(defapi lagged-start anim/lagged-start)
(defapi in-part anim/in-part)
(defapi camera-id anim/camera-id)
(defapi move-along-path anim/move-along-path)
(defapi point-at anim/point-at)
(defapi tracker anim/tracker)
(defapi set-value anim/set-value)
(defapi value anim/value)

;; --- scene steps -----------------------------------------------------------
(defapi scene anim/scene)
(defapi play anim/play)
(defapi wait anim/wait)
(defapi add anim/add)
(defapi remove-mob anim/remove-mob)
(defapi set-camera anim/set-camera)
(defapi set-light anim/set-light)
(defapi move-light anim/move-light)
(defapi set-background anim/set-background)
(defapi set-format anim/set-format)
(defapi use-format! layout/use-format! "Build the next scenes for :landscape, :vertical or :square (edges, titles).")
(defapi frame-size layout/frame-size)
(defapi trace anim/trace)
(defapi always anim/always)
(defapi stop-always anim/stop-always)
(defapi state-at anim/state-at)

;; --- sound and voice -----------------------------------------------------------
(defapi say voice/say)
(defapi voiceover voice/voiceover)
(defapi wait-until-bookmark voice/wait-until-bookmark)
(defapi sound voice/sound)
(defapi add-sound voice/add-sound)

;; --- plain-text scripts ------------------------------------------------------
(def script
  "Turn a clanim script (plain text, see docs/script.md) into a scene:
  (register! \"area\" (script \"axes\\nplot f(x) = x^2\\narea under f from 0 to 2\"))."
  script/compile)

;; --- early maths ----------------------------------------------------------------------
(defapi number-line charts/number-line "A number line (c2p works on it): (number-line {:x [-5 5] :length 10 :step 1}).")
(defapi fraction charts/fraction "n of d parts filled: (fraction 3 4 {:style :pie}) or {:style :bar}.")
(defapi bar-chart charts/bar-chart "Bars for [[label value] ...]; transform to new values.")

;; --- channel branding ------------------------------------------------------------
(defapi brand brand/brand "Intro, outro and watermark around a scene: (brand lesson {:intro i :outro o :watermark \"text\"}).")
(defapi join brand/join "Scenes one after another, the screen cleared between them.")

;; --- plugins -------------------------------------------------------------------
(defonce plugins
  (atom {}))   ; ns symbol -> {name fn}; read by the playground (clanim.sandbox)

(defonce plugin-aliases (atom {}))   ; ns symbol -> short name used in the playground

(defn register-plugin!
  "Called by a plugin namespace so its functions are also available in the
  playground: (register-plugin! 'clanim.plugin.chess {'board board ...}).
  Option {:alias 'phys} picks the short name (default: the last name part)."
  ([ns-sym publics] (register-plugin! ns-sym publics {}))
  ([ns-sym publics {:keys [alias]}]
   (when alias (swap! plugin-aliases assoc ns-sym alias))
   (swap! plugins assoc ns-sym publics)))

;; --- player (REPL) ---------------------------------------------------------
(defapi register! player/register!)
(defapi show! player/show!)
(defapi seek! player/seek!)
(defapi restart! player/restart!)
(defapi toggle! player/toggle!)
(defapi export! player/export!)
(defapi bench! player/bench! "Time each frame of the scene(s): (bench!) or (bench! true) for all.")

;; traced paths are built with `path` (set here to avoid a namespace cycle)
(reset! anim/path-mob shapes/path)
(reset! script/find-scene (fn [n] (some (fn [[k sc]] (when (= k n) sc)) @player/registry)))
