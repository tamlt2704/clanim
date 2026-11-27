(ns clanim.views
  "Several cameras at once: an overview plus a zoomed-in view, or a split screen.

    (camera-view :close {:display (screen-rect :top-right)
                         :camera  {:phi (deg 60) :theta (deg -30) :zoom 3 :projection :persp}
                         :label   \"close-up\"})
    (follow :close :ball)                 ; keep the view's camera on a moving object

  A view is a mobject of kind :view: :display [cx cy w h] is where it appears on
  screen (frame units, like Manim: 8 tall, origin in the middle), :camera is a
  full camera like the main one (:phi :theta :zoom :center :projection :fov).
  `transform` to another view moves it, resizes it or turns its camera."
  (:require [clanim.anim :as anim]
            [clanim.color :refer [->rgb]]
            [clanim.shapes :as s]
            [clanim.layout :as layout]))

(def frame-w layout/frame-width)
(def frame-h layout/frame-height)

(defn screen-rect
  "[cx cy w h] for a part of the screen: :left :right :top :bottom halves,
  :top-left :top-right :bottom-left :bottom-right quarters (with a margin),
  or :full."
  [where]
  (let [hw (/ frame-w 2) hh (/ frame-h 2) m 0.25]
    (case where
      :full         [0 0 frame-w frame-h]
      :left         [(- (/ hw 2)) 0 hw frame-h]
      :right        [(/ hw 2) 0 hw frame-h]
      :top          [0 (/ hh 2) frame-w hh]
      :bottom       [0 (- (/ hh 2)) frame-w hh]
      :top-left     [(- (/ hw 2)) (/ hh 2) (- hw m) (- hh m)]
      :top-right    [(/ hw 2) (/ hh 2) (- hw m) (- hh m)]
      :bottom-left  [(- (/ hw 2)) (- (/ hh 2)) (- hw m) (- hh m)]
      :bottom-right [(/ hw 2) (- (/ hh 2)) (- hw m) (- hh m)])))

(defn view
  "The view mobject (see camera-view for options)."
  [{:keys [display camera background]}]
  (merge s/base {:kind :view
                 :display (or display (screen-rect :top-right))
                 :camera (merge anim/default-camera camera)
                 :background (when background (->rgb background))}))

(defn camera-view
  "Steps that add a camera view with a border and an optional label.
  Options: :display [cx cy w h] (see screen-rect), :camera {...},
  :border colour (default :white, false for none), :label text,
  :background colour (default: the scene's)."
  [id {:keys [border label] :or {border :white} :as opts}]
  (let [bid (keyword (name id) "border") lid (keyword (name id) "label")]
    [(anim/add id (view opts))
     (when border
       (anim/always bid (fn [st _]
                          (when-let [{[x y w h] :display :keys [opacity]} (get-in st [:mobs id])]
                            (s/rectangle {:width w :height h :at [x y] :color border :stroke-width 3
                                          :fixed true :opacity opacity :z 90})))))
     (when label
       (anim/always lid (fn [st _]
                          (when-let [{[x y w h] :display :keys [opacity]} (get-in st [:mobs id])]
                            (s/text label {:font-size 24 :fixed true :z 91 :opacity opacity
                                           :at [(+ (- x (/ w 2)) 0.15 (* 0.0075 24 (count label))) (- (+ y (/ h 2)) 0.3)]})))))]))

(defn follow
  "Keep view `id`'s camera centred on mobject `target` every frame. Stop with
  (stop-always id)."
  [id target]
  (anim/always id (fn [st _]
                    (when-let [v (get-in st [:mobs id])]
                      (if-let [p (get-in st [:mobs target :pos])]
                        (assoc-in v [:camera :center] p)
                        v)))))

(defn move-view
  "Animate a view to new :display and/or :camera values (merged into its own)."
  [id {:keys [display camera]}]
  (anim/anim (fn [st a]
               (if-let [v (get-in st [:mobs id])]
                 (assoc-in st [:mobs id]
                           (anim/lerp-mob v (cond-> v
                                              display (assoc :display display)
                                              camera (update :camera merge camera))
                                          a))
                 st))))
