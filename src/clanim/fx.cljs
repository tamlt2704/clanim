(ns clanim.fx
  "Attention animations, like Manim's indication family: circumscribe, flash,
  wiggle, focus-on, show-passing-flash, apply-wave, spin-in, and succession.
  Temporary helper shapes (the flash lines, the circumscribing box) live only
  while the animation runs."
  (:require [clanim.geom :as g]
            [clanim.rate :as rate]
            [clanim.color :refer [->rgb]]
            [clanim.anim :as anim]
            [clanim.shapes :as s]
            [clanim.layout :as layout]
            [clanim.annotate :as annotate]))

(defn- tmp-id [kind id] (keyword "clanim.fx" (str kind "-" (if (keyword? id) (name id) (hash id)))))

(defn- with-temp
  "Show (make s a) under a temporary id while 0 < a < 1."
  [kind id make]
  (let [tid (tmp-id kind id)]
    (anim/anim (fn [s a]
                 (if (or (<= a 0) (>= a 1))
                   (update s :mobs dissoc tid)
                   (if-let [m (make s a)] (assoc-in s [:mobs tid] m) s)))
               {:rate :linear})))

(defn circumscribe
  "Draw a box (or {:shape :circle}) around a mobject, then fade it (Manim's Circumscribe)."
  ([id] (circumscribe id {}))
  ([id {:keys [shape color buff] :or {shape :rect color :yellow buff 0.2}}]
   (with-temp "circ" id
     (fn [st a]
       (when-let [m (get-in st [:mobs id])]
         (let [r  (if (= shape :circle)
                    (let [[cx cy] (layout/center m)
                          rad (+ buff (/ (js/Math.hypot (layout/width m) (layout/height m)) 2))]
                      (s/circle {:radius rad :at [cx cy] :color color}))
                    (annotate/surrounding-rect m {:buff buff :color color}))
               t  (rate/smooth a)]
           (assoc r :draw (min 1 (* 2 t)) :opacity (- 1 (max 0 (- (* 2 t) 1))) :z 50)))))))

(defn flash
  "Lines burst out from a point or a mobject's centre (Manim's Flash)."
  ([target] (flash target {}))
  ([target {:keys [color lines radius length] :or {color :yellow lines 12 radius 0.4 length 0.4}}]
   (with-temp "flash" target
     (fn [st a]
       (let [[cx cy] (if (keyword? target)
                       (some-> (get-in st [:mobs target]) layout/center)
                       target)]
         (when cx
           (let [t  (rate/smooth a)
                 r0 (+ radius (* length t))                       ; the lines move out...
                 r1 (+ r0 (* length (- 1 t)))]                    ; ...and shrink to nothing
             (s/group (for [i (range lines)]
                        (let [ang (* g/tau (/ i lines)) c (js/Math.cos ang) sn (js/Math.sin ang)]
                          (s/line [(+ cx (* r0 c)) (+ cy (* r0 sn))] [(+ cx (* r1 c)) (+ cy (* r1 sn))]
                                  {:color color :stroke-width 3})))
                      {:z 50}))))))))

(defn wiggle
  "A quick shake: tilt back and forth while swelling (Manim's Wiggle)."
  ([id] (wiggle id {}))
  ([id {:keys [angle scale-by n] :or {angle 0.2 scale-by 1.1 n 6}}]
   (anim/anim (fn [st a]
                (if (get-in st [:mobs id])
                  (update-in st [:mobs id]
                             #(-> %
                                  (update-in [:rot 2] + (* angle (js/Math.sin (* n g/pi a)) (rate/there-and-back a)))
                                  (update :scale * (g/lerp 1 scale-by (rate/there-and-back a)))))
                  st))
              {:rate :linear})))

(defn focus-on
  "A dim spotlight shrinks onto a point or mobject (Manim's FocusOn)."
  ([target] (focus-on target {}))
  ([target {:keys [color opacity] :or {color :grey opacity 0.3}}]
   (with-temp "focus" target
     (fn [st a]
       (let [[cx cy] (if (keyword? target) (some-> (get-in st [:mobs target]) layout/center) target)]
         (when cx
           (let [t (rate/smooth a)]
             (s/circle {:radius (g/lerp 6 0.2 t) :at [cx cy] :color color :stroke-width 0
                        :fill-opacity (* opacity (rate/there-and-back a)) :z 49}))))))))

(defn show-passing-flash
  "A bright piece of a curve travels along it (Manim's ShowPassingFlash).
  :width is the piece's length as a fraction of the curve."
  ([id] (show-passing-flash id {}))
  ([id {:keys [color width] :or {color :yellow width 0.2}}]
   (with-temp "pass" id
     (fn [st a]
       (when-let [{:keys [points closed] :as m} (get-in st [:mobs id])]
         (when points
           (let [pts (if closed (conj points (first points)) points)
                 n   (dec (count pts))
                 hi  (* a (+ 1 width)) lo (- hi width)
                 i0  (js/Math.floor (* n (max 0 lo))) i1 (js/Math.ceil (* n (min 1 hi)))]
             (when (> i1 i0)
               (assoc (s/path (subvec pts i0 (inc i1)) {:color color :stroke-width (+ 2 (:stroke-width m 4))})
                      :pos (:pos m) :rot (:rot m) :scale (:scale m) :z 50)))))))))

(defn apply-wave
  "A wave passes through a mobject from left to right (Manim's ApplyWave)."
  ([id] (apply-wave id {}))
  ([id {:keys [amplitude] :or {amplitude 0.25}}]
   (anim/anim
    (fn [st a]
      (if-let [m (get-in st [:mobs id])]
        (let [[[x0] [x1]] (layout/bbox m)
              w  (max 1e-6 (- x1 x0))
              f  (fn [[x y z]]
                   (let [u (- (/ (- x x0) w) (g/lerp -0.5 1.5 a))]     ; position relative to the wave
                     [x (+ y (* amplitude (if (< (js/Math.abs u) 0.5) (js/Math.sin (* g/pi (+ u 0.5))) 0))) z]))]
          (assoc-in st [:mobs id] (anim/lerp-mob m (anim/map-points m f) 1)))
        st))
    {:rate :linear})))

(defn spin-in
  "Grow in from nothing while spinning (Manim's SpinInFromNothing)."
  ([id m] (spin-in id m {}))
  ([id m {:keys [angle] :or {angle (/ g/pi 2)}}]
   (anim/anim (fn [st a]
                (assoc-in st [:mobs id] (-> m (update :scale * a) (update-in [:rot 2] + (* angle (- 1 a)))))))))

(defn succession
  "Animations one after another, inside one play (Manim's Succession)."
  [& anims]
  (anim/lagged-start anims {:lag-ratio 1}))
