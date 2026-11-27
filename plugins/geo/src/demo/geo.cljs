(ns demo.geo
  "Example for the map plugin. The GeoJSON is a small made-up archipelago so the
  example needs no download; in a real project, inline a file with
  shadow.resource/inline (see clanim.plugin.geo)."
  (:require [clanim.core :refer [defscene]]
            [clanim.plugin.geo :as geo]))

(def islands
  (geo/parse
   "{\"type\":\"FeatureCollection\",\"features\":[
     {\"type\":\"Feature\",\"properties\":{\"name\":\"Norland\",\"people\":12},
      \"geometry\":{\"type\":\"Polygon\",\"coordinates\":[[[0,10],[3,12],[7,11.5],[9,9],[7,7],[4,7.5],[1,8],[0,10]]]}},
     {\"type\":\"Feature\",\"properties\":{\"name\":\"Midmark\",\"people\":30},
      \"geometry\":{\"type\":\"Polygon\",\"coordinates\":[[[2,6],[6,6.5],[8,5],[7.5,2],[4,1],[1.5,2.5],[2,6]],
                                                       [[4,3.5],[5.5,3.5],[5,4.5],[4,3.5]]]}},
     {\"type\":\"Feature\",\"properties\":{\"name\":\"Easthold\",\"people\":20},
      \"geometry\":{\"type\":\"MultiPolygon\",\"coordinates\":[[[[10,8],[13,9],[14,6],[11,5.5],[10,8]]],
                                                            [[[12,3],[14,3.5],[13.5,1.5],[12,3]]]]}},
     {\"type\":\"Feature\",\"properties\":{\"name\":\"Ferry\"},
      \"geometry\":{\"type\":\"LineString\",\"coordinates\":[[5,4],[8.5,6.5],[11.5,7]]}},
     {\"type\":\"Feature\",\"properties\":{\"name\":\"Capital\"},
      \"geometry\":{\"type\":\"Point\",\"coordinates\":[3,9.5]}}]}"))

(defscene geo-map
  (play (write :title (title "Map from GeoJSON" {:font-size 40})))
  (geo/show :m islands {:labels true :width 11 :height 6 :at [0 -0.4]
                        :style (fn [{:keys [people]}]
                                 (when people {:color ((geo/scale [10 30] [:blue :red]) people)}))})
  (play (create (geo/feature-id :m "Ferry")))
  (play (geo/highlight :m "Midmark" :yellow))
  (play (flash (geo/feature-id :m "Capital")))
  (wait))
