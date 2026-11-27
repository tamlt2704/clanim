(ns clanim.plugin.cloud
  "AWS and Kubernetes diagrams for teaching: regions, VPCs, availability zones,
  EKS clusters, nodes, pods, containers and services, with animations for
  scheduling pods, scaling, failures and requests flowing through.

    (:require [clanim.plugin.cloud :as cloud])

    (defscene eks
      (play (create :cluster (cloud/frame :cluster {:size [8 4] :label \"EKS cluster\"})))
      (play (create :n1 (cloud/frame :node {:at [-2 0] :size [3.4 2.4] :label \"node-1\"})))
      (play (fade-in :p1 (cloud/component :pod {:label \"web\" :at [0 3]})))
      (play (cloud/schedule :p1 :n1)))

  The shapes are drawn by clanim in AWS-like colours (not AWS's official
  icons). Frames: :region :vpc :az :subnet :cluster :node :namespace.
  Components: :pod :container :lb :db :s3 :user :ec2 :lambda :registry :service."
  (:require [clanim.core :as m]
            [clanim.anim :as anim]
            [clanim.geom :as g]))

(def colors
  {:region "#8C9BB5" :vpc "#7AA116" :az "#5A8EB5" :subnet "#3F8624" :cluster "#ED7100"
   :node "#ED7100" :namespace "#326CE5" :pod "#326CE5" :container "#1D63ED" :lb "#8C4FFF"
   :db "#C925D1" :s3 "#7AA116" :user "#D7DBE0" :ec2 "#ED7100" :lambda "#ED7100"
   :registry "#1D63ED" :service "#326CE5"})

(defn- rounded [w h r]
  (let [r (min r (/ w 2) (/ h 2)) hw (/ w 2) hh (/ h 2)
        corner (fn [cx cy a0] (for [i (range 7)] (let [a (+ a0 (* (/ js/Math.PI 2) (/ i 6)))]
                                                   [(+ cx (* r (js/Math.cos a))) (+ cy (* r (js/Math.sin a)))])))]
    (concat (corner (- hw r) (- hh r) 0) (corner (- r hw) (- hh r) (/ js/Math.PI 2))
            (corner (- r hw) (- r hh) js/Math.PI) (corner (- hw r) (- r hh) (* 1.5 js/Math.PI)))))

(defn- dashed-rect [w h color]
  (let [hw (/ w 2) hh (/ h 2) c [[(- hw) hh] [hw hh] [hw (- hh)] [(- hw) (- hh)]]]
    (m/group (for [[a b] (map vector c (concat (rest c) [(first c)]))]
               (m/dashed-line a b {:color color :stroke-width 2 :dash 0.18 :gap 0.12})))))

(defn frame
  "A container box with a label in its top-left corner: :region :vpc :az
  :subnet :cluster :node :namespace. Options: :at [x y], :size [w h], :label."
  ([kind] (frame kind {}))
  ([kind {:keys [at size label] :or {at [0 0] size [6 4]}}]
   (let [[w h] size c (colors kind)
         dashed? (#{:region :az :namespace} kind)
         border (if dashed?
                  (dashed-rect w h c)
                  (m/polygon (rounded w h 0.15) {:color c :fill c :fill-opacity 0.07 :stroke-width 3}))
         badge (m/rectangle {:width 0.32 :height 0.32 :at [(+ (/ w -2) 0.3) (- (/ h 2) 0.3)] :color c :fill-opacity 1 :stroke-width 0})
         text  (m/text (or label (name kind)) {:font-size 24 :color c :z 1
                                               :at [(+ (/ w -2) 0.6 (* 0.0075 24 (count (or label (name kind))))) (- (/ h 2) 0.3)]})]
     (assoc (m/group [border badge text] {:at at})
            :cloud {:kind kind :size size}))))

(defn- glyph [kind c]
  ;; a small symbol inside a component, drawn with basic shapes
  (case kind
    :pod       (m/regular-polygon 7 {:radius 0.22 :color :white :fill-opacity 0.15 :stroke-width 2})
    :container (m/group [(m/rectangle {:width 0.45 :height 0.3 :color :white :stroke-width 2})
                         (m/line [-0.075 -0.15] [-0.075 0.15] {:color :white :stroke-width 1.5})
                         (m/line [0.075 -0.15] [0.075 0.15] {:color :white :stroke-width 1.5})])
    :lb        (m/group [(m/circle {:radius 0.22 :color :white :stroke-width 2})
                         (m/line [-0.22 0] [0.22 0] {:color :white :stroke-width 2})
                         (m/line [0 -0.22] [0 0.22] {:color :white :stroke-width 2})])
    :db        (m/group [(m/ellipse {:width 0.44 :height 0.14 :at [0 0.16] :color :white :stroke-width 2})
                         (m/line [-0.22 0.16] [-0.22 -0.16] {:color :white :stroke-width 2})
                         (m/line [0.22 0.16] [0.22 -0.16] {:color :white :stroke-width 2})
                         (m/ellipse {:width 0.44 :height 0.14 :at [0 -0.16] :color :white :stroke-width 2})])
    :s3        (m/polygon [[-0.22 0.18] [0.22 0.18] [0.16 -0.2] [-0.16 -0.2]] {:color :white :stroke-width 2})
    :user      (m/group [(m/circle {:radius 0.11 :at [0 0.12] :color :white :stroke-width 2})
                         (m/path [[-0.22 -0.22] [-0.14 -0.04] [0.14 -0.04] [0.22 -0.22]] {:color :white :stroke-width 2})])
    :lambda    (m/path [[-0.18 0.22] [-0.08 0.22] [0.2 -0.22] [0.06 -0.22] [-0.02 -0.02] [-0.18 -0.22]] {:color :white :stroke-width 2})
    (m/rectangle {:width 0.4 :height 0.3 :color :white :stroke-width 2})))

(defn component
  "A component card: :pod :container :lb :db :s3 :user :ec2 :lambda :registry
  :service. Options: :at [x y], :label, :size [w h] (default 1.1 x 0.75)."
  ([kind] (component kind {}))
  ([kind {:keys [at label size] :or {at [0 0] size [1.1 0.75]}}]
   (let [[w h] size c (colors kind)]
     (assoc (m/group [(m/polygon (rounded w h 0.12) {:color c :fill c :fill-opacity 0.85 :stroke-width 2})
                      (assoc (glyph kind c) :pos [0 0.08 0])
                      (m/text (or label (name kind)) {:font-size 17 :color :white :at [0 (- (/ h -2) -0.14)] :z 1})]
                     {:at at})
            :cloud {:kind kind}))))

;; --- animations ----------------------------------------------------------------------
(defn- slot-pos
  "Where the k-th pod sits inside a node frame."
  [node k]
  (let [[w h] (get-in node [:cloud :size]) [nx ny] (:pos node)
        cols (max 1 (js/Math.floor (/ (- w 0.3) 1.25)))
        col (mod k cols) row (quot k cols)]
    [(+ nx (/ w -2) 0.2 0.6 (* col 1.25)) (- (+ ny (/ h 2)) 0.95 (* row 0.95))]))

(defn- pods-on [s node-id]
  (count (filter #(= node-id (get-in % [:cloud :node])) (vals (:mobs s)))))

(defn schedule
  "Move a pod (or container) into the next free slot of a node."
  [pod-id node-id]
  (m/animation
   (fn [s a]
     (let [pod (get-in s [:mobs pod-id]) node (get-in s [:mobs node-id])]
       (if (and pod node)
         (let [same? (= node-id (get-in pod [:cloud :node]))
               k     (if same? (get-in pod [:cloud :slot]) (pods-on s node-id))
               to    (slot-pos node k)]
           ;; the slot is reserved as soon as the move starts, so another pod scheduled
           ;; in the same play takes the next one
           (-> (assoc-in s [:mobs pod-id :pos] (g/v3 (g/lerp-vec (vec (take 2 (:pos pod))) to a)))
               (update-in [:mobs pod-id :cloud] assoc :node node-id :slot k)))
         s)))))

(defn fail
  "Mark a component as failed: it turns red and gets a cross."
  [id]
  (m/animation
   (fn [s a]
     (if-let [mb (get-in s [:mobs id])]
       (let [[[x0 y0] [x1 y1]] (m/bbox mb) xid (keyword (name id) "failed")
             red (m/rgb :red)]
         (-> s
             (update-in [:mobs id :children 0] #(-> % (update :stroke-color g/lerp-vec red a) (update :fill-color g/lerp-vec red (* 0.5 a))))
             (assoc-in [:mobs xid] (assoc (m/group [(m/line [x0 y0] [x1 y1] {:color :red :stroke-width 6})
                                                    (m/line [x0 y1] [x1 y0] {:color :red :stroke-width 6})]
                                                   {:z 20})
                                          :opacity a))))
       s))))

(defn link
  "Steps that keep an arrow between two components (it follows them when they move)."
  ([id from to] (link id from to {}))
  ([id from to {:keys [color] :or {color :grey}}]
   [(m/always id (fn [s _]
                   (let [a (get-in s [:mobs from]) b (get-in s [:mobs to])]
                     (when (and a b)
                       (let [ca (m/center a) cb (m/center b)
                             d (mapv - cb ca) l (max 1e-6 (js/Math.hypot (first d) (second d)))
                             u (mapv #(/ % l) d)
                             ra (+ 0.1 (/ (min (m/width a) (m/height a)) 2)) rb (+ 0.1 (/ (min (m/width b) (m/height b)) 2))]
                         (m/arrow (mapv + ca (mapv #(* ra %) u)) (mapv - cb (mapv #(* rb %) u))
                                  {:color color :stroke-width 3 :tip 0.2 :z -1}))))))]))

(defn request
  "A request travelling through components, in order: (request [:user :lb :p1]).
  Each component pulses as the request reaches it."
  ([ids] (request ids {}))
  ([ids {:keys [color] :or {color :yellow}}]
   (let [tid (keyword "clanim.cloud" (str "req-" (hash ids)))]
     (m/animation
      (fn [s a]
        (let [pts (keep #(some-> (get-in s [:mobs %]) m/center) ids)
              n   (dec (count pts))]
          (if (or (< n 1) (>= a 1))
            (update s :mobs dissoc tid)
            (let [f (* a n) k (min (dec n) (js/Math.floor f)) p (g/lerp-vec (nth pts k) (nth pts (inc k)) (- f k))
                  near (nth ids (js/Math.round f))]
              (-> s
                  (assoc-in [:mobs tid] (m/dot {:radius 0.12 :color color :at p :z 30}))
                  (update-in [:mobs near] #(when % (update % :scale * (+ 1 (* 0.08 (js/Math.max 0 (- 1 (* 4 (js/Math.abs (- f (js/Math.round f)))))))))))
                  (update :mobs #(into {} (remove (comp nil? val)) %)))))))
      {:rate :linear}))))

(defn terminal
  "A terminal panel showing commands (use `write` to type them):
  (write :term (cloud/terminal [\"kubectl apply -f web.yaml\"] {:at [0 -3]}))."
  ([lines] (terminal lines {}))
  ([lines {:keys [at font-size] :or {at [0 0] font-size 22}}]
   (m/code (apply str (interpose "\n" (map #(str "$ " %) lines))) {:language :shell :font-size font-size :at at})))

(m/register-plugin! 'clanim.plugin.cloud
                    {'frame frame 'component component 'schedule schedule 'fail fail 'link link
                     'request request 'terminal terminal 'colors colors})
