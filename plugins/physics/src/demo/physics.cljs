(ns demo.physics
  "Examples for the physics plugin."
  (:require [clanim.core :refer [defscene]]
            [clanim.plugin.physics :as phys]))

(defscene physics-balls
  (play (write :title (title "Gravity and collisions" {:font-size 40})))
  (phys/balls :w {:floor -2.6 :bodies [{:pos [-5 2] :vel [3 0]} {:pos [-2 3] :vel [1.5 1] :radius 0.4}
                           {:pos [1 1] :vel [-2 2] :radius 0.25} {:pos [4 3] :vel [-3 0] :radius 0.5 :mass 2}
                           {:pos [0 3.2] :vel [0 0] :restitution 0.6}]})
  (trace :path :w/b0 {:color :blue})
  (voiceover "Five balls fall, bounce off the floor, and knock into each other."
    (phys/run :w 6))
  (wait 0.5))

(defscene physics-pendulum
  (phys/pendulum :p {:pivot [-3 2.5] :length 3 :angle 1.2 :damping 0.15})
  (phys/spring :s {:anchor [3 3] :stretch 1.2})
  (trace :swing :p/b0 {:color :yellow})
  (voiceover "A damped pendulum and a mass on a spring. Both slowly lose energy."
    (phys/run :p 6))
  (wait 0.5))

(defscene physics-orbits
  (phys/orbits :o {:bodies [{:pos [0 0] :mass 20 :radius 0.35}
                            {:pos [2.5 0] :vel [0 2.8] :mass 0.01 :color :blue}
                            {:pos [-3.5 0] :vel [0 -2.4] :mass 0.01 :color :red}]})
  (trace :t1 :o/b1 {:color :blue})
  (trace :t2 :o/b2 {:color :red})
  (phys/run :o 8))
