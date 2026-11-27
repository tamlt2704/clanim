(ns clanim.annotate
  "Arrows, vectors, number planes, braces and highlight boxes."
  (:require [clanim.geom :as g]
            [clanim.shapes :as s]
            [clanim.layout :as layout]))

(defonce ^:private tex-fn (atom nil))
(defn set-tex-fn!
  "clanim.tex registers itself here, so annotate does not load MathJax."
  [f] (reset! tex-fn f))
(defn- resolve-tex [] (or @tex-fn (fn [s opts] (s/text s opts))))

(defn- unit [[x y]] (let [l (js/Math.hypot x y)] (if (zero? l) [1 0] [(/ x l) (/ y l)])))
(defn- add* [a b] (mapv + a b))
(defn- mul* [v k] (mapv #(* k %) v))

(defn- tip-at [end u size opts]
  (let [n [(- (second u)) (first u)]
        base (add* end (mul* u (- size)))]
    (s/polygon [end (add* base (mul* n (* 0.5 size))) (add* base (mul* n (* -0.5 size)))]
               (merge {:fill-opacity 1 :stroke-width 1} opts))))

(defn arrow
  "Arrow from `from` to `to` (Manim's Arrow). Options: :tip 0.3 (tip length),
  :buff 0 (gap at both ends), :double true for a tip at each end, plus colours."
  ([from to] (arrow from to {}))
  ([from to {:keys [tip buff double color stroke-width] :or {tip 0.3 buff 0 color :white stroke-width 4} :as opts}]
   (let [from (vec (take 2 from)) to (vec (take 2 to))
         u     (unit (mapv - to from))
         start (add* from (mul* u buff))
         end   (add* to (mul* u (- buff)))
         len   (g/dist start end)
         size  (min tip (* 0.5 len))
         style {:color color :stroke-width stroke-width}
         shaft (s/line (if double (add* start (mul* u (* 0.9 size))) start)
                       (add* end (mul* u (* -0.9 size))) style)]
     (assoc (s/group (cond-> [shaft (tip-at end u size {:color color})]
                       double (conj (tip-at start (mul* u -1) size {:color color})))
                     (dissoc opts :tip :buff :double :color :stroke-width))
            :arrow {:start start :end end}))))

(defn double-arrow
  ([from to] (double-arrow from to {}))
  ([from to opts] (arrow from to (assoc opts :double true))))

(defn vector-arrow
  "Arrow from the origin to `to` (Manim's Vector)."
  ([to] (vector-arrow to {}))
  ([to opts] (arrow [0 0] to (merge {:color :yellow} opts))))

(defn number-plane
  "Background grid with axes (Manim's NumberPlane)."
  ([] (number-plane {}))
  ([{:keys [x y color] :or {x [-8 8] y [-5 5] color "#29ABCA"} :as opts}]
   (let [[x0 x1] x [y0 y1] y
         grid {:color color :stroke-width 2 :opacity 0.6}
         axis {:color :white :stroke-width 2}]
     (s/group (concat
               (for [i (range (js/Math.ceil x0) (inc (js/Math.floor x1))) :when (not= i 0)]
                 (s/line [i y0] [i y1] grid))
               (for [j (range (js/Math.ceil y0) (inc (js/Math.floor y1))) :when (not= j 0)]
                 (s/line [x0 j] [x1 j] grid))
               [(s/line [x0 0] [x1 0] axis) (s/line [0 y0] [0 y1] axis)])
              (dissoc opts :x :y :color)))))

(defn axis-labels
  "Labels at the ends of the axes (Manim's get_axis_labels). Labels are
  mobjects or strings (rendered as LaTeX). Returns a group."
  ([ax] (axis-labels ax "x" "y"))
  ([ax x-label y-label]
   (let [{:keys [x y]} (:axes ax)
         c2p   (fn [p] (s/c2p ax p))
         ->m   (fn [l] (if (string? l) ((resolve-tex) l {:font-size 36}) l))]
     (s/group [(layout/next-to (->m x-label) (c2p [(second x) 0]) :ur {:buff 0.15})
               (layout/next-to (->m y-label) (c2p [0 (second y)]) :ur {:buff 0.15})]))))

(defn vertical-line
  "Dashed line from the x axis up to the graph of f at x (Manim's get_vertical_line)."
  ([ax x f] (vertical-line ax x f {}))
  ([ax x f {:keys [dashed] :or {dashed true} :as opts}]
   ((if dashed s/dashed-line s/line) (s/c2p ax [x 0]) (s/c2p ax [x (f x)])
    (merge {:color :yellow} (dissoc opts :dashed)))))

(defn riemann-rects
  "Riemann rectangles under f on axes `ax` (Manim's get_riemann_rectangles).
  Options: :x-range [a b], :dx 0.1, :color, :fill-opacity."
  ([ax f] (riemann-rects ax f {}))
  ([ax f {:keys [x-range dx] :or {dx 0.1} :as opts}]
   (let [[a b] (or x-range (:x (:axes ax)))]
     (s/group (for [x (range a (- b 1e-9) dx)]
                (let [[x0 y0] (s/c2p ax [x 0]) [x1 y1] (s/c2p ax [(+ x dx) (f x)])]
                  (s/polygon [[x0 y0] [x1 y0] [x1 y1] [x0 y1]]
                             (merge {:color :blue :fill-opacity 0.5 :stroke-width 1} (dissoc opts :x-range :dx)))))))))

(defn area
  "Shaded area under f between x = a and b, or between f and :bounded-by g
  (Manim's get_area)."
  ([ax f [a b]] (area ax f [a b] {}))
  ([ax f [a b] {:keys [bounded-by] :as opts}]
   (let [xs   (map #(g/lerp a b (/ % 100)) (range 101))
         top  (map #(s/c2p ax [% (f %)]) xs)
         bot  (map #(s/c2p ax [% (if bounded-by (bounded-by %) 0)]) (reverse xs))]
     (s/polygon (concat top bot) (merge {:color :grey :fill-opacity 0.5 :stroke-width 0} (dissoc opts :bounded-by))))))

(defn surrounding-rect
  "A rectangle around a mobject (Manim's SurroundingRectangle)."
  ([m] (surrounding-rect m {}))
  ([m {:keys [buff] :or {buff 0.2} :as opts}]
   (let [[[x0 y0] [x1 y1]] (layout/bbox m)]
     (s/rectangle (merge {:width (+ (- x1 x0) (* 2 buff)) :height (+ (- y1 y0) (* 2 buff))
                          :at [(/ (+ x0 x1) 2) (/ (+ y0 y1) 2)] :color :yellow}
                         (dissoc opts :buff))))))

(defn brace-between
  "A curly brace from p to q, its tip pointing to the left of the direction
  p -> q (counter-clockwise). Remembers its tip for `brace-label`."
  ([p q] (brace-between p q {}))
  ([p q {:keys [buff] :or {buff 0.2} :as opts}]
   (let [p (vec (take 2 p)) q (vec (take 2 q))
         d (mapv - q p) len (js/Math.hypot (first d) (second d))
         u (unit d) n [(- (second u)) (first u)]
         r (min 0.15 (/ len 8))
         arc (fn [cx cy a0 a1] (for [i (range 9)] (let [a (g/lerp a0 a1 (/ i 8))]
                                                    [(+ cx (* r (js/Math.cos a))) (+ cy (* r (js/Math.sin a)))])))
         h (/ len 2)
         half (concat (arc r 0 g/pi (/ g/pi 2)) (arc (- h r) (* 2 r) (- (/ g/pi 2)) 0))
         local (concat half (reverse (map (fn [[x y]] [(- len x) y]) half)))
         origin (add* p (mul* n buff))
         world (map (fn [[x y]] (add* origin (add* (mul* u x) (mul* n y)))) local)]
     (assoc (s/path world (merge {:color :white :stroke-width 3} (dissoc opts :buff)))
            :brace {:tip (add* origin (add* (mul* u h) (mul* n (* 2 r)))) :normal n}))))

(defn brace
  "A brace along one side of a mobject's bounding box: :down (default), :up,
  :left or :right (Manim's Brace)."
  ([m] (brace m :down {}))
  ([m side] (brace m side {}))
  ([m side opts]
   (let [[[x0 y0] [x1 y1]] (layout/bbox m)
         [p q] (case side
                 :down  [[x1 y0] [x0 y0]]
                 :up    [[x0 y1] [x1 y1]]
                 :left  [[x0 y0] [x0 y1]]
                 :right [[x1 y1] [x1 y0]])]
     (brace-between p q opts))))

(defn brace-label
  "Put a label (a mobject or a string, turned into text) at a brace's tip."
  ([b label] (brace-label b label {}))
  ([b label {:keys [buff] :or {buff 0.2} :as opts}]
   (let [m (if (string? label) (s/text label (merge {:font-size 32} (dissoc opts :buff))) label)
         {:keys [tip normal]} (:brace b)
         [nx ny] normal
         half (+ (* (js/Math.abs nx) (/ (layout/width m) 2)) (* (js/Math.abs ny) (/ (layout/height m) 2)))]
     (layout/centered-at m (add* tip (mul* normal (+ buff half)))))))
