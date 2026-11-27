(ns demo.scenes
  "Example scenes. This is all user code: one require, then `defscene`.
  Save the file and the open scene updates in place."
  (:require [clanim.core :as m :refer [defscene]]))

(defscene hello
  "The smallest useful scene."
  (play (write :t (title "Hello, clanim")))
  (play (create :c (circle {:radius 1.5 :color :blue :fill-opacity 0.5})))
  (play (transform :c (square {:side 2.5 :color :green :fill-opacity 0.5})))
  (play (rotate :c (/ tau 4)) (shift :c [2 0]))
  (play (indicate :c))
  (play (fade-out :c) (fade-out :t)))

(defscene shapes
  (play (write :title (title "Shapes")))
  (play (create :c (circle {:radius 1.5 :color :blue :fill-opacity 0.5})))
  (play (transform :c (triangle {:radius 1.8 :color :orange :fill-opacity 0.5})))
  (play (transform :c (star {:outer 1.8 :color :gold :fill-opacity 0.5})))
  (play {:run-time 1.5}
        (shift :c [-3.5 0])
        (rotate :c (/ tau 4))
        (fade-in :p (regular-polygon 6 {:radius 1.2 :color :pink :fill-opacity 0.6 :at [3.5 0]})
                 {:shift [0 -1]}))
  (play (indicate :p))
  (play (set-color :c :teal) (scale :p 0.6))
  (wait 0.5)
  (play (fade-out :c) (fade-out :p) (fade-out :title)))

(defscene graphs
  (play {:run-time 1.5}
        (write :title (title "y = sin(2x)"))
        (create :ax (axes {:x [-6 6] :y [-2 2]})))
  (play {:run-time 2} (create :sin (graph #(js/Math.sin (* 2 %)) -6 6 {:color :yellow})))
  (play (grow-from-center :d (dot {:radius 0.12 :at [(/ pi 4) 1] :color :red})))
  (play (transform :sin (graph #(* 0.5 (js/Math.cos %)) -6 6 {:color :blue}))
        (transform :title (title "y = cos(x) / 2"))
        (fade-out :d))
  (wait 1)
  (play (uncreate :sin) (fade-out :ax) (fade-out :title)))

(def fib-src
  "(defn fib [n]
  ;; the classic, slow on purpose
  (if (< n 2)
    n
    (+ (fib (- n 1)) (fib (- n 2)))))

(map fib (range 10)) ; => (0 1 1 2 3 5 8 13 21 34)")

(defscene code-block
  (play (write :title (title "Code")))
  (play {:run-time 3 :rate :linear} (write :code (code fib-src {:font-size 26})))
  (play (indicate :code {:scale-by 1.05}))
  (play (shift :code [0 -0.6])
        (fade-in :py (code "def fib(n):\n    return n if n < 2 else fib(n-1) + fib(n-2)"
                           {:language :python :font-size 22 :at [0 1.9]})))
  (wait 1)
  (play (fade-out :code) (fade-out :py) (fade-out :title)))

(defscene three-d
  (play (write :title (title "3D")))
  (play {:run-time 2}
        (move-camera {:phi (deg 70) :theta (deg -45) :projection :persp})
        (create :axes (axes {:x [-4 4] :y [-4 4] :z [-3 3]})))
  (play (create :ball (sphere {:radius 1.5 :color :blue})))
  (play (transform :ball (torus {:color :teal})))
  (play (transform :ball (cube {:side 2.4 :color :red})))
  (play {:run-time 4 :rate :linear}
        (orbit-camera (deg 180))
        (create :helix (parametric-curve
                        (fn [t] [(* 2.5 (js/Math.cos t)) (* 2.5 (js/Math.sin t)) (* 0.22 t)])
                        (* -2 tau) (* 2 tau) {:color :yellow})))
  (play (transform :ball (surface (fn [u v] [u v (* 0.4 (js/Math.sin (* 2 u)) (js/Math.cos (* 2 v)))])
                                  {:u [-2.5 2.5] :v [-2.5 2.5] :color :purple})))
  (play {:run-time 2}
        (move-camera {:phi 0 :theta (deg 270)})
        (fade-out :helix) (fade-out :axes) (fade-out :ball))
  (play (fade-out :title)))
