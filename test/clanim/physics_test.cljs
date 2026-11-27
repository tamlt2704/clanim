(ns clanim.physics-test
  (:require [cljs.test :refer [deftest is]]
            [clanim.core :as m]
            [clanim.plugin.physics :as phys]))

(defn pos [sc t id] (vec (take 2 (get-in (m/state-at sc t) [:mobs id :pos]))))

(deftest falling
  (let [sc (m/scene (phys/balls :w {:bodies [{:pos [0 3]}] :floor -3.5}) (phys/run :w 4))]
    (is (= [0 3] (pos sc 0 :w/b0)) "does not move before run")
    (is (< (second (pos sc 0.5 :w/b0)) 2) "falls")
    (is (every? #(>= (second (pos sc % :w/b0)) (- -3.5 1e-6)) (range 0 4 0.05)) "never goes through the floor (centre)")
    (is (= (pos sc 2 :w/b0) (pos sc 2 :w/b0)) "deterministic")))

(deftest collisions
  (let [sc (m/scene (phys/balls :w {:gravity [0 0] :bodies [{:pos [-2 0] :vel [2 0] :restitution 1}
                                                             {:pos [2 0] :vel [-2 0] :restitution 1}]})
                    (phys/run :w 2))
        [x0] (pos sc 2 :w/b0) [x1] (pos sc 2 :w/b1)]
    (is (< x0 -1) "bounced back left")
    (is (> x1 1) "bounced back right")))

(deftest pendulum-energy
  (let [sc (m/scene (phys/pendulum :p {:pivot [0 0] :length 2 :angle 1 :damping 0}) (phys/run :p 10))
        ys (map #(second (pos sc % :p/b0)) (range 0 10 0.01))]
    (is (< (js/Math.abs (- (apply max ys) (* -2 (js/Math.cos 1)))) 0.02) "undamped: swings back to its start height")))

(deftest orbit-stays-bound
  (let [sc (m/scene (phys/orbits :o {:bodies [{:pos [0 0] :mass 20} {:pos [2 0] :vel [0 3.16] :mass 0.001}]})
                    (phys/run :o 8))
        r (fn [t] (let [[x y] (pos sc t :o/b1) [a b] (pos sc t :o/b0)] (js/Math.hypot (- x a) (- y b))))]
    (is (every? #(< 1.5 (r %) 2.5) (range 0 8 0.25)) "near-circular orbit keeps its radius")))
