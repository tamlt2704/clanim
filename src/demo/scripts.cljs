(ns demo.scripts
  "Example clanim scripts (plain text in demo/scripts/), registered as scenes."
  (:require [clanim.core :refer [defscript]]
            [clanim.plugin.ds]                   ; script commands: array, stack, graph, tree, ...
            [clanim.plugin.hanzi]))              ; script commands: write, picture, lesson, ...

;; maths
(defscript script-derivative "demo/scripts/derivative.txt")
(defscript script-area "demo/scripts/area.txt")
(defscript script-pythagoras "demo/scripts/pythagoras.txt")
(defscript script-functions "demo/scripts/functions.txt")
(defscript script-quadratic "demo/scripts/quadratic.txt")
(defscript script-vectors "demo/scripts/vectors.txt")
(defscript script-graph-area "demo/scripts/graph-area.txt")
(defscript script-early-maths "demo/scripts/early-maths.txt")
;; features
(defscript script-shapes "demo/scripts/shapes.txt")
(defscript script-groups "demo/scripts/groups.txt")
(defscript script-moving-dot "demo/scripts/moving-dot.txt")
(defscript script-voice "demo/scripts/voice.txt")
(defscript script-code "demo/scripts/code.txt")
(defscript script-sphere "demo/scripts/sphere.txt")
(defscript script-short "demo/scripts/short.txt")
;; channel branding (intro and outro are scenes the third one uses)
(defscript script-channel-intro "demo/scripts/channel-intro.txt")
(defscript script-channel-outro "demo/scripts/channel-outro.txt")
(defscript script-branded "demo/scripts/branded.txt")
(defscript script-movie "demo/scripts/movie.txt")
;; plugins
(defscript script-sorting "demo/scripts/sorting.txt")
(defscript script-graph-walk "demo/scripts/graph-walk.txt")
(defscript script-hanzi-eye "demo/scripts/hanzi-eye.txt")
(defscript script-hanzi-templates "demo/scripts/hanzi-templates.txt")

;; the Manim tutorials (quickstart, building blocks) as scripts; the Clojure versions are in demo.tutorial
(defscript tutorial-01-create-circle "demo/scripts/tutorial/01-create-circle.txt")
(defscript tutorial-02-square-to-circle "demo/scripts/tutorial/02-square-to-circle.txt")
(defscript tutorial-03-square-and-circle "demo/scripts/tutorial/03-square-and-circle.txt")
(defscript tutorial-04-animated-square-to-circle "demo/scripts/tutorial/04-animated-square-to-circle.txt")
(defscript tutorial-05-different-rotations "demo/scripts/tutorial/05-different-rotations.txt")
(defscript tutorial-06-two-transforms "demo/scripts/tutorial/06-two-transforms.txt")
(defscript tutorial-07-transform-cycle "demo/scripts/tutorial/07-transform-cycle.txt")
(defscript tutorial-08-creating-mobjects "demo/scripts/tutorial/08-creating-mobjects.txt")
(defscript tutorial-09-shapes "demo/scripts/tutorial/09-shapes.txt")
(defscript tutorial-10-mobject-placement "demo/scripts/tutorial/10-mobject-placement.txt")
(defscript tutorial-11-mobject-styling "demo/scripts/tutorial/11-mobject-styling.txt")
(defscript tutorial-12-mobject-z-order "demo/scripts/tutorial/12-mobject-z-order.txt")
(defscript tutorial-13-some-animations "demo/scripts/tutorial/13-some-animations.txt")
(defscript tutorial-14-animate-example "demo/scripts/tutorial/14-animate-example.txt")
(defscript tutorial-15-run-time "demo/scripts/tutorial/15-run-time.txt")
(defscript tutorial-16-counting "demo/scripts/tutorial/16-counting.txt")
(defscript tutorial-17-mobject-coordinates "demo/scripts/tutorial/17-mobject-coordinates.txt")
(defscript tutorial-18-example-transform "demo/scripts/tutorial/18-example-transform.txt")
(defscript tutorial-19-example-rotation "demo/scripts/tutorial/19-example-rotation.txt")
