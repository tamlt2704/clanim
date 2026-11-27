(ns clanim.hanzi-test
  (:require [cljs.test :refer [deftest is]]
            [clanim.core :as m]
            [clanim.plugin.hanzi :as zh]))

(def mu (zh/data "目"))

(deftest stroke-data
  (is (= 5 (count (:strokes mu))) "目 has five strokes")
  (is (= 5 (count (:children (zh/character mu)))))
  (let [[[x0 y0] [x1 y1]] (m/bbox (zh/character mu {:size 3}))]
    (is (< 2 (- y1 y0) 3.2) "about 3 units tall")))

(deftest stroke-order-writing
  (let [sc (m/scene (zh/write :mu mu {:stroke-time 1}))
        op (fn [t] (mapv :opacity (get-in (m/state-at sc t) [:mobs :mu :children])))]
    (is (= 5 (:duration sc)) "one second per stroke")
    (is (= [0 0 0 0 0] (op 0)))
    (is (= [1 0 0 0 0] (op 1.0)) "first stroke filled after its second")
    (is (some? (get-in (m/state-at sc 1.3) [:mobs :clanim.hanzi/mu-brush-1])) "the brush draws stroke 2")
    (is (= [1 1 1 1 1] (op 5)))))

(deftest pictograms
  (doseq [k [:eye :mouth :sun :mountain :person :tree :moon]]
    (is (= :group (:kind (zh/pictogram k))) (name k))))
