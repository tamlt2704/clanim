(ns clanim.color
  "Colours as [r g b] vectors with components in [0,1].")

(def palette
  "Manim-like named colours."
  {:white "#FFFFFF" :black "#000000" :grey "#888888"
   :blue "#58C4DD" :teal "#5CD0B3" :green "#83C167"
   :yellow "#FFFF00" :gold "#F0AC5F" :orange "#FF862F"
   :red "#FC6255" :maroon "#C55F73" :pink "#D147BD" :purple "#9A72AC"})

(defn hex->rgb [s]
  (let [ch (fn [i] (/ (js/parseInt (subs s i (+ i 2)) 16) 255))]
    [(ch 1) (ch 3) (ch 5)]))

(defn ->rgb
  "Accept :blue, \"#58C4DD\" or [r g b]."
  [c]
  (cond
    (keyword? c) (hex->rgb (get palette c "#FFFFFF"))
    (string? c)  (hex->rgb c)
    :else        c))
