(ns demo.docs
  "Short scenes, one per feature, shown live on the docs page (docs/index.html).
  The docs page code blocks are generated from this file: python3 docs/build.py"
  (:require [clanim.core :refer [defscene]]))

(defscene gallery
  (play {:run-time 2}
        (create :a (circle {:at [-4.5 1.3] :fill-opacity 0.5}))
        (create :b (square {:side 1.6 :at [-1.5 1.3] :color :blue :fill-opacity 0.5}))
        (create :c (triangle {:radius 1 :at [1.5 1.1] :fill-opacity 0.5}))
        (create :d (star {:at [4.5 1.3] :fill-opacity 0.5}))
        (create :e (regular-polygon 6 {:at [-4.5 -1.6] :color :teal :fill-opacity 0.5}))
        (create :f (rectangle {:width 2 :height 1.2 :at [-1.5 -1.6] :color :pink :fill-opacity 0.5}))
        (create :g (line [0.7 -2.3] [2.3 -0.9] {:color :yellow}))
        (create :h (dot {:radius 0.25 :at [4.5 -1.6] :color :red})))
  (wait 1))

(defscene morph
  (play (create :s (circle {:radius 1.8 :color :blue :fill-opacity 0.6})))
  (play (transform :s (square {:side 3 :color :green :fill-opacity 0.6})))
  (play (transform :s (triangle {:radius 2 :color :orange :fill-opacity 0.6})))
  (play (transform :s (star {:outer 2.2 :color :gold :fill-opacity 0.6})))
  (play (transform :s (circle {:radius 1.8 :color :blue :fill-opacity 0.6}))))

(defscene animate
  (play (fade-in :sq (square {:color :blue :fill-opacity 0.6}) {:shift [0 -1]}))
  (play (shift :sq [-3 0]) (rotate :sq (/ tau 4)))
  (play (scale :sq 1.6) (set-color :sq :pink))
  (play (indicate :sq))
  (play (move-to :sq [3 0]) (scale :sq 0.5))
  (play (fade-out :sq)))

(defscene easing
  (for [[i r] (map-indexed vector [:linear :smooth :ease-in :there-and-back])]
    (let [y (- 2 (* 1.4 i))
          id (keyword (str "d" i))]
      [(add (keyword (str "l" i)) (text (name r) {:font-size 28 :at [-4.8 y]}))
       (add id (dot {:radius 0.18 :at [-2.5 y] :color :yellow}))]))
  (play {:run-time 2.5}
        (with-rate (shift :d0 [6 0]) :linear)
        (with-rate (shift :d1 [6 0]) :smooth)
        (with-rate (shift :d2 [6 0]) :ease-in)
        (with-rate (shift :d3 [6 0]) :there-and-back))
  (wait 0.5))

(defscene text-and-code
  (play (write :t (text "Text types on" {:font-size 56 :at [0 2.2] :color :yellow})))
  (play {:run-time 2.5 :rate :linear}
        (write :c (code "(defscene hello\n  (play (create :c (circle)))\n  (play (transform :c (square))))"
                        {:font-size 26 :at [0 -0.6]})))
  (play (indicate :t))
  (wait 0.5))

(defscene groups
  (play (create :g (group [(circle {:radius 0.6 :at [-1.6 0]})
                           (square {:side 1.1})
                           (triangle {:radius 0.7 :at [1.6 -0.1]})]
                          {:color :teal})))
  (play (shift :g [0 1.5]) (rotate :g (/ tau 8)))
  (play (set-color :g :orange) (scale :g 1.4))
  (play (shift :g [0 -1.5]) (rotate :g (- (/ tau 8)))))

(defscene solids
  (set-camera {:phi (deg 65) :theta (deg -50) :projection :persp})
  (play (create :s (sphere {:radius 1.6 :color :blue})))
  (play (transform :s (torus {:major 1.6 :minor 0.6 :color :teal})))
  (play (transform :s (cube {:side 2.6 :color :red})))
  (play (transform :s (surface (fn [u v] [u v (* 0.5 (js/Math.sin (* 2 u)) (js/Math.cos (* 2 v)))])
                               {:u [-2.5 2.5] :v [-2.5 2.5] :color :purple})))
  (play (transform :s (sphere {:radius 1.6 :color :blue}))))

(defscene camera
  (play (create :ax (axes {:x [-4 4] :y [-4 4] :z [-3 3]}))
        (create :h (parametric-curve
                    (fn [t] [(* 2.5 (js/Math.cos t)) (* 2.5 (js/Math.sin t)) (* 0.22 t)])
                    (* -2 tau) (* 2 tau) {:color :yellow})))
  (play {:run-time 2} (move-camera {:phi (deg 70) :theta (deg -45) :projection :persp}))
  (play {:run-time 4} (orbit-camera (deg 180)))
  (play {:run-time 2} (move-camera {:phi 0 :theta (deg 270) :zoom 1.3})))

(defscene custom
  (add :c (dot {:radius 0.2 :color :pink}))
  (add :path (parametric-curve (fn [t] [(* 4 (js/Math.sin t)) (* 2 (js/Math.sin (* 2 t)))])
                               0 tau {:color :grey :stroke-width 2}))
  ;; any (fn [state alpha] state') is an animation; here: follow a figure-eight
  (play {:run-time 4 :rate :linear}
        (animation (fn [state a]
                     (let [t (* tau a)]
                       (assoc-in state [:mobs :c :pos]
                                 [(* 4 (js/Math.sin t)) (* 2 (js/Math.sin (* 2 t))) 0]))))))

(defscene textures
  (set-camera {:phi (deg 65) :theta (deg -60) :projection :persp})
  (play (create :p (sphere {:radius 1.8 :texture "textures/planet.png"})))
  (play {:run-time 3 :rate :linear} (rotate :p tau))
  (play (transform :p (image "textures/planet.png" {:width 6 :height 3})))
  (play (move-camera {:phi 0 :theta (deg -90)}))
  (play (transform :p (torus {:major 1.6 :minor 0.6
                              :texture {:checker [:blue :teal] :n [24 12]}}))))

(defscene math
  (play {:run-time 2} (write :eq (tex "e^{i\\pi} + 1 = 0" {:font-size 80})))
  (play (transform :eq (tex "a^2 + b^2 = c^2" {:font-size 80 :color :yellow})))
  (play (transform :eq (tex "\\int_0^1 x^2\\,dx = \\frac{1}{3}" {:font-size 80 :color :blue})))
  (play (shift :eq [0 1.6])
        (write :sum (tex "\\sum_{n=1}^{\\infty} \\frac{1}{n^2} = \\frac{\\pi^2}{6}"
                         {:font-size 64 :color :green :at [0 -1.4]})))
  (play (indicate :sum))
  (wait))

(defscene layout
  (let [shapes (arrange [(circle {:radius 0.6 :fill-opacity 0.5})
                         (square {:side 1.2 :color :blue :fill-opacity 0.5})
                         (triangle {:radius 0.7 :fill-opacity 0.5})
                         (star {:outer 0.7 :fill-opacity 0.5})]
                        :right {:buff 0.8 :at [0 0.5]})
        row    (group shapes)]
    [(play {:run-time 1.5} (create :row row))
     (play (create :box (surrounding-rect row)))
     (play (create :br (brace row :down)))
     (play (write :label (brace-label (brace row :down) "arrange :right, buff 0.8")))
     (play (write :title (to-edge (text "next-to, arrange, to-edge, brace" {:font-size 34}) :up))
           (create :arrow (arrow (edge-point (nth shapes 3) :ur) [5.5 2.6] {:color :yellow})))
     (wait)]))

(defscene voice
  ;; ManimGX style: animations start on their [bracketed] words
  (add :sq (tex "x^2" {:font-size 96 :at [-2 0.5]}))
  (say "The derivative of [x squared] is [two x]."
       (indicate :sq)
       (write :d (tex "2x" {:font-size 96 :at [2 0.5]})))
  ;; Manim Voiceover style: the block waits for the narration; bookmarks mark words
  (voiceover "Now we clear the board, <bookmark mark='c'/> and draw a circle."
    (play (fade-out :sq) (fade-out :d))
    (wait-until-bookmark "c")
    (play (create :c (circle {:radius 1.5 :color :blue :fill-opacity 0.5})))))

(defscene attention
  (add :eq (tex "a^2 + b^2 = c^2" {:font-size 72 :at [0 1.5]}))
  (add :sq (square {:side 1.4 :color :blue :fill-opacity 0.5 :at [-3.5 -1.5]}))
  (add :wave (graph #(* 0.4 (js/Math.sin (* 2 %))) -1.5 1.5 {:color :teal :at [0 -1.5]}))
  (add :c (circle {:radius 0.7 :color :pink :fill-opacity 0.5 :at [3.5 -1.5]}))
  (play (circumscribe :eq))
  (play (indicate :eq))
  (play (wiggle :sq))
  (play (flash :c) (focus-on :c))
  (play {:run-time 1.5} (show-passing-flash :wave))
  (play {:run-time 1.5} (apply-wave :eq))
  (play (circumscribe :c {:shape :circle}))
  (play {:run-time 2} (succession (fade-out :sq) (spin-in :s2 (star {:fill-opacity 0.6 :at [-3.5 -1.5]})))))

(defscene multi-camera
  ;; the main camera: a high overview
  (set-camera {:phi (deg 55) :theta (deg -70) :zoom 0.75 :projection :persp})
  (add :ground (surface (fn [u v] [u v (* 0.35 (js/Math.sin u) (js/Math.cos v))])
                        {:u [-5 5] :v [-5 5] :res [40 40]
                         :texture {:checker ["#2e7d32" "#43a047"] :n [20 20]}}))
  (add :ball (sphere {:radius 0.35 :color :red :at [4 0 0.8]}))
  ;; a second camera, zoomed in, that follows the ball
  (camera-view :close {:display (screen-rect :top-right)
                       :camera {:phi (deg 65) :theta (deg -40) :zoom 3.5 :projection :persp}
                       :label "close-up"})
  (follow :close :ball)
  (play {:run-time 4 :rate :linear}
        (move-along-path :ball (parametric-curve (fn [t] [(* 4 (js/Math.cos t)) (* 3 (js/Math.sin t)) 0.8]) 0 tau)))
  ;; grow it into a split screen, turning its camera on the way
  (play {:run-time 1.5} (move-view :close {:display (screen-rect :right) :camera {:theta (deg 140)}}))
  (play {:run-time 4 :rate :linear}
        (move-along-path :ball (parametric-curve (fn [t] [(* 4 (js/Math.cos t)) (* 3 (js/Math.sin t)) 0.8]) 0 tau)))
  (wait 0.5))
