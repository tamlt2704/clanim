(ns demo.movie
  "A one-minute 3D film: lights, solids, textures, a surface plot and physics.
  Export it: node docs/export-scenes.mjs movie-3d out/movie (with the dev server running)."
  (:require [clanim.core :as m :refer [defscene]]))

;; --- 3D physics, simulated once when the scene is built ------------------------------------
(def ^:private floor-z -1)
(def ^:private wall 3.6)

(defn step-balls
  "One small step for balls {:p [x y z] :v [vx vy vz] :r}: gravity, the floor, the walls,
  and elastic knocks between balls."
  [balls dt]
  (let [moved (mapv (fn [{:keys [p v r] :as b}]
                      (let [[vx vy vz] (update v 2 - (* 9.8 dt))
                            [x y z] (mapv + p (mapv #(* dt %) [vx vy vz]))
                            [z vz] (if (< z (+ floor-z r)) [(+ floor-z r) (* -0.82 vz)] [z vz])
                            [x vx] (if (> (js/Math.abs x) (- wall r)) [(* (js/Math.sign x) (- wall r)) (* -0.9 vx)] [x vx])
                            [y vy] (if (> (js/Math.abs y) (- wall r)) [(* (js/Math.sign y) (- wall r)) (* -0.9 vy)] [y vy])]
                        (assoc b :p [x y z] :v [vx vy vz])))
                    balls)]
    (reduce (fn [bs [i j]]
              (let [{p1 :p v1 :v r1 :r} (bs i) {p2 :p v2 :v r2 :r} (bs j)
                    d (mapv - p2 p1) dist (js/Math.sqrt (reduce + (map * d d)))]
                (if (and (< dist (+ r1 r2)) (pos? dist))
                  (let [n (mapv #(/ % dist) d)
                        rel (reduce + (map * (mapv - v1 v2) n))]
                    (if (pos? rel)                                   ; coming together: swap the normal speeds
                      (-> bs (assoc-in [i :v] (mapv - v1 (mapv #(* rel %) n)))
                             (assoc-in [j :v] (mapv + v2 (mapv #(* rel %) n))))
                      bs))
                  bs)))
            moved
            (for [i (range (count moved)) j (range (inc i) (count moved))] [i j]))))

(def ^:private ball-frames
  "Positions of every ball, 60 times a second, for 8 seconds."
  (let [start [{:p [-2.5 -1 3.5] :v [2.2 1 0] :r 0.45} {:p [0 0 4.5] :v [0 0 0] :r 0.6}
               {:p [2.4 1.5 3] :v [-2 -0.6 1] :r 0.4} {:p [1 -2.2 5] :v [-0.5 1.5 0] :r 0.5}
               {:p [-1.5 2.2 4] :v [1 -1.8 0] :r 0.35}]]
    (->> (iterate #(nth (iterate (fn [bs] (step-balls bs (/ 1 240))) %) 4) start)
         (take (* 60 8))
         (mapv #(mapv :p %)))))

(defn- pendulum-angle
  "The swing of a pendulum (length 2.2, starting 1.1 rad out, a little damping) at time t."
  [t]
  (loop [th 1.1 w 0 tt 0]
    (if (>= tt t) th
        (let [dt (/ 1 240) a (- (* (/ -9.8 2.2) (js/Math.sin th)) (* 0.25 w))]
          (recur (+ th (* dt w)) (+ w (* dt a)) (+ tt dt))))))

(def ^:private swing (mapv #(pendulum-angle (/ % 60)) (range (* 60 8))))

(defn- frame-at [v t] (v (min (dec (count v)) (max 0 (js/Math.round (* 60 t))))))

(def ^:private ball-colors [:red :blue :yellow :green :pink])

;; --- the film ----------------------------------------------------------------------------------
(defscene movie-3d
  (let [light-orbit (fn [turns r h]
                      (m/animation (fn [s a] (let [t (* m/tau turns a)]
                                               (assoc-in s [:light :pos] [(* r (js/Math.cos t)) (* r (js/Math.sin t)) h])))
                                   {:rate :linear}))
        ripple (fn [phase]
                 (surface (fn [u v] (let [r (js/Math.hypot u v)]
                                      [u v (* 0.9 (js/Math.cos (- (* 2.2 r) phase)) (js/Math.exp (* -0.18 r)))]))
                          {:u [-3.5 3.5] :v [-3.5 3.5] :res [48 48]
                           :texture {:checker [:orange :blue] :n [24 24]}}))
        pivot [0 2 3.2]
        bob-at (fn [th] (mapv + pivot [(* 2.2 (js/Math.sin th)) 0 (* -2.2 (js/Math.cos th))]))]
    [;; title, and into 3D
     (set-light {:pos [3 -3 5]})
     (play (write :title (title "clanim in 3D")))
     (play {:run-time 2}
           (move-camera {:phi (deg 68) :theta (deg -50) :projection :persp})
           (create :axes (axes {:x [-4 4] :y [-4 4] :z [-3 3]})))

     ;; 1. light: the light circles a sphere, then the solids morph
     (play (transform :title (title "Lights")) (create :ball (sphere {:radius 1.5 :color :blue})))
     (play {:run-time 4} (light-orbit 1 5 2.5))
     (play {:run-time 1.5} (transform :ball (torus {:major 1.6 :minor 0.6 :color :teal})) (orbit-camera (deg 40)))
     (play {:run-time 1.5} (transform :ball (cube {:side 2.4 :color :red})) (orbit-camera (deg 40)))
     (play {:run-time 1} (fade-out :axes) (fade-out :ball))

     ;; 2. textures: a planet turning, then a checkered torus
     (set-light {:pos [4 -2 4]})
     (play (transform :title (title "Textures")) (fade-in :planet (sphere {:radius 1.8 :texture "textures/planet.png"})))
     (play {:run-time 4 :rate :linear} (rotate :planet m/tau))
     (play {:run-time 1.5} (transform :planet (torus {:major 1.7 :minor 0.6 :texture {:checker [:blue :teal] :n [24 12]}})))
     (play {:run-time 2 :rate :linear} (rotate :planet (/ m/tau 2)) (orbit-camera (deg 60)))
     (play (fade-out :planet))

     ;; 3. surfaces: a ripple, changing, while the camera flies round
     (play (transform :title (title "Surfaces")) (fade-in :wave (ripple 0)))
     (play {:run-time 5 :rate :linear} (transform :wave (ripple (* 2 m/pi))) (orbit-camera (deg 120)))
     (play (fade-out :wave))

     ;; 4. physics: balls fall, bounce and knock into each other; a pendulum swings
     (set-camera {:phi (deg 66) :theta (deg -40) :projection :persp})
     (set-light {:pos [2 -4 6]})
     (play (transform :title (title "Physics"))
           (fade-in :floor (surface (fn [u v] [u v floor-z]) {:u [(- wall) wall] :v [(- wall) wall] :res [2 2]
                                                              :texture {:checker ["#2b3038" "#3b4350"] :n [8 8]}}))
           (create :rod (line pivot (bob-at (swing 0)) {:color :grey :stroke-width 3})))
     (add :clock (tracker 0))
     (for [i (range 5)]
       (always (keyword (str "ball" i))
               (fn [s _] (sphere {:radius (get [0.45 0.6 0.4 0.5 0.35] i) :color (ball-colors i)
                                  :at ((frame-at ball-frames (value s :clock)) i)}))))
     (always :rod (fn [s _] (line pivot (bob-at (frame-at swing (value s :clock))) {:color :grey :stroke-width 3})))
     (always :bob (fn [s _] (sphere {:radius 0.35 :color :gold :at (bob-at (frame-at swing (value s :clock)))})))
     (play {:run-time 8 :rate :linear} (set-value :clock 8) (orbit-camera (deg 50)))

     ;; the end
     (play {:run-time 1.5} (transform :title (title "made with clanim")))
     (wait 1)]))
