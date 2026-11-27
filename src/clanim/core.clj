(ns clanim.core
  "Macros for clanim.core (ClojureScript macros live in a .clj file)."
  (:require [clojure.java.io :as io]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [cljs.analyzer]
            [cljs.env]
            [cljs.analyzer.api :as ana]))

(defn- examples
  "An .edn resource of examples (clanim/examples.edn: Clojure, clanim/script-examples.edn:
  scripts), read for the namespace being compiled and, with shadow-cljs, recorded so
  editing the file recompiles clanim.core."
  ([env] (examples env "clanim/examples.edn"))
  ([env path]
   (when (io/resource path)
     (edn/read-string
      (or (when-let [slurp-rc (try (requiring-resolve 'shadow.resource/slurp-resource) (catch Exception _ nil))]
            (slurp-rc env path))
          (slurp (io/resource path)))))))

(defn- indent-all [xs] (str/join "\n\n" (map #(str "  " (str/replace % "\n" "\n  ")) xs)))   ; a blank line between examples

(defmacro defapi
  "Re-export `target` as `name`, with the target's docstring and arglists (or `doc`)
  plus the examples for `name` in clanim/examples.edn, so editors, the REPL's
  (doc name) and the playground's Help show them."
  ([sym target] `(defapi ~sym ~target nil))
  ([sym target doc]
   (let [full (:name (cljs.analyzer/resolve-var &env target))          ; shapes/circle -> clanim.shapes/circle
         v  (or (when (and (symbol? full) (namespace full))
                  (get-in @cljs.env/*compiler* [:cljs.analyzer/namespaces (symbol (namespace full)) :defs (symbol (name full))]))
                (ana/resolve &env target))
         al (let [a (or (:arglists v) (-> v :meta :arglists))] (if (and (seq? a) (= 'quote (first a))) (second a) a))
         ex (get (examples &env) sym)
         sx (get (examples &env "clanim/script-examples.edn") sym)
         arg (fn [a] (cond (and (map? a) (:keys a)) (str "{" (str/join " " (map #(str ":" %) (:keys a))) "}")
                           (map? a) "{opts}"
                           :else (str a)))
         usage (str/join "  " (for [args al] (str "(" sym (apply str (map #(str " " (arg %)) args)) ")")))
         d  (str (when (seq usage) (str usage "\n\n")) (or doc (:doc v) "")
                 (when (seq ex) (str "\n\nExamples:\n" (indent-all ex)))
                 (when (seq sx) (str "\n\nIn a script:\n" (indent-all sx))))]
     `(def ~(vary-meta sym assoc :doc d :arglists (list 'quote al)) ~target))))

(def ^:private api
  "Names made available unqualified inside `defscene`."
  '[pi tau deg lerp rgb
    circle square rectangle triangle regular-polygon polygon ellipse star heart dot
    line dashed-line path graph parametric-curve arc axes plot-on c2p number-line fraction bar-chart
    text code tex tex-text group title
    surface sphere torus cube image
    arrow double-arrow vector-arrow number-plane surrounding-rect brace brace-between brace-label axis-labels vertical-line riemann-rects area
    union intersection difference exclusion zoomed-view pop-out-from
    camera-view screen-rect follow move-view
    next-to arrange to-edge to-corner align-to centered-at shifted bbox part edge-point center width height
    create write uncreate fade-in fade-out grow-from-center transform transform-matching replacement-transform
    shift move-to rotate scale set-color set-fill indicate move-camera orbit-camera animation with-rate
    move-along-path point-at tracker set-value value always stop-always
    apply-function lagged-start in-part camera-id
    circumscribe flash wiggle focus-on show-passing-flash apply-wave spin-in succession
    play wait add remove-mob set-camera set-light move-light set-background set-format frame-size trace
    say voiceover wait-until-bookmark sound add-sound])

(defmacro defscene
  "Define and register a scene. The body is a list of steps (play, wait, ...).
  Inside the body the clanim API is in scope without a prefix.

    (defscene hello
      \"Optional docstring.\"
      (play (create :c (circle)))
      (wait 1))"
  [name & body]
  (let [[doc body] (if (string? (first body)) [(first body) (rest body)] [nil body])
        bindings   (mapcat (fn [s] [s (symbol "clanim.core" (str s))]) api)]
    `(do
       (def ~(vary-meta name assoc :doc doc)
         (let [~@bindings]
           (clanim.core/scene ~@body)))
       (clanim.core/register! ~(str name) ~name))))

(defn- clojure-blocks
  "The ```clojure blocks of a script, as code: [(fn [obj] [form ...]) ...].
  Inside, the clanim API is in scope and (obj \"name\") gives a script thing."
  [text]
  (let [bindings (mapcat (fn [s] [s (symbol "clanim.core" (str s))]) api)]
    (vec (for [[_ code] (re-seq #"(?ms)^[ \t]*```[ \t]*(?:clojure|clj)?[ \t]*\r?\n(.*?)^[ \t]*```[ \t]*$" text)]
           `(fn [~'obj] (let [~@bindings] [~@(read-string (str "[" code "]"))]))))))

(defmacro defscript
  "Define and register a scene from a clanim script file (plain text, see
  docs/script.md). The path is looked up on the classpath, then as a file:

    (defscript derivative \"scenes/derivative.txt\")

  The file is read when the code compiles; edit it live in the playground."
  [name path]
  (let [tracked (when (io/resource path)                     ; shadow-cljs: recompile when the file changes
                  (when-let [slurp-rc (try (requiring-resolve 'shadow.resource/slurp-resource)
                                           (catch Exception _ nil))]
                    (slurp-rc &env path)))
        text (or tracked
                 (some-> (or (io/resource path) (let [f (io/file path)] (when (.exists f) f))) slurp)
                 (throw (ex-info (str "defscript: no file " path) {:path path})))]
    `(do
       (def ~name (try (clanim.core/script ~text {:blocks ~(clojure-blocks text)})
                       (catch :default e#
                         (throw (ex-info (str ~path ", line " (:line (ex-data e#)) ": " (ex-message e#))
                                         (assoc (ex-data e#) :file ~path))))))
       (clanim.core/register! ~(str name) ~name))))
