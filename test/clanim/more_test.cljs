(ns clanim.more-test
  (:require [cljs.test :refer [deftest is testing]]
            [clanim.core :as m]
            [clanim.anim :as a]
            [clanim.svg :as svg]
            [clanim.layout :as l]))

(defn close? [x y tol] (< (js/Math.abs (- x y)) tol))
(defn area-of [grp] (reduce + (map #(js/Math.abs (svg/signed-area (:points %))) (:children grp))))

(deftest boolean-ops
  (let [a (m/square {:side 2 :at [-0.5 0]}) b (m/square {:side 2 :at [0.5 0]})]   ; overlap 1 x 2
    (is (close? 2 (area-of (m/intersection a b)) 0.01))
    (is (close? 6 (area-of (m/union a b)) 0.01))
    (is (close? 2 (area-of (m/difference a b)) 0.01))
    (is (= 2 (count (:children (m/exclusion a b)))) "xor of two overlapping squares: 2 pieces")
    (is (close? 0 (first (:pos (m/intersection a b))) 1e-6) "centred on its middle")))

(deftest lagged-and-parts
  (let [g  (m/group [(m/dot) (m/dot) (m/dot)])
        sc (m/scene (m/add :g g)
                    (m/play {:rate :linear}
                            (m/lagged-start (for [i (range 3)] (m/in-part :g i #(m/fade-out %)))
                                            {:lag-ratio 1})))
        ops (fn [t] (mapv :opacity (get-in (m/state-at sc t) [:mobs :g :children])))]
    (is (= [1 1 1] (ops 0)))
    (is (= 0 (first (ops 0.34))) "first part done after 1/3 (lag-ratio 1 = one after another)")
    (is (= 1 (last (ops 0.34))) "last part not started yet")
    (is (= [0 0 0] (ops 1)) "faded parts stay in the group (indices stable)")))

(deftest bending
  (let [sc (m/scene (m/add :l (m/line [0 0] [1 0]))
                    (m/play (m/apply-function :l (fn [[x y]] [x (+ y 1)]))))]
    (is (every? #(close? 1 (second %) 1e-9) (get-in (m/state-at sc 1) [:mobs :l :points])))))

(deftest traced
  (let [sc (m/scene (m/add :d (m/dot))
                    (m/trace :path :d)
                    (m/play {:rate :linear} (m/shift :d [2 0])))
        pts (get-in (m/state-at sc 1) [:mobs :path :points])]
    (is (close? 0 (ffirst pts) 1e-6) "starts where the dot started")
    (is (close? 2 (first (peek pts)) 1e-6) "ends at the dot")
    (is (= pts (get-in (m/state-at sc 1) [:mobs :path :points])) "same result when sampled again (cached)")))

(deftest camera-updater
  (let [sc (m/scene (m/add :d (m/dot))
                    (m/always m/camera-id (fn [s _] (assoc (:camera s) :center (get-in s [:mobs :d :pos]))))
                    (m/play (m/shift :d [3 1]))
                    (m/stop-always m/camera-id)
                    (m/play (m/move-camera {:center [0 0]})))]
    (is (= [3 1 0] (get-in (m/state-at sc 1) [:mobs :d :pos])))
    (is (= [3 1 0] (get-in (m/state-at sc 1) [:camera :center])) "camera follows the dot")
    (is (= [0 0 0] (get-in (m/state-at sc 2) [:camera :center])) "then moves back once stopped")))

(deftest text-mode
  (is (< 10 (count (:children (m/tex-text "This is some \\LaTeX")))) "text plus the LaTeX logo")
  (let [two (m/tex-text "one line \\\\ two lines")]
    (is (< 1.2 (l/height two)) "two lines are taller than one")))

(deftest zoom-lerp
  (let [z  (m/zoomed-view {:frame [0 0 2 1] :display [4 2 6 1]})
        sc (m/scene (m/add :z (m/pop-out-from z)) (m/play {:rate :linear} (m/transform :z z)))]
    (is (= [2 1 4 1] (get-in (m/state-at sc 0.5) [:mobs :z :display])))))

(deftest attention
  (let [sc (m/scene (m/add :sq (m/square)) (m/play (m/circumscribe :sq)) (m/play (m/wiggle :sq))
                    (m/play (m/flash :sq)) (m/play (m/succession (m/fade-out :sq) (m/spin-in :s (m/star)))))
        tmp (fn [t] (filter #(= "clanim.fx" (namespace %)) (keys (get-in (m/state-at sc t) [:mobs]))))]
    (is (= 1 (count (tmp 0.5))) "circumscribe box while it runs")
    (is (empty? (tmp 1.0)) "and gone after")
    (is (= 0 (get-in (m/state-at sc 2) [:mobs :sq :rot 2])) "wiggle ends where it started")
    (is (some? (get-in (m/state-at sc 2.5) [:mobs :clanim.fx/flash-sq])))
    (is (some? (get-in (m/state-at sc 3.4) [:mobs :sq])) "succession: fade-out runs first")
    (is (nil? (get-in (m/state-at sc 3.6) [:mobs :sq])))
    (is (< (get-in (m/state-at sc 3.75) [:mobs :s :scale]) 1) "then the star spins in")))

(deftest camera-views
  (let [sc (m/scene (m/add :ball (m/dot))
                    (m/camera-view :v {:display (m/screen-rect :top-right) :camera {:zoom 3} :label "x"})
                    (m/follow :v :ball)
                    (m/play (m/shift :ball [2 1]))
                    (m/play (m/move-view :v {:display (m/screen-rect :right) :camera {:theta 1}})))
        v (fn [t] (get-in (m/state-at sc t) [:mobs :v]))]
    (is (= 3 (get-in (v 0) [:camera :zoom])))
    (is (= [2 1 0] (get-in (v 1) [:camera :center])) "camera follows the ball")
    (is (= (m/screen-rect :right) (:display (v 2))) "moved into the right half")
    (is (= 1 (get-in (v 2) [:camera :theta])))
    (is (some? (get-in (m/state-at sc 1) [:mobs :v/border])) "border drawn")))
