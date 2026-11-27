(ns clanim.plugin.ds
  "Data structures for clanim: array, stack, heap, tree and graph.

    (:require [clanim.plugin.ds :as ds])

    (defscene sorting
      (ds/array :a [5 2 8 1])            ; steps that show it
      (play (ds/highlight :a 0) (ds/highlight :a 1))
      (play (ds/swap :a 0 1))
      (play (ds/unhighlight :a 0) (ds/unhighlight :a 1)))

  Builders (array, stack, graph, tree, heap) return steps. Operations return
  animations for `play` (highlight, swap, push, ...) or steps (traverse, heap).
  Animations find elements by their current index in the scene, so they keep
  working after swaps, and seeking stays exact."
  (:refer-clojure :exclude [pop array])
  (:require [clojure.string :as str]
            [clanim.core :as m]
            [clanim.anim :as anim]
            [clanim.geom :as g]
            [clanim.script :as sc]))

(def palette {:cell "#0f172a" :line :white :hi :yellow :visit :green :edge :grey})

;; --- shared ----------------------------------------------------------------------
(defn- kid [id & parts] (keyword (name id) (apply str (map #(if (keyword? %) (name %) %) parts))))

(defn- box-cell [v pos {:keys [cell font]}]
  (m/group [(m/square {:side cell :color (palette :line) :fill (palette :cell) :fill-opacity 1 :stroke-width 3})
            (m/text (str v) {:font-size (or font (* 40 cell)) :z 1})]
           {:at pos}))

(defn- node-cell [v pos {:keys [r font]}]
  (m/group [(m/circle {:radius r :color (palette :line) :fill (palette :cell) :fill-opacity 1 :stroke-width 3})
            (m/text (str v) {:font-size (or font (* 60 r)) :z 1})]
           {:at pos}))

(defn- recolor-shape
  "Animate the shape (child 0) of element `eid` to a fill colour."
  [s eid color a]
  (if (get-in s [:mobs eid])
    (update-in s [:mobs eid :children 0] #(update % :fill-color g/lerp-vec (m/rgb color) a))
    s))

(defn- layout [s id] (get-in s [:mobs id :ds]))

(defn- at-index [s id i]
  (some (fn [[k mb]] (when (and (= id (get-in mb [:ds :of])) (= i (get-in mb [:ds :index]))) k)) (:mobs s)))

;; --- array -------------------------------------------------------------------------
(defn- slot [{:keys [at cell vertical]} i]
  (let [[x y] at] (if vertical [x (+ y (* i cell))] [(+ x (* i cell)) y])))

(defn array
  "Steps that show an array. Options: :at [x y] (centre), :cell 0.9, :indices true."
  ([id values] (array id values {}))
  ([id values {:keys [at cell indices] :or {at [0 0] cell 0.9 indices true} :as opts}]
   (let [n  (count values)
         x0 (- (first at) (* cell (/ (dec n) 2)))
         lay {:at [x0 (second at)] :cell cell :n n :next n :font (:font opts)}]
     [(m/add id (assoc (m/tracker 0) :ds lay))
      (for [[i v] (map-indexed vector values)]
        (m/add (kid id "e" i) (assoc (box-cell v (slot lay i) lay) :ds {:of id :index i :value v})))
      (when indices
        (for [i (range n)]
          (m/add (kid id "i" i) (m/text (str i) {:font-size 22 :color :grey
                                                  :at (mapv + (slot lay i) [0 (* -0.75 cell)])}))))])))

(defn highlight
  "Colour the element at index i (array, stack) or the node `i` (graph, tree)."
  ([id i] (highlight id i {}))
  ([id i {:keys [color] :or {color (palette :hi)}}]
   (m/animation (fn [s a] (recolor-shape s (or (at-index s id i) (kid id "n" i)) color a)))))

(defn unhighlight
  ([id i] (m/animation (fn [s a] (recolor-shape s (or (at-index s id i) (kid id "n" i)) (palette :cell) a)))))

(defn swap
  "Swap the elements at indices i and j, moving them along arcs."
  [id i j]
  (m/animation
   (fn [s a]
     (let [ei (at-index s id i) ej (at-index s id j) lay (layout s id)]
       (if-not (and ei ej lay)
         s
         (let [pi (slot lay i) pj (slot lay j)
               h  (if (>= a 1) 0 (* 0.9 (:cell lay) (js/Math.sin (* g/pi a))))
               move (fn [s e from to up]
                      (assoc-in s [:mobs e :pos] (g/v3 (mapv + (g/lerp-vec from to a) [0 (if up h (- h))]))))]
           (cond-> (-> s (move ei pi pj true) (move ej pj pi false))
             (>= a 1) (-> (assoc-in [:mobs ei :ds :index] j) (assoc-in [:mobs ej :ds :index] i)))))))))

(defn set-value
  "Change the value shown at index i."
  [id i v]
  (m/animation
   (fn [s a]
     (if-let [e (at-index s id i)]
       (let [lay (layout s id) old (get-in s [:mobs e])
             new (assoc (box-cell v (slot lay i) lay) :ds (assoc (:ds old) :value v))]
         (assoc-in s [:mobs e] (anim/lerp-mob old new a)))
       s))))

(defn pointer
  "Steps that add a labelled arrow above index i: (pointer :p :a 0 \"i\")."
  [pid id i label]
  [(m/always pid (fn [s _]
                   (when-let [lay (layout s id)]
                     (let [k (or (get-in s [:mobs (kid pid "at") :value]) i)
                           [x y] (slot lay k) c (:cell lay)]
                       (m/group [(m/arrow [x (+ y (* 1.5 c))] [x (+ y (* 0.6 c))] {:color :yellow :tip 0.2})
                                 (m/text label {:font-size 28 :color :yellow :at [x (+ y (* 1.8 c))]})])))))
   (m/add (kid pid "at") (m/tracker i))])

(defn move-pointer
  "Slide a pointer to index i."
  [pid i]
  (m/set-value (kid pid "at") i))

;; --- stack -------------------------------------------------------------------------
(defn stack
  "Steps that show a stack, bottom first, growing up. Options: :at [x y] (bottom), :cell 0.8."
  ([id values] (stack id values {}))
  ([id values {:keys [at cell] :or {at [0 -2.5] cell 0.8}}]
   (let [lay {:at at :cell cell :n (count values) :next (count values) :vertical true}]
     [(m/add id (assoc (m/tracker 0) :ds lay))
      (m/add (kid id "base") (m/line (mapv + at [(* -0.7 cell) (* -0.6 cell)]) (mapv + at [(* 0.7 cell) (* -0.6 cell)])
                                     {:color :grey}))
      (for [[i v] (map-indexed vector values)]
        (m/add (kid id "e" i) (assoc (box-cell v (slot lay i) lay) :ds {:of id :index i :value v})))])))

(defn push
  "Drop a new value onto the top of the stack."
  [id v]
  (m/animation
   (fn [s a]
     (if-let [{:keys [n next] :as lay} (layout s id)]
       (let [e   (kid id "e" next)
             top (slot lay n)
             el  (-> (box-cell v (mapv + top [0 (* 2 (:cell lay) (- 1 a))]) lay)
                     (assoc :opacity a :ds {:of id :index n :value v}))]
         (cond-> (assoc-in s [:mobs e] el)
           (>= a 1) (update-in [:mobs id :ds] assoc :n (inc n) :next (inc next))))
       s))))

(defn pop
  "Lift the top value off the stack."
  [id]
  (m/animation
   (fn [s a]
     (let [{:keys [n] :as lay} (layout s id)
           e (when (and lay (pos? n)) (at-index s id (dec n)))]
       (if-not e
         s
         (if (>= a 1)
           (-> s (update :mobs dissoc e) (update-in [:mobs id :ds] assoc :n (dec n)))
           (-> s
               (assoc-in [:mobs e :pos] (g/v3 (mapv + (slot lay (dec n)) [0 (* 2 (:cell lay) a)])))
               (assoc-in [:mobs e :opacity] (- 1 a)))))))))

;; --- graph -------------------------------------------------------------------------
(defn node-id "Id of node k in graph or tree `id`." [id k] (kid id "n" k))
(defn edge-id "Id of the edge a-b (sorted when undirected)." [id a b directed?]
  (let [[a b] (if (or directed? (neg? (compare (name a) (name b)))) [a b] [b a])]
    (kid id "edge-" a "-" b)))
(defn- weight-id [eid] (keyword (namespace eid) (str (name eid) "-w")))

(defn- circle-layout [ks [cx cy] r]
  (into {} (map-indexed (fn [i k] (let [t (+ (/ g/pi 2) (* g/tau (/ i (count ks))))]
                                    [k [(+ cx (* r (js/Math.cos t))) (+ cy (* r (js/Math.sin t)))]]))
                        ks)))

(defn- edge-mob [{:keys [pos directed r]} a b color]
  (let [pa (pos a) pb (pos b)
        d  (g/dist (g/v3 pa) (g/v3 pb))
        u  (mapv #(/ % (max d 1e-6)) (mapv - pb pa))
        p0 (mapv + pa (mapv * u [r r])) p1 (mapv - pb (mapv * u [r r]))]
    (if directed
      (m/arrow p0 p1 {:color color :stroke-width 3 :tip 0.22})
      (m/line p0 p1 {:color color :stroke-width 3}))))

(defn- weight-mob [{:keys [pos]} a b w]
  (let [pa (pos a) pb (pos b)
        mid (mapv #(/ % 2) (mapv + pa pb))
        [dx dy] (mapv - pb pa) l (max 1e-6 (js/Math.hypot dx dy))]
    (m/text (str w) {:font-size 26 :color "#FFD580" :z 2 :at (mapv + mid [(* 0.28 (/ (- dy) l)) (* 0.28 (/ dx l))])})))

(defn graph
  "Steps that show a graph.
    (graph :g {:nodes [:A :B :C] :edges [[:A :B 4] [:B :C]] :directed false})
  :nodes is a list (laid out on a circle) or a map {:A [x y]}. An edge is
  [from to] or [from to weight]. Options: :at [x y], :radius 2.5 (circle layout),
  :r 0.35 (node size)."
  ([id spec] (graph id spec {}))
  ([id {:keys [nodes edges directed]} {:keys [at radius r] :or {at [0 0] radius 2.5 r 0.35}}]
   (let [pos (if (map? nodes) nodes (circle-layout nodes at radius))
         lay {:pos pos :directed (boolean directed) :r r}]
     [(m/add id (assoc (m/tracker 0) :ds lay))
      (for [[a b w] edges]
        [(m/add (edge-id id a b directed) (edge-mob lay a b (palette :edge)))
         (when w (m/add (weight-id (edge-id id a b directed)) (weight-mob lay a b w)))])
      (for [[k p] pos]
        (m/add (node-id id k) (node-cell (name k) p {:r r})))])))

(defn highlight-node
  ([id k] (highlight-node id k {}))
  ([id k {:keys [color] :or {color (palette :hi)}}]
   (m/animation (fn [s a] (recolor-shape s (node-id id k) color a)))))

(defn unhighlight-node [id k] (highlight-node id k {:color (palette :cell)}))

(defn highlight-edge
  "Colour (and thicken) the edge a-b."
  ([id a b] (highlight-edge id a b {}))
  ([id a b {:keys [color] :or {color (palette :hi)}}]
   (m/animation
    (fn [s t]
      (let [dir (:directed (layout s id)) e (edge-id id a b dir)
            c (m/rgb color)
            paint (fn [mb] (-> mb (update :stroke-color g/lerp-vec c t) (update :fill-color g/lerp-vec c t)
                               (update :stroke-width g/lerp 6 t)))]
        (if-let [mb (get-in s [:mobs e])]
          (assoc-in s [:mobs e] (if (= :group (:kind mb)) (update mb :children #(mapv paint %)) (paint mb)))
          s))))))

(defn show-edge
  "Draw a new edge a-b, optionally with a weight."
  ([id a b] (show-edge id a b nil))
  ([id a b w]
   (m/animation
    (fn [s t]
      (if-let [lay (layout s id)]
        (let [e (edge-id id a b (:directed lay))]
          (cond-> (assoc-in s [:mobs e] (assoc (edge-mob lay a b (palette :edge)) :draw t))
            w (assoc-in [:mobs (weight-id e)] (assoc (weight-mob lay a b w) :opacity t))))
        s)))))

(defn set-weight
  "Show or change the weight on edge a-b."
  [id a b w]
  (m/animation
   (fn [s t]
     (if-let [lay (layout s id)]
       (let [wid (weight-id (edge-id id a b (:directed lay)))
             new (weight-mob lay a b w)]
         (assoc-in s [:mobs wid] (if-let [old (get-in s [:mobs wid])] (anim/lerp-mob old new t) (assoc new :opacity t))))
       s))))

(defn traverse
  "Steps that walk a path of nodes, lighting each node and the edge into it."
  ([id path] (traverse id path {}))
  ([id path {:keys [color run-time] :or {color (palette :visit) run-time 0.5}}]
   (cons (m/play {:run-time run-time} (highlight-node id (first path) {:color color}))
         (for [[a b] (partition 2 1 path)]
           (m/play {:run-time run-time} (highlight-edge id a b {:color color}) (highlight-node id b {:color color}))))))

;; --- tree --------------------------------------------------------------------------
(defn- tree-layout
  "[label & children] -> {label [x y]}, leaves spaced evenly, parents centred."
  [t {:keys [at dx dy]}]
  (let [leaves (atom 0)
        out (atom {})
        walk (fn walk [[k & kids] depth]
               (let [xs (if (seq kids) (mapv #(walk % (inc depth)) kids) [(swap! leaves inc)])
                     x  (/ (+ (first xs) (peek xs)) 2)]
                 (swap! out assoc k [x depth])
                 x))]
    (walk t 0)
    (let [cx (/ (inc @leaves) 2) [ax ay] at]
      (into {} (for [[k [x d]] @out] [k [(+ ax (* dx (- x cx))) (- ay (* dy d))]])))))

(defn- tree-edges [[k & kids]] (concat (for [[c] kids] [k c]) (mapcat tree-edges kids)))

(defn tree
  "Steps that show a tree: [:root [:a [:c] [:d]] [:b]] (labels must be unique).
  Options: :at [x y] (root), :dx 1.2 :dy 1.2 spacing, :r 0.35."
  ([id t] (tree id t {}))
  ([id t {:keys [at dx dy r] :or {at [0 2.5] dx 1.2 dy 1.2 r 0.35}}]
   (graph id {:nodes (tree-layout t {:at at :dx dx :dy dy}) :edges (tree-edges t)} {:r r})))

;; --- heap --------------------------------------------------------------------------
(defn- heap-pos [{:keys [at dx dy depth]} i]
  (let [level (js/Math.floor (js/Math.log2 (inc i)))
        first-i (dec (js/Math.pow 2 level))
        k (- i first-i) n (js/Math.pow 2 level)
        width (* dx (js/Math.pow 2 (dec depth)))
        [ax ay] at]
    [(+ ax (* width (- (/ (+ k 0.5) n) 0.5)) ) (- ay (* dy level))]))

(defn heap
  "Steps that show a binary heap and animate operations on it:
    (heap :h [5 3 8 1] [[:push 2] [:pop] [:push 9]])
  Values are inserted one by one (sifting up), then ops run. :max true for a
  max-heap. Options: :at [x y] (root), :dx 1.4 :dy 1.1, :r 0.35, :run-time 0.6."
  ([id values] (heap id values [] {}))
  ([id values ops] (heap id values ops {}))
  ([id values ops {:keys [at dx dy r max run-time] :or {at [0 2.5] dx 1.4 dy 1.1 r 0.35 run-time 0.6}}]
   (let [all-ops (concat (map (fn [v] [:push v]) values) ops)
         size-max (reduce (fn [[n mx] [op]] (let [n' (if (= op :push) (inc n) (dec n))] [n' (clojure.core/max mx n')]))
                          [0 0] all-ops)
         depth (inc (js/Math.floor (js/Math.log2 (clojure.core/max 1 (second size-max)))))
         lay  {:at at :dx dx :dy dy :depth depth}
         p    (fn [i] (heap-pos lay i))
         better? (fn [a b] (if max (> a b) (< a b)))
         vid  (fn [k] (kid id "v" k))
         eid  (fn [i] (kid id "edge" i))
         play (fn [& anims] (apply m/play {:run-time run-time} (remove nil? anims)))
         mv   (fn [e i] (m/move-to e (p i)))]
     (loop [[[op v] & more] all-ops heap [] k 0 steps [(m/add id (m/tracker 0))]]
       (if-not op
         steps
         (case op
           :push
           (let [i (count heap) e (vid k)
                 steps (conj steps
                             (m/add e (node-cell v (mapv + (p i) [0 0.6]) {:r r}))
                             (play (mv e i) (when (pos? i) (m/create (eid i) (m/line (p (quot (dec i) 2)) (p i) {:color :grey :z -1})))))
                 [heap steps] (loop [h (conj heap [e v]) i i st steps]          ; sift up
                                (let [par (quot (dec i) 2)]
                                  (if (and (pos? i) (better? (second (h i)) (second (h par))))
                                    (recur (assoc h i (h par) par (h i)) par
                                           (conj st (play (mv (first (h i)) par) (mv (first (h par)) i))))
                                    [h st])))]
             (recur more heap (inc k) steps))

           :pop
           (if (empty? heap)
             (recur more heap k steps)
             (let [last-i (dec (count heap))
                   [root-e] (heap 0)
                   steps (conj steps (play (m/indicate root-e)))
                   steps (conj steps (play (m/fade-out root-e {:shift [0 1]})
                                           (when (pos? last-i) (mv (first (heap last-i)) 0))
                                           (when (pos? last-i) (m/uncreate (eid last-i)))))
                   h (if (pos? last-i) (assoc (clojure.core/pop heap) 0 (heap last-i)) [])
                   [heap steps] (loop [h h i 0 st steps]                        ; sift down
                                  (let [l (inc (* 2 i)) rr (+ 2 (* 2 i))
                                        best (reduce (fn [b c] (if (and (< c (count h)) (better? (second (h c)) (second (h b)))) c b))
                                                     i [l rr])]
                                    (if (= best i)
                                      [h st]
                                      (recur (assoc h i (h best) best (h i)) best
                                             (conj st (play (mv (first (h i)) best) (mv (first (h best)) i)))))))]
               (recur more heap k steps)))))))))

(m/register-plugin! 'clanim.plugin.ds
                    {'array array 'highlight highlight 'unhighlight unhighlight 'swap swap 'set-value set-value
                     'pointer pointer 'move-pointer move-pointer 'stack stack 'push push 'pop pop
                     'graph graph 'tree tree 'heap heap 'node-id node-id 'edge-id edge-id
                     'highlight-node highlight-node 'unhighlight-node unhighlight-node
                     'highlight-edge highlight-edge 'show-edge show-edge 'set-weight set-weight 'traverse traverse})

;; --- clanim script commands ---------------------------------------------------------
;;   array 5 2 8 1 4 as a          highlight a 0 and 1 [green]   swap a 0 and 1
;;   set a 2 to 7                  sort a                         pointer j on a at 0
;;   move j to 3                   stack 3 7 as s                 push 9 onto s    pop s
;;   graph A-B 4, A-C 2, B-D as g  highlight g A   highlight g A-B   connect g C-D 3
;;   weight g A-B 9                walk g A C D                   heap 5 3 8 then pop, push 2
;;   tree as t:   (then the labels, indented under their parent)
(def ^:private stop-words #{"as" "at" "cell" "size" "then" "radius" "over" "slowly" "quickly" "color" "in" "onto" "on" "to" "from"})

(defn- value-of [w] (let [n (js/Number w)] (if (and (seq w) (js/isFinite n)) n w)))

(defn- values!
  "5 2 8, 1 -> [[5 2 8 1] rest]: words up to the first option word."
  [ts]
  (loop [ts ts out []]
    (let [t (first ts) w (sc/word t)]
      (cond
        (= "," (:p t)) (recur (rest ts) out)
        (and (:w t) (not (stop-words w)) (not (sc/color-words* w)) (not= "and" w)) (recur (rest ts) (conj out (value-of (:w t))))
        (= "and" w) (recur (rest ts) out)
        :else [out ts]))))

(defn- indices! [ts what]
  (let [[vs ts] (values! ts)]
    (when (or (empty? vs) (some #(not (integer? %)) vs)) (sc/fail (str "write the positions as numbers, like: " what " 0 and 1")))
    [vs ts]))

(defn- at-of [env o default] (if (vector? (:at o)) (vec (take 2 (sc/pt env (:at o)))) default))

(defn- structure [env o base kind fields]
  (let [[n env] (sc/new-name env o base)]
    [n (sc/define env n (merge {:kind kind :family true} fields))]))

(defn- array-verbs []
  {"highlight"   (fn [env ob ts]
                   (when (:w (first ts))
                     (when (number? (value-of (:w (first ts))))
                       (let [[is ts] (indices! ts "highlight a")
                             o (sc/opts! ts #{:color :over} "highlight")]
                         [env (sc/unit (for [i is] (highlight (:id ob) i (if (:color o) {:color (:color o)} {}))) (:over o 0.5))]))))
   "unhighlight" (fn [env ob ts]
                   (let [[is ts] (indices! ts "unhighlight a")
                         o (sc/opts! ts #{:over} "unhighlight")]
                     [env (sc/unit (for [i is] (unhighlight (:id ob) i)) (:over o 0.4))]))
   "swap"        (fn [env ob ts]
                   (let [[is ts] (indices! ts "swap a")
                         _ (when (not= 2 (count is)) (sc/fail "swap needs two positions: swap a 0 and 3"))
                         o (sc/opts! ts #{:over} "swap")
                         [i j] is]
                     [(update-in env [:objs (:name ob) :values] #(assoc % i (% j) j (% i)))
                      (sc/unit [(swap (:id ob) i j)] (:over o 0.7))]))
   "set"         (fn [env ob ts]
                   (let [[[i] ts] (indices! ts "set a")
                         _ (when-not (= "to" (sc/word (first ts))) (sc/fail "write: set a 2 to 7"))
                         [[v] ts] (values! (rest ts))
                         o (sc/opts! ts #{:over} "set")]
                     [(assoc-in env [:objs (:name ob) :values i] v)
                      (sc/unit [(set-value (:id ob) i v)] (:over o 0.5))]))
   "sort"        (fn [env ob ts]
                   (let [o (sc/opts! ts #{:over} "sort")
                         t (:over o 0.4) id (:id ob)
                         v (atom (:values ob)) n (count @v)
                         bigger? (fn [a b] (if (and (number? a) (number? b)) (> a b) (pos? (compare (str a) (str b)))))
                         steps (vec (concat
                                     (for [pass (range (dec n)) j (range (- n 1 pass))]
                                       (let [sw? (bigger? (@v j) (@v (inc j)))]
                                         (when sw? (swap! v assoc j (@v (inc j)) (inc j) (@v j)))
                                         [(m/play {:run-time t} (highlight id j) (highlight id (inc j)))
                                          (when sw? (m/play {:run-time t} (swap id j (inc j))))
                                          (m/play {:run-time (/ t 2)} (unhighlight id j) (unhighlight id (inc j)))]))
                                     [(apply m/play {:run-time 0.6} (for [i (range n)] (highlight id i {:color :green})))]))]
                     [(assoc-in env [:objs (:name ob) :values] @v) {:steps steps}]))})

(defn- script-array [env ts _]
  (let [[vs ts] (values! ts)
        _ (when (empty? vs) (sc/fail "array needs values: array 5 2 8 1"))
        o (sc/opts! ts #{:as :at :size} "array")
        [n env] (structure env o "array" :ds-array {:values vs :verbs (array-verbs)})]
    [env {:steps (array (sc/mob-id n) vs {:at (at-of env o [0 0]) :cell (:size o 0.9)})}]))

(defn- script-pointer [env ts _]
  (let [[pn ts] (sc/name! ts)
        _ (when-not (= "on" (sc/word (first ts))) (sc/fail "write: pointer j on a at 0"))
        [an ts] (sc/name! (rest ts))
        arr (sc/obj! env an)
        _ (when-not (= :ds-array (:kind arr)) (sc/fail (str "'" an "' is not an array")))
        ts (if (= "at" (sc/word (first ts))) (rest ts) ts)
        [[i] ts] (indices! ts "pointer j on a at")
        o (sc/opts! ts #{:color} "pointer")
        pid (sc/mob-id pn)
        env (sc/define env pn {:kind :ds-pointer :family true :before-hide [(m/stop-always pid)]
                               :verbs {"move" (fn [env _ ts]
                                                (let [ts (if (= "to" (sc/word (first ts))) (rest ts) ts)
                                                      [[k] ts] (indices! ts "move j to")
                                                      o (sc/opts! ts #{:over} "move")]
                                                  [env (sc/unit [(move-pointer pid k)] (:over o 0.4))]))}})]
    [env {:steps (pointer pid (:id arr) i pn)}]))

(defn- script-stack [env ts _]
  (let [[vs ts] (values! ts)
        o (sc/opts! ts #{:as :at :size} "stack")
        [n env] (structure env o "stack" :ds-stack {:verbs {"highlight" (get (array-verbs) "highlight")
                                                           "unhighlight" (get (array-verbs) "unhighlight")}})]
    [env {:steps (stack (sc/mob-id n) vs {:at (at-of env o [0 -2.5]) :cell (:size o 0.8)})}]))

(defn- stack! [env n]
  (let [ob (sc/obj! env n)] (when-not (= :ds-stack (:kind ob)) (sc/fail (str "'" n "' is not a stack"))) ob))

(defn- script-push [env ts _]
  (let [[[v] ts] (values! ts)
        _ (when-not (#{"onto" "on" "to"} (sc/word (first ts))) (sc/fail "write: push 9 onto s"))
        [sn ts] (sc/name! (rest ts))
        ob (stack! env sn)
        o (sc/opts! ts #{:over} "push")]
    [env (sc/unit [(push (:id ob) v)] (:over o 0.6))]))

(defn- script-pop [env ts _]
  (let [ts (if (= "from" (sc/word (first ts))) (rest ts) ts)
        [sn ts] (sc/name! ts)
        ob (stack! env sn)
        o (sc/opts! ts #{:over} "pop")]
    [env (sc/unit [(pop (:id ob))] (:over o 0.6))]))

(defn- edge-of [w]
  (when-let [[_ a arrow b] (and w (re-matches #"([^\s\->]+)(->|-)([^\s\->]+)" w))]
    [(keyword a) (keyword b) (= arrow "->")]))

(defn- graph-verbs []
  {"highlight"   (fn [env ob ts]
                   (let [w (:w (first ts)) o (sc/opts! (rest ts) #{:color :over} "highlight")
                         c (if (:color o) {:color (:color o)} {})]
                     (when w
                       [env (sc/unit [(if-let [[a b] (edge-of w)]
                                        (highlight-edge (:id ob) a b c)
                                        (highlight-node (:id ob) (keyword w) c))]
                                     (:over o 0.5))])))
   "unhighlight" (fn [env ob ts]
                   (let [[n ts] [(:w (first ts)) (rest ts)] o (sc/opts! ts #{:over} "unhighlight")]
                     [env (sc/unit [(if-let [[a b] (edge-of n)]
                                      (highlight-edge (:id ob) a b {:color (palette :edge)})
                                      (unhighlight-node (:id ob) (keyword n)))]
                                   (:over o 0.4))]))
   "connect"     (fn [env ob ts]
                   (let [[a b] (or (edge-of (:w (first ts))) (sc/fail "write: connect g A-B (and a weight if you like)"))
                         [[w] ts] (values! (rest ts))
                         o (sc/opts! ts #{:over} "connect")]
                     [env (sc/unit [(show-edge (:id ob) a b w)] (:over o 0.7))]))
   "weight"      (fn [env ob ts]
                   (let [[a b] (or (edge-of (:w (first ts))) (sc/fail "write: weight g A-B 9"))
                         [[w] ts] (values! (rest ts))
                         o (sc/opts! ts #{:over} "weight")]
                     [env (sc/unit [(set-weight (:id ob) a b w)] (:over o 0.5))]))
   "walk"        (fn [env ob ts]
                   (let [[ns ts] (values! ts)
                         o (sc/opts! ts #{:color :over} "walk")]
                     (when (< (count ns) 2) (sc/fail "write the path: walk g A B C"))
                     [env {:steps (traverse (:id ob) (map #(keyword (str %)) ns)
                                            (cond-> {:run-time (:over o 0.5)} (:color o) (assoc :color (:color o))))}]))})

(defn- script-graph [env ts _]
  (let [[edges ts] (loop [ts ts out []]
                     (let [t (first ts)]
                       (cond
                         (= "," (:p t)) (recur (rest ts) out)
                         (edge-of (:w t)) (let [[a b d] (edge-of (:w t))
                                                nxt (:w (second ts))
                                                w (when (and nxt (js/isFinite (js/Number nxt))) (value-of nxt))]
                                            (recur (drop (if w 2 1) ts) (conj out [a b w d])))
                         :else [out ts])))
        _ (when (empty? edges) (sc/fail "graph needs edges: graph A-B 4, B-C, C-A"))
        o (sc/opts! ts #{:as :at :radius} "graph")
        nodes (distinct (mapcat (fn [[a b]] [a b]) edges))
        [n env] (structure env o "graph" :ds-graph {:verbs (graph-verbs)})]
    [env {:steps (graph (sc/mob-id n) {:nodes nodes :edges (map (fn [[a b w]] (if w [a b w] [a b])) edges)
                                       :directed (boolean (some #(nth % 3) edges))}
                        {:at (at-of env o [0 0]) :radius (:radius o 2.5)})}]))

(defn- tree-of
  "Indented labels -> [:A [:B ...] ...]."
  [raw]
  (let [ls (for [l (str/split-lines raw) :when (not (str/blank? l))]
             [(count (re-find #"^ *" l)) (keyword (str/trim l))])
        build (fn build [ls]                      ; -> [nodes rest]
                (loop [ls ls out []]
                  (if-let [[ind k] (first ls)]
                    (let [[kids more] (split-with #(> (first %) ind) (rest ls))
                          [sub _] (build kids)]
                      (recur more (conj out (into [k] sub))))
                    [out nil])))
        [roots] (build ls)]
    (when (not= 1 (count roots)) (sc/fail "a tree needs one top label, with the others indented under it"))
    (first roots)))

(defn- script-tree [env ts raw]
  (when (str/blank? raw) (sc/fail "write the labels indented under `tree as t:`"))
  (let [o (sc/opts! ts #{:as :at} "tree")
        [n env] (structure env o "tree" :ds-graph {:verbs (graph-verbs)})]
    [env {:steps (tree (sc/mob-id n) (tree-of raw) {:at (at-of env o [0 2.6])})}]))

(defn- script-heap [env ts _]
  (let [[vs ts] (values! ts)
        [ops ts] (if (= "then" (sc/word (first ts)))
                   (loop [ts (rest ts) ops []]
                     (let [w (sc/word (first ts))]
                       (cond
                         (= "," (:p (first ts))) (recur (rest ts) ops)
                         (= "pop" w) (recur (rest ts) (conj ops [:pop]))
                         (= "push" w) (let [[[v] r] (values! (take 1 (rest ts)))] (recur (drop 2 ts) (conj ops [:push v])))
                         :else [ops ts])))
                   [[] ts])
        o (sc/opts! ts #{:as :at :over} "heap")
        [n env] (structure env o "heap" :ds-heap {})]
    [env {:steps (heap (sc/mob-id n) vs ops {:at (at-of env o [0 2.5]) :run-time (:over o 0.6)})}]))

(doseq [[verb f raw] [["array" script-array] ["pointer" script-pointer] ["stack" script-stack]
                      ["push" script-push] ["pop" script-pop] ["graph" script-graph]
                      ["tree" script-tree true] ["heap" script-heap]]]
  (sc/register-command! verb f {:raw raw}))
