(ns clanim.render
  "Draw a scene state {:mobs :camera} with three.js.

  Each mobject gets a 'node': a three.js Group plus the meshes for its kind.
  Every frame we create, update or remove nodes to match the data (a tiny
  reconciler). Fixed mobjects (:fixed true) go in an overlay scene drawn with
  a 2D camera, so titles stay put while the 3D camera moves.

  ^js tells the compiler a value is a JS object, so release builds keep its
  property names intact."
  (:require ["three" :as THREE]
            ["three/examples/jsm/lines/Line2.js" :refer [Line2]]
            ["three/examples/jsm/lines/LineGeometry.js" :refer [LineGeometry]]
            ["three/examples/jsm/lines/LineMaterial.js" :refer [LineMaterial]]
            [clojure.string :as str]
            [clanim.geom :as g]
            [clanim.code :as code]
            [clanim.color :refer [->rgb]]
            [clanim.rate :refer [clamp01]]))

(def frame-height 8)   ; Manim frame: 8 units tall, origin at the centre

;; ---------------------------------------------------------------
;; Setup / teardown
;; ---------------------------------------------------------------
(defn setup!
  "Create renderer, scenes, cameras and lights. Returns the app map."
  [^js parent]
  (let [body?    (identical? parent (.-body js/document))
        w        (if body? (.-innerWidth js/window) (.-clientWidth parent))
        h        (if body? (.-innerHeight js/window) (.-clientHeight parent))
        renderer (THREE/WebGLRenderer. #js {:antialias true})
        world    (THREE/Scene.)
        overlay  (THREE/Scene.)
        key      (THREE/DirectionalLight. 0xffffff 2.2)
        ambient  (THREE/AmbientLight. 0xffffff 0.9)
        spot     (doto (THREE/SpotLight. 0xffffff 0) (-> .-decay (set! 0)) (-> .-penumbra (set! 0.45)))]
    (.setPixelRatio renderer (.-devicePixelRatio js/window))
    (.setSize renderer (max w 1) (max h 1))
    (.setClearColor renderer 0x000000)
    (set! (.-autoClear renderer) false)
    (.set (.-position key) -7 -9 10)              ; Manim's default light position
    (.add world key)
    (.add world ambient)
    (.add world (.-target key))
    (.add world spot)
    (.add world (.-target spot))
    (.appendChild parent (.-domElement renderer))
    {:renderer renderer :world world :overlay overlay :key key :ambient ambient :spot spot
     :ortho   (THREE/OrthographicCamera. -1 1 1 -1 0.1 200)
     :persp   (THREE/PerspectiveCamera. 30 1 0.1 200)
     :hud-cam (doto (THREE/OrthographicCamera. -1 1 1 -1 0.1 200)
                (-> .-position (.set 0 0 50)))
     :nodes   (atom {})}))

(defn- dispose-tree! [^js root]
  (when-let [^js p (.-parent root)] (.remove p root))
  (.traverse root (fn [^js o]
                    (some-> (.-geometry o) .dispose)
                    (when-let [^js m (.-material o)]
                      (when-let [^js t (.-map m)]
                        (when-not (.. t -userData -shared) (.dispose t)))   ; shared textures stay
                      (.dispose m)))))

(defn teardown!
  "Free GPU resources and remove the canvas, so hot reload doesn't leak."
  [{:keys [^js renderer nodes]}]
  (doseq [n (vals @nodes)] (dispose-tree! (:root n)))
  (reset! nodes {})
  (.dispose renderer)
  (.remove (.-domElement renderer)))

(defn set-size!
  "Resize the drawing buffer (e.g. 1920x1080 for export) without changing
  how big the canvas looks on the page."
  [{:keys [^js renderer]} w h pixel-ratio]
  (.setPixelRatio renderer pixel-ratio)
  (.setSize renderer w h false))

;; ---------------------------------------------------------------
;; Camera
;; ---------------------------------------------------------------
(defn- set-ortho! [^js cam half-h aspect]
  (set! (.-left cam) (- (* half-h aspect)))
  (set! (.-right cam) (* half-h aspect))
  (set! (.-top cam) half-h)
  (set! (.-bottom cam) (- half-h))
  (.updateProjectionMatrix cam))

(defonce ^:private view-h (atom frame-height))   ; scene units the canvas shows top to bottom

(defn fit-height
  "How tall a view must be (scene units) to show the whole w x h frame in a canvas
  of this aspect: letterboxed, never cropped."
  [[w h] aspect]
  (max h (/ w aspect)))

(defn- update-camera!
  "Point the camera from Manim-style angles. Returns the active camera."
  [{:keys [^js ortho ^js persp hud-cam]} {:keys [projection phi theta zoom center fov]} aspect frame]
  (let [persp? (= projection :persp)
        ^js cam (if persp? persp ortho)
        fh (fit-height frame aspect)
        d  (if persp? (/ (/ fh 2) (js/Math.tan (/ (g/deg fov) 2)) zoom) 50)
        [cx cy cz] center
        sp (js/Math.sin phi) cp (js/Math.cos phi)
        st (js/Math.sin theta) ct (js/Math.cos theta)]
    (if persp?
      (do (set! (.-fov cam) fov) (set! (.-aspect cam) aspect) (.updateProjectionMatrix cam))
      (set-ortho! cam (/ fh 2 zoom) aspect))
    (.set (.-position cam) (+ cx (* d sp ct)) (+ cy (* d sp st)) (+ cz (* d cp)))
    (.set (.-up cam) (- (* cp ct)) (- (* cp st)) sp)  ; screen-up; +y in the 2D view
    (.lookAt cam cx cy cz)
    (set-ortho! hud-cam (/ fh 2) aspect)
    cam))

;; ---------------------------------------------------------------
;; Nodes: one per mobject
;; ---------------------------------------------------------------
(defn node-key
  "Nodes are rebuilt when this changes (kind, surface grid, group shape)."
  [mob]
  (case (:kind mob)
    :group   [:group (mapv node-key (:children mob))]
    :surface [:surface (:grid mob) (:flat mob) (:unlit mob)]
    [(:kind mob)]))

(defn- grid-geometry [[nu nv]]
  (let [geom (THREE/BufferGeometry.)
        n    (* (inc nu) (inc nv))
        idx  (for [j (range nv) i (range nu)
                   :let [a (+ (* j (inc nu)) i) b (inc a) c (+ a (inc nu)) d (inc c)]
                   k [a b d a d c]]
               k)]
    (.setAttribute geom "position" (THREE/BufferAttribute. (js/Float32Array. (* 3 n)) 3))
    (.setAttribute geom "uv" (THREE/BufferAttribute.
                              (js/Float32Array. (clj->js (for [j (range (inc nv)) i (range (inc nu))
                                                               c [(/ i nu) (/ j nv)]]
                                                           c)))
                              2))
    (.setIndex geom (into-array idx))
    geom))

;; ---------------------------------------------------------------
;; Textures: loaded or generated once, shared by every mesh that uses them
;; ---------------------------------------------------------------
(defonce ^:private textures (atom {}))
(defonce ^{:doc "Image textures still loading (export waits for them)."} loading (atom 0))

(defn- css [c] (let [[r g b] (->rgb c)] (str "rgb(" (* 255 r) "," (* 255 g) "," (* 255 b) ")")))

(defn- checker-canvas [[c1 c2] [nu nv]]
  (let [cv (.createElement js/document "canvas")
        ^js ctx (.getContext cv "2d")
        cell 32]
    (set! (.-width cv) (* nu cell))
    (set! (.-height cv) (* nv cell))
    (doseq [i (range nu) j (range nv)]
      (set! (.-fillStyle ctx) (css (if (even? (+ i j)) c1 c2)))
      (.fillRect ctx (* i cell) (* j cell) cell cell))
    cv))

(defn- pixel-canvas
  "Canvas from (f u v) -> [r g b] (0..1), u left to right, v bottom to top."
  [f [w h]]
  (let [cv (.createElement js/document "canvas")
        ^js ctx (.getContext cv "2d")
        img (.createImageData ctx w h)
        ^js data (.-data img)]
    (set! (.-width cv) w)
    (set! (.-height cv) h)
    (doseq [y (range h) x (range w)]
      (let [[r g b] (f (/ x (dec w)) (- 1 (/ y (dec h)))) i (* 4 (+ x (* y w)))]
        (aset data i (* 255 r)) (aset data (+ i 1) (* 255 g)) (aset data (+ i 2) (* 255 b)) (aset data (+ i 3) 255)))
    (.putImageData ctx img 0 0)
    cv))

(defn- texture
  "The three.js texture for a :texture value (cached)."
  [spec]
  (or (@textures spec)
      (let [^js t (cond
                    (string? spec) (do (swap! loading inc)
                                       (.load (THREE/TextureLoader.) spec
                                              (fn [_] (swap! loading dec))
                                              nil
                                              (fn [_] (swap! loading dec) (js/console.warn "clanim: could not load texture" spec))))
                    (:pixels spec) (cond-> (THREE/CanvasTexture. (pixel-canvas (:pixels spec) (:size spec [256 256])))
                                     (:nearest spec) (doto (-> .-magFilter (set! THREE/NearestFilter))))
                    :else (doto (THREE/CanvasTexture. (checker-canvas (:checker spec) (:n spec [16 8])))
                            (-> .-magFilter (set! THREE/NearestFilter))))]
        (set! (.-colorSpace t) THREE/SRGBColorSpace)
        (set! (.-anisotropy t) 8)
        (set! (.. t -userData -shared) true)
        (swap! textures assoc spec t)
        t)))

(defn- make-node! [mob]
  (let [root (THREE/Group.)
        add! (fn [^js o] (set! (.-frustumCulled o) false) (.add root o) o)
        node (case (:kind mob)
               :curve
               {:fill   (add! (THREE/Mesh. (THREE/BufferGeometry.)
                                           (THREE/MeshBasicMaterial. #js {:transparent true :depthWrite false
                                                                          :side THREE/DoubleSide})))
                :stroke (add! (Line2. (LineGeometry.)
                                      (LineMaterial. #js {:transparent true :depthWrite false :linewidth 4})))
                :holes  (atom [])}                         ; extra strokes for holes (glyphs)

               :surface
               {:mesh (add! (THREE/Mesh. (grid-geometry (:grid mob))
                                         (if (:unlit mob)
                                           (THREE/MeshBasicMaterial. #js {:side THREE/DoubleSide})
                                           (THREE/MeshStandardMaterial. #js {:side THREE/DoubleSide
                                                                             :flatShading (boolean (:flat mob))
                                                                             :roughness 0.55 :metalness 0.1}))))
                :last (atom nil)}

               (:text :code)
               {:mesh  (add! (THREE/Mesh. (THREE/PlaneGeometry. 1 1)
                                          (THREE/MeshBasicMaterial. #js {:transparent true :depthWrite false
                                                                         :side THREE/DoubleSide})))
                :cache (atom nil)}

               :group
               {:children (mapv (fn [c] (let [n (make-node! c)] (.add root (:root n)) n))
                                (:children mob))})]
    (assoc node :root root :kind (:kind mob))))

;; --- curves ---------------------------------------------------------------
(defn- partial-path
  "The first `draw` fraction (0..1) of a path, ending exactly at that fraction."
  [path draw]
  (let [f    (* (clamp01 draw) (dec (count path)))
        k    (js/Math.floor f)
        frac (- f k)
        head (subvec path 0 (inc k))]
    (if (and (pos? frac) (< (inc k) (count path)))
      (conj head (g/lerp-vec (path k) (path (inc k)) frac))
      head)))

(defn- set-geometry!
  "Swap in a new geometry and dispose the old one (GPU memory is not GC'd)."
  [^js obj ^js geom]
  (let [^js old (.-geometry obj)]
    (set! (.-geometry obj) geom)
    (.dispose old)))

(defn- unchanged?
  "True when this object was last built from the identical points (and draw
  amount), so its GPU geometry can be kept. Shapes that don't move keep the
  same points value from frame to frame."
  [^js obj points extra]
  (let [^js ud (.-userData obj)]
    (if (and (identical? points (.-pts ud)) (= extra (.-extra ud)))
      true
      (do (set! (.-pts ud) points) (set! (.-extra ud) extra) false))))

(defn- update-line! [^js stroke points closed {:keys [stroke-width stroke-color]} op dr z px]
  (let [show (and (>= (count points) 2) (pos? stroke-width) (pos? op) (pos? dr))]
    (set! (.-visible stroke) show)
    (set! (.-renderOrder stroke) (inc z))
    (when show
      (let [^js mat (.-material stroke) [r g b] stroke-color]
        (when-not (unchanged? stroke points [dr closed])
          (let [path (partial-path (if closed (conj points (first points)) points) dr)
                geom (LineGeometry.)]
            (.setPositions geom (js/Float32Array. (clj->js (mapcat identity path))))
            (set-geometry! stroke geom)))
        (.setRGB (.-color mat) r g b THREE/SRGBColorSpace)
        (set! (.-linewidth mat) (* stroke-width px))
        (set! (.-opacity mat) op)))))

(defn- update-curve! [{:keys [^js root ^js stroke ^js fill holes] :as node}
                      {:keys [points closed fill-opacity fill-color] hole-pts :holes :as mob}
                      op dr z px]
  ;; stroke: the first `dr` of the outline, and of each hole
  (update-line! stroke points closed mob op dr z px)
  (let [want (count hole-pts)]
    (while (< (count @holes) want)
      (let [l (Line2. (LineGeometry.) (LineMaterial. #js {:transparent true :depthWrite false :linewidth 4}))]
        (set! (.-frustumCulled l) false)
        (.add root l)
        (swap! holes conj l)))
    (doseq [[i ^js l] (map-indexed vector @holes)]
      (if (< i want)
        (update-line! l (nth hole-pts i) true mob op dr z px)
        (set! (.-visible l) false))))
  ;; fill: fades in during the second half of the draw (like Manim's Create)
  (let [alpha (* fill-opacity op (clamp01 (- (* 2 dr) 1)))
        show  (and closed (pos? alpha))]
    (set! (.-visible fill) show)
    (set! (.-renderOrder fill) z)
    (when show
      (let [v2    (fn [pts] (into-array (map (fn [[x y]] (THREE/Vector2. x y)) pts)))
            ^js mat (.-material fill) [r g b] fill-color]
        (when-not (unchanged? fill points hole-pts)
          (let [^js shape (THREE/Shape. (v2 points))]
            (doseq [h hole-pts] (.push (.-holes shape) (THREE/Path. (v2 h))))
            (set-geometry! fill (THREE/ShapeGeometry. shape))))
        (.setRGB (.-color mat) r g b THREE/SRGBColorSpace)
        (set! (.-opacity mat) alpha)))))

;; --- surfaces -------------------------------------------------------------
(defn- update-surface! [{:keys [^js mesh last]} {:keys [verts fill-color] tex :texture} op dr z]
  (let [^js geom (.-geometry mesh)
        ^js mat  (.-material mesh)
        alpha    (* op (clamp01 dr))
        transp   (< alpha 0.999)
        [r g b]  fill-color]
    (when-not (identical? verts @last)              ; only re-upload when the shape changed
      (let [^js attr (.. geom -attributes -position) arr (.-array attr)]
        (doseq [[i [x y vz]] (map-indexed vector verts)]
          (aset arr (* 3 i) x) (aset arr (+ 1 (* 3 i)) y) (aset arr (+ 2 (* 3 i)) vz))
        (set! (.-needsUpdate attr) true)
        (.computeVertexNormals geom)
        (reset! last verts)))
    (when (not= transp (.-transparent mat))
      (set! (.-transparent mat) transp)
      (set! (.-depthWrite mat) (not transp))
      (set! (.-needsUpdate mat) true))
    (let [^js want (when tex (texture tex))]
      (when-not (identical? want (.-map mat))
        (set! (.-map mat) want)
        (set! (.-needsUpdate mat) true)))
    (.setRGB (.-color mat) r g b THREE/SRGBColorSpace)
    (set! (.-opacity mat) alpha)
    (set! (.-visible mesh) (pos? alpha))
    (set! (.-renderOrder mesh) z)))

;; --- text and code ----------------------------------------------------------
(def ^:private canvas-px 96)   ; font size used to draw into the texture

(defn- text-lines [mob]
  (if (= :code (:kind mob))
    (code/highlight (:code mob) (:language mob))
    (mapv (fn [l] [[l "#ffffff"]]) (str/split (:text mob) #"\n" -1))))

(defn- draw-line! [^js ctx runs x0 y budget]
  (loop [rs runs x x0 b budget]
    (if (or (empty? rs) (<= b 0))
      b
      (let [[s col] (first rs)]
        (set! (.-fillStyle ctx) col)
        (.fillText ctx (subs s 0 (min b (count s))) x y)
        (recur (rest rs) (+ x (.-width (.measureText ctx s))) (- b (count s)))))))

(defn- text-canvas
  "Draw the first n-vis characters onto a canvas. The canvas is sized for the
  full text, so text types on left to right without moving."
  [lines n-vis code?]
  (let [c    (.createElement js/document "canvas")
        ^js ctx (.getContext c "2d")
        font (str canvas-px "px " (if code? "Menlo, Consolas, 'Courier New', monospace" "sans-serif"))
        _    (set! (.-font ctx) font)
        wid  (fn [runs] (reduce + (map #(.-width (.measureText ctx (first %))) runs)))
        pad  (if code? (* 0.6 canvas-px) (* 0.1 canvas-px))
        lh   (* 1.3 canvas-px)
        w    (js/Math.ceil (+ (apply max 1 (map wid lines)) (* 2 pad)))
        h    (js/Math.ceil (+ (* lh (count lines)) (if code? (* 2 pad) 0)))
        top  (if code? pad 0)]
    (set! (.-width c) w)
    (set! (.-height c) h)
    (when code?
      (set! (.-fillStyle ctx) "#1E1E1E")
      (.beginPath ctx) (.roundRect ctx 0 0 w h (* 0.25 canvas-px)) (.fill ctx))
    (set! (.-font ctx) font)
    (set! (.-textBaseline ctx) "middle")
    (reduce (fn [b [i runs]]
              (if (<= b 0) (reduced b) (dec (draw-line! ctx runs pad (+ top (* lh (+ i 0.5))) b))))
            n-vis (map-indexed vector lines))
    {:canvas c :w w :h h}))

(defn- update-text! [{:keys [^js mesh cache]} mob op dr z]
  (let [code? (= :code (:kind mob))
        src   [(:text mob) (:code mob) (:language mob)]
        lines (if (= src (:src @cache)) (:lines @cache) (text-lines mob))
        total (+ (reduce + (for [rs lines [s] rs] (count s))) (dec (count lines)))
        n     (js/Math.ceil (* (clamp01 dr) total))
        ^js mat (.-material mesh)]
    (when (not= [src n] [(:src @cache) (:n @cache)])
      (let [{:keys [canvas w h]} (text-canvas lines n code?)
            tex (THREE/CanvasTexture. canvas)]
        (set! (.-colorSpace tex) THREE/SRGBColorSpace)
        (some-> (.-map mat) .dispose)
        (set! (.-map mat) tex)
        (set! (.-needsUpdate mat) true)
        (reset! cache {:src src :lines lines :n n :w w :h h})))
    ;; world size: font-size 48 -> about 0.6 units per line
    (let [{:keys [w h]} @cache
          k (/ (* (:font-size mob) 0.0125) canvas-px)
          [r g b] (if code? [1 1 1] (:fill-color mob))]
      (.set (.-scale mesh) (* w k) (* h k) 1)
      (.setRGB (.-color mat) r g b THREE/SRGBColorSpace))
    (set! (.-opacity mat) op)
    (set! (.-visible mesh) (and (pos? op) (pos? dr) (or code? (pos? n))))
    (set! (.-renderOrder mesh) z)))

;; --- any node ---------------------------------------------------------------
(defn- update-node!
  "ctx :order is a counter: every leaf gets the next pair of draw slots, so
  shapes are drawn in creation order (fill, then outline) within a z level."
  [node mob {:keys [opacity draw z px order] :as ctx}]
  (let [^js root (:root node)
        [x y vz] (:pos mob)
        [rx ry rz] (:rot mob)
        s  (:scale mob)
        op (* opacity (:opacity mob))
        dr (* draw (:draw mob))
        zl (+ z (:z mob))
        z  (if (= :group (:kind node)) zl (+ (* zl 1000000) (* 2 (vswap! order inc))))]
    (.set (.-position root) x y vz)
    (.set (.-rotation root) rx ry rz)
    (.set (.-scale root) s s s)
    (case (:kind node)
      :curve   (update-curve! node mob op dr z px)
      :surface (update-surface! node mob op dr z)
      (:text :code) (update-text! node mob op dr z)
      :group   (doseq [[cn cm] (map vector (:children node) (:children mob))]
                 (update-node! cn cm (assoc ctx :opacity op :draw dr :z zl))))))

;; ---------------------------------------------------------------
;; Per frame
;; ---------------------------------------------------------------
(defonce ^:private node-seq (atom 0))   ; creation counter for draw order

(defonce ^:private zoom-cam (THREE/OrthographicCamera. -1 1 1 -1 0.1 200))

(defn- render-zoom!
  "Draw the world again, magnified: what is inside :frame, into :display."
  [{:keys [^js renderer ^js world]} ^js cam {:keys [frame display]}]
  (let [size (THREE/Vector2.)
        _    (.getSize renderer size)
        [dx dy dw dh] display
        corner (fn [x y] (let [v (.project (THREE/Vector3. x y 0) cam)]
                           [(* (/ (inc (.-x v)) 2) (.-x size)) (* (/ (inc (.-y v)) 2) (.-y size))]))
        [x0 y0] (corner (- dx (/ dw 2)) (- dy (/ dh 2)))
        [x1 y1] (corner (+ dx (/ dw 2)) (+ dy (/ dh 2)))
        [fx fy fw fh] frame
        ^js zc zoom-cam]
    (when (and (> (- x1 x0) 1) (> (- y1 y0) 1))
      (set! (.-left zc) (- (/ fw 2))) (set! (.-right zc) (/ fw 2))
      (set! (.-top zc) (/ fh 2)) (set! (.-bottom zc) (- (/ fh 2)))
      (.set (.-position zc) fx fy 50)
      (.lookAt zc fx fy 0)
      (.updateProjectionMatrix zc)
      (.setScissorTest renderer true)
      (.setScissor renderer x0 y0 (- x1 x0) (- y1 y0))
      (.setViewport renderer x0 y0 (- x1 x0) (- y1 y0))
      (.clear renderer)
      (.render renderer world zc)
      (.setScissorTest renderer false)
      (.setViewport renderer 0 0 (.-x size) (.-y size)))))

(defonce ^:private view-cams (atom {}))   ; view id -> its own cameras

(defn- render-view!
  "Draw the world again through a view's own camera, into its screen rectangle."
  [{:keys [^js renderer ^js world]} id {:keys [display camera background]} bg]
  (let [size (THREE/Vector2.)
        _    (.getSize renderer size)
        [dx dy dw dh] display
        sw (.-x size) sh (.-y size)
        hh (/ @view-h 2) hw (* hh (/ sw sh))
        px (fn [x] (* (/ (+ x hw) (* 2 hw)) sw))
        py (fn [y] (* (/ (+ y hh) (* 2 hh)) sh))
        x0 (px (- dx (/ dw 2))) x1 (px (+ dx (/ dw 2)))
        y0 (py (- dy (/ dh 2))) y1 (py (+ dy (/ dh 2)))
        cams (or (@view-cams id)
                 ((swap! view-cams assoc id {:ortho (THREE/OrthographicCamera. -1 1 1 -1 0.1 200)
                                             :persp (THREE/PerspectiveCamera. 30 1 0.1 200)
                                             :hud-cam (THREE/OrthographicCamera. -1 1 1 -1 0.1 200)}) id))]
    (when (and (> (- x1 x0) 1) (> (- y1 y0) 1))
      (let [cam (update-camera! cams camera (/ (- x1 x0) (- y1 y0)) [(* frame-height (/ (- x1 x0) (- y1 y0))) frame-height])]
        (.setScissorTest renderer true)
        (.setScissor renderer x0 y0 (- x1 x0) (- y1 y0))
        (.setViewport renderer x0 y0 (- x1 x0) (- y1 y0))
        (when-let [[r g b] (or background bg)]
          (.setClearColor renderer (.setRGB (THREE/Color.) r g b THREE/SRGBColorSpace)))
        (.clear renderer)
        (.render renderer world cam)
        (.setScissorTest renderer false)
        (.setViewport renderer 0 0 sw sh)
        (when-let [[r g b] bg] (.setClearColor renderer (.setRGB (THREE/Color.) r g b THREE/SRGBColorSpace)))))))

(defn render!
  "Make the three.js scenes match `state` ({:mobs :camera}) and draw them."
  [{:keys [^js renderer ^js world ^js overlay hud-cam nodes ^js key] :as app} {:keys [mobs camera light background frame]}]
  (let [size (THREE/Vector2.)
        _    (.getSize renderer size)
        aspect (/ (.-x size) (.-y size))
        px   (/ (.. renderer -domElement -height) 800)]   ; stroke width 4 ~ Manim at 1080p
    ;; remove nodes whose mobject is gone
    (doseq [id (remove (set (keys mobs)) (keys @nodes))]
      (dispose-tree! (:root (@nodes id)))
      (swap! nodes dissoc id))
    ;; create / rebuild
    (doseq [[id mob] mobs
            :when (not (#{:value :zoom :view} (:kind mob)))]     ; trackers and views are not meshes
      (let [k [(node-key mob) (boolean (:fixed mob))]]
        (when-let [n (@nodes id)]
          (when (not= (:key n) k)
            (dispose-tree! (:root n))
            (swap! nodes dissoc id)))
        (when-not (@nodes id)
          (let [n (assoc (make-node! mob) :key k :seq (swap! node-seq inc))]
            (.add (if (:fixed mob) overlay world) (:root n))
            (swap! nodes assoc id n)))))
    ;; update, in creation order (Manim draws later mobjects on top)
    (let [order (volatile! 0)]
      (doseq [[id n] (sort-by (comp :seq val) @nodes)]
        (update-node! n (mobs id) {:opacity 1 :draw 1 :z 0 :px px :order order})))
    (when-let [[lx ly lz] (:pos light)] (.set (.-position key) lx ly lz))
    (set! (.-intensity key) (:intensity light 2.2))
    (let [[tx ty tz] (:target light [0 0 0])] (.set (.. key -target -position) tx ty tz))
    (some-> ^js (:ambient app) (set! -intensity (:ambient light 0.9)))
    (when-let [^js sp (:spot app)]
      (let [{:keys [pos target intensity angle] :or {intensity 0 angle 0.35}} (:spot light)]
        (set! (.-intensity sp) intensity)
        (set! (.-angle sp) angle)
        (when-let [[x y z] pos] (.set (.-position sp) x y z))
        (when-let [[x y z] target] (.set (.. sp -target -position) x y z))))
    (when-let [[r g b] background] (.setClearColor renderer (.setRGB (THREE/Color.) r g b THREE/SRGBColorSpace)))
    (let [frame (or frame [(* frame-height (/ 16 9)) frame-height])
          _   (reset! view-h (fit-height frame aspect))
          cam (update-camera! app camera aspect frame)]
      (.clear renderer)
      (.render renderer world cam)
      (doseq [[_ m] mobs :when (and (= :zoom (:kind m)) (pos? (* (:opacity m) (:draw m))))]
        (render-zoom! app cam m))
      (doseq [[id m] mobs :when (and (= :view (:kind m)) (pos? (* (:opacity m) (:draw m))))]
        (render-view! app id m background))
      (.clearDepth renderer)
      (.render renderer overlay hud-cam))))
