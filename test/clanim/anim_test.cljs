(ns clanim.anim-test
  (:require [cljs.test :refer [deftest is testing]]
            [clanim.geom :as g]
            [clanim.rate :as rate]
            [clanim.shapes :as s]
            [clanim.solids :as solids]
            [clanim.code :as code]
            [clanim.anim :as a]
            [clanim.core :as m :refer [defscene]]
            [clanim.player :as player]
            [clanim.sandbox]))

(defscene macro-scene
  "API names are in scope without a prefix."
  (play (create :c (circle {:color :blue})))
  (play {:run-time 2} (transform :c (square)) (rotate :c (/ tau 4))))

(defn close? [x y] (< (js/Math.abs (- x y)) 1e-6))

(defn mob-at [sc t id] (get-in (a/state-at sc t) [:mobs id]))

(deftest rates
  (is (= 0 (rate/smooth 0)))
  (is (= 1 (rate/smooth 1)))
  (is (close? 0.5 (rate/smooth 0.5)))
  (is (close? 1 (rate/there-and-back 0.5)))
  (is (= rate/linear (rate/->fn :linear))))

(deftest resample
  (testing "every curve has the same point count, in 3D"
    (is (= s/n-points (count (:points (s/circle)))
           (count (:points (s/square)))
           (count (:points (s/line [0 0] [1 0 2])))))
    (is (every? #(= 3 (count %)) (:points (s/circle)))))
  (testing "open path keeps both ends"
    (let [pts (:points (s/line [0 0] [4 0]))]
      (is (= [0 0 0] (first pts)))
      (is (close? 4 (first (peek pts))))))
  (testing "square points lie on its outline"
    (is (every? (fn [[x y]] (close? 1 (max (js/Math.abs x) (js/Math.abs y))))
                (:points (s/square))))))

(def sc
  (a/scene
   (a/play (a/create :c (s/circle)))
   (a/wait 1)
   (a/play {:run-time 2} (a/shift :c [4 0]) (a/fade-in :d (s/dot)))
   (a/play (a/fade-out :c))))

(deftest timing
  (is (= 5 (:duration sc)))
  (is (= 0 (:draw (mob-at sc 0 :c))) "at t=0 :c exists but nothing is drawn"))

(deftest state-at
  (testing "create draws progressively"
    (is (close? 0.5 (:draw (mob-at sc 0.5 :c))))
    (is (= 1 (:draw (mob-at sc 1.5 :c)))))
  (testing "shift is halfway (smooth) at the middle of its step"
    (is (close? 2 (first (:pos (mob-at sc 3 :c))))))
  (testing "parallel fade-in"
    (is (close? 0.5 (:opacity (mob-at sc 3 :d)))))
  (testing "fade-out removes the mobject at the end"
    (is (some? (mob-at sc 4.5 :c)))
    (is (nil? (mob-at sc 5 :c)))
    (is (some? (mob-at sc 5 :d))))
  (testing "time is clamped"
    (is (= (a/state-at sc 5) (a/state-at sc 99)))))

(deftest transform
  (let [sc  (a/scene (a/add :c (s/circle {:color :red}))
                     (a/play (a/transform :c (s/square {:side 2 :color :blue :at [1 1]}))))
        end (mob-at sc 1 :c)]
    (is (= [1 1 0] (:pos end)))
    (is (= (:stroke-color (s/square {:color :blue})) (:stroke-color end)))
    (is (every? (fn [[x y]] (close? 1 (max (js/Math.abs x) (js/Math.abs y)))) (:points end))
        "ends exactly on the square outline")))

(deftest surfaces
  (let [sp (solids/sphere {:radius 2})
        to (solids/torus)
        sc (a/scene (a/add :b sp) (a/play (a/transform :b to)))]
    (is (= (count (:verts sp)) (count (:verts to)) (count (:verts (solids/cube))))
        "built-in solids share one grid, so they morph")
    (is (every? #(close? 2 (g/dist [0 0 0] %)) (:verts sp)) "sphere verts on the sphere")
    (is (= :surface (:kind (mob-at sc 0.5 :b))))
    (is (= (:verts to) (:verts (mob-at sc 1 :b))))))

(deftest crossfade
  (let [sc (a/scene (a/add :x (s/text "a")) (a/play (a/transform :x (s/circle))))]
    (is (close? (- 1 (* 2 (rate/smooth 0.25))) (:opacity (mob-at sc 0.25 :x))) "different kinds cross-fade")
    (is (= :curve (:kind (mob-at sc 1 :x))))))

(deftest groups
  (let [grp (s/group [(s/circle) (s/square)] {:color :green})
        sc  (a/scene (a/add :g grp)
                     (a/play (a/shift :g [0 2]) (a/set-color :g :red)))]
    (is (= (:stroke-color (s/circle {:color :green})) (get-in grp [:children 0 :stroke-color])))
    (is (= [0 2 0] (:pos (mob-at sc 1 :g))))
    (is (every? #(= (:stroke-color (s/circle {:color :red})) (:stroke-color %))
                (:children (mob-at sc 1 :g))))))

(deftest camera
  (let [sc (a/scene (a/play (a/move-camera {:phi 1 :projection :persp}))
                    (a/play (a/orbit-camera 2)))]
    (is (= (assoc a/default-camera :projection :persp) (:camera (a/state-at sc 0)))
        "angles start at the 2D view; the projection switches at the step start")
    (is (close? 1 (get-in (a/state-at sc 1) [:camera :phi])))
    (is (= :persp (get-in (a/state-at sc 0.5) [:camera :projection])))
    (is (close? (+ (:theta a/default-camera) 1) (get-in (a/state-at sc 1.5) [:camera :theta]))
        "orbit is linear")))

(deftest library
  (is (= :curve (:kind (m/circle))) "facade re-exports constructors")
  (is (= 3 (:duration (m/scene (m/play (m/create :c (m/circle))) (m/wait 2))))))

(deftest defscene-macro
  (is (= 3 (:duration macro-scene)))
  (is (= "API names are in scope without a prefix." (:doc (meta #'macro-scene))))
  (is (some #(= "macro-scene" (first %)) @player/registry) "registered by name")
  (is (close? (/ m/tau 4) (get-in (m/state-at macro-scene 3) [:mobs :c :rot 2]))))

(deftest highlighter
  (let [lines (code/highlight "(defn f [x] ; hi\n  \"s\" :k 42)" :clojure)
        color-of (fn [tok] (some (fn [[s c]] (when (= s tok) c)) (apply concat lines)))]
    (is (= 2 (count lines)))
    (is (= (:keyword code/theme) (color-of "defn")))
    (is (= (:comment code/theme) (color-of "; hi")))
    (is (= (:string code/theme) (color-of "\"s\"")))
    (is (= (:symbol code/theme) (color-of ":k")))
    (is (= (:number code/theme) (color-of "42")))
    (is (= "(defn f [x] ; hi" (apply str (map first (first lines)))) "runs rebuild the line"))
  (is (= (:keyword code/theme)
         (some (fn [[s c]] (when (= s "def") c)) (first (code/highlight "def f(x): # c" :python))))))

(deftest updaters-and-trackers
  (let [sc (a/scene (a/add :x (a/tracker 0))
                    (a/always :d (fn [s t] (s/dot {:at [(a/value s :x) t]})))
                    (a/play (a/set-value :x 4))
                    (a/stop-always :d)
                    (a/wait 1))]
    (is (close? 2 (first (:pos (mob-at sc 0.5 :d)))) "follows the tracker (smooth, halfway)")
    (is (close? 0.5 (second (:pos (mob-at sc 0.5 :d)))) "gets the scene time")
    (is (= [4 1 0] (:pos (mob-at sc 2 :d))) "frozen at the time it was stopped")))

(deftest paths-and-pivots
  (let [c  (s/circle {:radius 2})
        sc (a/scene (a/add :c c) (a/add :p (s/dot {:at [3 0]}))
                    (a/play {:rate :linear} (a/move-along-path :p :c)))]
    (is (every? #(< (js/Math.abs (- 2 (g/dist [0 0 0] (a/point-at c %)))) 1e-3) [0 0.3 0.77]) "on the circle (chords between 128 samples)")
    (is (close? -2 (first (:pos (mob-at sc 0.5 :p)))) "half way round the circle"))
  (let [sc (a/scene (a/add :p (s/dot {:at [3 0]}))
                    (a/play {:rate :linear} (a/rotate :p (/ g/pi 2) {:about [2 0]})))
        [x y] (:pos (mob-at sc 1 :p))]
    (is (and (close? 2 x) (close? 1 y)) "quarter turn about [2 0]")))

(deftest axes-coords
  (let [ax (s/axes {:x [-10 10] :y [-1 1] :x-length 10 :y-length 4})]
    (is (= [5 2 0] (s/c2p ax [10 1])))
    (is (close? 2.5 (first (s/c2p ax [5 0]))))))

(deftest sandbox
  (let [run @(resolve 'clanim.sandbox/run)]
    (let [{:keys [scene]} (run "(def r 1.5)\n(scene (play (create :c (circle {:radius r}))) (wait 2))")]
      (is (= 3 (:duration scene)) "last form is a scene; defs before it work"))
    (is (= 2.0 (:value (run "(js/Math.sqrt 4)"))) "js interop")
    (let [{:keys [error line]} (run "(scene\n  (play (crate :c (circle))))")]
      (is (re-find #"crate" error) "unknown names are reported")
      (is (= 2 line)))))

(deftest nested-steps
  (let [sc (a/scene [(a/add :a (s/dot))
                     (for [i (range 3)] [(a/add (keyword (str "d" i)) (s/dot)) nil])
                     (a/wait 1)])]
    (is (= #{:a :d0 :d1 :d2} (set (keys (:mobs (a/state-at sc 1))))) "steps nested 3 levels deep")))

(deftest morph-different-detail
  (let [sc (a/scene (a/add :g (s/graph #(* % %) -1 1))
                    (a/play (a/transform :g (s/circle))))]
    (is (= s/path-points (count (:points (mob-at sc 0.5 :g)))) "target resampled to the source count")
    (is (= s/n-points (count (:points (mob-at sc 1 :g)))) "ends as the exact target")))

(deftest sharp-corners
  (let [pts (set (:points (s/square)))]
    (is (= s/n-points (count (:points (s/square)))))
    (is (every? pts [[1 1 0] [-1 1 0] [-1 -1 0] [1 -1 0]]) "square corners are kept exactly"))
  (is (= s/n-points (count (:points (s/star {:n 7}))))))

(deftest matching-transform
  (let [g (fn [& xs] (clanim.shapes/group (for [[k x] xs] (if (= k :sq) (clanim.shapes/square {:side 1 :at [x 0]}) (clanim.shapes/circle {:radius 0.5 :at [x 0]})))))
        a (g [:sq 0] [:ci 2])
        b (g [:ci -3] [:sq 5] [:sq 7])
        mid (clanim.anim/match-lerp a b 0.5)
        end (clanim.anim/match-lerp a b 1)]
    (is (= b end))
    (is (= 3 (count (:children mid))) "both squares of b, the circle; nothing left over")
    (let [circle (first (:children mid))]
      (is (< (js/Math.abs (- -0.5 (first (:pos circle)))) 1e-9) "the circle slides from 2 towards -3"))
    (is (< (js/Math.abs (- 0.5 (:opacity (nth (:children mid) 2)))) 1e-9) "the new square fades in")))
