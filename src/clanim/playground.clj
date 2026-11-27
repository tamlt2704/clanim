(ns clanim.playground
  "Compile-time helper: copy example scene sources into the playground."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]))

(defn- form-end [^String s start]
  (loop [i start depth 0]
    (let [c (.charAt s i)]
      (cond
        (= c \") (recur (loop [j (inc i)] (case (.charAt s j) \\ (recur (+ j 2)) \" (inc j) (recur (inc j)))) depth)
        (= c \;) (recur (or (str/index-of s "\n" i) (dec (count s))) depth)
        (= c \\) (recur (+ i 2) depth)
        (#{\( \[ \{} c) (recur (inc i) (inc depth))
        (#{\) \] \}} c) (if (= depth 1) (inc i) (recur (inc i) (dec depth)))
        :else (recur (inc i) depth)))))

(defmacro example-sources
  "[[group name source] ...] for every defscene in the given [label resource]
  pairs, rewritten as playground code: (defscene name ...) -> (scene ...).
  A ;; --- Section --- comment above a scene adds the section to its group.
  Missing resources (e.g. a plugin that is not installed) are skipped."
  [& files]
  (vec (for [[label r] files
             :let [url (io/resource r)]
             :when url
             :let [s (slurp url)
                   ;; top-level (def ...) forms (data the scenes use) go in front of each example
                   defs (let [mt (re-matcher #"(?m)^\(def\s" s)]
                          (str/join "\n\n" (map #(subs s % (form-end s %))
                                                 (take-while some? (repeatedly #(when (.find mt) (.start mt)))))))
                   headers (map (fn [m] [(.start m) (str/trim (.group m 1))])
                                (let [mt (re-matcher #";; --- ([^-\n]+?) -+" s)]
                                  (take-while some? (repeatedly #(when (.find mt) (.toMatchResult mt))))))]
             m (re-seq #"\(defscene ([\w\-]+)\n" s)
             :let [start (str/index-of s (first m))
                   form  (subs s start (form-end s start))
                   section (last (keep (fn [[i h]] (when (< i start) h)) headers))
                   body  (str/replace-first form #"^\(defscene [\w\-]+\n(\s*\"[^\"]*\"\n)?" "(scene\n")]]
         [(if section (str label ": " section) label) (second m)
          (if (seq defs) (str defs "\n\n" body) body)])))

(defmacro script-sources
  "[[group name source] ...] for clanim script files on the classpath."
  [group & paths]
  (vec (for [r paths :let [url (io/resource r)] :when url]
         [group (-> r (str/replace #".*/" "") (str/replace #"\.txt$" "")) (slurp url)])))
