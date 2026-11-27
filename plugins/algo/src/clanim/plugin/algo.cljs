(ns clanim.plugin.algo
  "Algorithm walkthroughs (LeetCode style): code with the current line
  highlighted, a variables box, and grids for BFS / path finding. Combine with
  the ds plugin (arrays, pointers, graphs).

    (:require [clanim.plugin.algo :as algo])

    (defscene trace
      (algo/code-panel :code \"lo, hi = 0, n - 1\\nwhile lo <= hi:\" {:language :python :at [-3.5 0]})
      (algo/vars :v {:lo 0 :hi 7} {:at [3 2]})
      (play (algo/line :code 1))
      (play (algo/line :code 2) (algo/set-var :v :lo 4)))"
  (:require [clojure.string :as str]
            [clanim.core :as m]
            [clanim.anim :as anim]
            [clanim.geom :as g]))

;; --- code with a moving line highlight ----------------------------------------------
(defn code-panel
  "Steps that show code with a (hidden) line highlight. Options: :language,
  :font-size 22, :at [x y]."
  ([id src] (code-panel id src {}))
  ([id src {:keys [language font-size at] :or {language :python font-size 22 at [0 0]}}]
   (let [cm    (m/code src {:language language :font-size font-size :at at})
         em    (* font-size 0.0125)
         lines (str/split src #"\n" -1)
         [[x0 _] [x1 y1]] (m/bbox cm)
         geo   {:top (- y1 (* 0.6 em)) :lh (* 1.3 em) :x0 x0 :x1 x1}]
     [(m/add id (assoc cm :algo geo))
      (m/add (keyword (name id) "bar")
             (assoc (m/rectangle {:width (- x1 x0 0.1) :height (* 1.3 em) :at [(/ (+ x0 x1) 2) (- (:top geo) (* 0.5 (:lh geo)))]
                                  :color :yellow :fill-opacity 0.18 :stroke-width 0 :z 5})
                    :opacity 0 :algo {:n (count lines)}))])))

(defn line
  "Move the highlight to line n (1-based) of a code panel."
  [id n]
  (let [bid (keyword (name id) "bar")]
    (m/animation
     (fn [s a]
       (let [{:keys [top lh]} (get-in s [:mobs id :algo])
             bar (get-in s [:mobs bid])]
         (if (and top bar)
           (let [y (- top (* (- n 0.5) lh)) [bx by] (:pos bar)]
             (assoc-in s [:mobs bid] (assoc bar :pos [bx (g/lerp by y a) 0] :opacity (g/lerp (:opacity bar) 1 a))))
           s))))))

(defn step
  "A step that highlights line n and plays animations with it."
  [code-id n & anims]
  (apply m/play {:run-time 0.6} (line code-id n) (remove nil? anims)))

;; --- variables box --------------------------------------------------------------------
(defn- var-text [k v at] (m/text (str (name k) " = " v) {:font-size 28 :at at :color "#9CDCFE"}))

(defn vars
  "Steps that show variables in a column: (vars :v {:lo 0 :hi 7} {:at [4 2]})."
  ([id kvs] (vars id kvs {}))
  ([id kvs {:keys [at] :or {at [4 2]}}]
   (for [[i [k v]] (map-indexed vector kvs)]
     (m/add (keyword (name id) (name k))
            (assoc (var-text k v [(first at) (- (second at) (* 0.55 i))]) :algo {:at [(first at) (- (second at) (* 0.55 i))]})))))

(defn set-var
  "Change a variable's shown value (it flashes yellow)."
  [id k v]
  (let [vid (keyword (name id) (name k))]
    (m/animation
     (fn [s a]
       (if-let [old (get-in s [:mobs vid])]
         (let [new (assoc (var-text k v (get-in old [:algo :at])) :algo (:algo old))
               m   (if (< a 0.5) old new)
               hot (- 1 (js/Math.abs (- (* 2 a) 1)))]
           (assoc-in s [:mobs vid] (update m :fill-color g/lerp-vec (m/rgb :yellow) hot)))
         s)))))

;; --- grids --------------------------------------------------------------------------------
(defn cell-id [id [r c]] (keyword (name id) (str "r" r "c" c)))

(defn- cell-pos [{:keys [rows cols cell at]} [r c]]
  [(+ (first at) (* cell (- c (/ (dec cols) 2)))) (- (second at) (* cell (- r (/ (dec rows) 2))))])

(defn grid
  "Steps that show a rows x cols grid. Options: :cell 0.6, :at [x y],
  :walls #{[r c] ...}, :labels {[r c] \"S\"}."
  [id rows cols {:keys [cell at walls labels] :or {cell 0.6 at [0 0] walls #{}}}]
  (let [g {:rows rows :cols cols :cell cell :at at}]
    [(m/add id (assoc (m/tracker 0) :algo g))
     (for [r (range rows) c (range cols)]
       (m/add (cell-id id [r c])
              (m/square {:side (* 0.94 cell) :at (cell-pos g [r c]) :stroke-width 1 :color "#3a4250"
                         :fill (if (walls [r c]) "#555d6b" "#0f172a") :fill-opacity 1})))
     (for [[rc txt] labels]
       (m/add (keyword (name id) (str "label-" (first rc) "-" (second rc)))
              (m/text txt {:font-size (* 45 cell) :at (cell-pos g rc) :z 2})))]))

(defn visit
  "Colour grid cells: (visit :g [[0 1] [1 1]] :teal)."
  [id cells color]
  (let [c (m/rgb color)]
    (m/animation
     (fn [s a]
       (reduce (fn [s rc] (update-in s [:mobs (cell-id id rc)] #(when % (update % :fill-color g/lerp-vec c a)))) s cells)))))

(defn bfs
  "Steps that run breadth-first search on a grid from `start` to `goal`
  (4 neighbours, walls blocked): each layer lights up, then the shortest path.
  Options: :walls (as given to grid), :run-time 0.35 per layer."
  [id rows cols start goal {:keys [walls run-time] :or {walls #{} run-time 0.35}}]
  (let [ok? (fn [[r c]] (and (< -1 r rows) (< -1 c cols) (not (walls [r c]))))
        nbrs (fn [[r c]] (filter ok? [[(dec r) c] [r (inc c)] [(inc r) c] [r (dec c)]]))
        [layers parent] (loop [frontier [start] seen #{start} parent {} layers []]
                          (if (or (empty? frontier) (seen goal) (some #{goal} frontier))
                            [(conj layers frontier) parent]
                            (let [nxt (distinct (for [p frontier n (nbrs p) :when (not (seen n))] n))
                                  parent (reduce (fn [pm n] (if (pm n) pm (assoc pm n (some #(when (some #{n} (nbrs %)) %) frontier)))) parent nxt)]
                              (recur nxt (into seen nxt) parent (conj layers frontier)))))
        path (when (parent goal) (reverse (take-while some? (iterate parent goal))))]
    (concat
     (for [layer layers] (m/play {:run-time run-time} (visit id layer "#1f6f78")))
     (when path [(m/play {:run-time 0.8} (visit id path :yellow))]))))

(m/register-plugin! 'clanim.plugin.algo
                    {'code-panel code-panel 'line line 'step step 'vars vars 'set-var set-var
                     'grid grid 'cell-id cell-id 'visit visit 'bfs bfs})
