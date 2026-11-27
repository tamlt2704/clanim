(ns clanim.plugin.geo
  "Maps from GeoJSON for clanim.

    (:require [clanim.plugin.geo :as geo]
              [shadow.resource :as rc])          ; reads a file at compile time

    (def world (geo/parse (rc/inline \"data/world.geojson\")))

    (defscene map
      (geo/show :m world {:name-key :name :fill-opacity 0.6})
      (play (geo/highlight :m \"France\" :yellow)))

  Every feature becomes a mobject with id (feature-id :m name), so all normal
  animations work on it. Polygons and MultiPolygons (with holes) become filled
  shapes, LineStrings paths, Points dots. The map is fitted into :width x
  :height (default 12 x 7) around :at, with :projection :equirectangular
  (default) or :mercator."
  (:require [clojure.string :as str]
            [clanim.core :as m]))

(defn parse
  "GeoJSON text (or a JS object) -> Clojure data with keyword keys."
  [json]
  (js->clj (if (string? json) (js/JSON.parse json) json) :keywordize-keys true))

(defn- features [data]
  (case (:type data)
    "FeatureCollection" (:features data)
    "Feature" [data]
    [{:type "Feature" :properties {} :geometry data}]))

(defn- rings [{:keys [type coordinates]}]
  (case type
    "Polygon"      [coordinates]
    "MultiPolygon" coordinates
    nil))

(defn- all-points [{:keys [type coordinates] :as geom}]
  (case type
    ("Polygon" "MultiPolygon") (mapcat #(mapcat identity %) (rings geom))
    "LineString" coordinates
    "MultiLineString" (mapcat identity coordinates)
    "Point" [coordinates]
    "MultiPoint" coordinates
    []))

(defn- mercator-y [lat]
  (let [l (* (/ js/Math.PI 180) (max -85 (min 85 lat)))]
    (* (/ 180 js/Math.PI) (js/Math.log (js/Math.tan (+ (/ js/Math.PI 4) (/ l 2)))))))

(defn projection
  "A function [lon lat] -> scene [x y] that fits `data` into the box."
  ([data] (projection data {}))
  ([data {:keys [width height at projection bounds] :or {width 12 height 7 at [0 0] projection :equirectangular}}]
   (let [pj   (if (= projection :mercator) (fn [[lon lat]] [lon (mercator-y lat)]) (fn [[lon lat]] [lon lat]))
         pts  (map pj (or bounds (mapcat (comp all-points :geometry) (features data))))
         xs (map first pts) ys (map second pts)
         [x0 x1 y0 y1] [(apply min xs) (apply max xs) (apply min ys) (apply max ys)]
         k  (min (/ width (max 1e-9 (- x1 x0))) (/ height (max 1e-9 (- y1 y0))))
         [cx cy] [(/ (+ x0 x1) 2) (/ (+ y0 y1) 2)]
         [ax ay] at]
     (fn [lonlat] (let [[x y] (pj lonlat)] [(+ ax (* k (- x cx))) (+ ay (* k (- y cy)))])))))

(defn feature-id
  "Id of the feature called `name` (or numbered `i`) on map `id`."
  [id name]
  (keyword (clojure.core/name id) (str/replace (str name) #"[^\w\-]+" "_")))

(defn scale
  "A colour scale: ((scale [lo hi] [:blue :red]) v) -> a colour between them."
  [[lo hi] [c0 c1]]
  (fn [v] (let [t (max 0 (min 1 (/ (- v lo) (max 1e-9 (- hi lo)))))]
            (mapv #(+ (* (- 1 t) %1) (* t %2)) (m/rgb c0) (m/rgb c1)))))

(defn- feature-mob [{:keys [geometry properties]} proj {:keys [color stroke-width fill-opacity detail style] :as opts}]
  (let [st   (merge {:color color :stroke-width stroke-width :fill-opacity fill-opacity}
                    (when style (style properties)))
        poly (fn [[outer & holes]]
               (assoc (m/polygon (map proj (butlast outer)) (merge st {:detail detail}))
                      :holes (vec (for [h holes] (vec (map (fn [p] (conj (vec (proj p)) 0)) (butlast h)))))))]
    (case (:type geometry)
      ("Polygon" "MultiPolygon") (let [ps (map poly (rings geometry))] (if (= 1 (count ps)) (first ps) (m/group ps)))
      "LineString" (m/path (map proj (:coordinates geometry)) (merge st {:fill-opacity 0}))
      "MultiLineString" (m/group (for [l (:coordinates geometry)] (m/path (map proj l) (merge st {:fill-opacity 0}))))
      "Point" (m/dot {:at (proj (:coordinates geometry)) :color (:color st) :radius 0.08})
      "MultiPoint" (m/group (for [p (:coordinates geometry)] (m/dot {:at (proj p) :color (:color st) :radius 0.08})))
      nil)))

(defn show
  "Steps that add every feature of GeoJSON `data` as its own mobject.
  Options: :name-key (property used for ids, default :name), :color :teal,
  :stroke-width 1.5, :fill-opacity 0.5, :style (fn [properties] opts) for
  per-feature colours, :labels true (names at their centres), :detail 128
  (points per outline), plus :width :height :at :projection."
  ([id data] (show id data {}))
  ([id data {:keys [name-key labels] :or {name-key :name} :as opts}]
   (let [opts (merge {:color :teal :stroke-width 1.5 :fill-opacity 0.5 :detail 128} opts)
         proj (projection data opts)]
     (for [[i f] (map-indexed vector (features data))
           :let [nm (or (get-in f [:properties name-key]) i)
                 mb (feature-mob f proj opts)]
           :when mb]
       [(m/add (feature-id id nm) mb)
        (when labels
          (m/add (feature-id id (str nm "-label"))
                 (m/text (str nm) {:font-size 20 :z 5
                                   :at (if (= "Point" (get-in f [:geometry :type]))
                                         (mapv + (m/center mb) [0 -0.3])       ; points: label below the dot
                                         (m/center mb))})))]))))

(defn highlight
  "Recolour the feature called `name`."
  ([id name] (highlight id name :yellow))
  ([id name color] (m/set-color (feature-id id name) color)))

(m/register-plugin! 'clanim.plugin.geo
                    {'parse parse 'projection projection 'feature-id feature-id 'scale scale
                     'show show 'highlight highlight})
