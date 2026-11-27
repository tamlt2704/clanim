(ns demo.rubik
  "A Rubik's cube film: a sphere morphs into a cube, the cube splits into 27 lit cubies,
  gets scrambled, and is solved again move by move.
  Export it: node docs/export-scenes.mjs rubik-cube out/movie (with the dev server running)."
  (:require [clanim.core :as m :refer [defscene]]))

;; --- rotations ----------------------------------------------------------------------------
;; A cubie is one rotation matrix M (row-major, 9 numbers). Every turn is about the origin,
;; so a point p of the solved cube is at M·p now.
(def ^:private identity-m [1 0 0 0 1 0 0 0 1])

(defn- mat* [a b]
  (vec (for [i (range 3) j (range 3)]
         (reduce + (for [k (range 3)] (* (a (+ (* 3 i) k)) (b (+ (* 3 k) j))))))))

(defn- apply-m [mt [x y z]]
  [(+ (* (mt 0) x) (* (mt 1) y) (* (mt 2) z))
   (+ (* (mt 3) x) (* (mt 4) y) (* (mt 5) z))
   (+ (* (mt 6) x) (* (mt 7) y) (* (mt 8) z))])

(defn- rot-m
  "Rotation by angle about axis 0 (x), 1 (y) or 2 (z). Quarter turns come out as exact integers."
  [axis angle]
  (let [quarter? (zero? (mod (js/Math.round (* 1e6 (/ angle (/ js/Math.PI 2)))) 1e6))
        c (cond-> (js/Math.cos angle) quarter? js/Math.round)
        s (cond-> (js/Math.sin angle) quarter? js/Math.round)]
    (case axis
      0 [1 0 0 0 c (- s) 0 s c]
      1 [c 0 s 0 1 0 (- s) 0 c]
      2 [c (- s) 0 s c 0 0 0 1])))

;; --- moves ----------------------------------------------------------------------------------
(def ^:private faces
  "Face letter -> [axis layer quarter-turns]: clockwise as seen looking at that face.
  x is right (R), y is back (B), z is up (U)."
  {"R" [0 1 -1] "L" [0 -1 1] "B" [1 1 -1] "F" [1 -1 1] "U" [2 1 -1] "D" [2 -1 1]})

(defn- parse-move [mv]
  (let [[axis layer q] (faces (subs mv 0 1))]
    {:name mv :axis axis :layer layer
     :angle (* q (/ js/Math.PI 2) (cond (re-find #"'" mv) -1 (re-find #"2" mv) 2 :else 1))}))

(defn- inverse [mv]
  (cond (re-find #"2" mv) mv (re-find #"'" mv) (subs mv 0 1) :else (str mv "'")))

(def scramble ["R" "U" "F'" "L" "D2" "B" "R'" "U'" "F" "L'" "D" "B'"])
(def solution (mapv inverse (reverse scramble)))
(def ^:private moves (mapv parse-move (into scramble solution)))

(defn- cubie-center [mt home] (apply-m mt home))

(defn- turn-cubies [cubies {:keys [axis layer angle]} fraction]
  (let [r (rot-m axis (* angle fraction))]
    (mapv (fn [{:keys [m home] :as c}]
            (if (= layer (js/Math.round ((cubie-center m home) axis)))
              (assoc c :m (mat* r m))
              c))
          cubies)))

(def ^:private homes (vec (for [x [-1 0 1] y [-1 0 1] z [-1 0 1] :when (not= [x y z] [0 0 0])] [x y z])))

(def ^:private states
  "The cubies after 0, 1, 2 ... moves."
  (vec (reductions (fn [cs mv] (turn-cubies cs mv 1))
                   (mapv (fn [h] {:home h :m identity-m}) homes)
                   moves)))

;; --- drawing -------------------------------------------------------------------------------
(def ^:private sticker-colors
  {[1 0 0] :red [-1 0 0] :orange [0 -1 0] :green [0 1 0] :blue [0 0 1] :white [0 0 -1] :yellow})

(defn- square-corners
  "Four corners of a square of half-size h, centred at c, facing along unit axis n."
  [c n h]
  (let [axis (first (keep-indexed #(when-not (zero? %2) %1) n))
        [a b] (remove #{axis} [0 1 2])
        at (fn [da db] (-> c (update a + (* da h)) (update b + (* db h))))]
    [(at -1 -1) (at 1 -1) (at -1 1) (at 1 1)]))

(def cubie-faces
  "For every cubie: its six black faces, and a coloured sticker on each outside face.
  {:i cubie :sticker? bool :color c :corners [4 points]}, in cubie units (cubies 1 apart)."
  (vec (for [[i h] (map-indexed vector homes)
             n [[1 0 0] [-1 0 0] [0 1 0] [0 -1 0] [0 0 1] [0 0 -1]]
             :let [outside? (= 1 (reduce + (map * h n)))]
             [off half color sticker?] (cond-> [[0.48 0.48 "#15171c" false]]
                                         outside? (conj [0.49 0.41 (sticker-colors n) true]))]
         {:i i :color color :sticker? sticker? :normal n
          :corners (square-corners (mapv + h (mapv #(* off %) n)) n half)})))

(def face-templates
  "One flat surface per face, made once; each frame only the corners move."
  (mapv (fn [{:keys [color corners]}]
          (m/surface (fn [u v] (corners (+ (* 2 v) u))) {:res [1 1] :color color :flat true}))
        cubie-faces))

(defn- smooth [a] (* a a (- 3 (* 2 a))))

(defn rubik-corners
  "World corners of every face (in cubie-faces order) after `k` moves (k may be fractional:
  the next move is part-way). Options:
    :spread 0   pull the cubies apart       :size 1    units per cubie
    :at [x y z] put the cube's bottom there (default: its centre at the origin)
    :squash 1   squash (< 1) or stretch (> 1) it upwards, keeping its volume
    :yaw 0      turn it about the vertical"
  [k {:keys [spread size at squash yaw] :or {spread 0 size 1 squash 1 yaw 0}}]
  (let [n (count moves)
        k (max 0 (min n k))
        i (js/Math.floor k)
        cubies (if (< i n) (turn-cubies (states i) (moves i) (smooth (- k i))) (states n))
        half (* 1.5 size)
        sx (/ 1 (js/Math.sqrt squash))
        c (js/Math.cos yaw) s (js/Math.sin yaw)
        pose (if at
               (let [[ax ay az] at]
                 (fn [[x y z]]
                   (let [x (* sx x) y (* sx y)]
                     [(+ ax (- (* c x) (* s y))) (+ ay (* s x) (* c y)) (+ az (* squash (+ z half)))])))
               identity)]
    (mapv (fn [{:keys [i corners]}]
            (let [{:keys [m home]} (cubies i)
                  push (mapv #(* spread %) (apply-m m home))]
              (mapv #(pose (mapv (fn [v d] (* size (+ v d))) (apply-m m %) push)) corners)))
          cubie-faces)))

(defn faces-group
  "A group of the cube's faces with these corners (one list of 4 per face)."
  [corner-lists]
  (m/group (mapv #(assoc %1 :verts %2) face-templates corner-lists)))

(defn rubik-at
  "The cube after `k` moves, as a group of lit faces. (rubik-at k spread size), or
  (rubik-at k opts) with the options of rubik-corners."
  ([k spread size] (rubik-at k {:spread spread :size size}))
  ([k opts] (faces-group (rubik-corners k opts))))

(defn- move-label [k]
  (let [n (count scramble) i (min (dec (count moves)) (js/Math.floor k))]
    (if (< i n)
      (str "scramble " (inc i) "/" n ":  " (:name (moves i)))
      (str "solve " (- (inc i) n) "/" n ":  " (:name (moves i))))))

;; --- the film -------------------------------------------------------------------------------
(defscene rubik-cube
  (let [n (count scramble)
        light-orbit (fn [turns r h]
                      (m/animation (fn [s a] (let [t (+ 0.8 (* m/tau turns a))]
                                               (assoc-in s [:light :pos] [(* r (js/Math.cos t)) (* r (js/Math.sin t)) h])))
                                   {:rate :linear}))
        size 0.9]
    [(set-light {:pos [3 -4 5]})
     (set-camera {:phi (deg 65) :theta (deg -55) :projection :persp})
     (play (write :title (title "Rubik's cube")))

     ;; Manim-style transforms: sphere -> torus -> cube, while the light circles
     (play {:run-time 1.5} (create :solid (sphere {:radius 1.6 :color :blue})))
     (play {:run-time 1.5} (transform :solid (torus {:major 1.6 :minor 0.55 :color :teal})) (light-orbit 0.5 6 3))
     (play {:run-time 1.5} (transform :solid (cube {:side (* 3 size) :color :red})) (light-orbit 0.5 6 3))

     ;; the cube splits into 27 cubies, which come back together
     (add :spread (tracker 1.2))
     (add :turns (tracker 0))
     (always :rubik (fn [s _] (rubik-at (value s :turns) (value s :spread) size)))
     (play {:run-time 0.8} (fade-out :solid))
     (play {:run-time 2} (set-value :spread 0.03) (orbit-camera (deg 50)))

     ;; scramble, fast
     (play (transform :title (title "Scramble")))
     (always :label (fn [s _] (text (move-label (value s :turns)) {:font-size 34 :fixed true :at [0 -3.3]})))
     (play {:run-time (* 0.5 n) :rate :linear} (set-value :turns n) (orbit-camera (deg 90)))
     (stop-always :label)
     (play (fade-out :label))
     (wait 0.5)

     ;; solve: the scramble backwards, each move undone
     (play (transform :title (title "Solve")))
     (always :label (fn [s _] (text (move-label (value s :turns)) {:font-size 34 :fixed true :at [0 -3.3]})))
     (play {:run-time (* 0.8 n) :rate :linear} (set-value :turns (* 2 n)) (orbit-camera (deg 120)) (light-orbit 1 6 4))
     (stop-always :label)

     ;; solved: close the gaps, one turn round it
     (play (transform :title (title "Solved!" {:color :yellow})) (fade-out :label)
           (set-value :spread 0))
     (play {:run-time 3} (orbit-camera (deg 360)) (move-camera {:phi (deg 55)}))
     (play (fade-out :title))
     (wait 0.5)]))
