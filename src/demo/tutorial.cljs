(ns demo.tutorial
  "The Manim Community tutorials, step by step, in clanim:
  Quickstart (docs.manim.community/en/stable/tutorials/quickstart.html) and
  Manim's building blocks (.../tutorials/building_blocks.html).
  The same steps as clanim scripts are in demo/scripts/tutorial/."
  (:require [clanim.core :as m :refer [defscene]]))

;; --- Quickstart ---

;; Animating a circle. A circle, filled pink and half see-through, drawn on screen.
(defscene create-circle
  (play (create :circle (circle {:color :pink :fill-opacity 0.5}))))

;; Transforming a square into a circle. The square is turned 45 degrees before it is drawn;
;; transform keeps the square's id (:square) and gives it the circle's shape.
(defscene square-to-circle
  (play (create :square (square {:rot (/ pi 4) :color :white})))
  (play (transform :square (circle {:color :pink :fill-opacity 0.5})))
  (play (fade-out :square)))

;; Positioning mobjects. next-to puts the square to the right of the circle, 0.5 apart;
;; both are drawn in one play, so at the same time.
(defscene square-and-circle
  (let [c (circle {:color :pink :fill-opacity 0.5})
        s (next-to (square {:color :blue :fill-opacity 0.5}) c :right {:buff 0.5})]
    [(play (create :circle c) (create :square s))]))

;; Using .animate syntax. In clanim every change is already an animation, played with play.
(defscene animated-square-to-circle
  (play (create :square (square {:color :white})))
  (play (rotate :square (/ pi 4)))
  (play (transform :square (circle {:color :white})))
  (play (set-fill :square :pink {:opacity 0.5})))

;; Two ways to rotate. Two squares turn 180 degrees, side by side, for 2 seconds. In Manim,
;; .animate.rotate takes the shortest way (the square shrinks); in clanim both turn smoothly.
(defscene different-rotations
  (play {:run-time 2}
        (create :left (square {:color :blue :fill-opacity 0.7 :at [-2 0]}))
        (create :right (square {:color :green :fill-opacity 0.7 :at [2 0]})))
  (play {:run-time 2} (rotate :left pi) (rotate :right pi))
  (wait))

;; Transform vs ReplacementTransform. transform: :a takes each new shape and keeps its id.
;; replacement-transform: :a becomes :b, then :b becomes :c (the old id is gone).
(defscene two-transforms
  (add :a (circle {:color :white}))
  (play (transform :a (square {:color :white})))
  (play (transform :a (triangle {:color :white})))
  (play (fade-out :a))
  (wait 0.5)
  (add :a (circle {:color :white}))
  (play (replacement-transform :a :b (square {:color :white})))
  (play (replacement-transform :b :c (triangle {:color :white})))
  (play (fade-out :c)))

;; Transforming in a loop. Clojure's for makes one play per shape.
(defscene transform-cycle
  (add :a (circle {:color :white}))
  (wait)
  (for [t [(square {:color :white}) (triangle {:color :white})]]
    (play (transform :a t))))

;; --- Building blocks ---

;; Creating and displaying mobjects. add shows a circle at once, remove-mob takes it away.
(defscene creating-mobjects
  (add :circle (circle {:color :white}))
  (wait 1)
  (remove-mob :circle)
  (wait 1))

;; Shapes. A circle, a square and a triangle, moved one unit left, up and right.
(defscene shapes
  (add :circle (circle {:at [-1 0] :color :white}))
  (add :square (square {:at [0 1] :color :white}))
  (add :triangle (triangle {:at [1 0] :color :white}))
  (wait 1))

;; Placing mobjects. centered-at (Manim's move_to), next-to and align-to.
(defscene mobject-placement
  (let [c (centered-at (circle {:color :white}) [-2 0])
        s (next-to (square {:color :white}) c :left)
        t (align-to (triangle {:color :white}) c :left)]
    [(add :circle c) (add :square s) (add :triangle t) (wait 1)]))

;; Styling mobjects. A thick green outline, a solid yellow fill, a half pink fill.
(defscene mobject-styling
  (add :circle (circle {:at [-1 0] :color :green :stroke-width 20}))
  (add :square (square {:at [0 1] :color :white :fill :yellow :fill-opacity 1}))
  (add :triangle (triangle {:at [1 0] :color :white :fill :pink :fill-opacity 0.5}))
  (wait 1))

;; Mobject on-screen order. :z decides what is drawn on top (higher is in front).
(defscene mobject-z-order
  (add :triangle (triangle {:at [1 0] :color :white :fill :pink :fill-opacity 0.5 :z 0}))
  (add :square (square {:at [0 1] :color :white :fill :yellow :fill-opacity 1 :z 1}))
  (add :circle (circle {:at [-1 0] :color :green :stroke-width 20 :z 2}))
  (wait 1))

;; Animations. Some show mobjects, some move or turn them, some remove them.
(defscene some-animations
  (play (fade-in :square (square {:color :white})))
  (play (rotate :square (/ pi 4)))
  (play (fade-out :square))
  (wait 1))

;; Animating methods. Change the colour, then move and turn at the same time.
(defscene animate-example
  (add :square (square {:color :red :fill-opacity 1}))
  (play (set-fill :square :white))
  (wait 1)
  (play (shift :square [0 1]) (rotate :square (/ pi 3)))
  (wait 1))

;; Animation run time. :run-time 3 makes this move take 3 seconds.
(defscene run-time
  (add :square (square {:color :white}))
  (play {:run-time 3} (shift :square [0 1]))
  (wait 1))

;; Creating a custom animation. A tracker counts from 0 to 100 in 4 seconds, steadily, and
;; `always` redraws the number from it every frame (Manim's updater).
(defscene counting-scene
  (add :n (tracker 0))
  (always :number (fn [s _] (text (.toFixed (value s :n) 2) {:font-size 160})))
  (wait)
  (play {:run-time 4 :rate :linear} (set-value :n 100))
  (wait))

;; Using coordinates of a mobject. A path's start, end, centre, top, bottom and middle, marked with dots.
(defscene mobject-example
  (let [a (path [[-1 -1] [1 -1] [1 1] [-1 1]] {:detail 4})
        [[x0 y0] [x1 y1]] (bbox a)
        start [-1 -1] end [-1 1] mid (center a)
        label (fn [s c] (text s {:font-size 24 :color c}))
        l1 (to-corner (label "start = [-1.0, -1.0, 0.0]" :yellow) :ur)
        l2 (next-to (label "end = [-1.0, 1.0, 0.0]" :red) l1 :down)
        l3 (next-to (label "center = [0.0, 0.0, 0.0]" :blue) l2 :down)
        big (fn [p c] (dot {:at p :color c :radius 0.16}))]
    [(add :l1 l1) (add :l2 l2) (add :l3 l3)
     (add :start (big start :yellow)) (add :end (big end :red))
     (add :top (big [(/ (+ x0 x1) 2) y1] "#C9E2AE")) (add :bottom (big [(/ (+ x0 x1) 2) y0] "#5E8C46"))
     (add :center (big mid :blue)) (add :middle (big (point-at a 0.5) :orange))
     (for [[i p] (map-indexed vector [[-1 -1] [1 -1] [1 1] [-1 1]])] (add (keyword (str "p" i)) (dot {:at p})))
     (add :a a)
     (wait 1)]))

;; Transforming mobjects into other mobjects. A square becomes a tilted rectangle, on a white background.
(defscene example-transform
  (set-background :white)
  (add :m (square {:color :red}))
  (play (transform :m (rectangle {:color :red :rot 0.2}))))

;; Lining up the points of a transform. Manim needs both shapes' start points to line up, or
;; the morph twists; clanim picks the best starting point itself, so both pairs morph the same way.
(defscene example-rotation
  (set-background :white)
  (add :m1 (square {:color :red :at [-1 0]}))
  (add :m2 (square {:color :blue :at [1 0]}))
  (play (transform :m1 (circle {:color :red :at [-1 0]}))
        (transform :m2 (circle {:color :blue :at [1 0]}))))
