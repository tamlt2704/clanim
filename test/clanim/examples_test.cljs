(ns clanim.examples-test
  "Every example scene computes a valid state at every frame (no browser needed)."
  (:require [cljs.test :refer [deftest is]]
            [clanim.anim :as a]
            [clanim.player :as player]
            [demo.scenes]
            [demo.docs]
            [demo.gallery]
            [demo.chess]
            [demo.ds]
            [demo.physics]
            [demo.geo]
            [demo.hanzi]
            [demo.cloud]
            [demo.algo]
            [demo.tutorial]
            [demo.movie]
            [demo.rubik]
            [demo.story]
            [demo.scripts]
            [clanim.sandbox]
            [clanim.script]
            [clanim.playground]))

(deftest all-example-scenes-run
  (is (<= 26 (count @player/registry)))
  (doseq [[name sc] @player/registry
          :when (not= "macro-scene" name)]
    (is (pos? (:duration sc)) name)
    (doseq [t (range 0 (+ (:duration sc) 0.1) 0.1)]
      (let [s (a/state-at sc t)]
        (is (map? (:mobs s)))
        (doseq [[id m] (:mobs s)]
          (when-not (and (keyword? (:kind m)) (vector? (:pos m)) (number? (:opacity m)))
            (is false (str name " t=" t " " id " is malformed"))))))))

(deftest playground-examples-run-in-sci
  (let [examples @(resolve 'clanim.playground/examples)
        clj-run  @(resolve 'clanim.sandbox/run)
        run      (fn [src] (if (clanim.script/script? src) (clanim.script/run src) (clj-run src)))]
    (is (<= 20 (count examples)) "docs + gallery sources were copied in at compile time")
    (is (= #{"Start" "Features" "Manim: Basic Concepts" "Manim: Animations" "Manim: Plotting with Manim"
             "Manim: Special Camera Settings" "Manim: Advanced Projects" "Plugins" "Script: Math" "Script: Features" "Script: Plugins"
             "Tutorial: Quickstart" "Tutorial: Building blocks"
             "Tutorial: Quickstart (script)" "Tutorial: Building blocks (script)"}
           (set (map first examples))) "grouped like the Manim gallery")
    (doseq [[_ name src] examples]
      (let [{:keys [scene error]} (run src)]
        (is (nil? error) (str name ": " error))
        (is (pos? (:duration scene)) name)))))

(deftest rubik-scramble-then-solve
  (let [verts (fn [k] (mapv :verts (:children (demo.rubik/rubik-at k 0 1))))
        n (count demo.rubik/scramble)
        close? (fn [a b] (every? true? (map (fn [p q] (every? #(< (js/Math.abs %) 1e-9) (map - (flatten p) (flatten q)))) a b)))]
    (is (= (count (verts 0)) (+ (* 26 6) 54)) "26 cubies with 6 faces, 54 stickers")
    (is (not (close? (verts 0) (verts n))) "the scramble moves the stickers")
    (is (close? (verts 0) (verts (* 2 n))) "the solution brings every sticker back")))
