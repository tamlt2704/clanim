(ns clanim.tutorial-test
  "The scenes from docs/learn-clojure.md, so the tutorial keeps working."
  (:require [cljs.test :refer [deftest is]]
            [clanim.core :as m :refer [defscene]]
            [clanim.plugin.ds :as ds]))

(defscene tut-hello
  (play (create :c (circle {:radius 1.5 :color :blue :fill-opacity 0.5})))
  (play (transform :c (square {:side 3 :color :green :fill-opacity 0.5})))
  (play (rotate :c (/ tau 4))))

(defscene tut-two
  (play (create :a (circle {:color :blue :at [-2 0]}))
        (create :b (star {:color :gold :at [2 0]})))
  (play {:run-time 2}
        (shift :a [0 1.5])
        (rotate :b tau)))

(defscene tut-math
  (play (write :t (title "Pythagoras")))
  (play (write :eq (tex "a^2 + b^2 = c^2" {:font-size 72}))))

(defscene tut-row
  (for [i (range 5)]
    (play {:run-time 0.4}
          (create (keyword (str "d" i)) (dot {:radius 0.3 :at [(- (* 1.5 i) 3) 0] :color :teal})))))

(defn labelled-circle [id label at]
  [(m/play (m/create id (m/circle {:at at :color :blue :fill-opacity 0.4})))
   (m/play (m/write (keyword (str (name id) "-label"))
                    (m/next-to (m/text label {:font-size 28}) (m/circle {:at at}) :down)))])

(defscene tut-labels
  (labelled-circle :a "first" [-3 0])
  (labelled-circle :b "second" [3 0]))

(defscene tut-ball
  (set-camera {:phi (deg 65) :theta (deg -45) :projection :persp})
  (play (create :s (sphere {:radius 1.5 :texture {:checker [:blue :teal]}})))
  (play {:run-time 3} (orbit-camera (deg 180))))

(defscene tut-swap
  (ds/array :a [5 2 8 1])
  (play (ds/highlight :a 0) (ds/highlight :a 3))
  (play (ds/swap :a 0 3)))

(deftest tutorial-scenes
  (is (= 3 (:duration tut-hello)))
  (is (= 3 (:duration tut-two)))
  (is (= 5 (count (filter #(re-find #"^d\d" (name %)) (keys (:mobs (m/state-at tut-row 99)))))))
  (is (some? (get-in (m/state-at tut-labels 99) [:mobs :b-label])))
  (is (< (second (:pos (get-in (m/state-at tut-labels 99) [:mobs :a-label]))) -1) "label below the circle")
  (is (= [1 0] (vec (map #(js/Math.round %) (take 2 (get-in (m/state-at tut-swap 99) [:mobs :a/e0 :pos]))))) "element 0 moved to slot 3 (x = 1.35)")
  (is (= :persp (get-in (m/state-at tut-ball 1) [:camera :projection]))))
