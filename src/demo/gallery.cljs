(ns demo.gallery
  "Ports of the Manim Community example gallery:
  https://docs.manim.community/en/stable/examples.html
  Scene names follow the Manim class names (PointMovingOnShapes -> point-moving-on-shapes)."
  (:require [clanim.core :as m :refer [defscene]]))

;; --- Basic Concepts ----------------------------------------------------------

(defscene manim-ce-logo
  (let [logo (group [(triangle {:color "#e07a5f" :fill-opacity 1 :at [1 0]})      ; order matters
                     (square {:color "#525893" :fill-opacity 1 :at [0 1]})
                     (circle {:color "#87c2a5" :fill-opacity 1 :at [-1 0]})
                     (tex "\\mathbb{M}" {:color "#343434" :font-size (* 48 7) :at [-2.25 1.5]})])]
    [(set-background "#ece6e2")
     (add :logo (centered-at logo [0 0]))                    ; logo.move_to(ORIGIN)
     (wait)]))

(defscene brace-annotation
  (let [p  [-2 -1] q [2 1]
        ln (line p q {:color :orange})
        b1 (brace ln)                                   ; below the line
        b2 (brace-between p q)]                         ; along it, tip up-left
    [(add :line ln) (add :dot (dot {:at p})) (add :dot2 (dot {:at q}))
     (play (create :b1 b1) (create :b2 b2))
     (play (write :b1text (brace-label b1 "Horizontal distance"))
           (write :b2text (brace-label b2 (tex "x-x_1" {:font-size 40}))))
     (wait)]))

(defscene vector-arrow
  (let [ar (arrow [0 0] [2 2])]
    [(add :plane (number-plane))
     (add :dot (dot))
     (play (create :arrow ar))
     (play (write :origin-text (next-to (text "(0, 0)" {:font-size 36}) (dot) :down))
           (write :tip-text (next-to (text "(2, 2)" {:font-size 36}) [2 2] :right)))
     (wait)]))

(defscene gradient-image-from-array
  ;; a 256 x 256 grey ramp, scaled 2x, with a green surrounding rectangle
  (let [img (image {:pixels (fn [u _] [u u u]) :size [256 256]} {:width 4 :height 4})]
    [(add :image img)
     (add :background-rectangle (surrounding-rect img {:color :green}))
     (wait)]))

(defscene boolean-operations
  (let [e1    (ellipse {:width 4 :height 5 :fill-opacity 0.5 :color :blue :stroke-width 10 :at [-1 0]})
        e2    (ellipse {:width 4 :height 5 :fill-opacity 0.5 :color :red :stroke-width 10 :at [1 0]})
        title (next-to (text "Boolean Operation" {:font-size 48}) e1 :up {:buff 0.75})
        ul    (line (edge-point title :dl) (edge-point title :dr))     ; <u>...</u>
        shift (mapv - [-3 0] (center (group [title e1 e2])))       ; Group(...).move_to(LEFT * 3)
        [e1 e2 title ul] (map #(shifted % shift) [e1 e2 title ul])
        small (fn [m k] (assoc m :scale k))
        label (fn [s m] (next-to (text s {:font-size 23}) m :up))
        h     (height (text "Union" {:font-size 23}))
        i     (intersection e1 e2 {:color :green})
        i'    (centered-at (small i 0.25) [5 2.5])
        u     (union e1 e2 {:color :orange})
        u'    (next-to (small u 0.3) i' :down {:buff (* 3 h)})
        e     (exclusion e1 e2 {:color :yellow})
        e'    (next-to (small e 0.3) u' :down {:buff (* 3.5 h)})
        d     (difference e1 e2 {:color :pink})
        d'    (next-to (small d 0.3) u' :left {:buff (* 3.5 h)})]
    [(play (fade-in :ellipses (group [title ul e1 e2]) {}))
     (add :i i) (play (transform :i i'))
     (play (fade-in :i-text (label "Intersection" i') {}))
     (add :u u) (play (transform :u u'))
     (play (fade-in :u-text (label "Union" u') {}))
     (add :e e) (play (transform :e e'))
     (play (fade-in :e-text (label "Exclusion" e') {}))
     (add :d d) (play (transform :d d'))
     (play (fade-in :d-text (label "Difference" d') {}))]))

;; --- Animations --------------------------------------------------------------

(defscene point-moving-on-shapes
  (add :dot (dot))
  (add :line (line [3 0] [5 0]))
  (play (grow-from-center :circle (circle {:radius 1 :color :blue})))
  (play (transform :dot (dot {:at [1 0]})))
  (play {:run-time 2 :rate :linear} (move-along-path :dot :circle))
  (play {:run-time 1.5 :rate :linear} (rotate :dot tau {:about [2 0]}))
  (wait))

(defscene moving-around
  (add :square (square {:color :blue :fill-opacity 1}))
  (play (shift :square [-1 0]))
  (play (set-fill :square :orange))
  (play (scale :square 0.3))
  (play (rotate :square 0.4)))

(defscene moving-angle
  ;; line1 is fixed; line_moving turns about LEFT by theta (a tracker, in degrees)
  (let [center   [-1 0]
        moving   (fn [s _] (line center (let [a (deg (value s :theta))]
                                        [(+ -1 (* 2 (js/Math.cos a))) (* 2 (js/Math.sin a))])))
        angle    (fn [s _] (arc {:radius 0.5 :angle (deg (value s :theta)) :at center}))
        label-at (fn [s] (let [a (/ (deg (value s :theta)) 2)]
                           [(+ -1 (* 0.8 (js/Math.cos a))) (* 0.8 (js/Math.sin a))]))]
    [(add :theta (tracker 110))
     (add :red (tracker 0))                                   ; tex.animate.set_color(RED)
     (add :line1 (line [-1 0] [1 0]))
     (always :line-moving moving)
     (always :a angle)
     (always :tex (fn [s _] (tex "\\theta" {:at (label-at s)
                                             :color (mapv #(lerp %1 %2 (value s :red))
                                                          (rgb :white) (rgb :red))})))
     (wait)
     (play (set-value :theta 40))
     (play (set-value :theta 180))                            ; increment_value(140)
     (play {:run-time 0.5} (set-value :red 1))
     (play (set-value :theta 350))]))

(defscene moving-dots
  (add :x (tracker 0))
  (add :y (tracker 0))
  ;; updaters: recomputed from the trackers every frame
  (always :d1 (fn [s _] (dot {:color :blue :at [(value s :x) 0]})))
  (always :d2 (fn [s _] (dot {:color :green :at [0.58 (value s :y)]})))
  (always :l1 (fn [s _] (line (get-in s [:mobs :d1 :pos]) (get-in s [:mobs :d2 :pos])
                              {:color :red :z -1})))
  (play (set-value :x 5))
  (play (set-value :y 4))
  (wait))

(defscene moving-group-to-destination
  ;; VGroup(Dot(LEFT), Dot(ORIGIN), Dot(RIGHT, color=RED), Dot(2*RIGHT)).scale(1.4)
  (let [xs   (map #(+ 0.5 (* 1.4 (- % 0.5))) [-1 0 1 2])      ; scaled about the group centre
        dots (map-indexed (fn [i x] (dot {:at [x 0] :scale 1.4 :color (if (= i 2) :red :white)})) xs)]
    [(add :group (group dots))
     (add :dest (dot {:at [4 3] :color :yellow}))
     (play (shift :group [(- 4 (nth xs 2)) 3]))                ; dest - group[2]
     (wait 0.5)]))

(defscene moving-frame-box
  (let [eq (tex ["\\frac{d}{dx}f(x)g(x)=" "f(x)\\frac{d}{dx}g(x)" "+" "g(x)\\frac{d}{dx}f(x)"])]
    [(play (write :text eq))
     (play (create :framebox (surrounding-rect (part eq 1) {:buff 0.1})))
     (wait)
     (play (transform :framebox (surrounding-rect (part eq 3) {:buff 0.1})))   ; ReplacementTransform
     (wait)]))

(defscene rotation-updater
  (add :reference (line [0 0] [-1 0] {:color :white}))
  ;; rotate forth for 2 s, back for 2 s (an updater is a function of time here)
  (always :moving (fn [_ t]
                    (line [0 0] [-1 0] {:color :yellow
                                        :rot (if (< t 2) t (max 0 (- 4 t)))})))
  (wait 2)
  (wait 2)
  (wait 0.5))

(defscene point-with-trace
  (add :dot (dot))
  (trace :path :dot {:color :white})                          ; TracedPath(dot.get_center)
  (play {:run-time 2 :rate :linear} (rotate :dot pi {:about [1 0]}))   ; Rotating(..., about_point=RIGHT)
  (wait)
  (play (shift :dot [0 1]))
  (play (shift :dot [-1 0]))
  (wait))

;; --- Plotting with Manim -----------------------------------------------------

(defscene sin-and-cos-function-plot
  (let [ax  (axes {:x [-10 10.3] :y [-1.5 1.5] :x-length 10 :y-length 6
                   :color :green :numbers {:x 2}})
        sin (plot-on ax #(js/Math.sin %) {:color :blue})
        cos (plot-on ax #(js/Math.cos %) {:color :red})
        top (c2p ax [tau (js/Math.cos tau)])]
    [(play (create :axes ax))
     (play (create :sin sin) (create :cos cos))
     (play (create :vert (line (c2p ax [tau 0]) top {:color :yellow}))
           (write :sin-label (text "sin(x)" {:font-size 30 :color :blue
                                             :at (mapv + (c2p ax [-10 (js/Math.sin -10)]) [0.2 0.6])}))
           (write :cos-label (text "cos(x)" {:font-size 30 :color :red
                                             :at (mapv + (c2p ax [10.3 (js/Math.cos 10.3)]) [0.6 0.4])}))
           (write :line-label (text "x=2\u03C0" {:font-size 30 :at (mapv + top [0.6 0.4])}))
           (write :x-label (text "x" {:font-size 30 :at (mapv + (c2p ax [10.3 0]) [0.3 -0.3])}))
           (write :y-label (text "y" {:font-size 30 :at (mapv + (c2p ax [0 1.5]) [0.3 0])})))
     (wait)]))

(defscene arg-min-example
  (let [ax   (axes {:x [0 10] :y [0 100] :step [1 10] :x-length 12 :y-length 6})
        func (fn [x] (* 2 (js/Math.pow (- x 5) 2)))
        xs   (map #(* 10 (/ % 199)) (range 200))
        xmin (apply min-key func xs)]
    [(add :ax ax)
     (add :labels (axis-labels ax "x" "f(x)"))
     (add :graph (plot-on ax func {:color :maroon}))
     (add :t (tracker 0))
     (always :dot (fn [s _] (dot {:at (c2p ax [(value s :t) (func (value s :t))]) :z 1})))
     (play (set-value :t xmin))
     (wait)]))

(defscene graph-area-plot
  (let [ax (axes {:x [0 5] :y [0 6] :x-length 12 :y-length 6 :numbers {:x [2 3]}})
        f1 (fn [x] (- (* 4 x) (* x x)))
        f2 (fn [x] (+ (* 0.8 x x) (* -3 x) 4))]
    [(add :ax ax)
     (add :labels (axis-labels ax))
     (add :curve-1 (plot-on ax f1 {:x-range [0 4] :color "#58C4DD"}))
     (add :curve-2 (plot-on ax f2 {:x-range [0 4] :color "#C9E2AE"}))
     (add :line-1 (vertical-line ax 2 f1))
     (add :line-2 (vertical-line ax 3 f1))
     (add :riemann (riemann-rects ax f1 {:x-range [0.3 0.6] :dx 0.03 :color :blue}))
     (add :area (area ax f2 [2 3] {:bounded-by f1 :color :grey}))
     (wait)]))

(defscene polygon-on-axes
  (let [ax   (axes {:x [0 10] :y [0 10] :x-length 6 :y-length 6})
        k    25
        rect (fn [t] (polygon (map #(c2p ax %) [[t (/ k t)] [0 (/ k t)] [0 0] [t 0]])
                              {:stroke "#FFEA94" :fill :blue :fill-opacity 0.5 :stroke-width 1}))]
    [(add :ax ax)
     (add :graph (plot-on ax #(/ k %) {:color "#F4D345" :x-range [(/ k 10) 10]}))
     (add :t (tracker 5))
     (always :dot (fn [s _] (dot {:at (c2p ax [(value s :t) (/ k (value s :t))]) :z 10})))
     (play (create :polygon (rect 5)))                       ; Create(always_redraw(...))
     (always :polygon (fn [s _] (rect (value s :t))))
     (play (set-value :t 10))
     (play (set-value :t (/ k 10)))
     (play (set-value :t 5))]))

(defscene heat-diagram-plot
  (let [ax (axes {:x [0 40] :y [-8 32] :step [5 5] :x-length 9 :y-length 6 :numbers {:x 5 :y 5}})
        pts (map vector [0 8 38 39] [20 0 0 -5])]
    [(add :ax ax)
     (add :labels (axis-labels ax "\\Delta Q" "T[^\\circ C]"))
     (add :graph (group (concat [(path (map #(c2p ax %) pts) {:color :yellow})]
                                (for [p pts] (dot {:at (c2p ax p) :color :yellow})))))
     (wait)]))

;; --- Special Camera Settings -------------------------------------------------

(defscene following-graph-camera
  (let [ax    (axes {:x [-1 10] :y [-1 10] :x-length 12 :y-length 6})
        graph (plot-on ax #(js/Math.sin %) {:color :blue :x-range [0 (* 3 pi)]})
        start (c2p ax [0 0])
        end   (c2p ax [(* 3 pi) (js/Math.sin (* 3 pi))])]
    [(add :ax ax) (add :graph graph)
     (add :dot-1 (dot {:at start})) (add :dot-2 (dot {:at end}))
     (add :moving-dot (dot {:at start :color :orange :z 1}))
     (play (move-camera {:zoom 2 :center start}))              ; frame.scale(0.5).move_to(dot)
     (always camera-id (fn [s _] (assoc (:camera s) :center (get-in s [:mobs :moving-dot :pos]))))
     (play {:rate :linear} (move-along-path :moving-dot graph))
     (stop-always camera-id)
     (play (move-camera {:zoom 1 :center [0 0]}))]))

(defscene moving-zoomed-scene-around
  ;; contributed to Manim by TheoremofBeethoven
  (let [px     [[0 100 30 200] [255 0 5 33]]
        img    (image {:pixels (fn [u v] (let [g (/ (get-in px [(if (> v 0.5) 0 1) (js/Math.round (* u 3))]) 255)] [g g g]))
                       :size [4 2] :nearest true}
                      {:width 14 :height 7})
        zv     (zoomed-view {:frame [-2 2 1.8 0.3] :display [3.61 2 6 1]})
        rect   (fn [[x y w h] color] (rectangle {:width w :height h :at [x y] :color color :stroke-width 3 :fixed true}))
        scaled (fn [zv [kx ky] which] (update zv which (fn [[x y w h]] [x y (* w kx) (* h ky)])))
        zv2    (-> zv (scaled [0.5 1.5] :frame) (scaled [0.5 1.5] :display))
        zv3    (scaled zv2 [2 2] :display)                       ; ScaleInPlace(zoomed_display, 2)
        zv4    (update-in zv3 [:frame 1] - 2.5)                  ; frame.shift(2.5 * DOWN)
        frame-text (next-to (text "Frame" {:color :purple :font-size 67}) (rect (:frame zv) :purple) :down)
        zoom-text  (next-to (text "Zoomed camera" {:color :red :font-size 67}) (rect (:display zv) :red) :down)]
    [(add :image img)
     (add :dot (dot {:at [-2 2]}))
     (play (create :frame (rect (:frame zv) :purple)) (fade-in :frame-text frame-text {:shift [0 1]}))
     (add :zoom (pop-out-from zv))                             ; activate_zooming
     (always :frame (fn [s _] (rect (get-in s [:mobs :zoom :frame]) :purple)))
     (always :display-frame (fn [s _] (rect (get-in s [:mobs :zoom :display]) :red)))
     (play (transform :zoom zv))                               ; pop-out animation
     (play (fade-in :zoom-text zoom-text {:shift [0 1]}))
     (play (transform :zoom zv2) (fade-out :zoom-text) (fade-out :frame-text))
     (wait)
     (play (transform :zoom zv3))
     (wait)
     (play (transform :zoom zv4))
     (wait)
     (play (transform :zoom (pop-out-from zv4)))               ; pop back in
     (stop-always :frame) (stop-always :display-frame) (remove-mob :zoom)
     (play (uncreate :display-frame) (fade-out :frame))
     (wait)]))

(defscene fixed-in-frame-mobject-test
  (set-camera {:phi (deg 75) :theta (deg -45) :projection :persp})
  (add :axes (axes {:x [-6 6] :y [-5 5] :z [-4 4]}))
  (add :text3d (text "This is a 3D text" {:fixed true :at [-4.6 3.4]}))
  (wait)
  ;; not in the original: orbit to show the text stays fixed in the frame
  (play {:run-time 3} (orbit-camera (deg 60))))

(defscene three-d-light-source-position
  (set-light {:pos [0 0 -3]})                                 ; light_source.move_to(3*IN)
  (set-camera {:phi (deg 75) :theta (deg 30) :projection :persp})
  (add :axes (axes {:x [-6 6] :y [-5 5] :z [-4 4]}))
  (add :sphere (surface (fn [u v] [(* 1.5 (js/Math.cos u) (js/Math.cos v))
                                   (* 1.5 (js/Math.cos u) (js/Math.sin v))
                                   (* 1.5 (js/Math.sin u))])
                        {:u [(- (/ pi 2)) (/ pi 2)] :v [0 tau] :res [15 32]
                         :texture {:checker ["#E65A4C" "#CF5044"] :n [15 32]}}))
  (wait 2))

(defscene three-d-camera-rotation
  (set-camera {:phi (deg 75) :theta (deg 30) :projection :persp})
  (add :circle (circle))
  (add :axes (axes {:x [-6 6] :y [-5 5] :z [-4 4]}))
  (play {:run-time 1 :rate :linear} (orbit-camera 0.1))       ; ambient rotation, rate 0.1
  (play (move-camera {:phi (deg 75) :theta (deg 30)}))
  (wait))

(defscene three-d-camera-illusion-rotation
  (set-camera {:phi (deg 75) :theta (deg 30) :projection :persp})
  (add :circle (circle))
  (add :axes (axes {:x [-6 6] :y [-5 5] :z [-4 4]}))
  ;; 3D illusion rotation, rate 2: the camera wobbles around its start angle
  (play {:run-time (/ pi 2) :rate :linear}
        (animation (fn [s a]
                     (let [w (* 2 a (/ pi 2) 2)]
                       (-> s
                           (assoc-in [:camera :phi] (+ (deg 75) (* 0.2 (js/Math.sin w))))
                           (assoc-in [:camera :theta] (+ (deg 30) (* 0.2 (- 1 (js/Math.cos w)))))))))))

(defscene three-d-surface-plot
  (set-camera {:phi (deg 75) :theta (deg -30) :projection :persp})
  (add :axes (axes {:x [-6 6] :y [-5 5] :z [-4 4]}))
  (add :gauss (surface (fn [u v]
                         (let [d2 (+ (* u u) (* v v))]
                           [(* 2 u) (* 2 v) (* 2 (js/Math.exp (- (/ d2 (* 2 0.4 0.4)))))]))
                       {:u [-2 2] :v [-2 2] :res [24 24] :opacity 0.5
                        :texture {:checker [:orange :blue] :n [24 24]}}))
  (wait 2))

;; --- Advanced Projects -------------------------------------------------------

(defscene opening-manim
  (let [[title basel] (arrange [(tex-text "This is some \\LaTeX")
                                (tex "\\sum_{n=1}^\\infty \\frac{1}{n^2} = \\frac{\\pi^2}{6}")]
                               :down)
        transform-title (to-corner (tex-text "That was a transform") :ul)
        grid       (number-plane)
        grid-title (centered-at (tex-text "This is a grid" {:font-size 72 :z 1}) (center transform-title))
        grid-transform-title (align-to (tex-text "That was a non-linear function \\\\ applied to the grid" {:z 1})
                                       grid-title :ul)
        n-lines    (count (:children grid))]
    [(play (write :title title) (fade-in :basel basel {:shift [0 -1]}))
     (wait)
     (play (transform :title transform-title)
           (lagged-start (for [i (range (count (:children basel)))]
                           (in-part :basel i #(fade-out % {:shift [0 -1]})))))
     (wait)
     (add :grid (update grid :children (fn [cs] (mapv #(assoc % :draw 0) cs))))
     (play {:run-time 3}
           (fade-out :title)
           (fade-in :grid-title grid-title {:shift [0 1]})
           (lagged-start (for [i (range n-lines)] (in-part :grid i #(create %))) {:lag-ratio 0.1}))
     (wait)
     (play {:run-time 3}
           (apply-function :grid (fn [[x y]] [(+ x (js/Math.sin y)) (+ y (js/Math.sin x)) 0])))
     (wait)
     (play (transform :grid-title grid-transform-title))
     (wait)]))

(defscene sine-curve-unit-circle
  ;; contributed to Manim by heejin_park, https://infograph.tistory.com/230
  (let [offset (fn [t] (* 0.25 (min t 8.5)))                  ; turns around the circle
        dot-at (fn [t] (let [a (* tau (offset t))]
                         [(+ -4 (js/Math.cos a)) (js/Math.sin a)]))]
    [(add :x-axis (line [-6 0] [6 0]))
     (add :y-axis (line [-4 -2] [-4 2]))
     (for [[i label] (map-indexed vector ["\u03C0" "2\u03C0" "3\u03C0" "4\u03C0"])]
       (add (keyword (str "label" i)) (text label {:font-size 34 :at [(+ -1 (* 2 i)) -0.45]})))
     (add :circle (circle {:radius 1 :at [-4 0]}))
     (always :dot (fn [_ t] (dot {:radius 0.08 :color :yellow :at (dot-at t) :z 2})))
     (always :to-circle (fn [_ t] (line [-4 0] (dot-at t) {:color :blue})))
     (always :to-curve (fn [_ t] (line (dot-at t) [(+ -3 (* 4 (offset t))) (second (dot-at t))]
                                       {:color "#FFF1B6" :stroke-width 2})))
     (always :curve (fn [_ t]
                      (when (pos? (offset t))
                        (path (for [k (range 200)]
                                (let [o (* (offset t) (/ k 199))]
                                  [(+ -3 (* 4 o)) (js/Math.sin (* tau o))]))
                              {:color "#F4D345"}))))
     (wait 8.5)
     (wait)]))
