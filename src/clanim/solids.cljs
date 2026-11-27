(ns clanim.solids
  "Lit 3D surfaces. A :surface mobject is a (nu+1) x (nv+1) grid of vertices:
    {:kind :surface :grid [nu nv] :verts [[x y z] ...] :fill-color [r g b] ...}
  All built-in solids use the same default grid, so they morph into each other
  with `transform` (sphere -> torus -> cube -> image).

  Textures (:texture option on any surface):
    \"textures/earth.jpg\"           an image URL, mapped with u -> x, v -> y
    {:checker [:blue :teal] :n [16 8]}  a generated checkerboard (Manim's look)
    {:pixels (fn [u v] [r g b]) :size [256 256]}  computed pixels (an image array)
  Grid point (i, j) gets texture coordinate (i/nu, j/nv)."
  (:require [clanim.geom :as g]
            [clanim.color :refer [->rgb]]
            [clanim.shapes :refer [base place colorize]]))

(def default-res [48 24])

(defn surface
  "Parametric surface: (f u v) -> [x y z], u in :u [u0 u1], v in :v [v0 v1].
  Options: :res [nu nv], :flat true for faceted shading, :texture (see ns doc),
  :unlit true to ignore lights (images, flat colour), plus the common ones."
  ([f] (surface f {}))
  ([f {:keys [u v res flat texture unlit] :or {u [0 1] v [0 1] res default-res} :as opts}]
   (let [[nu nv] res
         [u0 u1] u
         [v0 v1] v
         verts (vec (for [j (range (inc nv)) i (range (inc nu))]
                      (g/v3 (f (g/lerp u0 u1 (/ i nu)) (g/lerp v0 v1 (/ j nv))))))]
     (-> (merge base {:kind :surface :grid res :verts verts :flat (boolean flat)
                      :unlit (boolean unlit) :texture texture
                      :stroke-color (->rgb :blue) :fill-color (->rgb :blue)})
         (colorize (cond-> opts texture (update :color #(or % :white))))   ; textures untinted
         (place opts)))))

(defn- sphere-point [r u v]
  [(* r (js/Math.sin v) (js/Math.cos u))
   (* r (js/Math.sin v) (js/Math.sin u))
   (* r (js/Math.cos v))])

(defn sphere
  ([] (sphere {}))
  ([{:keys [radius] :or {radius 1} :as opts}]
   (surface #(sphere-point radius %1 %2)
            (merge {:u [0 g/tau] :v [g/pi 0]} opts))))   ; v: south -> north, image top = north

(defn torus
  ([] (torus {}))
  ([{:keys [major minor] :or {major 1.5 minor 0.5} :as opts}]
   (surface (fn [u v]
              (let [r (+ major (* minor (js/Math.cos v)))]
                [(* r (js/Math.cos u)) (* r (js/Math.sin u)) (* minor (js/Math.sin v))]))
            (merge {:u [0 g/tau] :v [0 g/tau] :color :teal} opts))))

(defn cube
  "A cube built on the sphere grid (each sphere point pushed out to the cube),
  so it morphs cleanly with sphere/torus. Edges are slightly rounded."
  ([] (cube {}))
  ([{:keys [side] :or {side 2} :as opts}]
   (surface (fn [u v]
              (let [p (sphere-point 1 u v)
                    m (apply max (map js/Math.abs p))]
                (mapv #(* (/ side 2) (/ % m)) p)))
            (merge {:u [0 g/tau] :v [g/pi 0] :flat true :color :red} opts))))

(defn image
  "A picture on a flat rectangle (Manim's ImageMobject). It is a surface on the
  same grid as the solids, so it can morph into a sphere, torus or cube.
    (image \"textures/photo.jpg\" {:width 4 :height 3})"
  ([src] (image src {}))
  ([src {:keys [width height] :or {width 4 height 3} :as opts}]
   (surface (fn [u v] [(* width (- u 0.5)) (* height (- v 0.5)) 0])
            (merge {:texture src :unlit true} opts))))
