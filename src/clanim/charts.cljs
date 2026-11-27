(ns clanim.charts
  "Simple pictures for early maths: number lines, fractions and bar charts.

    (number-line {:x [-5 5]})                       ; works with c2p, like axes
    (fraction 3 4 {:style :pie})                    ; 3 of 4 parts filled
    (bar-chart [[\"A\" 3] [\"B\" 5] [\"C\" 2]])     ; transform it to new values"
  (:require [clanim.geom :as g]
            [clanim.color :refer [->rgb]]
            [clanim.shapes :as s]))

(defn- num-str [v] (if (== v (js/Math.round v)) (str (js/Math.round v)) (.toFixed v 1)))

(defn number-line
  "A number line from x0 to x1, :length 10 units long, ticks every :step (1) with
  numbers (:numbers false hides them), arrows at both ends. c2p works on it
  (y = 0 is the line), so dots and arrows can use its numbers."
  ([] (number-line {}))
  ([{:keys [x length step numbers color] :or {x [-5 5] length 10 step 1 numbers true color :white} :as opts}]
   (let [[x0 x1] x
         ux (/ length (- x1 x0)) xc (/ (+ x0 x1) 2)
         p  (fn [v] [(* ux (- v xc)) 0])
         w  {:color color :stroke-width 3}
         ticks (for [i (range (* step (js/Math.ceil (/ x0 step))) (+ x1 1e-9) step)] i)
         [ax] (p x0) [bx] (p x1)
         tip (fn [x dir] (s/polygon [[(+ x (* dir 0.25)) 0] [x 0.12] [x -0.12]] {:color color :fill-opacity 1 :stroke-width 1}))]
     (assoc (s/group (concat
                      [(s/line [(- ax 0.3) 0] [(+ bx 0.3) 0] w) (tip (+ bx 0.3) 1) (tip (- ax 0.3) -1)]
                      (for [i ticks] (s/line (mapv + (p i) [0 -0.15]) (mapv + (p i) [0 0.15]) w))
                      (when numbers
                        (for [i ticks] (s/text (num-str i) {:font-size 26 :color color :at (mapv + (p i) [0 -0.5])}))))
                     (dissoc opts :color :x))
            :axes {:x x :y [-1 1] :ux ux :uy 1 :xc xc :yc 0}))))

(defn fraction
  "n of d equal parts filled: a pie (:style :pie, :radius 1.5) or a bar
  (:style :bar, :width 4 :height 1). Options :color, :at."
  ([n d] (fraction n d {}))
  ([n d {:keys [style radius width height color] :or {style :pie radius 1.5 width 4 height 1 color :blue} :as opts}]
   (when-not (and (pos? d) (<= 0 n d)) (throw (ex-info (str "a fraction needs 0 <= " n " <= " d) {})))
   (let [part (fn [i] {:color color :stroke (->rgb :white) :stroke-width 3 :fill-opacity (if (< i n) 0.85 0)})]
     (s/group (if (= style :bar)
                (for [i (range d)]
                  (let [w (/ width d) x (- (* w (+ i 0.5)) (/ width 2))]
                    (s/rectangle (merge {:width w :height height :at [x 0]} (part i)))))
                (for [i (range d)]
                  (let [a0 (+ (/ g/pi 2) (- (* g/tau (/ i d)))) a1 (- a0 (/ g/tau d))
                        arc (for [k (range 33)] (let [t (g/lerp a0 a1 (/ k 32))] [(* radius (js/Math.cos t)) (* radius (js/Math.sin t))]))]
                    (if (= d 1)
                      (s/circle (merge {:radius radius} (part i)))
                      (s/polygon (cons [0 0] arc) (part i))))))
              (dissoc opts :color :radius :width :height :style)))))

(def ^:private bar-colors [:blue :yellow :green :red :purple :orange :teal :pink])

(defn bar-chart
  "Bars for [[label value] ...], :height 4 for the biggest, :width 8 in all, values
  shown above. Transform one bar chart into another with the same labels to
  animate new values. Options :color (one colour), :max (the value at full height), :at."
  ([items] (bar-chart items {}))
  ([items {:keys [height width color] full :max :or {height 4 width 8} :as opts}]
   (let [n (count items)
         top (or full (apply max 1e-9 (map second items)))
         slot (/ width n) bw (* 0.65 slot)
         x (fn [i] (- (* slot (+ i 0.5)) (/ width 2)))
         y0 (- (/ height 2))
         h (fn [v] (max 0.001 (* height (/ v top))))]
     (s/group (concat
               (for [[i [_ v]] (map-indexed vector items)]
                 (s/rectangle {:width bw :height (h v) :at [(x i) (+ y0 (/ (h v) 2))]
                               :color (or color (bar-colors (mod i (count bar-colors)))) :fill-opacity 0.8}))
               (for [[i [label]] (map-indexed vector items)]
                 (s/text (str label) {:font-size 28 :at [(x i) (- y0 0.4)]}))
               (for [[i [_ v]] (map-indexed vector items)]
                 (s/text (num-str v) {:font-size 26 :color :grey :at [(x i) (+ y0 (h v) 0.35)]})))
              (dissoc opts :color :height :width :max)))))
