(ns demo.story
  "A short film in the style of an animated studio short: a Rubik's cube hops onto a dark
  stage, a spotlight finds it, it solves itself, then hops past what clanim can do
  (animation, physics, chess, Chinese) and finally turns into the name: clanim.
  Export it: node docs/export-scenes.mjs cube-story out/movie (with the dev server running)."
  (:require [clanim.core :as m :refer [defscene]]
            [clanim.plugin.chess :as chess]
            [clanim.plugin.hanzi :as zh]
            [clanim.geom :as g]
            [demo.movie :as movie]
            [demo.rubik :as rubik]))

(def ^:private size 0.5)                         ; one cubie: the cube is 1.5 units
(def ^:private n-moves (count rubik/scramble))
(def ^:private pi js/Math.PI)

(defn- clamp01 [x] (max 0 (min 1 x)))
(defn- smooth [a] (let [a (clamp01 a)] (* a a (- 3 (* 2 a)))))

;; --- where things are: one station per feature, along the x axis ----------------------------
(def ^:private anim-at [11.5 1])
(def ^:private phys-at [22.5 1])
(def ^:private chess-at [33.5 1])
(def ^:private zh-at [44.5 1])
(def ^:private end-at [56 0])

(def ^:private stops
  "Where the cube lands after each hop: [x y yaw]."
  (let [q (/ pi 2)]
    [[-11 0 0] [-7 0 0.4] [-3.5 0 -0.4] [0 0 0]          ; hops onto the stage
     [0 0 q]                                             ; a happy spin, once solved
     [3.8 -1 q] [7.5 -2 (* 1.3 q)]                       ; to the animation station
     [13 -1.5 (* 2 q)] [18.5 -2 (* 2.3 q)]               ; physics
     [24 -1.5 (* 3 q)] [29.5 -2 (* 3.3 q)]               ; chess
     [35 -1.5 (* 4 q)] [40.5 -2 (* 4.3 q)]               ; Chinese
     [45.5 -1.2 (* 5 q)] [50.5 -0.6 (* 5.5 q)] [56 0 (* 6 q)]]))   ; centre stage again

(defn- hop-pose
  "The cube's pose when it has made `k` hops (fractional: in the air). Each hop crouches,
  stretches as it leaves the floor, flies in an arc and squashes when it lands."
  [k]
  (let [last-i (dec (count stops))
        k (max 0 (min last-i k))
        i (min (dec last-i) (js/Math.floor k))
        f (- k i)
        [x0 y0 w0] (stops i) [x1 y1 w1] (stops (inc i))
        dist (js/Math.hypot (- x1 x0) (- y1 y0))
        height (if (< dist 0.1) 1.4 (+ 0.7 (* 0.12 dist)))]
    (cond
      (< f 0.2)  {:at [x0 y0 0] :squash (- 1 (* 0.3 (js/Math.sin (* (/ pi 2) (/ f 0.2))))) :yaw w0}
      (< f 0.8)  (let [u (/ (- f 0.2) 0.6) e (smooth u)]
                   {:at [(+ x0 (* e (- x1 x0))) (+ y0 (* e (- y1 y0))) (* height 4 u (- 1 u))]
                    :squash (+ 1 (* 0.22 (js/Math.abs (js/Math.cos (* pi u)))))
                    :yaw (+ w0 (* e (- w1 w0)))})
      :else      {:at [x1 y1 0] :squash (- 1 (* 0.35 (js/Math.sin (* pi (/ (- f 0.8) 0.2))))) :yaw w1})))

;; --- the end: the cube breaks into particles, which swirl and settle into the name -------
(def ^:private glyphs
  "A pixel font, 7 rows: rows 0-1 are for the tall letters (l, the dot of i)."
  {\c ["...." "...." ".###" "#..." "#..." "#..." ".###"]
   \l ["#" "#" "#" "#" "#" "#" "#"]
   \a ["...." "...." ".##." "...#" ".###" "#..#" ".###"]
   \n ["...." "...." "###." "#..#" "#..#" "#..#" "#..#"]
   \i ["#" "." "#" "#" "#" "#" "#"]
   \m ["....." "....." "##.#." "#.#.#" "#.#.#" "#.#.#" "#.#.#"]})

(def ^:private word-cells
  "{:cells [[column row] ...] :width columns} of 'clanim'."
  (let [[cells col] (reduce (fn [[out col] ch]
                              (let [rows (glyphs ch) w (count (first rows))]
                                [(into out (for [[r row] (map-indexed vector rows) [c px] (map-indexed vector row)
                                                 :when (= px \#)]
                                             [(+ col c) r]))
                                 (+ col w 1)]))
                            [[] 0] "clanim")]
    {:cells cells :width (dec col)}))

(def ^:private cell 0.3)          ; one pixel of the font, in scene units
(def ^:private sub 3)             ; each pixel is sub x sub particles

(defn- rng
  "A seeded random number generator (the film is the same every time)."
  [seed]
  (let [s (atom seed)]
    (fn [] (swap! s #(mod (+ (* % 1103515245) 12345) 2147483648)) (/ @s 2147483648))))

(def ^:private word-colors (mapv m/rgb [:blue :teal :green :yellow :orange :red]))

(defn- mix [c1 c2 a] (mapv #(+ %1 (* a (- %2 %1))) c1 c2))

(defn- gradient [u]
  (let [k (* u (dec (count word-colors))) i (min (- (count word-colors) 2) (js/Math.floor k))]
    (mix (word-colors i) (word-colors (inc i)) (- k i))))

(def ^:private cube-center (let [[x y] end-at] [x y (* 1.5 size)]))

(def ^:private particles
  "Each particle: where it starts on the cube, where it swirls, where it ends in the word,
  its colours (a sticker's, then the word's) and when it sets off."
  (let [r (rng 7)
        {:keys [cells width]} word-cells
        [ex ey] end-at
        [cx cy cz] cube-center
        half (* 1.5 size)
        sticker-rgb (mapv m/rgb [:red :orange :green :blue :white :yellow])]
    (vec (for [[c row] cells i (range sub) j (range sub)
               :let [u (/ (+ c (/ (+ i 0.5) sub)) width)
                     target [(+ ex (* cell (- (+ c (/ (+ i 0.5) sub)) (/ width 2))))
                             (+ ey 1.2)
                             (- 3.6 (* cell (+ row (/ (+ j 0.5) sub))))]
                     face (js/Math.floor (* 6 (r)))
                     axis (quot face 2) sign (if (even? face) 1 -1)
                     start (assoc [(- (* 2 half (r)) half) (- (* 2 half (r)) half) (- (* 2 half (r)) half)] axis (* sign half))
                     theta (* 2 pi (r)) phi (js/Math.acos (- (* 2 (r)) 1)) rad (+ 1.6 (* 1.6 (r)))]]
           {:start (mapv + [cx cy cz] start)
            :cloud [(* rad (js/Math.sin phi) (js/Math.cos theta)) (* rad (js/Math.sin phi) (js/Math.sin theta))
                    (* 0.7 rad (js/Math.cos phi))]
            :target target
            :from (sticker-rgb face) :to (gradient u)
            :delay (+ (* 0.28 u) (* 0.06 (r)))
            :twinkle (* 2 pi (r))}))))

(def ^:private particle-template
  (m/surface (fn [u v] [u 0 v]) {:res [1 1] :unlit true :color :white}))

(defn- quad
  "A small square facing the camera, centred at p."
  [[x y z] h]
  [[(- x h) y (- z h)] [(+ x h) y (- z h)] [(- x h) y (+ z h)] [(+ x h) y (+ z h)]])

(defn- particle-at
  "Particle p at a = 0 (on the cube) .. 1 (in the word)."
  [{:keys [start cloud target from to delay twinkle]} a]
  (let [[cx cy cz] cube-center
        burst (smooth (/ a 0.25))
        spin (* 2.2 pi a)                                    ; the cloud keeps turning
        [qx qy qz] cloud
        swirl [(+ cx (- (* qx (js/Math.cos spin)) (* qy (js/Math.sin spin))))
               (+ cy (* qx (js/Math.sin spin)) (* qy (js/Math.cos spin)))
               (+ cz qz)]
        settle (smooth (/ (- a 0.28 delay) 0.38))
        p (g/lerp-vec (g/lerp-vec start swirl burst) target settle)
        h (* (/ cell sub 2) (+ 0.8 (* (- 1 settle) 0.5 (+ 1 (js/Math.sin (+ twinkle (* 40 a)))))))]
    (assoc particle-template :verts (quad p h) :fill-color (mix from to (smooth (/ (- a 0.2) 0.5))))))

(defn- word-at
  "The end: a = 0 is the cube, 1 the word. The cube shrinks away as the particles burst out."
  [a]
  (let [[ex ey] end-at
        cube (when (< a 0.12)
               (let [k (- 1 (smooth (/ a 0.12)))]
                 (rubik/rubik-at (* 2 n-moves) {:size (* size (max 0.01 k)) :at [ex ey (* 1.5 size (- 1 k))]
                                                :yaw (last (last stops))})))]
    (m/group (cond-> [(m/group (mapv #(particle-at % a) particles))] cube (conj cube)))))

;; --- 3D balls for the physics station -----------------------------------------------------
(def ^:private ball-frames
  (let [start [{:p [-1.8 -0.5 3.5] :v [2 1 0] :r 0.5} {:p [0.3 0.4 5] :v [0 0 0] :r 0.65}
               {:p [2 1.2 3] :v [-2 -0.6 1] :r 0.45} {:p [0.8 -2 4.4] :v [-0.5 1.5 0] :r 0.55}
               {:p [-1.4 2 4] :v [1 -1.8 0] :r 0.4} {:p [-0.2 -0.2 6.5] :v [0.3 0.2 0] :r 0.35}]]
    (->> (iterate #(nth (iterate (fn [bs] (movie/step-balls bs (/ 1 240))) %) 4) start)
         (take (* 60 7))
         (mapv #(mapv (fn [b] [(:p b) (:r b)]) %)))))

(def ^:private ball-colors [:red :blue :yellow :green :pink :orange])

(defn- balls-at
  "The balls at time t of the simulation, scaled down to fit the station."
  [t]
  (let [frame (ball-frames (min (dec (count ball-frames)) (max 0 (js/Math.round (* 60 t)))))
        k 0.6 [px py] phys-at]
    (m/group (for [[i [[x y z] r]] (map-indexed vector frame)]
               (m/sphere {:radius (* k r) :color (ball-colors i) :res [24 12]
                          :at [(+ px (* k x)) (+ py (* k y)) (* k (+ z 1))]})))))

;; --- light ----------------------------------------------------------------------------------
(defn- beam
  "A faint cone of light from above down to the floor at [x y]."
  [[x y] opacity]
  (m/surface (fn [u v] [(+ x (* v 1.5 (js/Math.cos u))) (+ y (* v 1.5 (js/Math.sin u))) (* 9 (- 1 v))])
             {:u [0 (* 2 pi)] :v [0 1] :res [32 2] :unlit true :color "#fff2c0" :opacity opacity}))

(defn- spot-on [[x y] intensity]
  {:ambient 0.08 :intensity 0.25 :spot {:pos [x (- y 0.6) 9] :target [x y 0] :intensity intensity :angle 0.24}})

(def ^:private daylight {:ambient 0.75 :intensity 1.8 :pos [-4 -8 10] :spot {:intensity 0}})

(defn- caption [s] (m/text s {:font-size 40 :fixed true :at [0 -3.3] :color "#f1e6c8"}))

(defn- station-view [[x y]] {:center [(- x 1.8) (- y 0.8) 0.4] :phi (m/deg 52) :theta (m/deg -90) :zoom 1})

(def ^:private zi (zh/data-map "动画"))

;; --- the film -------------------------------------------------------------------------------
(defscene cube-story
  (let []
    [;; a dark stage
     (set-light {:ambient 0.06 :intensity 0.15 :pos [-4 -8 10]})
     (set-camera {:phi (deg 72) :theta (deg -90) :center [0 0 0.9] :projection :persp})
     (add :floor (surface (fn [u v] [u v -0.02]) {:u [-16 76] :v [-6 10] :res [2 2]
                                                  :texture {:checker ["#23262d" "#2b2f37"] :n [92 16]}}))
     (add :hop (tracker 0)) (add :turns (tracker n-moves)) (add :look (tracker 0))
     (add :word (tracker 0)) (add :beam (tracker 0)) (add :clock (tracker 0))
     (always :cube (fn [s _]
                     (let [w (value s :word)]
                       (if (pos? w)
                         (word-at w)
                         (let [{:keys [at squash yaw]} (hop-pose (value s :hop))]
                           (rubik/rubik-at (value s :turns) {:size size :at at :squash squash
                                                             :yaw (+ yaw (value s :look))}))))))
     (always :beam (fn [s _] (let [b (value s :beam)]
                               (when (pos? b)
                                 (let [{[x y] :at} (hop-pose (value s :hop))] (beam [x y] (* 0.1 b)))))))
     (wait 0.6)

     ;; a scrambled cube hops in ... and looks around
     (play {:run-time 2.4} (with-rate (set-value :hop 3) :linear))
     (play {:run-time 0.5} (set-value :look 0.6))
     (play {:run-time 0.6} (set-value :look -0.6))
     (play {:run-time 0.4} (set-value :look 0))

     ;; a spotlight finds it
     (play {:run-time 1.2} (move-light (spot-on [0 0] 7)) (set-value :beam 1)
           (move-camera {:center [0 0 0.8] :phi (deg 66) :zoom 1.6}))
     (wait 0.4)

     ;; it solves itself
     (play {:run-time (* 0.42 n-moves) :rate :linear} (set-value :turns (* 2 n-moves)) (orbit-camera (deg 50)))
     (play {:run-time 0.9} (with-rate (set-value :hop 4) :linear) (with-rate (orbit-camera (deg -50)) :smooth))     ; a happy spin
     (wait 0.3)

     ;; lights up: off to see what clanim can do
     (play {:run-time 1} (move-light daylight) (set-value :beam 0) (move-camera {:zoom 1 :phi (deg 60)}))
     (play {:run-time 1.5} (with-rate (set-value :hop 6) :linear) (move-camera (station-view anim-at)))

     ;; animation: shapes that turn into each other
     (play (fade-in :cap (caption "animation")))
     (play (create :shape (circle {:radius 1.3 :color :blue :fill-opacity 0.6 :at anim-at})))
     (play (transform :shape (square {:side 2.4 :color :green :fill-opacity 0.6 :at anim-at})))
     (play (transform :shape (star {:outer 1.5 :inner 0.6 :color :gold :fill-opacity 0.7 :at anim-at})))
     (play (transform :shape (heart {:size 2.6 :color :red :fill-opacity 0.7 :at anim-at})))
     (play (indicate :shape))

     ;; physics: balls fall, bounce and knock into each other
     (play {:run-time 1.5} (with-rate (set-value :hop 8) :linear) (move-camera (station-view phys-at))
           (fade-out :cap) (fade-out :shape))
     (always :balls (fn [s _] (balls-at (value s :clock))))
     (play {:run-time 0.5} (fade-in :cap (caption "physics")))
     (play {:run-time 5.5 :rate :linear} (set-value :clock 5.5))
     (stop-always :balls)

     ;; chess: a quick checkmate
     (play {:run-time 1.5} (with-rate (set-value :hop 10) :linear) (move-camera (station-view chess-at))
           (fade-out :cap) (fade-out :balls))
     (apply play {:run-time 0.8} (fade-in :cap (caption "chess"))
            (fade-in :board (chess/board {:size 4.4 :at chess-at :coords false}))
            (for [[sq c] (chess/parse-fen chess/start)]
              (fade-in (chess/piece-id sq) (chess/piece c sq {:size 4.4 :at chess-at}))))
     (chess/moves chess/start ["e2e4" "e7e5" "f1c4" "b8c6" "d1h5" "g8f6" "h5f7"]
                  {:size 4.4 :at chess-at :run-time 0.55})
     (play (indicate (chess/piece-id "d1")))

     ;; Chinese: 动画 (animation), stroke by stroke
     (apply play {:run-time 1.5} (with-rate (set-value :hop 12) :linear) (move-camera (station-view zh-at))
            (fade-out :cap) (fade-out :board)
            (for [[sq _] (chess/parse-fen chess/start)] (fade-out (chess/piece-id sq))))
     (play {:run-time 0.5} (fade-in :cap (caption "中文  Chinese")))
     (zh/write :dong (zi "动") {:size 2.4 :at (mapv + zh-at [-1.3 0.3]) :stroke-time 0.22 :color "#f1e6c8"})
     (zh/write :hua (zi "画") {:size 2.4 :at (mapv + zh-at [1.3 0.3]) :stroke-time 0.22 :color "#f1e6c8"})
     (play (fade-in :py (zh/pinyin "dòng huà" {:size 44 :at (mapv + zh-at [0 -1.6])})))
     (wait 0.6)

     ;; back on stage, in the dark, for the last trick
     (play {:run-time 0.8} (fade-out :cap) (fade-out :dong) (fade-out :hua) (fade-out :py))
     (play {:run-time 2.4} (with-rate (set-value :hop 15) :linear)
           (move-camera {:center [(first end-at) 0 1.6] :phi (deg 78) :theta (deg -90) :zoom 1.15}))
     (play {:run-time 1.2} (move-light (spot-on end-at 7)) (set-value :beam 1))
     (play {:run-time 0.5} (set-value :look 0.5))
     (play {:run-time 0.5} (set-value :look 0))

     ;; the cube becomes the name
     (play {:run-time 5 :rate :linear} (set-value :word 1) (set-value :beam 0)
           (move-light {:ambient 0.7 :intensity 1.6 :pos [(first end-at) -9 6] :target [(first end-at) 1 1.5]
                        :spot {:intensity 0}}))
     (play {:run-time 1} (fade-in :tag (text "animations in Clojure" {:font-size 40 :fixed true :at [0 -2.6]
                                                                       :color "#f1e6c8"})))
     (wait 2.5)]))
