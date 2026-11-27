(ns clanim.geom
  "Pure geometry on plain [x y z] vectors.")

(def pi js/Math.PI)
(def tau (* 2 pi))

(defn deg
  "Degrees -> radians, like Manim's `* DEGREES`."
  [d]
  (* d (/ pi 180)))

(defn v3
  "Pad [x y] to [x y 0]."
  [[x y z]]
  [(or x 0) (or y 0) (or z 0)])

(defn lerp [a b t] (+ a (* (- b a) t)))

(defn lerp-vec [u v t] (mapv #(lerp %1 %2 t) u v))

(defn dist [a b]
  (js/Math.sqrt (reduce + (map (fn [p q] (let [d (- q p)] (* d d))) a b))))

(declare resample-by-length)

(defn resample
  "Return n points along a path. closed? = the path returns to its first point.
  When the path has fewer corners than n, every original point is kept (so
  polygon corners stay sharp) and the rest are spread along each segment by
  length. Every curve gets the same n, so any curve can morph into any other."
  [pts closed? n]
  (let [path  (if closed? (conj (vec pts) (first pts)) (vec pts))
        segs  (dec (count path))
        slots (if closed? n (dec n))]                     ; points to place before the end
    (if (or (> segs slots) (< segs 1))
      (resample-by-length pts closed? n)
      (let [lens  (mapv dist path (rest path))
            total (reduce + lens)
            raw   (mapv #(if (pos? total) (* (- slots segs) (/ % total)) 0) lens)   ; extra points per segment
            base  (mapv #(js/Math.floor %) raw)
            left  (- slots segs (reduce + base))
            order (take left (sort-by #(- (base %) (raw %)) (range segs)))
            extra (reduce #(update %1 %2 inc) base order)]
        (cond-> (vec (mapcat (fn [k]
                               (let [c (inc (extra k))]
                                 (for [j (range c)] (lerp-vec (path k) (path (inc k)) (/ j c)))))
                             (range segs)))
          (not closed?) (conj (peek path)))))))

(defn- resample-by-length
  "n points evenly spaced by arc length (corners may be cut)."
  [pts closed? n]
  (let [path  (if closed? (conj (vec pts) (first pts)) (vec pts))
        lens  (mapv dist path (rest path))          ; length of each segment
        cum   (vec (reductions + 0 lens))           ; distance at each segment start
        total (peek cum)
        steps (if closed? n (dec n))                ; closed: don't repeat the start point
        last-seg (dec (count lens))]
    ;; one pass: the target distance only grows, so the segment index only moves forward
    (loop [i 0 k 0 out (transient [])]
      (if (= i n)
        (persistent! out)
        (let [d (* total (/ i steps))
              k (loop [k k] (if (and (< k last-seg) (> d (cum (inc k)))) (recur (inc k)) k))
              len (lens k)
              u (if (zero? len) 0 (/ (- d (cum k)) len))]
          (recur (inc i) k (conj! out (lerp-vec (path k) (path (inc k)) u))))))))

(defn arc-points
  "Points around a circle of radius r in the xy plane, starting at angle `start`."
  [r start n]
  (vec (for [i (range n)]
         (let [a (+ start (* tau (/ i n)))]
           [(* r (js/Math.cos a)) (* r (js/Math.sin a)) 0]))))

(defn rotate-seq
  "Cyclically shift a closed point list by k."
  [pts k]
  (let [n (count pts) k (mod k n)]
    (into (subvec pts k) (subvec pts 0 k))))

(defonce ^:private align-cache (js/WeakMap.))   ; from -> (WeakMap to -> result)

(defn best-alignment
  "Cyclic shift of `to` that best matches `from` point-for-point.
  Stops shapes twisting during a morph. During a transform the same pair is
  asked every frame, so results are cached by identity (WeakMap: no leak)."
  [from to]
  (let [^js inner (or (.get align-cache from)
                      (let [m (js/WeakMap.)] (.set align-cache from m) m))]
    (or (.get inner to)
        (let [cost (fn [k] (reduce + (map dist from (rotate-seq to k))))
              res  (rotate-seq to (apply min-key cost (range 0 (count to) 2)))]
          (.set inner to res)
          res))))
