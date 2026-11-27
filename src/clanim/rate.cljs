(ns clanim.rate
  "Rate functions (easing), like Manim's `rate_functions`.
  Each maps raw progress t in [0,1] to eased progress.")

(defn clamp01 [x] (max 0 (min 1 x)))

(defn linear [t] (clamp01 t))

(defn smooth
  "Manim's default: smoothstep, slow-fast-slow."
  [t]
  (let [x (clamp01 t)] (* x x (- 3 (* 2 x)))))

(defn smoother [t]
  (let [x (clamp01 t)] (* x x x (+ 10 (* x (- (* x 6) 15))))))

(defn ease-in [t] (let [x (clamp01 t)] (* x x)))

(defn ease-out [t] (let [x (- 1 (clamp01 t))] (- 1 (* x x))))

(defn rush-into [t] (* 2 (smooth (* 0.5 (clamp01 t)))))

(defn rush-from [t] (- (* 2 (smooth (* 0.5 (+ 1 (clamp01 t))))) 1))

(defn there-and-back
  "0 -> 1 at the middle -> back to 0. Good for pulses (see `indicate`)."
  [t]
  (let [x (clamp01 t)]
    (smooth (if (< x 0.5) (* 2 x) (* 2 (- 1 x))))))

(defn wiggle
  "Decaying oscillation that starts and ends at 0."
  [t]
  (let [x (clamp01 t)]
    (* (js/Math.sin (* 6 js/Math.PI x)) (- 1 x))))

(def by-name
  {:linear linear :smooth smooth :smoother smoother
   :ease-in ease-in :ease-out ease-out
   :rush-into rush-into :rush-from rush-from
   :there-and-back there-and-back :wiggle wiggle})

(defn ->fn
  "Accept a keyword (:smooth) or a function; return the function."
  [r]
  (if (fn? r) r (get by-name r smooth)))
