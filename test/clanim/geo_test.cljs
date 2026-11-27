(ns clanim.geo-test
  (:require [cljs.test :refer [deftest is]]
            [clanim.core :as m]
            [clanim.plugin.geo :as geo]
            [demo.geo :refer [islands]]))

(deftest map-features
  (let [sc   (m/scene (geo/show :m islands {:width 10 :height 6}))
        mobs (:mobs (m/state-at sc 0))]
    (is (= :curve (:kind (mobs :m/Norland))) "polygon")
    (is (= 1 (count (:holes (mobs :m/Midmark)))) "polygon with a hole")
    (is (= :group (:kind (mobs :m/Easthold))) "multipolygon -> group")
    (is (false? (:closed (mobs :m/Ferry))) "line string -> open path")
    (is (every? (fn [[x y]] (and (<= -5.01 x 5.01) (<= -3.01 y 3.01)))
                (mapcat :points (filter :points (vals mobs)))) "fitted into the box")))

(deftest colour-scale
  (is (= (m/rgb :blue) ((geo/scale [0 10] [:blue :red]) -5)))
  (is (= (m/rgb :red) ((geo/scale [0 10] [:blue :red]) 10))))
