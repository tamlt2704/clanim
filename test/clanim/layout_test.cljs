(ns clanim.layout-test
  (:require [cljs.test :refer [deftest is testing]]
            [clanim.shapes :as s]
            [clanim.layout :as l]
            [clanim.annotate :as an]))

(defn close? [a b] (< (js/Math.abs (- a b)) 1e-3))
(defn close-v? [u v] (every? true? (map close? u v)))

(deftest boxes
  (is (close-v? [-1 -1 1 1] (flatten (l/bbox (s/square)))))
  (is (close-v? [2 3] (l/center (s/square {:at [2 3]}))))
  (is (close? 4 (l/width (s/square {:scale 2}))))
  (is (close? 6 (l/width (s/group [(s/square {:at [-2 0]}) (s/square {:at [2 0]})])))))

(deftest placing
  (let [a (s/square)                                  ; [-1,1]
        b (l/next-to (s/circle {:radius 0.5}) a :right {:buff 0.5})]
    (is (close-v? [2 0] (l/center b)) "left edge at 1 + 0.5 buff, radius 0.5"))
  (is (close-v? [0 -2] (l/center (l/next-to (s/dot {:radius 0.5}) [0 0] :down {:buff 1.5}))))
  (let [row (l/arrange [(s/square) (s/square) (s/square)] :right {:buff 1})]
    (is (close-v? [-3 0 3] (map (comp first l/center) row)) "spaced and centred"))
  (is (close? 2.5 (second (l/center (l/to-edge (s/square) :up)))) "top at 4 - 0.5 buff, minus half height")
  (is (close? -1 (first (first (l/bbox (l/align-to (s/circle {:radius 0.3 :at [2 0]}) (s/square) :left)))))))

(deftest annotations
  (let [ar (an/arrow [0 0] [2 2])]
    (is (= [2 2] (get-in ar [:arrow :end])))
    (is (close-v? [2 2] (l/edge-point ar :ur)) "tip reaches the end point"))
  (let [b (an/brace (s/square))]
    (is (close? 0 (first (get-in b [:brace :tip]))))
    (is (< (second (get-in b [:brace :tip])) -1) "below the square")
    (is (close-v? [0 -1] (get-in b [:brace :normal]))))
  (is (< (second (l/center (an/brace-label (an/brace (s/square)) "w"))) -1.5) "label beyond the tip")
  (is (close? 2.4 (l/width (an/surrounding-rect (s/square))))))
