(ns clanim.shapes
  "Mobjects (Manim's 'mathematical objects') as plain maps.

  Every mobject has
    :kind     :curve | :surface | :text | :code | :group
    :pos [x y z] :rot [rx ry rz] :scale s :opacity 0..1 :z draw-order
    :draw     0..1, how much is drawn (Create / Write)
    :fixed    true = stays on screen while the camera moves (titles)

  A :curve also has
    :points [[x y z] ...]   ; always n-points long, so curves can morph
    :closed true            ; closed outlines can be filled
    :stroke-color [r g b] :stroke-width 4 :fill-color [r g b] :fill-opacity 0

  Constructors take an options map:
    (circle {:radius 2 :color :blue :fill-opacity 0.5 :at [-3 0]})
  Common options: :color :stroke :fill :fill-opacity :stroke-width
                  :at :rot :scale :opacity :z :fixed"
  (:require [clanim.geom :as g]
            [clanim.color :refer [->rgb]]))

(def n-points 128)

(def base
  {:opacity 1 :draw 1 :pos [0 0 0] :rot [0 0 0] :scale 1 :z 0})

(defn place
  "Apply the common placement options."
  [m {:keys [at rot scale opacity z fixed]}]
  (cond-> m
    at      (assoc :pos (g/v3 at))
    rot     (assoc :rot (if (number? rot) [0 0 rot] (g/v3 rot)))
    scale   (assoc :scale scale)
    opacity (assoc :opacity opacity)
    z       (assoc :z z)
    fixed   (assoc :fixed true)))

(defn colorize
  "Apply :color (stroke and fill), :stroke, :fill, :fill-opacity, :stroke-width."
  [m {:keys [color stroke fill fill-opacity stroke-width]}]
  (cond-> m
    color        (assoc :stroke-color (->rgb color) :fill-color (->rgb color))
    stroke       (assoc :stroke-color (->rgb stroke))
    fill         (assoc :fill-color (->rgb fill))
    fill-opacity (assoc :fill-opacity fill-opacity)
    stroke-width (assoc :stroke-width stroke-width)))

(def path-points
  "Open paths (graphs, curves) get more points so long curves stay smooth."
  400)

(defn mobject
  "Build a curve mobject from raw points (2D or 3D). Option :detail sets the point
  count (default n-points for shapes)."
  [raw-points closed? opts]
  (-> (merge base {:kind :curve
                   :closed closed?
                   :points (g/resample (mapv g/v3 raw-points) closed? (:detail opts n-points))
                   :stroke-color (->rgb :white) :stroke-width 4
                   :fill-color (->rgb :white) :fill-opacity 0})
      (colorize opts)
      (place opts)))

;; ---------------------------------------------------------------
;; 2D shapes (in the xy plane, but can be moved/rotated in 3D)
;; ---------------------------------------------------------------
(defn circle
  "A circle, :radius 1, centred on :at. Options: :color :fill-opacity :stroke-width :at."
  ([] (circle {}))
  ([{:keys [radius] :or {radius 1} :as opts}]
   (mobject (g/arc-points radius 0 n-points) true (merge {:color :red} opts))))

(defn ellipse
  "An ellipse :width 2 by :height 1."
  ([] (ellipse {}))
  ([{:keys [width height] :or {width 2 height 1} :as opts}]
   (mobject (mapv (fn [[x y z]] [(* x (/ width 2)) (* y (/ height 2)) z]) (g/arc-points 1 0 n-points))
            true (merge {:color :white} (dissoc opts :width :height)))))

(defn polygon
  "Closed polygon through the given corners."
  ([corners] (polygon corners {}))
  ([corners opts] (mobject corners true (merge {:color :blue} opts))))

(defn regular-polygon
  "A regular polygon with n corners (one at the top), :radius 1 to the corners."
  ([n] (regular-polygon n {}))
  ([n {:keys [radius] :or {radius 1} :as opts}]
   (polygon (g/arc-points radius (/ g/pi 2) n) opts)))   ; a corner at the top

(defn triangle
  "An equilateral triangle pointing up, :radius 1 to its corners."
  ([] (triangle {}))
  ([opts] (regular-polygon 3 (merge {:color :yellow} opts))))

(defn rectangle
  "A rectangle :width 4 by :height 2, centred on :at."
  ([] (rectangle {}))
  ([{:keys [width height] :or {width 4 height 2} :as opts}]
   (let [w (/ width 2) h (/ height 2)]
     (polygon [[w h] [(- w) h] [(- w) (- h)] [w (- h)]] (merge {:color :white} opts)))))

(defn square
  "A square with sides :side 2 long."
  ([] (square {}))
  ([{:keys [side] :or {side 2} :as opts}]
   (rectangle (merge {:width side :height side} opts))))

(defn star
  "A star with :n points (5), :outer radius 1 to the points and :inner radius 0.4
  to the dips. Fill it with :fill-opacity, place it with :at."
  ([] (star {}))
  ([{:keys [n outer inner] :or {n 5 outer 1 inner 0.4} :as opts}]
   (let [pts (for [i (range (* 2 n))]
               (let [r (if (even? i) outer inner)
                     a (+ (/ g/pi 2) (* g/tau (/ i (* 2 n))))]
                 [(* r (js/Math.cos a)) (* r (js/Math.sin a))]))]
     (polygon pts (merge {:color :gold} opts)))))

(defn heart
  "A heart, :size 2 wide (the classic curve x = 16 sin^3 t, y = 13 cos t - 5 cos 2t
  - 2 cos 3t - cos 4t). Options as for circle: :color :fill-opacity :at ..."
  ([] (heart {}))
  ([{:keys [size] :or {size 2} :as opts}]
   (let [k (/ size 32)]
     (mobject (for [i (range n-points)]
                (let [t (* g/tau (/ i n-points))]
                  [(* k 16 (js/Math.pow (js/Math.sin t) 3))
                   (* k (+ (* 13 (js/Math.cos t)) (* -5 (js/Math.cos (* 2 t))) (* -2 (js/Math.cos (* 3 t))) (- (js/Math.cos (* 4 t))) 2.5))]))
              true (merge {:color :red} (dissoc opts :size))))))

(defn dot
  "A small filled circle, :radius 0.08: for points."
  ([] (dot {}))
  ([{:keys [radius] :or {radius 0.08} :as opts}]
   (circle (merge {:radius radius :color :white :fill-opacity 1} opts))))

;; ---------------------------------------------------------------
;; Open paths (2D or 3D)
;; ---------------------------------------------------------------
(defn line
  "A straight line from one point to another: (line [0 0] [3 2])."
  ([from to] (line from to {}))
  ([from to opts] (mobject [from to] false (merge {:color :white} opts))))

(declare group)

(defn dashed-line
  "A dashed line (Manim's DashedLine): :dash length 0.1, :gap 0.08."
  ([from to] (dashed-line from to {}))
  ([from to {:keys [dash gap] :or {dash 0.1 gap 0.08} :as opts}]
   (let [a (g/v3 from) b (g/v3 to) len (g/dist a b)
         n (max 1 (js/Math.floor (/ (+ len gap) (+ dash gap))))]
     (group (for [i (range n)]
              (let [t0 (/ (* i (+ dash gap)) len) t1 (min 1 (/ (+ (* i (+ dash gap)) dash) len))]
                (line (g/lerp-vec a b t0) (g/lerp-vec a b t1)
                      (merge {:color :white} (dissoc opts :dash :gap)))))))))

(defn path
  "Open path through the given points."
  ([pts] (path pts {}))
  ([pts opts] (mobject pts false (merge {:color :white :detail path-points} opts))))

(defn graph
  "Plot y = (f x) for x in [x0, x1]."
  ([f x0 x1] (graph f x0 x1 {}))
  ([f x0 x1 opts]
   (path (for [i (range 600)]
           (let [x (g/lerp x0 x1 (/ i 599))] [x (f x)]))
         (merge {:color :blue} opts))))

(defn arc
  "Circular arc (Manim's Arc): :radius 1, :start angle 0, :angle (the sweep,
  counter-clockwise, default tau/4), centred on :at."
  ([] (arc {}))
  ([{:keys [radius start angle] :or {radius 1 start 0 angle (/ g/tau 4)} :as opts}]
   (path (for [i (range 129)]
           (let [a (+ start (* angle (/ i 128)))]
             [(* radius (js/Math.cos a)) (* radius (js/Math.sin a))]))
         (merge {:color :white} (dissoc opts :radius :start :angle)))))

(defn parametric-curve
  "Curve through (f t) for t in [t0, t1]. f returns [x y] or [x y z]."
  ([f t0 t1] (parametric-curve f t0 t1 {}))
  ([f t0 t1 opts]
   (path (for [i (range 600)] (f (g/lerp t0 t1 (/ i 599))))
         (merge {:color :blue} opts))))

;; ---------------------------------------------------------------
;; Text and groups
;; ---------------------------------------------------------------
(defn text
  "Plain text. Use `write` to type it on. \\n makes a new line."
  ([s] (text s {}))
  ([s {:keys [font-size font] :or {font-size 48 font "sans-serif"} :as opts}]
   (-> (merge base {:kind :text :text s :font-size font-size :font font
                    :stroke-color (->rgb :white) :fill-color (->rgb :white)})
       (colorize opts)
       (place opts))))

(defn code
  "A syntax-highlighted code block on a dark panel. Use `write` to type it on.
  :language :clojure (default), :python, :kotlin, :java or :javascript."
  ([src] (code src {}))
  ([src {:keys [language font-size] :or {language :clojure font-size 28} :as opts}]
   (-> (merge base {:kind :code :code src :language language :font-size font-size
                    :stroke-color (->rgb :white) :fill-color (->rgb :white)})
       (place opts))))

(defn- recolor-all [m opts]
  (if (= :group (:kind m))
    (update m :children (fn [cs] (mapv #(recolor-all % opts) cs)))
    (colorize m opts)))

(defn group
  "Treat several mobjects as one (Manim's VGroup). Animations on the group
  move, fade, colour or create all children together."
  ([children] (group children {}))
  ([children opts]
   (-> (merge base {:kind :group :children (vec children)})
       (recolor-all (select-keys opts [:color :stroke :fill]))
       (place opts))))

(defn axes
  "Coordinate axes with ticks, centred on the origin like Manim's Axes.
  :x [-6 6] :y [-3.5 3.5] ranges; :z [-3 3] for 3D. :x-length / :y-length set
  the drawn size (default 1 unit per step); :step [1 1] tick spacing;
  :numbers true labels the ticks. Use `plot-on` and `c2p` to draw in its coordinates."
  ([] (axes {}))
  ([{:keys [x y z color tick x-length y-length step numbers]
     :or {x [-6 6] y [-3.5 3.5] color :grey tick 0.1 step [1 1]} :as opts}]
   (let [[x0 x1] x [y0 y1] y [sx sy] step
         ux (if x-length (/ x-length (- x1 x0)) 1)
         uy (if y-length (/ y-length (- y1 y0)) 1)
         spec {:x x :y y :ux ux :uy uy :xc (if x-length (/ (+ x0 x1) 2) 0) :yc (if y-length (/ (+ y0 y1) 2) 0)}
         p  (fn [[cx cy cz]] [(* ux (- cx (:xc spec))) (* uy (- cy (:yc spec))) (or cz 0)])
         w  {:color color :stroke-width 2}
         ticks (fn [lo hi st] (for [i (range (* st (js/Math.ceil (/ lo st))) (+ hi 1e-9) st)
                                    :when (> (js/Math.abs i) 1e-9)] i))
         num  (fn [v] (if (== v (js/Math.round v)) (str (js/Math.round v)) (.toFixed v 1)))
         lines (concat
                [(line (p [x0 0]) (p [x1 0]) w)
                 (line (p [0 y0]) (p [0 y1]) w)]
                (when z [(line [0 0 (first z)] [0 0 (second z)] w)])
                (for [i (ticks x0 x1 sx)] (line (p [i (- (/ tick uy))]) (p [i (/ tick uy)]) w))
                (for [i (ticks y0 y1 sy)] (line (p [(- (/ tick ux)) i]) (p [(/ tick ux) i]) w))
                (when z (for [i (ticks (first z) (second z) 1)] (line [(- tick) 0 i] [tick 0 i] w)))
                (when numbers                     ; true, or {:x step :y step}
                  (let [nx (if (map? numbers) (:x numbers) sx)          ; a step, or a list [2 3]
                        ny (if (map? numbers) (:y numbers) sy)
                        at (fn [n lo hi] (if (sequential? n) n (ticks lo hi n)))]
                    (concat
                     (when nx (for [i (at nx x0 x1)] (text (num i) {:font-size 20 :at (mapv + (p [i 0]) [0 -0.35 0])})))
                     (when ny (for [i (at ny y0 y1)] (text (num i) {:font-size 20 :at (mapv + (p [0 i]) [-0.4 0 0])})))))))]
     (assoc (group lines (dissoc opts :color)) :axes spec))))

(defn c2p
  "Coordinates [x y] on axes `ax` -> scene point (Manim's coords_to_point)."
  [ax [x y z]]
  (let [{:keys [ux uy xc yc]} (:axes ax) [px py pz] (:pos ax)]
    [(+ px (* ux (- x xc))) (+ py (* uy (- y yc))) (+ pz (or z 0))]))

(defn plot-on
  "Plot y = (f x) in the coordinates of axes `ax` (Manim's axes.plot).
  :x-range [x0 x1] defaults to the whole axis."
  ([ax f] (plot-on ax f {}))
  ([ax f {:keys [x-range] :as opts}]
   (let [[x0 x1] (or x-range (:x (:axes ax)))]
     (path (for [i (range 600)] (let [x (g/lerp x0 x1 (/ i 599))] (c2p ax [x (f x)])))
           (merge {:color :blue} (dissoc opts :x-range))))))
