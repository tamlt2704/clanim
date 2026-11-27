(ns clanim.plugin.physics
  "Physics for clanim: bouncing balls, pendulums, springs and orbits.

    (:require [clanim.plugin.physics :as phys])

    (defscene drop
      (phys/balls :w {:bodies [{:pos [-2 3] :vel [2 0]} {:pos [1 2] :radius 0.4}]})
      (phys/run :w 5))                  ; let it play for 5 seconds

  A system is simulated once, with a fixed time step, when the scene is
  built. It only moves while `run` plays, so you can pause it, narrate over
  it, and seeking stays exact. Every body is a normal mobject, so you can
  highlight it, trace it (trace :path :w/b0) or follow it with the camera."
  (:require [clanim.core :as m]
            [clanim.geom :as g]))

(def dt "Simulation step (seconds)." (/ 1 240))

(defn- clock-id [id] (keyword (name id) "clock"))
(defn- body-id [id i] (keyword (name id) (str "b" i)))

(defn- sample
  "Interpolated value of `frames` (one per dt) at time t."
  [frames t]
  (let [f (* t (/ 1 dt))
        i (min (max 0 (js/Math.floor f)) (- (count frames) 2))
        a (max 0 (min 1 (- f i)))]
    (if (< (count frames) 2)
      (first frames)
      (let [f0 (frames i) f1 (frames (inc i))]
        (if (vector? (first f0))                       ; one [x y] per body
          (mapv #(g/lerp-vec %1 %2 a) f0 f1)
          (g/lerp-vec f0 f1 a))))))

(defn- simulate
  "Run (step state) from state0 for `duration` seconds, keeping (extract state)."
  [state0 step extract duration]
  (loop [s state0 n (js/Math.ceil (/ duration dt)) out (transient [(extract state0)])]
    (if (pos? n)
      (let [s' (step s)] (recur s' (dec n) (conj! out (extract s'))))
      (persistent! out))))

(defn run
  "A step that lets system `id` move for `seconds`."
  [id seconds]
  (m/play {:run-time seconds :rate :linear}
          (m/animation (fn [s a] (update-in s [:mobs (clock-id id) :value] + (* seconds a))))))

(defn- clock [s id] (get-in s [:mobs (clock-id id) :value] 0))

;; --- bouncing balls ------------------------------------------------------------------
(defn- ball-step [{:keys [gravity floor ceiling left right drag]} bodies]
  (let [[gx gy] gravity
        moved (mapv (fn [{:keys [pos vel radius restitution] :as b}]
                      (let [[vx vy] (mapv #(* % (- 1 (* drag dt))) (mapv + vel [(* gx dt) (* gy dt)]))
                            [x y]   (mapv + pos [(* vx dt) (* vy dt)])
                            e       restitution
                            [y vy]  (cond (< (- y radius) floor)   [(+ floor radius) (* -1 e vy)]
                                          (> (+ y radius) ceiling) [(- ceiling radius) (* -1 e vy)]
                                          :else [y vy])
                            [x vx]  (cond (< (- x radius) left)  [(+ left radius) (* -1 e vx)]
                                          (> (+ x radius) right) [(- right radius) (* -1 e vx)]
                                          :else [x vx])]
                        (assoc b :pos [x y] :vel [vx vy])))
                    bodies)]
    ;; ball-ball collisions: push apart, exchange momentum along the contact normal
    (reduce (fn [bs [i j]]
              (let [{p1 :pos v1 :vel r1 :radius m1 :mass e1 :restitution} (bs i)
                    {p2 :pos v2 :vel r2 :radius m2 :mass e2 :restitution} (bs j)
                    d (mapv - p2 p1) dist (js/Math.hypot (first d) (second d))]
                (if (or (zero? dist) (>= dist (+ r1 r2)))
                  bs
                  (let [n  (mapv #(/ % dist) d)
                        rv (reduce + (map * (mapv - v2 v1) n))
                        overlap (- (+ r1 r2) dist)
                        e  (min e1 e2)
                        jn (if (neg? rv) (/ (* (- (inc e)) rv) (+ (/ 1 m1) (/ 1 m2))) 0)
                        push (fn [p k] (mapv + p (mapv #(* k %) n)))]
                    (-> bs
                        (assoc-in [i :vel] (mapv - v1 (mapv #(* (/ jn m1) %) n)))
                        (assoc-in [j :vel] (mapv + v2 (mapv #(* (/ jn m2) %) n)))
                        (update-in [i :pos] push (* -0.5 overlap))
                        (update-in [j :pos] push (* 0.5 overlap)))))))
            moved
            (for [i (range (count moved)) j (range (inc i) (count moved))] [i j]))))

(defn balls
  "Steps that show balls under gravity, bouncing off the floor, walls and each
  other. Body: {:pos [x y] :vel [vx vy] :radius 0.3 :mass 1 :restitution 0.85 :color}.
  World: :gravity [0 -9.8], :floor -3.5, :ceiling 4, :walls [-7 7], :drag 0,
  :duration 30 (how long to simulate), :ground true (draw the floor)."
  [id {:keys [bodies gravity floor ceiling walls drag duration ground]
       :or {gravity [0 -9.8] floor -3.5 ceiling 4 walls [-7 7] drag 0 duration 30 ground true}}]
  (let [colors [:blue :red :green :yellow :orange :pink :teal :purple]
        bodies (vec (map-indexed (fn [i b] (merge {:vel [0 0] :radius 0.3 :mass 1 :restitution 0.85
                                                   :color (colors (mod i (count colors)))} b))
                                 bodies))
        world  {:gravity gravity :floor floor :ceiling ceiling :left (first walls) :right (second walls) :drag drag}
        frames (simulate bodies #(ball-step world %) #(mapv :pos %) duration)]
    [(m/add (clock-id id) (m/tracker 0))
     (when ground (m/add (keyword (name id) "ground") (m/line [(first walls) floor] [(second walls) floor] {:color :grey})))
     (for [[i {:keys [radius color]}] (map-indexed vector bodies)]
       (m/always (body-id id i)
                 (fn [s _] (m/circle {:radius radius :color color :fill-opacity 0.8
                                      :at (nth (sample frames (clock s id)) i)}))))]))

;; --- pendulum ------------------------------------------------------------------------
(defn pendulum
  "Steps that show a swinging pendulum (exact equation, not small-angle).
  :pivot [0 2.5] :length 3 :angle 1 (radians from straight down) :damping 0 :g 9.8."
  [id {:keys [pivot length angle omega damping g duration color]
       :or {pivot [0 2.5] length 3 angle 1 omega 0 damping 0 g 9.8 duration 30 color :blue}}]
  (let [step (fn [[th w]] (let [acc (- (* (- (/ g length)) (js/Math.sin th)) (* damping w))
                                w' (+ w (* acc dt))]
                            [(+ th (* w' dt)) w']))
        frames (simulate [angle omega] step (fn [[th]] [th]) duration)
        bob (fn [th] (mapv + pivot [(* length (js/Math.sin th)) (* -1 length (js/Math.cos th))]))]
    [(m/add (clock-id id) (m/tracker 0))
     (m/add (keyword (name id) "pivot") (m/dot {:at pivot :radius 0.08}))
     (m/always (keyword (name id) "rod")
               (fn [s _] (m/line pivot (bob (first (sample frames (clock s id)))) {:color :white :stroke-width 3})))
     (m/always (body-id id 0)
               (fn [s _] (m/circle {:radius 0.3 :color color :fill-opacity 0.9 :z 1
                                    :at (bob (first (sample frames (clock s id))))})))]))

;; --- spring ----------------------------------------------------------------------------
(defn spring
  "Steps that show a mass on a vertical spring. :anchor [0 3] :rest 2.5 (rest
  length), :stretch 1 (start displacement), :k 20 (stiffness), :mass 1, :damping 0.3."
  [id {:keys [anchor rest stretch k mass damping duration color]
       :or {anchor [0 3] rest 2.5 stretch 1 k 20 mass 1 damping 0.3 duration 30 color :orange}}]
  (let [step (fn [[x v]] (let [a (- (* (- (/ k mass)) x) (* damping v)) v' (+ v (* a dt))] [(+ x (* v' dt)) v']))
        frames (simulate [stretch 0] step (fn [[x]] [x]) duration)
        [ax ay] anchor
        coil (fn [len] (m/path (for [i (range 41)]
                                 (let [t (/ i 40) zig (if (or (< i 3) (> i 37)) 0 (if (even? i) 0.25 -0.25))]
                                   [(+ ax zig) (- ay (* t len))]))
                               {:color :white :stroke-width 2}))]
    [(m/add (clock-id id) (m/tracker 0))
     (m/add (keyword (name id) "ceiling") (m/line [(- ax 1) ay] [(+ ax 1) ay] {:color :grey :stroke-width 6}))
     (m/always (keyword (name id) "coil")
               (fn [s _] (coil (+ rest (first (sample frames (clock s id)))))))
     (m/always (body-id id 0)
               (fn [s _] (m/square {:side 0.7 :color color :fill-opacity 0.9 :z 1
                                    :at [ax (- ay rest (first (sample frames (clock s id))) 0.35)]})))]))

;; --- orbits ----------------------------------------------------------------------------
(defn orbits
  "Steps that show bodies pulling on each other by gravity (Newton, softened).
  Body: {:pos [x y] :vel [vx vy] :mass 1 :radius 0.2 :color}. :G 1."
  [id {:keys [bodies G duration] :or {G 1 duration 30}}]
  (let [colors [:yellow :blue :red :green :teal :pink]
        bodies (vec (map-indexed (fn [i b] (merge {:vel [0 0] :mass 1 :radius 0.15 :color (colors (mod i 6))} b)) bodies))
        step (fn [bs]
               (let [acc (fn [i] (reduce (fn [a j]
                                           (if (= i j) a
                                               (let [d (mapv - (:pos (bs j)) (:pos (bs i)))
                                                     r2 (+ 0.01 (reduce + (map * d d)))
                                                     f (/ (* G (:mass (bs j))) (* r2 (js/Math.sqrt r2)))]
                                                 (mapv + a (mapv #(* f %) d)))))
                                         [0 0] (range (count bs))))]
                 (vec (map-indexed (fn [i b] (let [v (mapv + (:vel b) (mapv #(* dt %) (acc i)))]
                                               (assoc b :vel v :pos (mapv + (:pos b) (mapv #(* dt %) v)))))
                                   bs))))
        frames (simulate bodies step #(mapv :pos %) duration)]
    [(m/add (clock-id id) (m/tracker 0))
     (for [[i {:keys [radius color]}] (map-indexed vector bodies)]
       (m/always (body-id id i)
                 (fn [s _] (m/circle {:radius radius :color color :fill-opacity 1
                                      :at (nth (sample frames (clock s id)) i)}))))]))

(defn body
  "Id of body i of system `id` (for trace, highlight, camera follow)."
  [id i]
  (body-id id i))

(m/register-plugin! 'clanim.plugin.physics
                    {'balls balls 'pendulum pendulum 'spring spring 'orbits orbits 'run run 'body body 'dt dt}
                    {:alias 'phys})
