(ns clanim.plugin.hanzi
  "Compile-time access to the stroke data in node_modules/hanzi-writer-data."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]))

(defn- read-char [c]
  (let [f (io/file "node_modules" "hanzi-writer-data" (str c ".json"))]
    (when-not (.exists f)
      (throw (ex-info (str "No stroke data for " c " (npm install hanzi-writer-data@2.0.1)") {:char c})))
    (let [{:strs [strokes medians radStrokes]} (json/read-str (slurp f))]
      (cond-> {:char (str c) :strokes strokes :medians medians}
        radStrokes (assoc :radical radStrokes)))))     ; indices of the radical's strokes

(defmacro data
  "Stroke data for one character, read when the code compiles:
  (data \"目\") -> {:char \"目\" :strokes [svg-path ...] :medians [[[x y] ...] ...]}.
  Coordinates are in a 1024 box with y up (from the Make Me a Hanzi project).
  The data is also remembered, so the playground can look the character up."
  [c]
  `(clanim.plugin.hanzi/remember! ~(read-char c)))

(defmacro data-map
  "{\"目\" data, ...} for every character in a string: (data-map \"目口日山\")."
  [s]
  (into {} (for [c (map str (seq s))] [c `(clanim.plugin.hanzi/remember! ~(read-char c))])))
