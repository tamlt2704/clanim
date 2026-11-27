(ns clanim.playground
  "In-browser playground: edit clanim code or a clanim script on the left, see
  it run on the right. Code is evaluated by SCI (clanim.sandbox); no server or
  compiler needed. Open playground.html.

  Keys: Ctrl+Enter run, Ctrl+S save, Ctrl+O open, Ctrl+Shift+Enter send the
  selection (or the line) to the REPL, F1 help. Click a line number to jump the
  animation to that line (scripts). The text is kept in the browser between visits."
  (:require-macros [clanim.playground :refer [example-sources script-sources]])
  (:require [clojure.string :as str]
            [clanim.core]
            [clanim.sandbox :as sandbox]
            [clanim.script :as script]
            [clanim.editor :as editor]
            [clanim.recorder :as recorder]
            [clanim.inspector :as inspector]
            [clanim.player :as player]))

(def examples
  "[[group name source] ...]: example scenes, copied from the sources at compile time."
  (into [["Start" "hello" "(scene\n  (play (write :t (title \"Hello, playground\")))\n  (play (create :c (circle {:radius 1.5 :color :blue :fill-opacity 0.5})))\n  (play (transform :c (star {:outer 2 :color :gold :fill-opacity 0.5})))\n  (play (rotate :c (/ tau 4)) (shift :c [2 0]))\n  (play (indicate :c)))"]]
        (concat
         (script-sources "Script: Math" "demo/scripts/derivative.txt" "demo/scripts/area.txt"
                        "demo/scripts/functions.txt" "demo/scripts/quadratic.txt"
                        "demo/scripts/pythagoras.txt" "demo/scripts/vectors.txt" "demo/scripts/graph-area.txt" "demo/scripts/early-maths.txt")
         (script-sources "Script: Features" "demo/scripts/shapes.txt" "demo/scripts/groups.txt"
                        "demo/scripts/moving-dot.txt" "demo/scripts/voice.txt" "demo/scripts/code.txt"
                        "demo/scripts/sphere.txt" "demo/scripts/short.txt"
                        "demo/scripts/channel-intro.txt" "demo/scripts/channel-outro.txt" "demo/scripts/branded.txt" "demo/scripts/movie.txt")
         (script-sources "Script: Plugins" "demo/scripts/sorting.txt" "demo/scripts/graph-walk.txt"
                        "demo/scripts/hanzi-eye.txt" "demo/scripts/hanzi-templates.txt")
        (script-sources "Tutorial: Quickstart (script)" "demo/scripts/tutorial/01-create-circle.txt" "demo/scripts/tutorial/02-square-to-circle.txt" "demo/scripts/tutorial/03-square-and-circle.txt" "demo/scripts/tutorial/04-animated-square-to-circle.txt" "demo/scripts/tutorial/05-different-rotations.txt" "demo/scripts/tutorial/06-two-transforms.txt" "demo/scripts/tutorial/07-transform-cycle.txt")
        (script-sources "Tutorial: Building blocks (script)" "demo/scripts/tutorial/08-creating-mobjects.txt" "demo/scripts/tutorial/09-shapes.txt" "demo/scripts/tutorial/10-mobject-placement.txt" "demo/scripts/tutorial/11-mobject-styling.txt" "demo/scripts/tutorial/12-mobject-z-order.txt" "demo/scripts/tutorial/13-some-animations.txt" "demo/scripts/tutorial/14-animate-example.txt" "demo/scripts/tutorial/15-run-time.txt" "demo/scripts/tutorial/16-counting.txt" "demo/scripts/tutorial/17-mobject-coordinates.txt" "demo/scripts/tutorial/18-example-transform.txt" "demo/scripts/tutorial/19-example-rotation.txt")
        (example-sources ["Tutorial" "demo/tutorial.cljs"] ["Features" "demo/docs.cljs"] ["Manim" "demo/gallery.cljs"] ["Plugins" "demo/chess.cljs"] ["Plugins" "demo/ds.cljs"] ["Plugins" "demo/physics.cljs"] ["Plugins" "demo/geo.cljs"] ["Plugins" "demo/hanzi.cljs"] ["Plugins" "demo/cloud.cljs"] ["Plugins" "demo/algo.cljs"]))))

(defonce ui (atom nil))
(defonce timer (atom nil))
(defonce file (atom {:name nil :handle nil :dirty false}))
(defonce last-lines (atom nil))          ; {line start-time} of the running script

(def ^:private store-key "clanim.playground.text")

;; --- share links: the code lives in the URL hash ----------------------------
(defn- encode [s] (js/btoa (js/unescape (js/encodeURIComponent s))))
(defn- decode [s] (js/decodeURIComponent (js/escape (js/atob s))))

(defn- code-from-url []
  (let [h (.-hash js/location)]
    (when (str/starts-with? h "#code=")
      (try (decode (subs h 6)) (catch :default _ nil)))))

(defn- ed [] (:editor @ui))
(defn- text [] (editor/value (ed)))

;; --- status line -----------------------------------------------------------------
(defn- status! [kind msg]
  (when-let [{:keys [^js status]} @ui]
    (set! (.-textContent status) msg)
    (set! (.. status -style -color) (case kind :error "#FC6255" :ok "#83C167" "#8a929c"))))

(defn- show-file-name! []
  (when-let [{:keys [^js fname]} @ui]
    (let [{:keys [name dirty]} @file]
      (set! (.-textContent fname) (str (or name "untitled") (when dirty " \u2022"))))))

;; --- run ------------------------------------------------------------------------
(defn- show-scene! [scene]
  (player/register! "playground" scene)
  (reset! player/current "playground")
  (swap! player/state assoc :t 0 :playing true))

(declare render-timeline!)

(defn run-code!
  "Evaluate the editor contents and show the resulting scene."
  []
  (when (ed)
    (let [src (text)
          script? (script/script? src)
          {:keys [scene value error line]} (if script? (script/run src) (sandbox/run src))]
      (editor/mark! (ed) {:error (when error line)})
      (reset! last-lines (when scene (:lines scene)))
      (js/setTimeout render-timeline! 0)
      (cond
        error (status! :error (str (when line (str "line " line ": ")) error))
        scene (do (show-scene! scene)
                  (status! :ok (str "\u2713 " (.toFixed (:duration scene) 1) " s " (if script? "script" "scene")
                                    (when script? "  \u00b7  click a line number to jump there"))))
        :else (status! :info (str "=> " (pr-str value) "   (end with a (scene ...) to animate)"))))))

(defn- schedule-run! []
  (when-let [t @timer] (js/clearTimeout t))
  (when (.-checked ^js (:auto @ui))
    (reset! timer (js/setTimeout run-code! 700))))

(defn- changed! []
  (swap! file assoc :dirty true)
  (show-file-name!)
  (js/localStorage.setItem store-key (text))
  (schedule-run!))

;; --- jump to a line, and show the line that is playing -----------------------------------
(defn- line-time [n]
  (when-let [ls @last-lines]
    (some->> ls (filter (fn [[k]] (<= k n))) seq (apply max-key first) second)))

(defn- jump-to-line! [n]
  (if-let [t (line-time n)]
    (do (player/seek! (+ t 0.001))
        (status! :ok (str "line " n " starts at " (.toFixed t 1) " s")))
    (status! :info "jumping to a line works for scripts")))

(defn- current-line []
  (when (= "playground" @player/current)
    (when-let [ls (seq @last-lines)]
      (let [t (:t @player/state)
            started (filter (fn [[_ s]] (<= s (+ t 1e-6))) ls)]
        (when (seq started)
          (let [latest (apply max (map second started))]
            (apply max (map first (filter (fn [[_ s]] (= s latest)) started)))))))))

(defn- follow-playback! []
  (when-let [e (ed)]
    (editor/mark! e (assoc @(:marks e) :current (current-line)))))

;; --- timeline: a block per line, as long as it takes; drag an edge to change it ---------------
(defonce drag (atom nil))

(defn- timeline-blocks
  "[{:line n :start s :dur d :lines [n ...]}] from a script's {line start}."
  [lines total]
  (let [groups (->> lines (group-by second) (sort-by key))
        starts (map key groups)]
    (map (fn [[start ls] nxt]
           (let [ns (sort (map first ls))]
             {:line (first ns) :lines ns :start start :dur (- (or nxt total) start)}))
         groups (concat (rest starts) [nil]))))

(defn- line-text [n] (nth (str/split (text) #"\n" -1) (dec n) ""))

(defn- resizable? [t]
  (let [t (str/trim t)]
    (not (or (str/blank? t) (re-find #"(?i)^(say|at|intro|outro|format|watermark|```)" t)))))

(defn- with-duration
  "The line rewritten to take `secs`: the number of a wait, else `over Ns`."
  [t secs]
  (let [d (str (.toFixed secs 1)) [code comment] (let [i (.indexOf t " #")] (if (neg? i) [t ""] [(subs t 0 i) (subs t i)]))]
    (str (cond
           (re-find #"(?i)^\s*(wait|pause)\b" code) (str/replace code #"(?i)^(\s*(?:wait|pause))\b.*" (str "$1 " d))
           (re-find #"\bover\s+[\d.]+\s*s?\b" code) (str/replace code #"\bover\s+[\d.]+\s*s?\b" (str "over " d "s"))
           (re-find #":\s*$" code) (str/replace code #"\s*:\s*$" (str " over " d "s:"))
           :else (str (str/trimr code) " over " d "s"))
         comment)))

(defn- set-line! [n new]
  (let [ls (str/split (text) #"\n" -1)]
    (editor/set-value! (ed) (str/join "\n" (assoc ls (dec n) new)))
    (changed!)
    (run-code!)))

(defn render-timeline! []
  (when-let [{:keys [^js tl]} @ui]
    (let [sc (player/current-scene) ls @last-lines]
      (if-not (and (seq ls) (= "playground" @player/current))
        (set! (.. tl -style -display) "none")
        (let [total (max 0.1 (:duration sc))
              width (max 200 (- (.-clientWidth tl) 4))
              px (/ width total)]
          (set! (.. tl -style -display) "block")
          (set! (.-innerHTML tl)
                (str "<div class=\"tl-head\"></div>"
                     (apply str
                            (for [{:keys [line start dur]} (timeline-blocks ls total)
                                  :let [t (line-text line) verb (or (re-find #"^\s*\S+" t) "")]]
                              (str "<div class=\"tl-b\" data-line=\"" line "\" data-start=\"" start "\" data-dur=\"" dur
                                   "\" style=\"left:" (* px start) "px;width:" (max 2 (- (* px dur) 2)) "px\" title=\"line " line ": "
                                   (str/replace (recorder/esc t) "\"" "&quot;") " (" (.toFixed dur 1) " s)\">"
                                   "<span>" line " " (recorder/esc (str/trim verb)) "</span>"
                                   (when (resizable? t) "<i class=\"tl-h\"></i>") "</div>")))))
          (swap! ui assoc :tl-px px))))))

(defn- follow-timeline! []
  (when-let [{:keys [^js tl tl-px]} @ui]
    (when-let [^js head (.querySelector tl ".tl-head")]
      (set! (.. head -style -left) (str (* (or tl-px 0) (:t @player/state)) "px")))))

(defn- timeline-events! [^js tl]
  (.addEventListener tl "mousedown"
                     (fn [^js e]
                       (let [^js b (.. e -target (closest ".tl-b"))]
                         (when b
                           (let [n (js/parseInt (.getAttribute b "data-line"))]
                             (if (.. e -target -classList (contains "tl-h"))
                               (do (.preventDefault e)
                                   (reset! drag {:n n :b b :x (.-clientX e) :w (.-offsetWidth b)
                                                 :dur (js/parseFloat (.getAttribute b "data-dur"))}))
                               (do (player/seek! (+ 0.001 (js/parseFloat (.getAttribute b "data-start"))))
                                   (editor/go-to-line! (ed) n))))))))
  (.addEventListener js/window "mousemove"
                     (fn [^js e]
                       (when-let [{:keys [^js b x w dur]} @drag]
                         (let [px (:tl-px @ui) nw (max 6 (+ w (- (.-clientX e) x)))
                               secs (max 0.1 (/ nw px))]
                           (set! (.. b -style -width) (str nw "px"))
                           (swap! drag assoc :secs secs)
                           (set! (.-textContent (.querySelector b "span")) (str (.toFixed secs 1) " s"))))))
  (.addEventListener js/window "mouseup"
                     (fn [_]
                       (when-let [{:keys [n secs]} @drag]
                         (reset! drag nil)
                         (when secs
                           (set-line! n (with-duration (line-text n) secs))
                           (status! :ok (str "line " n " now takes " (.toFixed secs 1) " s")))))))

;; --- files: open, save, keep in the browser ---------------------------------------------
(def ^:private file-types
  #js [#js {:description "clanim script or code" :accept #js {"text/plain" #js [".txt" ".cljs" ".clj" ".clanim"]}}])

(defn- load-text! [s name handle]
  (editor/set-value! (ed) s)
  (reset! file {:name name :handle handle :dirty false})
  (show-file-name!)
  (js/localStorage.setItem store-key s)
  (run-code!))

(defn- confirm-discard? []
  (or (not (:dirty @file)) (js/confirm "Discard the changes in the editor?")))

(def templates
  [["Blank script" "title \"New animation\"\n\n"]
   ["Maths lesson" (str "# A maths lesson: a graph, a formula, narration.\ntitle \"Lesson title\"\n\n"
                        "axes x from -1 to 5, y from -1 to 6\nplot f(x) = x^2 / 4 + 1\nlabel f\n"
                        "say \"Here is the graph of f.\"\n\n"
                        "formula \"f(2) = 2\" at top-right as eq\ndot on f at x = 2 as p\nhighlight p\n"
                        "say \"At x equals two, f is two.\"\n")]
   ["Algorithm walkthrough" (str "# An algorithm, step by step.\ntitle \"Bubble sort\"\n\n"
                                 "array 5 2 8 1 4 as a at 0, 1\n"
                                 "say \"Compare neighbours, swap if they are in the wrong order.\"\n"
                                 "sort a\n\ncode python at 0, -2 size 22 as c:\n"
                                 "  for i in range(n):\n      for j in range(n - 1 - i):\n"
                                 "          if a[j] > a[j + 1]:\n              a[j], a[j + 1] = a[j + 1], a[j]\n")]
   ["Chinese lesson" (str "# A character lesson: picture, character, strokes, pinyin, quiz.\n"
                          "picture eye at -3.2, 0.2 as pic\ntext \"an eye\" below pic size 32\n"
                          "say \"This picture is an eye.\"\nrotate pic 90\nchange pic to 目 yellow over 1.5s\n\n"
                          "write 目 at 3, 0.2 as mu\npinyin \"mù\" below mu\ncount strokes of mu\nwait 1\nclear\n\nquiz 目\n")]
   ["Vertical short" (str "format vertical\ntitle \"One fact\"\n\n"
                          "formula \"a^2 + b^2 = c^2\" at 0, 2 size 64 as eq\n"
                          "say \"In a right triangle, the squares of the two short sides add up.\"\nbox eq\n")]
   ["Clojure scene" (str "(scene\n  (play (write :t (title \"Hello\")))\n"
                         "  (play (create :c (circle {:radius 1.5 :color :blue :fill-opacity 0.5})))\n"
                         "  (play (transform :c (square {:side 3}))))\n")]])

(defn new-file!
  "Start from a template (by name)."
  ([] (new-file! "Blank script"))
  ([tname]
   (when (confirm-discard?)
     (load-text! (some (fn [[n t]] (when (= n tname) t)) templates) nil nil))))

(defn open-file! []
  (when (confirm-discard?)
    (if (.-showOpenFilePicker js/window)
      (-> (.showOpenFilePicker js/window #js {:types file-types})
          (.then (fn [hs] (let [^js h (aget hs 0)]
                            (-> (.getFile h) (.then (fn [^js f] (-> (.text f) (.then #(load-text! % (.-name f) h)))))))))
          (.catch (fn [_])))
      (let [^js in (.createElement js/document "input")]        ; other browsers
        (set! (.-type in) "file")
        (set! (.-accept in) ".txt,.cljs,.clj,.clanim")
        (.addEventListener in "change"
                           (fn [_] (when-let [^js f (aget (.-files in) 0)]
                                     (-> (.text f) (.then #(load-text! % (.-name f) nil))))))
        (.click in)))))

(defn- saved! [name handle]
  (reset! file {:name name :handle handle :dirty false})
  (show-file-name!)
  (status! :ok (str "\u2713 saved " name)))

(defn- write-handle! [^js h]
  (-> (.createWritable h)
      (.then (fn [^js w] (-> (.write w (text)) (.then #(.close w)))))
      (.then #(saved! (.-name h) h))
      (.catch (fn [e] (status! :error (str "could not save: " (.-message e)))))))

(defn save-file!
  "Save to the open file; with `as?` (or no file yet) ask for a name."
  ([] (save-file! false))
  ([as?]
   (let [{:keys [handle name]} @file
         suggested (or name (if (script/script? (text)) "animation.txt" "scene.cljs"))]
     (cond
       (and handle (not as?)) (write-handle! handle)
       (.-showSaveFilePicker js/window)
       (-> (.showSaveFilePicker js/window #js {:suggestedName suggested :types file-types})
           (.then write-handle!)
           (.catch (fn [_])))
       :else                                                     ; other browsers: download
       (let [^js a (.createElement js/document "a")]
         (set! (.-href a) (js/URL.createObjectURL (js/Blob. #js [(text)] #js {:type "text/plain"})))
         (set! (.-download a) suggested)
         (.click a)
         (saved! suggested nil))))))

;; --- autocomplete words ---------------------------------------------------------------
(def ^:private core-names
  (delay (sort (map str (keys (ns-publics 'clanim.core))))))

(defn- plugin-names []
  (for [[ns-sym fs] @clanim.core/plugins
        :let [alias (or (@clanim.core/plugin-aliases ns-sym) (last (str/split (str ns-sym) #"\.")))]
        f (keys fs)]
    (str alias "/" f)))

(defn- names-in-script [src]
  (distinct (concat (map second (re-seq #"\bas\s+([A-Za-z_][\w\-]*)" src))
                    (map second (re-seq #"(?m)^\s*plot\s+([A-Za-z]\w*)\s*\(" src))
                    (when (re-find #"(?m)^\s*title\b" src) ["title"])
                    (when (re-find #"(?m)^\s*axes\b" src) ["axes"])
                    ["it" "everything"])))

(defn- words [{:keys [first-word? text]}]
  (if (script/script? text)
    (let [{:keys [verbs options]} (script/vocabulary)]
      (if first-word?
        (map (fn [v] [v "command"]) verbs)
        (concat (map (fn [n] [n "name"]) (names-in-script text))
                (map (fn [o] [o nil]) options))))
    (concat (map (fn [n] [n nil]) @core-names)
            (map (fn [n] [n "plugin"]) (plugin-names)))))

;; --- help panel ------------------------------------------------------------------------
(def script-help
  [["Draw" [["title \"Hello\"" "a heading"]
            ["text \"Hi\" at top-left size 32" "plain text"]
            ["formula \"a^2 + b^2 = c^2\" as eq" "LaTeX maths"]
            ["circle radius 1.5 blue filled as c" "also square, rectangle, triangle, star, dot"]
            ["polygon 0,0 4,0 4,3 filled" "corners in order"]
            ["line from 0,0 to 3,4" "add dashed for a dashed line"]
            ["arrow from 0,0 to 3,4" "an arrow"]
            ["grid" "background grid"]
            ["brace eq below \"sum\"" "a curly brace with a label"]
            ["code python as c:" "then the code, indented"]]]
   ["Graphs" [["axes x from -1 to 5, y from 0 to 10" "add plain for no numbers"]
              ["plot f(x) = x^2 - 2x" "or plot y = sin(x)"]
              ["label f" "the formula beside the graph"]
              ["dot on f at x = 1 as p" "a dot on the graph"]
              ["move p to x = 4" "slide it along"]
              ["tangent to f at p" "moves with p"]
              ["vertical line to f at x = 2" "dashed line from the x axis"]
              ["area under f from 1 to 3" "shaded area"]
              ["area between f and g from 0 to 2" "between two graphs"]
              ["rectangles under f from 0 to 4 width 0.5 as r" "Riemann rectangles"]
              ["change f to f(x) = x^3" "morph the graph"]]]
   ["Change" [["move c to 2, 1" "also: by 1, 0 / to top / below eq / along f"]
              ["change c to star size 3 gold" "morph into another shape"]
              ["change eq to \"c = 5\"" "morph a formula"]
              ["scale c 2" "bigger"]
              ["rotate c 90" "degrees"]
              ["color c red" "recolour"]
              ["group a, b and c as g" "one thing from several"]
              ["arrange a, b and c in a row gap 0.5" "or in a column"]
              ["trace d" "draw the path d leaves"]
              ["hide c" "or hide everything"]
              ["show c" "bring it back"]]]
   ["Attention" [["highlight c" "grow and glow"]
                 ["box c" "draw a box around it"]
                 ["flash c" "lines burst out"]
                 ["wiggle c" "shake"]
                 ["focus c" "spotlight"]
                 ["wave eq" "a wave passes through"]
                 ["sweep f" "light runs along a curve"]]]
   ["Timing" [["wait 2" "pause"]
              ["together:" "run the indented lines at once"]
              ["at 20s: hide everything" "start at an exact time"]
              ["... over 3s" "any action: take 3 seconds (slowly, quickly)"]
              ["... linear" "steady speed (ease ease-in / rush-into ...)"]
              ["... fading" "come in fading (growing, spinning)"]]]
   ["Voice" [["say \"Hello there.\"" "speak, with a caption"]
             ["say \"The [square] turns.\":" "then one indented action per [part]"]]]
   ["Data structures" [["array 5 2 8 1 4 as a" "boxes"]
                       ["swap a 0 and 3" "also set a 2 to 7"]
                       ["highlight a 0 and 1 green" "unhighlight a 0"]
                       ["sort a" "bubble sort"]
                       ["pointer j on a at 0" "then move j to 3"]
                       ["stack 3 7 as s" "push 9 onto s / pop s"]
                       ["graph A-B 4, A-C 2, B-D as g" "highlight g A / walk g A C D"]
                       ["heap 5 3 8 then pop, push 2" "a min-heap"]
                       ["tree as t:" "then labels, indented"]]]
   ["Chinese" [["write 目 at 3, 0 as mu" "stroke by stroke"]
               ["picture eye as pic" "eye mouth sun mountain person tree moon"]
               ["change pic to 目 yellow" "picture into character"]
               ["highlight mu stroke 2" "one stroke"]
               ["lesson 日" "a whole lesson"]]]
   ["Clojure" [["```clojure" "lines of Clojure, closed by ```"]]]])

(defn- dedent-block [s] (when s (str/join "\n" (map #(str/replace % #"^  " "") (str/split-lines s)))))

(defn- clojure-help
  "{name {:usage :doc :clj \"examples\" :script \"examples\"}} from the API docstrings."
  []
  (into (sorted-map)
        (for [[sym v] (ns-publics 'clanim.core)
              :let [{:keys [doc]} (meta v)
                    [text scr] (str/split (or doc "") #"\n\nIn a script:\n" 2)
                    [text ex] (str/split text #"\n\nExamples:\n" 2)
                    [usage text] (if (str/starts-with? text "(") (let [[u t] (str/split text #"\n\n" 2)] [u (or t "")]) ["" text])]]
          [(str sym) {:usage usage :doc (str/trim (str/replace text #"\n\s+" " "))
                      :clj (dedent-block ex) :script (dedent-block scr)}])))

(def ^:private verb->api
  "Script commands and the API function that does the same, for the Help panel."
  {"formula" "tex" "math" "tex" "move" "move-to" "change" "transform" "highlight" "indicate" "box" "circumscribe"
   "hide" "fade-out" "clear" "fade-out" "plot" "plot-on" "number" "number-line" "bar" "bar-chart"
   "rectangles" "riemann-rects" "grid" "number-plane" "vector" "vector-arrow" "together:" "play" "focus" "focus-on"
   "sweep" "show-passing-flash" "wave" "apply-wave" "format" "set-format" "watermark" "brand" "intro" "brand"
   "outro" "brand" "color" "set-color" "point" "dot" "show" "fade-in" "pause" "wait" "tangent" "always"
   "label" "next-to" "vertical" "vertical-line" "...over" "play" "at" "wait"})

(defn- render-help! []
  (let [{:keys [^js help-list ^js help-q]} @ui
        q (str/lower-case (str/trim (.-value help-q)))
        hit? (fn [& ss] (or (str/blank? q) (some #(str/includes? (str/lower-case (str %)) q) ss)))
        esc #(-> (str %) (str/replace "&" "&amp;") (str/replace "<" "&lt;") (str/replace "\"" "&quot;"))
        api (clojure-help)
        script? (script/script? (text))
        block (fn [label code] (when (seq code)
                                 (str "<div class=\"hp-l\">" label "</div>"
                                      "<pre class=\"hp-ex\" data-ins=\"" (esc code) "\" title=\"click to insert\">" (esc code) "</pre>")))
        api-item (fn [n {:keys [usage doc clj script]}]
                   (str "<div class=\"hp-i\"><code>" (esc (if (seq usage) usage n)) "</code><span>" (esc doc) "</span>"
                        (block "Clojure" clj) (block "Script" script) "</div>"))
        script-item (fn [ex d]
                      (let [verb (first (str/split (str/trim ex) #"\s+"))
                            a (api (get verb->api verb verb))]
                        (str "<div class=\"hp-i\"><span>" (esc d) "</span>"
                             (block "Script" (if (str/starts-with? ex "...") (subs ex 4) ex))
                             (when a (block "Clojure" (first (str/split (or (:clj a) "") #"\n\n")))) "</div>")))
        script-part (apply str (for [[group entries] script-help
                                     :let [es (filter (fn [[ex d]] (hit? ex d group)) entries)]
                                     :when (seq es)]
                                 (str "<h4>Script: " group "</h4>" (apply str (for [[ex d] es] (script-item ex d))))))
        api-part (let [hits (filter (fn [[n {:keys [doc clj script]}]] (hit? n doc clj script)) api)
                       hits (if (str/blank? q) hits (sort-by (fn [[n]] [(not= n q) (not (str/starts-with? n q)) n]) hits))]
                   (when (seq hits) (apply str "<h4>Clojure API</h4>" (for [[n e] hits] (api-item n e)))))]
    (set! (.-innerHTML help-list)
          (cond
            (seq q)  (str (if script? (str script-part api-part) (str api-part script-part)))   ; a search shows both
            script?  script-part
            :else    api-part))))

(defn- toggle-help! []
  (let [{:keys [^js help ^js help-q]} @ui
        open? (= "none" (.. help -style -display))]
    (set! (.. help -style -display) (if open? "flex" "none"))
    (when open? (render-help!) (.focus help-q))))

;; --- select an object in the animation: highlight its code -----------------------------------
(defn- word-re [w] (re-pattern (str "(?:^|[^\\w\\-])" w "(?:$|[^\\w\\-])")))   ; names: letters, digits, _ and -

(defn- on-select [id]
  (let [e (ed)
        marks (dissoc @(:marks e) :primary :selected)]
    (if-not id
      (editor/mark! e marks)
      (let [n (name id)
            lines (str/split (text) #"\n" -1)
            script? (script/script? (text))
            re (word-re (if script? n (str ":" n)))
            used (set (keep-indexed (fn [i l] (when (.test re l) (inc i))) lines))
            made (if script? (get (:objects (player/current-scene)) n) (first (sort used)))]
        (editor/mark! e (assoc marks :primary made :selected used))
        (when made (editor/go-to-line! e made))
        (status! :ok (str "selected " n (if made (str ": made on line " made) " (not made by this code)")
                          (when (> (count used) 1) (str ", used on " (count used) " lines"))))))))

;; --- voice recorder --------------------------------------------------------------------------
(defn- render-voice! []
  (let [{:keys [^js voice-list ^js voice-sum]} @ui
        sc (player/current-scene)
        ls (when sc (recorder/lines sc))
        rec (recorder/recording-key)]
    (set! (.-textContent voice-sum)
          (if (seq ls) (recorder/summary sc) "This scene has no say / voiceover lines."))
    (set! (.-innerHTML voice-list)
          (apply str (map-indexed
                      (fn [i {:keys [text lang key recorded dur]}]
                        (str "<div class=\"vr\" data-i=\"" i "\">"
                             "<div class=\"vr-t\">" (recorder/esc text) "</div>"
                             "<div class=\"vr-m\">" lang " \u00b7 "
                             (if recorded (str "<b style=\"color:#83C167\">recorded " (.toFixed dur 1) " s</b>")
                                 (str "not recorded (about " (.toFixed (or dur 0) 1) " s)"))
                             "</div><div class=\"vr-b\">"
                             (if (= rec key) "<button data-a=\"stop\" class=\"on\">\u25A0 stop</button>"
                                 "<button data-a=\"rec\">\u25CF record</button>")
                             (when recorded "<button data-a=\"play\">\u25B6</button><button data-a=\"del\">\u2715</button>")
                             "</div></div>"))
                      ls)))))

(defn- voice-action! [a i]
  (let [l (nth (recorder/lines (player/current-scene)) i nil)
        done (fn [_] (run-code!) (js/setTimeout render-voice! 300))]
    (case a
      "rec"  (do (recorder/start! l done) (js/setTimeout render-voice! 200))
      "stop" (do (recorder/stop!) (render-voice!))
      "play" (recorder/play! l)
      "del"  (-> (recorder/delete! l) (.then done))
      nil)))

(defn- toggle-voice! []
  (let [{:keys [^js voice]} @ui
        open? (= "none" (.. voice -style -display))]
    (set! (.. voice -style -display) (if open? "flex" "none"))
    (when open? (render-voice!))))

;; --- REPL ---------------------------------------------------------------------------------
(defonce history (atom []))
(defonce hist-pos (atom 0))

(defn- repl-print! [cls s]
  (let [{:keys [^js repl-out]} @ui
        ^js d (.createElement js/document "div")]
    (set! (.-className d) cls)
    (set! (.-textContent d) s)
    (.appendChild repl-out d)
    (set! (.-scrollTop repl-out) (.-scrollHeight repl-out))))

(defn repl-eval!
  "Evaluate Clojure in the REPL: it sees what the last Clojure run defined."
  [src]
  (when-not (str/blank? src)
    (swap! history conj src)
    (reset! hist-pos (count @history))
    (repl-print! "r-in" (str "user=> " src))
    (let [{:keys [value out error scene]} (sandbox/repl-eval src)]
      (when (seq out) (repl-print! "r-out" (str/trimr out)))
      (cond
        error (repl-print! "r-err" error)
        scene (do (show-scene! scene)
                  (repl-print! "r-val" (str "a scene, " (.toFixed (:duration scene) 1) " s: now showing")))
        (and (nil? value) (seq out)) nil                   ; (doc x), (println ...): the output is the answer
        :else (repl-print! "r-val" (let [s (pr-str value)] (if (> (count s) 8000) (str (subs s 0 8000) " ...") s)))))))

(defn- toggle-repl! []
  (let [{:keys [^js repl ^js repl-in]} @ui
        open? (= "none" (.. repl -style -display))]
    (set! (.. repl -style -display) (if open? "flex" "none"))
    (when open? (.focus repl-in))))

(defn- on-repl-key [^js e]
  (let [^js in (.-target e)]
    (case (.-key e)
      "Enter" (when-not (.-shiftKey e)
                (.preventDefault e)
                (let [src (.-value in)] (set! (.-value in) "") (repl-eval! src)))
      "ArrowUp" (when (and (seq @history) (not (str/includes? (.-value in) "\n")))
                  (.preventDefault e)
                  (swap! hist-pos #(max 0 (dec %)))
                  (set! (.-value in) (nth @history @hist-pos)))
      "ArrowDown" (when (and (seq @history) (not (str/includes? (.-value in) "\n")))
                    (.preventDefault e)
                    (swap! hist-pos #(min (count @history) (inc %)))
                    (set! (.-value in) (get @history @hist-pos "")))
      nil)))

(defn- send-to-repl! []
  (let [sel (editor/selection (ed))
        src (if (str/blank? sel)
              (let [^js ta (:ta (ed)) before (subs (.-value ta) 0 (.-selectionStart ta))
                    lines (str/split (.-value ta) #"\n" -1)]
                (nth lines (count (re-seq #"\n" before)) ""))
              sel)]
    (when (= "none" (.. ^js (:repl @ui) -style -display)) (toggle-repl!))
    (repl-eval! src)))

;; --- keys ----------------------------------------------------------------------------------
(defn- on-editor-key [^js e]
  (let [k (.-key e) mod? (or (.-ctrlKey e) (.-metaKey e))]
    (cond
      (and mod? (= "Enter" k) (.-shiftKey e)) (do (.preventDefault e) (send-to-repl!) true)
      (and mod? (= "Enter" k)) (do (.preventDefault e) (run-code!) true)
      :else false)))

(defn- on-global-key [^js e]
  (let [k (str/lower-case (.-key e)) mod? (or (.-ctrlKey e) (.-metaKey e))]
    (cond
      (and mod? (= k "s")) (do (.preventDefault e) (save-file! (.-shiftKey e)))
      (and mod? (= k "o")) (do (.preventDefault e) (open-file!))
      (= "f1" k)           (do (.preventDefault e) (toggle-help!))
      (and mod? (= k "`")) (do (.preventDefault e) (toggle-repl!)))))

;; --- layout ---------------------------------------------------------------------
(defn- el [tag css & [txt]]
  (let [e (.createElement js/document tag)]
    (set! (.. e -style -cssText) css)
    (when txt (set! (.-textContent e) txt))
    e))

(def ^:private panel-css
  (str ".hp h4{margin:12px 0 4px;color:#8a929c;font:600 11px sans-serif;text-transform:uppercase;letter-spacing:.05em}"
       ".hp-i{padding:4px 6px;border-radius:4px;cursor:pointer}.hp-i:hover{background:#252a31}"
       ".hp-i code{display:block;color:#dcdcaa;font:12.5px Menlo,Consolas,monospace;white-space:pre-wrap}"
       ".hp-i span{color:#8a929c;font:12px sans-serif}"
       ".hp-l{margin-top:5px;color:#6b7480;font:600 10px sans-serif;text-transform:uppercase;letter-spacing:.06em}"
       ".hp-ex{cursor:pointer}.hp-ex:hover{outline:1px solid #2f6f8f}"
       ".hp-ex{margin:4px 0 2px;padding:4px 6px;background:#0d0f12;border-radius:4px;color:#b5cea8;"
       "font:11.5px Menlo,Consolas,monospace;white-space:pre-wrap}"
       ".vr{padding:8px 4px;border-bottom:1px solid #252a31}.vr-t{color:#ddd;font:13px sans-serif}"
       ".vr-m{color:#8a929c;font:11.5px sans-serif;margin:3px 0}.vr-b button{background:#2b3038;color:#ddd;border:0;"
       "border-radius:4px;padding:3px 9px;margin-right:6px;cursor:pointer;font:12px sans-serif}"
       ".vr-b button.on{background:#FC6255;color:#fff}"
       ".tl-b{position:absolute;top:4px;bottom:4px;background:#24303c;border:1px solid #33404d;border-radius:4px;"
       "overflow:hidden;cursor:pointer;font:11px sans-serif;color:#b8c2cc;white-space:nowrap}"
       ".tl-b:hover{background:#2c3b4a}.tl-b span{padding:0 4px;line-height:26px}"
       ".tl-h{position:absolute;right:0;top:0;bottom:0;width:6px;cursor:ew-resize;background:#3b4b5c}"
       ".tl-head{position:absolute;top:0;bottom:0;width:2px;background:#FC6255;z-index:2;pointer-events:none}"
       ".rp div{white-space:pre-wrap;word-break:break-word}.rp .r-in{color:#9cdcfe}.rp .r-val{color:#d4d4d4}"
       ".rp .r-out{color:#b5cea8}.rp .r-err{color:#FC6255}"))

(defn- build! []
  (let [body   (.-body js/document)
        btn    "background:#2b3038;color:#ddd;border:0;border-radius:5px;padding:5px 10px;font:13px sans-serif;cursor:pointer"
        root   (el "div" "position:fixed;inset:0;display:grid;grid-template-columns:minmax(380px,44%) 1fr;background:#0d0f12")
        left   (el "div" "position:relative;display:flex;flex-direction:column;min-width:0;min-height:0;border-right:1px solid #252a31")
        bar    (el "div" "display:flex;flex-wrap:wrap;gap:6px;align-items:center;padding:8px 10px;background:#15181d;border-bottom:1px solid #252a31;font:13px sans-serif;color:#aaa")
        logo   (el "b" "color:#fff;font-size:15px;margin-right:2px" "clanim")
        fname  (el "span" "color:#ddd;font:12.5px Menlo,Consolas,monospace;margin-right:6px;max-width:180px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap")
        new-b  (el "select" (str btn ";padding:5px 4px"))
        open-b (el "button" btn "Open")
        save-b (el "button" btn "Save")
        pick   (el "select" (str btn ";padding:5px 4px;max-width:150px"))
        run    (el "button" (str btn ";background:#2f6f8f;color:#fff") "\u25B6 Run")
        auto-l (el "label" "display:flex;gap:4px;align-items:center;cursor:pointer" "auto")
        auto   (el "input" "")
        share  (el "button" btn "Share")
        help-b (el "button" btn "Help")
        repl-b (el "button" btn "REPL")
        voice-b (el "button" btn "Voice")
        grid-b (el "button" btn "Grid")
        voice  (el "div" "display:none;position:absolute;top:0;right:0;bottom:0;width:min(400px,85%);z-index:31;flex-direction:column;background:#15181d;border-left:1px solid #2b3038;box-shadow:-6px 0 18px #0008;font:13px sans-serif;color:#aaa")
        voice-h (el "div" "display:flex;flex-wrap:wrap;gap:6px;align-items:center;padding:8px;border-bottom:1px solid #252a31")
        voice-sum (el "span" "flex:1;min-width:140px")
        voice-save (el "button" btn "Save to folder")
        voice-load (el "button" btn "Load folder")
        voice-x (el "button" btn "\u2715")
        voice-tip (el "div" "padding:6px 10px;color:#8a929c;font:12px sans-serif;border-bottom:1px solid #252a31" "Record each line in your voice; exported videos then have sound. Save to folder, choosing public/voice/, so every page and the batch export use the clips.")
        voice-list (el "div" "flex:1;overflow:auto;padding:0 10px 12px")
        docs   (el "a" "margin-left:auto;color:#58C4DD;text-decoration:none" "docs")
        main   (el "div" "position:relative;flex:1;display:flex;flex-direction:column;min-height:0")
        help   (el "div" "display:none;position:absolute;top:0;right:0;bottom:0;width:min(380px,80%);z-index:30;flex-direction:column;background:#15181d;border-left:1px solid #2b3038;box-shadow:-6px 0 18px #0008")
        help-h (el "div" "display:flex;gap:6px;padding:8px;border-bottom:1px solid #252a31")
        help-q (el "input" "flex:1;background:#0d0f12;color:#ddd;border:1px solid #2b3038;border-radius:4px;padding:4px 8px;font:13px sans-serif")
        help-x (el "button" btn "\u2715")
        help-list (el "div" "flex:1;overflow:auto;padding:0 10px 12px")
        repl   (el "div" "display:none;flex-direction:column;height:32%;min-height:120px;border-top:1px solid #252a31;background:#111418")
        repl-out (el "div" "flex:1;overflow:auto;padding:6px 12px;font:12.5px/1.5 Menlo,Consolas,monospace;color:#d4d4d4")
        repl-in (el "textarea" "height:44px;resize:none;border:0;border-top:1px solid #252a31;outline:0;padding:6px 12px;background:#0d0f12;color:#fff;font:13px Menlo,Consolas,monospace")
        tl     (el "div" "display:none;position:relative;height:36px;overflow-x:auto;overflow-y:hidden;background:#111418;border-top:1px solid #252a31")
        status (el "div" "padding:6px 12px;font:12.5px Menlo,Consolas,monospace;background:#15181d;border-top:1px solid #252a31;min-height:28px;white-space:pre-wrap")
        right  (el "div" "position:relative;min-width:0;overflow:hidden")
        style  (el "style" "")]
    (set! (.-textContent style) panel-css)
    (.appendChild (.-head js/document) style)
    (set! (.-className help-list) "hp")
    (set! (.-className repl-out) "rp")
    (set! (.-placeholder help-q) "search commands")
    (set! (.-placeholder repl-in) "Clojure here, Enter to run (Shift+Enter: new line, \u2191 history). Try (seek! 2) or (+ 1 2)")
    (set! (.-spellcheck repl-in) false)
    (set! (.-type auto) "checkbox")
    (set! (.-checked auto) true)
    (.prepend auto-l auto)
    (set! (.-title new-b) "start from a template")
    (set! (.-title open-b) "Ctrl+O: open a .txt or .cljs file")
    (set! (.-title save-b) "Ctrl+S: save (Ctrl+Shift+S: save as)")
    (set! (.-title help-b) "F1: every script command, or the clanim API")
    (set! (.-title repl-b) "Ctrl+`: a Clojure REPL; Ctrl+Shift+Enter in the editor sends the selection")
    (set! (.-title run) "Ctrl+Enter")
    (set! (.-href docs) "http://localhost:8081/")
    (let [o (.createElement js/document "option")]
      (set! (.-value o) "") (set! (.-textContent o) "examples\u2026") (.appendChild pick o))
    (doseq [grp (partition-by first examples)                  ; one <optgroup> per section
            :let [og (.createElement js/document "optgroup")]]
      (set! (.-label og) (ffirst grp))
      (doseq [[_ n] grp]
        (let [o (.createElement js/document "option")]
          (set! (.-value o) n) (set! (.-textContent o) n) (.appendChild og o)))
      (.appendChild pick og))
    (doseq [c [help-q help-x]] (.appendChild help-h c))
    (doseq [c [help-h help-list]] (.appendChild help c))
    (doseq [c [repl-out repl-in]] (.appendChild repl c))
    (doseq [c [voice-sum voice-save voice-load voice-x]] (.appendChild voice-h c))
    (doseq [c [voice-h voice-tip voice-list]] (.appendChild voice c))
    (set! (.-title voice-b) "record the narration (say / voiceover lines) in your voice")
    (set! (.-title grid-b) "a coordinate grid and the mouse position over the animation; click an object to select it")
    (.addEventListener grid-b "click" (fn [_] (let [on (inspector/toggle-grid!)]
                                                (set! (.. grid-b -style -background) (if on "#2f6f8f" ""))
                                                (status! :ok (if on "grid on: click any object to see it and its code" "grid off")))))
    (doseq [c [logo fname new-b open-b save-b pick run auto-l share help-b repl-b voice-b grid-b docs]] (.appendChild bar c))
    (.appendChild left bar)
    (.appendChild left main)
    (let [e (editor/create! main {:on-change changed!
                                  :words words
                                  :on-gutter-click jump-to-line!
                                  :on-key on-editor-key})]
      (.appendChild main help)
      (.appendChild main voice)
      (doseq [c [tl repl status]] (.appendChild left c))
      (.appendChild root left)
      (.appendChild root right)
      (.appendChild body root)
      (reset! ui {:editor e :status status :auto auto :right right :fname fname :help help :help-q help-q
                  :help-list help-list :repl repl :repl-out repl-out :repl-in repl-in
                  :voice voice :voice-list voice-list :voice-sum voice-sum :tl tl}))
    (timeline-events! tl)
    (.addEventListener js/window "resize" (fn [_] (render-timeline!)))
    (.addEventListener voice-b "click" (fn [_] (toggle-voice!)))
    (.addEventListener voice-x "click" (fn [_] (toggle-voice!)))
    (.addEventListener voice-list "click"
                       (fn [^js e]
                         (when-let [b (.. e -target (closest "button[data-a]"))]
                           (voice-action! (.getAttribute b "data-a")
                                          (js/parseInt (.getAttribute (.closest b ".vr") "data-i"))))))
    (.addEventListener voice-save "click"
                       (fn [_] (-> (recorder/save-folder!)
                                   (.then #(status! :ok (str "\u2713 saved " % " clips")))
                                   (.catch (fn [e] (status! :error (str "not saved: " (.-message e))))))))
    (.addEventListener voice-load "click"
                       (fn [_] (-> (recorder/load-folder!)
                                   (.then #(do (status! :ok (str "\u2713 loaded " % " clips")) (run-code!) (render-voice!)))
                                   (.catch (fn [e] (status! :error (str "not loaded: " (.-message e))))))))
    (.addEventListener pick "change"
                       (fn [_] (let [n (.-value pick)]
                                 (when (and (seq n) (confirm-discard?))
                                   (load-text! (some (fn [[_ nm s]] (when (= nm n) s)) examples) nil nil)
                                   (swap! file assoc :name (str n (if (script/script? (text)) ".txt" ".cljs")) :dirty true)
                                   (show-file-name!))
                                 (set! (.-value pick) ""))))
    (.addEventListener run "click" (fn [_] (run-code!)))
    (let [o (.createElement js/document "option")]
      (set! (.-value o) "") (set! (.-textContent o) "New\u2026") (.appendChild new-b o))
    (doseq [[n] templates]
      (let [o (.createElement js/document "option")]
        (set! (.-value o) n) (set! (.-textContent o) n) (.appendChild new-b o)))
    (.addEventListener new-b "change" (fn [_] (when (seq (.-value new-b)) (new-file! (.-value new-b))) (set! (.-value new-b) "")))
    (.addEventListener open-b "click" (fn [_] (open-file!)))
    (.addEventListener save-b "click" (fn [^js e] (save-file! (.-shiftKey e))))
    (.addEventListener help-b "click" (fn [_] (toggle-help!)))
    (.addEventListener help-x "click" (fn [_] (toggle-help!)))
    (.addEventListener repl-b "click" (fn [_] (toggle-repl!)))
    (.addEventListener help-q "input" (fn [_] (render-help!)))
    (.addEventListener help-q "keydown" (fn [^js e] (when (= "Escape" (.-key e)) (toggle-help!))))
    (.addEventListener help-list "click"
                       (fn [^js e]
                         (when-let [ins (some-> (.. e -target (closest "[data-ins]")) (.getAttribute "data-ins"))]
                           (editor/insert! (ed) (str ins "\n")))))
    (.addEventListener repl-in "keydown" on-repl-key)
    (.addEventListener share "click"
                       (fn [_]
                         (set! (.-hash js/location) (str "code=" (encode (text))))
                         (some-> js/navigator .-clipboard (.writeText (.-href js/location)))
                         (status! :ok "\u2713 link copied: the code is in the URL")))
    (.addEventListener js/window "keydown" on-global-key)
    (.addEventListener js/window "beforeunload"
                       (fn [^js e] (when (and (:dirty @file) (:handle @file)) (.preventDefault e))))
    (let [from-url (code-from-url)
          kept (js/localStorage.getItem store-key)]
      (editor/set-value! (ed) (or from-url kept (nth (first examples) 2)))
      (reset! file {:name nil :handle nil :dirty false})
      (show-file-name!))
    (repl-print! "r-out" "clanim REPL. It sees what your code defined (after Run). (help) lists the REPL commands: (names), (objects), (doc circle), (seek! 2).")
    (js/setInterval follow-playback! 150)
    (js/setInterval follow-timeline! 50)
    right))

(defn init! []
  (when-not @ui
    (let [right (build!)]
      (player/init! {:parent right})
      (inspector/attach! right on-select))
    (run-code!)
    (-> (recorder/load!) (.then #(run-code!)))))     ; recorded clips change the timing
