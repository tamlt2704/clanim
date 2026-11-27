(ns clanim.boolean
  "Boolean operations on shapes (Manim's Union, Intersection, Difference,
  Exclusion), using the polygon-clipping library. Results are groups of filled
  pieces (with holes), centred on their own middle so scale and move-to work."
  (:require ["polygon-clipping" :as pc]
            [clanim.geom :as g]
            [clanim.shapes :as s]
            [clanim.layout :as layout]))

(defn- ->poly
  "A mobject (curve, or group of curves) as polygon-clipping input."
  [m]
  (let [curves (if (= :group (:kind m))
                 (for [c (:children m)] (assoc c :pos (mapv + (:pos m) (:pos c))))
                 [m])]
    (clj->js (for [c curves :when (:closed c)]
               (into [(mapv (fn [p] (vec (take 2 p))) (layout/world-points c))]
                     (for [h (:holes c)] (mapv (fn [[x y]] [(+ x (first (:pos c))) (+ y (second (:pos c)))]) h)))))))

(defn- ->group [result opts]
  (let [polys (js->clj result)
        pts   (mapcat first polys)
        [cx cy] (if (seq pts)
                  [(/ (+ (apply min (map first pts)) (apply max (map first pts))) 2)
                   (/ (+ (apply min (map second pts)) (apply max (map second pts))) 2)]
                  [0 0])
        local (fn [ring] (mapv (fn [[x y]] [(- x cx) (- y cy)]) (butlast ring)))]   ; drop the repeated end
    (s/group (for [[outer & holes] polys]
               (assoc (s/polygon (local outer) (merge {:fill-opacity 0.5} opts))
                      :holes (mapv #(g/resample (mapv g/v3 (local %)) true 64) holes)))
             {:at [cx cy]})))

(defn union        ([a b] (union a b {}))        ([a b opts] (->group (pc/union (->poly a) (->poly b)) opts)))
(defn intersection ([a b] (intersection a b {})) ([a b opts] (->group (pc/intersection (->poly a) (->poly b)) opts)))
(defn difference   ([a b] (difference a b {}))   ([a b opts] (->group (pc/difference (->poly a) (->poly b)) opts)))
(defn exclusion    ([a b] (exclusion a b {}))    ([a b opts] (->group (pc/xor (->poly a) (->poly b)) opts)))
