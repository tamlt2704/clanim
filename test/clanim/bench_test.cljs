(ns clanim.bench-test
  "Prints how long `state-at` (the pure part of a frame) takes per scene."
  (:require [cljs.test :refer [deftest is]]
            [clanim.anim :as a]
            [clanim.player :as player]))

(deftest state-at-timing
  (doseq [name ["shapes" "three-d" "solids" "sine-curve-unit-circle" "moving-dots" "sin-and-cos-function-plot"]]
    (let [sc (some (fn [[n s]] (when (= n name) s)) @player/registry)
          ts (range 0 (:duration sc) (/ 1 60))
          t0 (js/performance.now)]
      (doseq [t ts] (a/state-at sc t))
      (let [ms (/ (- (js/performance.now) t0) (count ts))]
        (println (str "  " name ": " (.toFixed ms 2) " ms/frame (" (count ts) " frames)"))
        (is (number? ms))))))
