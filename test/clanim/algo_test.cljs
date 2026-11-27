(ns clanim.algo-test
  (:require [cljs.test :refer [deftest is]]
            [clanim.core :as m]
            [clanim.plugin.algo :as algo]))

(deftest code-lines
  (let [sc (m/scene (algo/code-panel :c "a\nb\nc" {:at [0 0]})
                    (m/play (algo/line :c 1)) (m/play (algo/line :c 3)))
        y  (fn [t] (second (get-in (m/state-at sc t) [:mobs :c/bar :pos])))]
    (is (> (y 1) (y 2)) "line 3 is below line 1")
    (is (= 1 (get-in (m/state-at sc 1) [:mobs :c/bar :opacity])) "bar shown")))

(deftest variables
  (let [sc (m/scene (algo/vars :v {:lo 0}) (m/play (algo/set-var :v :lo 4)))]
    (is (= "lo = 0" (get-in (m/state-at sc 0) [:mobs :v/lo :text])))
    (is (= "lo = 4" (get-in (m/state-at sc 1) [:mobs :v/lo :text])))))

(deftest breadth-first
  (let [walls #{[0 1] [1 1]}
        sc (m/scene (algo/grid :g 3 3 {:walls walls}) (algo/bfs :g 3 3 [0 0] [0 2] {:walls walls}))
        fill (fn [rc] (get-in (m/state-at sc 99) [:mobs (algo/cell-id :g rc) :fill-color]))]
    (is (= (m/rgb :yellow) (fill [2 1])) "the path goes around the wall, through the bottom row")
    (is (= (m/rgb :yellow) (fill [0 2])) "and reaches the goal")
    (is (not= (m/rgb :yellow) (fill [0 1])) "walls are not on the path")))
