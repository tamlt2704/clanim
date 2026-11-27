(ns clanim.sandbox
  "Evaluate clanim code typed in the browser, using SCI (Small Clojure Interpreter).
  The whole clanim.core API is referred, so playground code reads like a defscene body."
  (:require [clojure.string]
            [sci.core :as sci]
            [clanim.core]
            [clanim.player :as player]
            [clanim.anim :as anim]
            [clanim.script :as script]))

(def ^:private core-ns (sci/create-ns 'clanim.core nil))

(defn- names*
  "Every function the playground knows, optionally only those containing `part`."
  ([] (names* nil))
  ([part]
   (let [core (map str (keys (ns-publics 'clanim.core)))
         plug (for [[ns-sym fs] @clanim.core/plugins
                    :let [alias (or (@clanim.core/plugin-aliases ns-sym) (last (clojure.string/split (str ns-sym) #"\.")))]
                    f (keys fs)]
                (str alias "/" f))]
     (vec (sort (filter #(or (nil? part) (clojure.string/includes? % (str part))) (concat core plug)))))))

(defn- objects*
  "What is on screen now: {id {:kind .. :at [x y] :text ..}}."
  []
  (if-let [sc (player/current-scene)]
    (into (sorted-map)
          (for [[id m] (:mobs (anim/state-at sc (:t @player/state)))
                :when (and (not (namespace id)) (not= :value (:kind m)))]
            [id (cond-> {:kind (:kind m) :at (mapv #(/ (js/Math.round (* 100 %)) 100) (take 2 (:pos m)))}
                  (:text m) (assoc :text (:text m))
                  (= :group (:kind m)) (assoc :parts (count (:children m)))
                  (< (:opacity m) 1) (assoc :opacity (:opacity m)))]))
    {}))

(def ^:private api-docs
  (delay (into {} (for [[sym v] (ns-publics 'clanim.core)
                        :let [{:keys [doc arglists]} (meta v)
                              al (if (and (seq? arglists) (= 'quote (first arglists))) (second arglists) arglists)]]
                    [(str sym) {:doc doc :arglists al}]))))

(defn doc-text
  "Usage, description and examples of an API function, by name."
  [n]
  (let [n (str n)
        short (last (clojure.string/split n #"/"))]
    (if-let [{:keys [doc]} (or (@api-docs n) (@api-docs short))]
      (if (clojure.string/blank? doc) (str short ": (no description)") doc)
      (if (some #{n} (names*))
        (str n ": a plugin function; see the Plugins page of the docs")
        (str "no function called " n ". Try (names \"" short "\")")))))

(defn- help* []
  (println "(names)          every function you can call; (names \"circ\") only matching ones")
  (println "(objects)        what is on screen now, by id")
  (println "(doc circle)     what a function does")
  (println "(seek! 2) (toggle!) (export!)   control the player")
  (println "The Help button (F1) lists everything too, with examples."))

(defonce ^:private current-obj (atom nil))   ; `obj` inside a script's ```clojure block

(def ^:private ctx
  (delay
    (sci/init {:namespaces (into {'clanim.core (sci/copy-ns clanim.core core-ns)
                                  'clanim.script-block {'obj (fn [n] (@current-obj n))}
                                  'clanim.repl {'names names* 'objects objects* 'help help*
                                                'doc-text doc-text
                                                'doc (with-meta (fn [_form _env sym] (list 'println (list 'clanim.repl/doc-text (list 'quote sym))))
                                                       {:sci/macro true})}}
                                 @clanim.core/plugins)              ; installed plugins
               :classes    {'js js/globalThis :allow :all}})))

(defn prelude
  "clanim.core referred, plus each installed plugin under its last name:
  clanim.plugin.chess -> chess/board."
  []
  (str "(ns user (:require [clanim.core :refer :all] [clanim.repl :refer [names objects help doc]]"
       (apply str (for [ns-sym (keys @clanim.core/plugins)]
                    (str " [" ns-sym " :as " (or (@clanim.core/plugin-aliases ns-sym)
                                                (last (clojure.string/split (str ns-sym) #"\."))) "]")))
       "))"))

(defn explain
  "A clearer message for common mistakes (SCI's own can be cryptic)."
  [msg src]
  (let [msg (str msg)]
    (cond
      (re-find #"is not a function|cannot be cast to .*IFn|call is not" msg)
      (let [[_ sign n] (re-find #"\(\s*([+\-*/])(\d[\d.]*)" (str src))]
        (str "the first thing inside ( ) must be a function. "
             (if sign
               (str "(" sign n " ...) reads " sign n " as a number: put a space after " sign ", like (" sign " " n " ...)")
               "Check for a missing space or an extra pair of brackets, e.g. ((circle)) instead of (circle).")))
      (re-find #"(?:Could not|Unable to) resolve symbol: (\S+)" msg)
      (let [[_ sym] (re-find #"(?:Could not|Unable to) resolve symbol: (\S+)" msg)]
        (str "unknown name " sym " (a typo, or defined in code you haven't run yet?)"))
      :else msg)))

(defn scene? [x] (and (map? x) (contains? x :steps) (contains? x :duration)))

(defonce ^:private repl-ctx (atom nil))   ; the context of the last run, for the REPL

(defn run
  "Evaluate source. Returns {:scene s} when the last form is a scene,
  {:value v} for any other value, or {:error message :line n}.
  The REPL (repl-eval) then sees what the source defined."
  [src]
  (try
    (let [c (sci/fork @ctx)]
      (sci/eval-string* c (prelude))
      (reset! repl-ctx c)
      (let [v (sci/eval-string* c src)]
        (if (scene? v) {:scene v} {:value v})))
    (catch :default e
      (let [{:keys [line]} (ex-data e)]
        {:error (explain (ex-message e) src) :line line}))))

(defn repl-eval
  "Evaluate REPL input in the context of the last run (a fresh one at first).
  -> {:value v :out printed-text}, plus :scene when v is a scene, or {:error msg :out ...}."
  [src]
  (let [c (or @repl-ctx (let [c (sci/fork @ctx)] (sci/eval-string* c (prelude)) (reset! repl-ctx c) c))
        out (atom [])
        printed (fn [] (apply str @out))]
    (try
      (let [v (binding [*print-fn* (fn [x] (swap! out conj x))
                        *print-newline* true]
                (sci/binding [sci/print-fn (fn [x] (swap! out conj x)) sci/print-newline true]
                  (sci/eval-string* c src)))]
        (cond-> {:value v :out (printed)} (scene? v) (assoc :scene v)))
      (catch :default e
        {:error (explain (ex-message e) src) :out (printed)}))))

(defn- block-session
  "One SCI context for all ```clojure blocks of a script, so a def in one block
  is seen by the next. Returns (fn [src obj-fn] values-of-the-forms)."
  []
  (let [c (sci/fork @ctx)]
    (sci/eval-string* c (prelude))
    (sci/eval-string* c "(require '[clanim.script-block :refer [obj]])")
    (fn [src obj-fn]
      (reset! current-obj obj-fn)
      (let [rdr (sci/reader src)]
        (loop [out []]
          (let [form (sci/parse-next c rdr)]
            (if (= :sci.core/eof form)
              out
              (recur (conj out (sci/eval-form c form))))))))))

(reset! script/clojure-session block-session)
