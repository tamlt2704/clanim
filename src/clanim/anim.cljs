(ns clanim.anim
  "Manim-style animations, as pure functions of time.

  The scene state is a map
    {:mobs   {id mobject}
     :camera {:projection :ortho|:persp :phi :theta :zoom :center [x y z] :fov}}

  An animation is a map {:f (fn [state alpha] state') :rate :smooth}.
  alpha is eased progress 0..1 and `state` is the state when the step began.

  A scene is a list of steps, built with `play`, `wait`, `add`, `remove-mob`
  and `set-camera`:
    (scene
      (play (create :c (circle)))
      (play {:run-time 2} (transform :c (square)) (shift :c [2 0]))
      (wait 1))

  `state-at` computes the state at any time t, so you can jump anywhere instantly."
  (:require [clanim.geom :as g]
            [clanim.rate :as rate]
            [clanim.color :refer [->rgb]]))

;; Camera angles follow Manim: phi = angle down from the +z axis,
;; theta = angle around it. phi 0, theta -90deg is the flat 2D view.
(def default-camera
  {:projection :ortho :phi 0 :theta (- (/ g/pi 2)) :zoom 1 :center [0 0 0] :fov 30})

(def default-light {:pos [-7 -9 10] :intensity 2.2 :ambient 0.9})   ; Manim's default light source

(def empty-state {:mobs {} :camera default-camera :light default-light :always [] :traces []
                  :background [0 0 0]})

(def camera-id
  "Pass to `always` to recompute the camera every frame (Manim's camera updaters)."
  :clanim.anim/camera)

;; ---------------------------------------------------------------
;; Helpers
;; ---------------------------------------------------------------
(defn anim
  "Wrap an update fn (fn [state alpha] state') as an animation."
  ([f] (anim f {}))
  ([f opts] (merge {:f f :rate :smooth} opts)))

(defn- mob [s id] (get-in s [:mobs id]))
(defn- put-mob [s id m] (assoc-in s [:mobs id] m))
(defn- drop-mob [s id] (update s :mobs dissoc id))
(defn- update-mob [s id f] (if (mob s id) (update-in s [:mobs id] f) s))

(defn- recolor [m c a]
  (cond-> m
    (:stroke-color m) (update :stroke-color g/lerp-vec c a)
    (:fill-color m)   (update :fill-color g/lerp-vec c a)
    (:children m)     (update :children (fn [cs] (mapv #(recolor % c a) cs)))))

(def ^:private vec-keys [:stroke-color :fill-color :pos :rot])
(def ^:private num-keys [:stroke-width :fill-opacity :opacity :scale])

(defn- lerp-fields [m target a]
  (let [both? #(and (contains? m %) (contains? target %))]
    (as-> m m
      (reduce (fn [m k] (if (both? k) (update m k g/lerp-vec (get target k) a) m)) m vec-keys)
      (reduce (fn [m k] (if (both? k) (update m k g/lerp (get target k) a) m)) m num-keys))))

(defn lerp-mob
  "Morph mobject m towards target by a (0..1). Shapes of the same kind morph
  point by point; anything else cross-fades."
  [m target a]
  (let [km (:kind m) kt (:kind target)
        same? (fn [k] (= (count (get m k)) (count (get target k))))]
    (cond
      (>= a 1) target

      (= km kt :curve)
      (let [n  (count (:points m))
            tp (if (= n (count (:points target)))           ; different detail: resample
                 (:points target)
                 (g/resample (:points target) (:closed target) n))
            to (if (and (:closed m) (:closed target))
                 (g/best-alignment (:points m) tp)
                 tp)]
        (cond-> (assoc (lerp-fields m target a)
                       :points (mapv #(g/lerp-vec %1 %2 a) (:points m) to)
                       :closed (and (:closed m) (:closed target)))
          (or (:holes m) (:holes target))                   ; glyph holes: morph when they match
          (assoc :holes (let [hm (:holes m) ht (:holes target)]
                          (if (= (map count hm) (map count ht))
                            (mapv (fn [p q] (mapv #(g/lerp-vec %1 %2 a) p q)) hm ht)
                            (if (< a 0.5) hm ht))))))

      (and (= km kt :surface) (same? :verts))
      (assoc (lerp-fields m target a)
             :verts (mapv #(g/lerp-vec %1 %2 a) (:verts m) (:verts target)))

      (= km kt :group)                                       ; pair children; extras fade
      (let [cm (:children m) ct (:children target) n (min (count cm) (count ct))]
        (assoc (lerp-fields m target a)
               :children (vec (concat
                               (map #(lerp-mob %1 %2 a) cm ct)
                               (map #(update % :opacity * (- 1 a)) (drop n cm))
                               (map #(update % :opacity * a) (drop n ct))))))

      (= km kt :view)
      (let [cm (:camera m) ct (:camera target)
            cam (reduce (fn [c k] (let [x (get cm k) y (get ct k)]
                                    (if (and x y) (assoc c k (if (vector? x) (g/lerp-vec x y a) (g/lerp x y a))) c)))
                        (assoc cm :projection (if (< a 0.5) (:projection cm) (:projection ct)))
                        [:phi :theta :zoom :fov :center])]
        (assoc (lerp-fields m target a)
               :display (g/lerp-vec (:display m) (:display target) a)
               :camera cam))

      (= km kt :zoom)
      (assoc (lerp-fields m target a)
             :frame (g/lerp-vec (:frame m) (:frame target) a)
             :display (g/lerp-vec (:display m) (:display target) a))

      (and (= km kt) (#{:text :code} km) (= (:text m) (:text target)) (= (:code m) (:code target)))
      (lerp-fields m target a)

      :else                                  ; cross-fade
      (if (< a 0.5)
        (update m :opacity * (- 1 (* 2 a)))
        (update target :opacity * (- (* 2 a) 1))))))

(defn- glyph-sig
  "A glyph's shape, ignoring where it is: 12 points around its outline, relative
  to its own box and rounded, plus its holes. Same glyph, same signature."
  [{:keys [points holes kind children] :as m}]
  (if (= kind :group)
    (str "g" (count children) (apply str (map glyph-sig children)))
    (when (seq points)
      (let [xs (map first points) ys (map second points)
            x0 (apply min xs) y0 (apply min ys)
            w (max 1e-6 (- (apply max xs) x0)) h (max 1e-6 (- (apply max ys) y0))
            n (count points)]
        (str (count holes) ":" (js/Math.round (* 10 (/ w h))) ":"
             (apply str (for [i (range 0 n (max 1 (quot n 12)))
                              :let [[x y] (nth points i)]]
                          (str (js/Math.round (* 8 (/ (- x x0) w))) (js/Math.round (* 8 (/ (- y y0) h)))))))))))

(defn match-lerp
  "Morph group m into group target, pairing children of the same shape (in order):
  pairs move into place, the rest fade out or in. Like Manim's TransformMatchingTex."
  [m target a]
  (if-not (and (= :group (:kind m) (:kind target)))
    (lerp-mob m target a)
    (if (>= a 1)
      target
      (let [cm (:children m) ct (:children target)
            sigs (mapv glyph-sig cm)
            pairs (loop [j 0 used #{} out []]                 ; target child j -> source child i or nil
                    (if (= j (count ct))
                      out
                      (let [sj (glyph-sig (ct j))
                            i (first (filter #(and (not (used %)) (= sj (sigs %))) (range (count cm))))]
                        (recur (inc j) (if i (conj used i) used) (conj out i)))))
            used (set (remove nil? pairs))
            ;; children live in their group's frame: express source children in the target's frame
            dp (mapv - (:pos m) (:pos target))
            in-target (fn [c] (update c :pos #(mapv + % dp)))]
        (assoc (lerp-fields m target a)
               :pos (:pos target)
               :children (vec (concat
                               (map-indexed (fn [j i]
                                              (if i
                                                (lerp-mob (in-target (cm i)) (ct j) a)
                                                (update (ct j) :opacity * a)))
                                            pairs)
                               (for [i (range (count cm)) :when (not (used i))]
                                 (update (in-target (cm i)) :opacity * (- 1 a))))))))))

(defn transform-matching
  "Like transform, but parts that are the same shape in both (the = sign, an x^2)
  move to their new place instead of morphing into something else (Manim's
  TransformMatchingTex / TransformMatchingShapes). For formulas and groups."
  [id target]
  (anim (fn [s a] (update-mob s id #(match-lerp % target a)))))

(defn replacement-transform
  "Morph `from-id` into `target`, which then stays as `to-id` (Manim's
  ReplacementTransform): afterwards `from-id` is gone and `to-id` is on screen."
  [from-id to-id target]
  (anim (fn [s a]
          (if (>= a 1)
            (-> s (drop-mob from-id) (put-mob to-id target))
            (update-mob s from-id #(lerp-mob % target a))))))

(defn with-rate
  "Give one animation its own easing: (with-rate (shift :c [2 0]) :linear)."
  [an r]
  (assoc an :rate r))

;; ---------------------------------------------------------------
;; Mobject animations
;; ---------------------------------------------------------------
(defn create
  "Draw progressively (Manim's Create). Curves trace their outline, then fill;
  text types on; surfaces fade in. Pass `mob` to add it, or omit if already added."
  ([id] (create id nil))
  ([id m]
   (anim (fn [s a]
           (if-let [m (or m (mob s id))]
             (put-mob s id (assoc m :draw a))
             s)))))

(defn write
  "Manim's Write. Same as `create`; reads better for text."
  ([id] (create id))
  ([id m] (create id m)))

(defn uncreate [id]
  (anim (fn [s a]
          (if (>= a 1)
            (drop-mob s id)
            (update-mob s id #(assoc % :draw (- 1 a)))))))

(defn fade-in
  "Fade in. Optional {:shift [dx dy dz]} slides it in from that offset."
  ([id m] (fade-in id m {}))
  ([id m {:keys [shift]}]
   (anim (fn [s a]
           (let [m (update (or m (mob s id)) :opacity * a)
                 m (if shift
                     (assoc m :pos (g/lerp-vec (mapv - (:pos m) (g/v3 shift)) (:pos m) a))
                     m)]
             (put-mob s id m))))))

(defn fade-out
  "Fade out and remove. Optional {:shift [dx dy]} slides it away while fading."
  ([id] (fade-out id {}))
  ([id {:keys [shift]}]
   (anim (fn [s a]
           (if (>= a 1)
             (drop-mob s id)
             (update-mob s id #(cond-> (update % :opacity * (- 1 a))
                                 shift (update :pos (fn [p] (mapv + p (mapv * (g/v3 shift) (repeat a))))))))))))

(defn grow-from-center
  "Scale up from 0 (Manim's GrowFromCenter)."
  [id m]
  (anim (fn [s a] (put-mob s id (update m :scale * a)))))

(defn shift [id offset]
  (let [d (g/v3 offset)]
    (anim (fn [s a]
            (update-mob s id (fn [m] (update m :pos #(mapv + % (mapv * d (repeat a))))))))))

(defn move-to [id target]
  (let [p (g/v3 target)]
    (anim (fn [s a] (update-mob s id #(update % :pos g/lerp-vec p a))))))

(defn- rotate-about [[x y z] [cx cy] angle]
  (let [c (js/Math.cos angle) sn (js/Math.sin angle) dx (- x cx) dy (- y cy)]
    [(+ cx (- (* c dx) (* sn dy))) (+ cy (* sn dx) (* c dy)) z]))

(defn rotate
  "Rotate by `angle` radians. Default axis :z (in the screen plane);
  {:axis :x} or :y to tip it in 3D. {:about [x y]} also swings the mobject
  around that point (Manim's Rotating with about_point)."
  ([id angle] (rotate id angle {}))
  ([id angle {:keys [axis about] :or {axis :z}}]
   (let [i ({:x 0 :y 1 :z 2} axis)]
     (anim (fn [s a]
             (update-mob s id #(cond-> (update-in % [:rot i] + (* angle a))
                                 about (update :pos rotate-about about (* angle a)))))))))

(defn point-at
  "World position at proportion p (0..1) along a curve mobject."
  [{:keys [points closed pos scale rot]} p]
  (let [path (if closed (conj points (first points)) points)
        f    (* (max 0 (min 1 p)) (dec (count path)))
        k    (min (js/Math.floor f) (- (count path) 2))
        [x y z] (g/lerp-vec (path k) (path (inc k)) (- f k))
        [px py pz] pos
        rz   (nth rot 2)
        c (js/Math.cos rz) sn (js/Math.sin rz)]
    [(+ px (* scale (- (* c x) (* sn y)))) (+ py (* scale (+ (* sn x) (* c y)))) (+ pz (* scale z))]))

(defn move-along-path
  "Move along a curve (Manim's MoveAlongPath). `path` is a mobject or the id of one."
  [id path]
  (anim (fn [s a]
          (let [p (if (keyword? path) (mob s path) path)]
            (update-mob s id #(assoc % :pos (point-at p a)))))))

;; --- values (Manim's ValueTracker) -----------------------------------------
(defn tracker
  "A number you can animate and read, but that is not drawn."
  [v]
  {:kind :value :value v :pos [0 0 0] :rot [0 0 0] :scale 1 :opacity 1 :draw 1 :z 0})

(defn set-value [id v]
  (anim (fn [s a] (update-mob s id #(update % :value g/lerp v a)))))

(defn value
  "Read a tracker's value from a state."
  [state id]
  (get-in state [:mobs id :value]))

(defn scale
  "Multiply the scale by k."
  [id k]
  (anim (fn [s a] (update-mob s id #(update % :scale * (g/lerp 1 k a))))))

(defn set-color [id color]
  (let [c (->rgb color)]
    (anim (fn [s a] (update-mob s id #(recolor % c a))))))

(defn set-fill
  "Change only the fill colour (and optionally {:opacity o}), like Manim's set_fill."
  ([id color] (set-fill id color {}))
  ([id color {:keys [opacity]}]
   (let [c (->rgb color)]
     (anim (fn [s a]
             (update-mob s id #(cond-> (update % :fill-color g/lerp-vec c a)
                                 opacity (update :fill-opacity g/lerp opacity a))))))))

(defn transform
  "Morph mobject `id` into `target`: shape, colour, position, size.
  Like Manim's Transform, `id` keeps its name and becomes the target."
  [id target]
  (anim (fn [s a] (update-mob s id #(lerp-mob % target a)))))

(defn map-points
  "Apply (f [x y z]) to every point of a mobject (scene coordinates), recursively."
  [m f]
  (let [p   (:pos m)
        tf  (fn [pt] (mapv - (g/v3 (f (mapv + pt p))) p))]
    (case (:kind m)
      :curve   (cond-> (update m :points #(mapv tf %))
                 (:holes m) (update :holes (fn [hs] (mapv #(mapv tf %) hs))))
      :surface (update m :verts #(mapv tf %))
      :group   (update m :children (fn [cs] (mapv #(map-points (update % :pos (fn [q] (mapv + q p))) f) cs)))
      m)))

(defn apply-function
  "Bend a mobject through a point function (Manim's ApplyPointwiseFunction /
  .animate.apply_function): every point p moves to (f p). Lines have many
  points, so grids bend smoothly."
  [id f]
  (anim (fn [s a]
          (update-mob s id (fn [m] (lerp-mob m (map-points m f) a))))))

(defn lagged-start
  "Run animations one after another with overlap (Manim's LaggedStart):
  each starts when the previous is `lag-ratio` of the way through."
  ([anims] (lagged-start anims {}))
  ([anims {:keys [lag-ratio] :or {lag-ratio 0.05}}]
   (let [anims (vec anims) n (count anims)
         d (/ 1 (+ 1 (* (max 0 (dec n)) lag-ratio)))]
     (anim (fn [s a]
             (reduce (fn [s [i {:keys [f rate]}]]
                       (f s ((rate/->fn rate) (rate/clamp01 (/ (- a (* i lag-ratio d)) d)))))
                     s (map-indexed vector anims)))
           {:rate :linear}))))

(defn in-part
  "Animate child i of group `id` on its own: (in-part :eq 2 #(fade-out %)).
  `make` gets a temporary id to build the animation with."
  [id i make]
  (let [tmp :clanim.anim/part
        {:keys [f] :as an} (make tmp)]
    (assoc an :f (fn [s a]
                   (if-let [child (get-in s [:mobs id :children i])]
                     (let [s2 (f (assoc-in s [:mobs tmp] child) a)]
                       (-> s2
                           (update :mobs dissoc tmp)
                           (assoc-in [:mobs id :children i]
                                     (or (get-in s2 [:mobs tmp]) (assoc child :opacity 0)))))
                     s)))))

(defn indicate
  "Briefly enlarge and highlight (Manim's Indicate)."
  ([id] (indicate id {}))
  ([id {:keys [color scale-by] :or {color :yellow scale-by 1.2}}]
   (let [c (->rgb color)]
     (anim (fn [s a]
             (let [b (rate/there-and-back a)]
               (update-mob s id #(-> %
                                     (update :scale * (g/lerp 1 scale-by b))
                                     (recolor c b)))))
           {:rate :linear}))))

;; ---------------------------------------------------------------
;; Camera
;; ---------------------------------------------------------------
(defn- camera-opts [opts]
  (cond-> opts (:center opts) (update :center g/v3)))

(defn move-camera
  "Animate the camera to {:phi :theta :zoom :center :fov}. A :projection
  (:ortho or :persp) switches immediately at the start."
  [opts]
  (let [o (camera-opts opts)]
    (anim (fn [s a]
            (update s :camera
                    (fn [c]
                      (reduce (fn [c k]
                                (if-let [v (get o k)]
                                  (assoc c k (if (vector? v) (g/lerp-vec (get c k) v a) (g/lerp (get c k) v a)))
                                  c))
                              (merge c (select-keys o [:projection]))
                              [:phi :theta :zoom :fov :center])))))))

(defn orbit-camera
  "Spin the camera around the z axis by `angle` (Manim's ambient rotation)."
  [angle]
  (anim (fn [s a] (update-in s [:camera :theta] + (* angle a)))
        {:rate :linear}))

;; ---------------------------------------------------------------
;; Steps
;; ---------------------------------------------------------------
(defn- anim? [x] (and (map? x) (contains? x :f)))

(defn play
  "Run animations in parallel. Optional first arg: {:run-time secs :rate kw-or-fn}.
  A step-level :rate overrides each animation's own rate (like Manim)."
  [& args]
  (let [[opts anims] (if (and (map? (first args)) (not (anim? (first args))))
                       [(first args) (rest args)]
                       [{} args])]
    {:dur (get opts :run-time 1) :rate (:rate opts) :anims (vec anims)}))

(defn wait
  ([] (wait 1))
  ([secs] {:dur secs :anims []}))

(defn- instant [f] {:dur 0 :anims [(anim (fn [s _] (f s)))]})

(defn add
  "Show a mobject instantly (Manim's self.add)."
  [id m]
  (instant #(put-mob % id m)))

(defn remove-mob
  "Remove a mobject instantly (Manim's self.remove)."
  [id]
  (instant #(drop-mob % id)))

(defn set-camera
  "Set the camera instantly (Manim's set_camera_orientation)."
  [opts]
  (instant #(update % :camera merge (camera-opts opts))))

(def ^:private light-defaults
  {:pos [-7 -9 10] :target [0 0 0] :intensity 2.2 :ambient 0.9
   :spot {:pos [0 0 8] :target [0 0 0] :intensity 0 :angle 0.35}})

(defn- light-opts [opts]
  (cond-> opts
    (:pos opts) (update :pos g/v3) (:target opts) (update :target g/v3)
    (:spot opts) (update :spot #(cond-> % (:pos %) (update :pos g/v3) (:target %) (update :target g/v3)))))

(defn- blend [from to a defaults]
  (reduce-kv (fn [m k v]
               (let [f (get from k (get defaults k))]
                 (assoc m k (cond (map? v) (blend f v a (get defaults k))
                                  (vector? v) (g/lerp-vec f v a)
                                  (number? v) (g/lerp f v a)
                                  :else v))))
             from to))

(defn set-light
  "Set the lights instantly: (set-light {:pos [0 0 -3]}).
    :pos, :target     the main light shines from :pos towards :target (default [0 0 0])
    :intensity        its brightness (default 2.2)
    :ambient          light from everywhere (default 0.9)
    :spot {:pos :target :intensity :angle}   a spotlight (off until :intensity > 0);
                      a low :ambient and a spot on an object is a stage light."
  [opts]
  (let [o (light-opts opts)]
    (instant #(update % :light (fn [l] (merge-with (fn [a b] (if (map? b) (merge a b) b)) l o))))))

(defn move-light
  "Animate the lights to new values (any of set-light's options):
  (move-light {:ambient 0.1 :spot {:intensity 6 :pos [0 -1 8]}})."
  [opts]
  (let [o (light-opts opts)]
    (anim (fn [s a] (update s :light #(blend % o a light-defaults))))))

(defn set-background
  "Set the background colour instantly."
  [color]
  (instant #(assoc % :background (->rgb color))))

(defn trace
  "Draw the path a mobject moves along from now on (Manim's TracedPath):
  (trace :path :dot {:color :yellow}). The path is computed from the scene, so
  seeking still works."
  ([id target] (trace id target {}))
  ([id target opts]
   {:dur 0 :anims [] :trace [id target opts]}))

(defn set-format
  "Mark the scene's format, :landscape (default), :vertical or :square: the player
  frames it and export sizes the video to it. Build the scene's layout for it too
  with (use-format! :vertical) before the scene."
  [fmt]
  {:dur 0 :anims [] :format fmt})

(defn untrace
  "Stop drawing a traced path and remove it."
  [id]
  {:dur 0 :anims [] :untrace id})

(defn always
  "Recompute mobject `id` every frame from the scene (Manim's always_redraw and
  updaters): (always :line (fn [state t] (line ... ))). `t` is the scene time.
  Return nil to hide it. Later `always` entries see earlier ones' results."
  [id f]
  (instant (fn [s] (update s :always #(conj (filterv (fn [[k]] (not= k id)) %) [id f])))))

(defn stop-always
  "Stop recomputing `id`; it keeps its last state."
  [id]
  {:dur 0 :anims [] :stop id})

;; ---------------------------------------------------------------
;; Scene: steps -> state at any time
;; ---------------------------------------------------------------
(defn- apply-always [s t]
  (reduce (fn [s [id f]]
            (cond
              (= id camera-id) (assoc s :camera (f s t))
              :else (if-let [m (f s t)] (assoc-in s [:mobs id] m) (update s :mobs dissoc id))))
          s (:always s)))

(defn- apply-step [state {:keys [anims rate]} t]
  (reduce (fn [s {:keys [f] :as an}]
            (f s ((rate/->fn (or rate (:rate an))) t)))
          state anims))

(defn- finish-step
  "State after a whole step. A stop-always freezes its mobject at that time."
  [s step t-end]
  (let [s (cond-> (apply-step s step 1)
            (:trace step) (update :traces conj (conj (:trace step) t-end))
            (:untrace step) (-> (update :traces #(filterv (fn [[k]] (not= k (:untrace step))) %))
                                (update :mobs dissoc (:untrace step))))]
    (if-let [id (:stop step)]
      (-> (apply-always s t-end) (update :always #(filterv (fn [[k]] (not= k id)) %)))
      s)))

(defn scene
  "Compile steps into a scene. Steps may be nested in seqs and vectors to any
  depth (e.g. from `for` or `let`); nils are ignored."
  [& steps]
  (let [steps       (vec (filter map? (tree-seq sequential? seq steps)))
        starts      (vec (reductions + 0 (map :dur steps)))
        checkpoints (vec (reductions (fn [s [step t-end]] (finish-step s step t-end))
                                     empty-state (map vector steps (rest starts))))]
    {:steps steps :starts starts :checkpoints checkpoints :duration (peek starts)
     :format (or (some :format steps) :landscape)
     :trace-cache (atom {})}))

(defn- state-at* [{:keys [steps starts checkpoints duration]} t]
  (let [t (max 0 (min t duration))
        i (first (filter #(< t (starts (inc %))) (range (count steps))))]
    (apply-always
     (if (nil? i)
       (peek checkpoints)
       (let [{:keys [dur] :as step} (steps i)]
         (apply-step (checkpoints i) step (/ (- t (starts i)) dur))))
     t)))

(def ^:private trace-dt (/ 1 60))

(defonce path-mob (atom nil))   ; set by clanim.shapes (avoids a namespace cycle)

(defn- apply-traces
  "Traced paths: sample the target's position every 1/60 s (cached per scene)."
  [sc s t]
  (reduce (fn [s [id target opts t0]]
            (let [cache (:trace-cache sc)
                  pos-at (fn [k] (or (get @cache [target k])
                                     (let [p (get-in (state-at* sc (* k trace-dt)) [:mobs target :pos])]
                                       (swap! cache assoc [target k] p) p)))
                  k0 (js/Math.ceil (/ t0 trace-dt)) k1 (js/Math.floor (/ t trace-dt))
                  pts (concat (keep pos-at (range k0 (inc k1)))
                              (some-> (get-in s [:mobs target :pos]) vector))]
              (if (>= (count pts) 2)
                (assoc-in s [:mobs id] (@path-mob pts opts))
                s)))
          s (:traces s)))

(defn state-at
  "The scene state {:mobs :camera ...} at time t (seconds)."
  [sc t]
  (let [s (state-at* sc t)]
    (if (seq (:traces s)) (apply-traces sc s (max 0 (min t (:duration sc)))) s)))
