(ns clanim.svg
  "Pure SVG geometry: path data and transforms -> point contours.
  Used to turn MathJax output into curves, and usable for any SVG paths."
  (:require [clanim.geom :as g]))

;; --- affine transforms [a b c d e f] (SVG matrix order) -----------------------
(def identity-matrix [1 0 0 1 0 0])

(defn mul
  "m1 * m2 (apply m2 first)."
  [[a1 b1 c1 d1 e1 f1] [a2 b2 c2 d2 e2 f2]]
  [(+ (* a1 a2) (* c1 b2)) (+ (* b1 a2) (* d1 b2))
   (+ (* a1 c2) (* c1 d2)) (+ (* b1 c2) (* d1 d2))
   (+ (* a1 e2) (* c1 f2) e1) (+ (* b1 e2) (* d1 f2) f1)])

(defn apply-matrix [[a b c d e f] [x y]]
  [(+ (* a x) (* c y) e) (+ (* b x) (* d y) f)])

(defn- nums [s] (mapv js/parseFloat (re-seq #"-?\d*\.?\d+(?:e[-+]?\d+)?" s)))

(defn parse-transform
  "SVG transform attribute -> matrix. Supports translate, scale, matrix, rotate."
  [s]
  (reduce (fn [m [_ op args]]
            (let [[p q r t u v] (nums args)]
              (mul m (case op
                       "translate" [1 0 0 1 p (or q 0)]
                       "scale"     [p 0 0 (or q p) 0 0]
                       "matrix"    [p q r t u v]
                       "rotate"    (let [a (g/deg p) c (js/Math.cos a) sn (js/Math.sin a)]
                                     [c sn (- sn) c 0 0])
                       identity-matrix))))
          identity-matrix
          (re-seq #"(translate|scale|matrix|rotate)\s*\(([^)]*)\)" (or s ""))))

;; --- path data ------------------------------------------------------------------
(def ^:private curve-steps 8)

(defn- quad [p0 p1 p2]
  (for [i (range 1 (inc curve-steps))]
    (let [t (/ i curve-steps) u (- 1 t)]
      (mapv #(+ (* u u %1) (* 2 u t %2) (* t t %3)) p0 p1 p2))))

(defn- cubic [p0 p1 p2 p3]
  (for [i (range 1 (inc curve-steps))]
    (let [t (/ i curve-steps) u (- 1 t)]
      (mapv #(+ (* u u u %1) (* 3 u u t %2) (* 3 u t t %3) (* t t t %4)) p0 p1 p2 p3))))

(defn parse-path
  "Path data string -> vector of subpaths, each a vector of [x y] points.
  Handles M L H V C S Q T Z (absolute and relative); curves are flattened."
  [d]
  (let [tokens (re-seq #"[MmLlHhVvCcSsQqTtZzAa]|-?\d*\.?\d+(?:e[-+]?\d+)?" d)]
    (loop [ts tokens cmd nil cur [0 0] start [0 0] ctrl nil sub [] out []]
      (if (empty? ts)
        (if (> (count sub) 1) (conj out sub) out)
        (let [t (first ts)]
          (if (re-matches #"[A-Za-z]" t)
            (if (#{"Z" "z"} t)
              (recur (rest ts) t start start nil [] (if (> (count sub) 1) (conj out sub) out))
              (recur (rest ts) t cur start ctrl sub out))
            ;; numbers: consume the arguments for the current command
            (let [rel?  (= cmd (.toLowerCase cmd))
                  c     (.toUpperCase cmd)
                  n     ({"M" 2 "L" 2 "H" 1 "V" 1 "C" 6 "S" 4 "Q" 4 "T" 2 "A" 7} c)
                  args  (mapv js/parseFloat (take n ts))
                  ts'   (drop n ts)
                  [cx cy] cur
                  pt    (fn [i] (if rel? [(+ cx (args i)) (+ cy (args (inc i)))] [(args i) (args (inc i))]))
                  refl  (fn [] (if ctrl (mapv - (mapv * cur [2 2]) ctrl) cur))]
              (case c
                "M" (let [p (pt 0)]
                      (recur ts' (if rel? "l" "L") p p nil [p] (if (> (count sub) 1) (conj out sub) out)))
                "L" (let [p (pt 0)] (recur ts' cmd p start nil (conj sub p) out))
                "H" (let [p [(if rel? (+ cx (args 0)) (args 0)) cy]] (recur ts' cmd p start nil (conj sub p) out))
                "V" (let [p [cx (if rel? (+ cy (args 0)) (args 0))]] (recur ts' cmd p start nil (conj sub p) out))
                "Q" (let [c1 (pt 0) p (pt 2)] (recur ts' cmd p start c1 (into sub (quad cur c1 p)) out))
                "T" (let [c1 (refl) p (pt 0)] (recur ts' cmd p start c1 (into sub (quad cur c1 p)) out))
                "C" (let [c1 (pt 0) c2 (pt 2) p (pt 4)] (recur ts' cmd p start c2 (into sub (cubic cur c1 c2 p)) out))
                "S" (let [c1 (refl) c2 (pt 0) p (pt 2)] (recur ts' cmd p start c2 (into sub (cubic cur c1 c2 p)) out))
                "A" (let [p (if rel? [(+ cx (args 5)) (+ cy (args 6))] [(args 5) (args 6)])]   ; arcs: straight line
                      (recur ts' cmd p start nil (conj sub p) out))))))))))

;; --- contours -> filled shapes with holes -------------------------------------
(defn signed-area [pts]
  (/ (reduce + (map (fn [[x1 y1] [x2 y2]] (- (* x1 y2) (* x2 y1))) pts (concat (rest pts) [(first pts)]))) 2))

(defn inside? [[x y] pts]
  (let [edges (map vector pts (concat (rest pts) [(first pts)]))]
    (odd? (count (filter (fn [[[x1 y1] [x2 y2]]]
                           (and (not= (> y1 y) (> y2 y))
                                (< x (+ x1 (/ (* (- x2 x1) (- y y1)) (- y2 y1))))))
                         edges)))))

(defn group-contours
  "Split one glyph's subpaths into outlines and the holes inside them.
  Returns [{:outline pts :holes [pts ...]} ...]. Fonts wind holes the
  opposite way to outlines, so orientation decides which is which."
  [subpaths]
  (let [subpaths (filter #(> (count %) 2) subpaths)]
    (if (empty? subpaths)
      []
      (let [main  (apply max-key #(js/Math.abs (signed-area %)) subpaths)
            sign  (pos? (signed-area main))
            outer (filter #(= sign (pos? (signed-area %))) subpaths)
            holes (remove #(= sign (pos? (signed-area %))) subpaths)]
        (mapv (fn [o] {:outline o :holes (filterv #(inside? (first %) o) holes)}) outer)))))
