(ns clanim.inspector
  "Over the playground's animation: a coordinate grid with the mouse position, and
  click-to-select: the object under the mouse is boxed, its properties shown, and
  `on-select` is told (the playground highlights its code)."
  (:require [clojure.string :as str]
            [clanim.anim :as anim]
            [clanim.layout :as lay]
            [clanim.render :as r]
            [clanim.player :as player]))

(defonce state (atom {:grid false :selected nil}))

(defn- canvas [] (when-let [^js rd (:renderer @player/app)] (.-domElement rd)))

(defn- view
  "How scene units map to the canvas: {:w :h :scale (units per css px) :cx :cy}."
  []
  (when-let [^js c (canvas)]
    (let [w (.-clientWidth c) h (.-clientHeight c)
          sc (player/current-scene)
          cam (:camera (anim/state-at sc (:t @player/state)))
          fh (r/fit-height (lay/formats (:format sc :landscape)) (/ w (max 1 h)))
          [cx cy] (:center cam [0 0 0])]
      {:w w :h h :scale (/ fh (or (:zoom cam) 1) h) :cx cx :cy cy})))

(defn- ->scene [{:keys [w h scale cx cy]} px py] [(+ cx (* scale (- px (/ w 2)))) (+ cy (* scale (- (/ h 2) py)))])
(defn- ->px [{:keys [w h scale cx cy]} [x y]] [(+ (/ w 2) (/ (- x cx) scale)) (- (/ h 2) (/ (- y cy) scale))])

(defn- fmt [v] (.toFixed v 2))
(defn- hex [[r g b]] (str "#" (apply str (map #(.padStart (.toString (js/Math.round (* 255 %)) 16) 2 "0") [r g b]))))

(defn describe
  "The properties of a mobject, for the panel: [[label value] ...]."
  [id m]
  (let [[[x0 y0] [x1 y1]] (lay/bbox m)]
    (cond-> [["id" (str id)] ["kind" (name (:kind m))]
             ["at" (str (fmt (first (:pos m))) ", " (fmt (second (:pos m))))]
             ["size" (str (fmt (- x1 x0)) " x " (fmt (- y1 y0)))]]
      (:text m)                   (conj ["text" (:text m)])
      (= :group (:kind m))        (conj ["parts" (count (:children m))])
      (:stroke-color m)           (conj ["stroke" (hex (:stroke-color m))])
      (and (:fill-color m) (pos? (:fill-opacity m 0))) (conj ["fill" (str (hex (:fill-color m)) " at " (fmt (:fill-opacity m)))])
      (not= 1 (:opacity m))       (conj ["opacity" (fmt (:opacity m))])
      (not= 1 (:scale m))         (conj ["scale" (fmt (:scale m))])
      (not (zero? (nth (:rot m) 2 0))) (conj ["rotation" (str (js/Math.round (/ (* 180 (nth (:rot m) 2)) js/Math.PI)) "\u00b0")])
      (:fixed m)                  (conj ["fixed" "stays on screen"]))))

(defn pick
  "The id of the smallest visible object whose box contains scene point p."
  [state [x y]]
  (->> (:mobs state)
       (filter (fn [[id m]] (and (not (namespace id)) (not= :value (:kind m)) (pos? (:opacity m 1)))))
       (keep (fn [[id m]]
               (let [[[x0 y0] [x1 y1]] (lay/bbox m) pad 0.12]
                 (when (and (<= (- x0 pad) x (+ x1 pad)) (<= (- y0 pad) y (+ y1 pad)))
                   [id (* (max 0.05 (- x1 x0)) (max 0.05 (- y1 y0)))]))))
       (sort-by second)
       ffirst))

;; --- drawing ------------------------------------------------------------------------------------
(defn- draw! [^js overlay ^js panel ^js readout]
  (let [^js c (canvas)]
    (when (and c (player/current-scene))
      (let [{:keys [w h] :as v} (view)
            dpr (or js/window.devicePixelRatio 1)
            ctx (.getContext overlay "2d")
            st (anim/state-at (player/current-scene) (:t @player/state))
            {:keys [grid selected mouse]} @state]
        (set! (.-width overlay) (* w dpr)) (set! (.-height overlay) (* h dpr))
        (set! (.. overlay -style -width) (str w "px")) (set! (.. overlay -style -height) (str h "px"))
        (.setTransform ctx dpr 0 0 dpr 0 0)
        (.clearRect ctx 0 0 w h)
        (when grid
          (let [[x0 y1] (->scene v 0 0) [x1 y0] (->scene v w h)]
            (set! (.-font ctx) "11px sans-serif")
            (doseq [i (range (js/Math.ceil x0) (inc (js/Math.floor x1)))
                    :let [[px] (->px v [i 0])]]
              (set! (.-strokeStyle ctx) (if (zero? i) "rgba(255,255,255,.55)" "rgba(88,196,221,.22)"))
              (.beginPath ctx) (.moveTo ctx px 0) (.lineTo ctx px h) (.stroke ctx)
              (set! (.-fillStyle ctx) "rgba(200,210,220,.75)")
              (.fillText ctx (str i) (+ px 3) (- (second (->px v [0 0])) 4)))
            (doseq [j (range (js/Math.ceil y0) (inc (js/Math.floor y1)))
                    :let [[_ py] (->px v [0 j])]]
              (set! (.-strokeStyle ctx) (if (zero? j) "rgba(255,255,255,.55)" "rgba(88,196,221,.22)"))
              (.beginPath ctx) (.moveTo ctx 0 py) (.lineTo ctx w py) (.stroke ctx)
              (when-not (zero? j)
                (set! (.-fillStyle ctx) "rgba(200,210,220,.75)")
                (.fillText ctx (str j) (+ (first (->px v [0 0])) 4) (- py 3))))))
        (set! (.-textContent readout)
              (if-let [[mx my] mouse] (let [[x y] (->scene v mx my)] (str "x " (fmt x) "   y " (fmt y))) ""))
        (set! (.. readout -style -display) (if (or grid selected) "block" "none"))
        (if-let [m (and selected (get-in st [:mobs selected]))]
          (let [[[bx0 by0] [bx1 by1]] (lay/bbox m)
                [px0 py0] (->px v [bx0 by1]) [px1 py1] (->px v [bx1 by0])]
            (set! (.-strokeStyle ctx) "#FFEA00") (set! (.-lineWidth ctx) 1.5)
            (.setLineDash ctx #js [5 4])
            (.strokeRect ctx (- px0 4) (- py0 4) (+ 8 (- px1 px0)) (+ 8 (- py1 py0)))
            (.setLineDash ctx #js [])
            (set! (.. panel -style -display) "block")
            (set! (.-innerHTML panel)
                  (str "<div style=\"display:flex;justify-content:space-between;gap:12px\"><b>" (name selected)
                       "</b><a data-close style=\"cursor:pointer;color:#8a929c\">\u2715</a></div>"
                       (apply str (for [[k val] (describe selected m)]
                                    (str "<div><span style=\"color:#8a929c;display:inline-block;width:62px\">" k "</span>"
                                         (-> (str val) (str/replace "&" "&amp;") (str/replace "<" "&lt;")) "</div>"))))))
          (set! (.. panel -style -display) "none"))))))

(defn- loop! [overlay panel readout]
  (js/requestAnimationFrame
   (fn [_]
     (when (or (:grid @state) (:selected @state)) (draw! overlay panel readout))
     (when (and (not (:grid @state)) (not (:selected @state)))
       (.clearRect (.getContext overlay "2d") 0 0 (.-width overlay) (.-height overlay))
       (set! (.. panel -style -display) "none")
       (set! (.. readout -style -display) "none"))
     (loop! overlay panel readout))))

(defn select! [id on-select]
  (swap! state assoc :selected id)
  (on-select id))

(defn attach!
  "Put the inspector over the player inside `container`. on-select gets an id or nil."
  [^js container on-select]
  (let [mk (fn [tag css] (let [e (.createElement js/document tag)] (set! (.. e -style -cssText) css) (.appendChild container e) e))
        overlay (mk "canvas" "position:absolute;left:0;top:0;pointer-events:none;z-index:5")
        panel (mk "div" (str "display:none;position:absolute;left:10px;top:10px;z-index:6;min-width:170px;max-width:280px;"
                             "background:rgba(21,24,29,.92);border:1px solid #3a414b;border-radius:6px;padding:8px 10px;"
                             "font:12px Menlo,Consolas,monospace;color:#ddd;line-height:1.6"))
        readout (mk "div" (str "display:none;position:absolute;right:10px;top:10px;z-index:6;background:rgba(21,24,29,.85);"
                               "border-radius:4px;padding:2px 8px;font:12px Menlo,Consolas,monospace;color:#9cdcfe"))
        down (atom nil)]
    (.addEventListener container "mousemove"
                       (fn [^js e] (let [r (.getBoundingClientRect (canvas))]
                                     (swap! state assoc :mouse [(- (.-clientX e) (.-left r)) (- (.-clientY e) (.-top r))]))))
    (.addEventListener container "mouseleave" (fn [_] (swap! state assoc :mouse nil)))
    (.addEventListener container "mousedown" (fn [^js e] (reset! down [(.-clientX e) (.-clientY e)])))
    (.addEventListener container "mouseup"
                       (fn [^js e]
                         (let [[dx dy] @down ^js c (canvas)]
                           (when (and dx c (< (js/Math.hypot (- (.-clientX e) dx) (- (.-clientY e) dy)) 4)   ; a click, not an orbit
                                      (= (.-target e) c))
                             (let [r (.getBoundingClientRect c)
                                   p (->scene (view) (- (.-clientX e) (.-left r)) (- (.-clientY e) (.-top r)))
                                   id (pick (anim/state-at (player/current-scene) (:t @player/state)) p)]
                               (select! id on-select))))))
    (.addEventListener panel "click" (fn [^js e] (when (.. e -target (closest "[data-close]")) (select! nil on-select))))
    (loop! overlay panel readout)
    {:overlay overlay}))

(defn toggle-grid! [] (swap! state update :grid not) (:grid @state))
