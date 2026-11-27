(ns clanim.layout
  "Manim-style positioning: bounding boxes, next-to, arrange, to-edge, to-corner.
  These take a mobject and return it moved (they are not animations), so use
  them when building a scene: (next-to (text \"label\") dot :down).

  Directions: :up :down :left :right, corners :ul :ur :dl :dr, or a vector [dx dy].
  Text size is estimated (about 0.6 em per character), so text layout is close,
  not exact."
  (:require [clojure.string :as str]
            [clanim.geom :as g]))

(def frame-height 8)
(def frame-width (* 8 (/ 16 9)))   ; 16:9 frame, like Manim

(def formats
  "Frame sizes in scene units: 16:9, 9:16 (phones, YouTube Shorts) and 1:1."
  {:landscape [frame-width 8] :vertical [8 frame-width] :square [8 8]})

(defonce ^{:doc "The format scenes are being built for (edges, titles); see use-format!."}
  current-format (atom :landscape))

(defn use-format!
  "Build the next scenes for :landscape (default), :vertical or :square."
  [fmt]
  (when-not (formats fmt) (throw (ex-info (str "unknown format " fmt "; use :landscape, :vertical or :square") {})))
  (reset! current-format fmt))

(defn frame-size "[width height] of the current format." [] (formats @current-format))

(def directions
  {:up [0 1] :down [0 -1] :left [-1 0] :right [1 0]
   :ul [-1 1] :ur [1 1] :dl [-1 -1] :dr [1 -1] :center [0 0]})

(defn- dir-vec [d] (if (keyword? d) (directions d) (vec (take 2 d))))

;; --- bounding boxes -------------------------------------------------------------
(declare world-points)

(defn- text-box [{:keys [kind font-size] :as m}]
  (let [src   (if (= kind :code) (:code m) (:text m))
        lines (str/split (or src "") #"\n" -1)
        em    (* font-size 0.0125)
        pad   (if (= kind :code) (* 0.6 em) 0)
        w     (+ (* 0.6 em (apply max 1 (map count lines))) (* 2 pad))
        h     (+ (* 1.3 em (count lines)) (* 2 pad))]
    [[(- (/ w 2)) (- (/ h 2)) 0] [(/ w 2) (/ h 2) 0]]))

(defn- local-points [m]
  (case (:kind m)
    :curve   (:points m)
    :surface (:verts m)
    (:text :code) (let [[[x0 y0] [x1 y1]] (text-box m)] [[x0 y0 0] [x1 y1 0] [x0 y1 0] [x1 y0 0]])
    :group   (mapcat world-points (:children m))
    []))

(defn- to-world [{:keys [pos scale rot]} [x y z]]
  (let [rz (nth rot 2) c (js/Math.cos rz) s (js/Math.sin rz)
        [px py pz] pos]
    [(+ px (* scale (- (* c x) (* s y)))) (+ py (* scale (+ (* s x) (* c y)))) (+ pz (* scale z))]))

(defn world-points [m] (map #(to-world m %) (local-points m)))

(defn bbox
  "[[x0 y0] [x1 y1]] of a mobject in scene coordinates."
  [m]
  (let [ps (world-points m)]
    (if (empty? ps)
      (let [[x y] (:pos m)] [[x y] [x y]])
      [[(apply min (map first ps)) (apply min (map second ps))]
       [(apply max (map first ps)) (apply max (map second ps))]])))

(defn center [m] (let [[[x0 y0] [x1 y1]] (bbox m)] [(/ (+ x0 x1) 2) (/ (+ y0 y1) 2)]))
(defn width [m] (let [[[x0] [x1]] (bbox m)] (- x1 x0)))
(defn height [m] (let [[[_ y0] [_ y1]] (bbox m)] (- y1 y0)))

(defn edge-point
  "Point on the bounding box in direction d (:up -> top centre, :ur -> corner)."
  [m d]
  (let [[[x0 y0] [x1 y1]] (bbox m) [dx dy] (dir-vec d)]
    [(g/lerp x0 x1 (/ (inc dx) 2)) (g/lerp y0 y1 (/ (inc dy) 2))]))

;; --- moving ---------------------------------------------------------------------
(defn part
  "Child i of a group, placed in scene coordinates (so bbox, next-to and
  surrounding-rect work on it). For tex parts and group members."
  [m i]
  (let [c (get-in m [:children i]) s (:scale m)]
    (assoc c :pos (mapv + (:pos m) (mapv #(* s %) (:pos c))) :scale (* s (:scale c)))))

(defn shifted [m d] (update m :pos #(mapv + % (g/v3 d))))

(defn centered-at
  "Move m so its bounding-box centre is at p (Manim's move_to)."
  [m p]
  (shifted m (mapv - (take 2 p) (center m))))

(defn next-to
  "Place m beside `target` (a mobject or a point) in direction d, `buff` apart,
  centred on the other axis (Manim's next_to)."
  ([m target d] (next-to m target d {}))
  ([m target d {:keys [buff] :or {buff 0.25}}]
   (let [[dx dy] (dir-vec d)
         [tc tw th] (if (map? target)
                      [(center target) (width target) (height target)]
                      [(vec (take 2 target)) 0 0])
         [mw mh] [(width m) (height m)]
         goal [(+ (first tc) (* dx (+ (/ tw 2) buff (/ mw 2))))
               (+ (second tc) (* dy (+ (/ th 2) buff (/ mh 2))))]]
     (centered-at m goal))))

(defn to-edge
  "Push m to the frame edge in direction d, `buff` from it (Manim's to_edge)."
  ([m d] (to-edge m d {}))
  ([m d {:keys [buff] :or {buff 0.5}}]
   (let [[dx dy] (dir-vec d) [cx cy] (center m)
         [fw fh] (frame-size)
         hw (- (/ fw 2) buff (/ (width m) 2))
         hh (- (/ fh 2) buff (/ (height m) 2))]
     (centered-at m [(if (zero? dx) cx (* dx hw)) (if (zero? dy) cy (* dy hh))]))))

(defn to-corner
  "Push m to a frame corner (:ul :ur :dl :dr)."
  ([m corner] (to-corner m corner {}))
  ([m corner opts] (to-edge m corner opts)))

(defn arrange
  "Lay mobjects out in a row/column in direction d (default :right), `buff`
  apart, centred on :at (default the origin). Takes a seq or a group."
  ([ms] (arrange ms :right {}))
  ([ms d] (arrange ms d {}))
  ([ms d {:keys [buff at] :or {buff 0.25 at [0 0]}}]
   (if (= :group (:kind ms))
     (assoc ms :children (arrange (:children ms) d {:buff buff :at at}))
     (let [placed (reduce (fn [acc m] (conj acc (if (empty? acc) m (next-to m (peek acc) d {:buff buff}))))
                          [] ms)
           all    (mapcat world-points placed)
           [x0 x1] [(apply min (map first all)) (apply max (map first all))]
           [y0 y1] [(apply min (map second all)) (apply max (map second all))]
           off    (mapv - (take 2 at) [(/ (+ x0 x1) 2) (/ (+ y0 y1) 2)])]
       (mapv #(shifted % off) placed)))))

(defn align-to
  "Line m up with `target` on one side: (align-to m target :left)."
  [m target d]
  (let [[dx dy] (dir-vec d)
        [mx my] (edge-point m d)
        [tx ty] (if (map? target) (edge-point target d) target)]
    (shifted m [(if (zero? dx) 0 (- tx mx)) (if (zero? dy) 0 (- ty my))])))
