(ns clanim.editor
  "A small code editor for the playground, with no libraries: a transparent
  <textarea> over a highlighted copy of its text, a line-number gutter,
  error and current-line marks, and autocomplete.

    (def ed (editor/create! parent {:on-change f :words f :on-gutter-click f :on-key f}))
    (editor/value ed) (editor/set-value! ed s) (editor/mark! ed {:error 3 :current 7})"
  (:require [clojure.string :as str]))

(def font-size 14)
(def line-height 22)
(def pad-x 14)
(def pad-y 12)
(def font (str font-size "px/" line-height "px Menlo,Consolas,monospace"))

(defonce ^:private style-added (atom false))

(defn- add-style! []
  (when-not @style-added
    (reset! style-added true)
    (let [st (.createElement js/document "style")]
      (set! (.-textContent st)
            (str ".ce-ta::selection{background:#264f78;color:transparent}"
                 ".ce-ta{caret-color:#fff}"
                 ".ce-l{min-height:" line-height "px}"
                 ".ce-err{background:rgba(252,98,85,.16)}"
                 ".ce-cur{background:rgba(88,196,221,.09)}"
                 ".ce-pick{background:rgba(255,234,0,.22);box-shadow:inset 3px 0 #FFEA00}"
                 ".ce-used{background:rgba(255,234,0,.08)}"
                 ".ce-g div{height:" line-height "px;padding-right:8px;cursor:pointer}"
                 ".ce-g div:hover{color:#ccc}"
                 ".ce-g .ce-gerr{color:#FC6255;font-weight:bold}"
                 ".ce-g .ce-gcur{color:#58C4DD}"
                 ".t-comment{color:#6a9955}.t-string{color:#ce9178}.t-kw{color:#569cd6}"
                 ".t-fn{color:#dcdcaa}.t-num{color:#b5cea8}.t-sym{color:#9cdcfe}"
                 ".ce-ac{position:absolute;z-index:20;background:#252a31;border:1px solid #3a414b;border-radius:4px;"
                 "font:13px Menlo,Consolas,monospace;color:#ddd;min-width:160px;max-height:220px;overflow:auto;box-shadow:0 4px 14px #0008}"
                 ".ce-ac div{padding:3px 10px;cursor:pointer;white-space:nowrap}"
                 ".ce-ac div.sel{background:#2f6f8f;color:#fff}"
                 ".ce-ac span{color:#8a929c;margin-left:10px}"))
      (.appendChild (.-head js/document) st))))

;; --- highlighting ------------------------------------------------------------------
(defn- matches
  "All matches of re in s, left to right (like re-seq, but ^ means the start of s)."
  [re s]
  (let [g (js/RegExp. (.-source re) "g")]
    (loop [out []]
      (if-let [m (.exec g s)]
        (do (when (zero? (count (aget m 0))) (set! (.-lastIndex g) (inc (.-lastIndex g))))
            (recur (conj out (vec m))))
        out))))

(defn- esc [s] (-> s (str/replace "&" "&amp;") (str/replace "<" "&lt;")))
(defn- span [cls s] (str "<span class=\"" cls "\">" (esc s) "</span>"))

(def ^:private clj-special
  #{"def" "defn" "defn-" "defonce" "defscene" "let" "fn" "if" "when" "cond" "do" "loop" "recur"
    "ns" "case" "and" "or" "not" "for" "doseq" "require" "nil" "true" "false"})

(defn- highlight-clj-line [line]
  (let [re #"(;.*)|(\"(?:[^\"\\]|\\.)*\"?)|(:[\w\-?!*>/.]+)|(\b-?\d+(?:\.\d+)?\b)|(\(\s*)([\w\-?!*>/.]+)|([\s\S])"]
    (loop [out [] [m & more] (matches re line)]
      (if-not m
        (apply str out)
        (let [[_ c s k n open f other] m]
          (recur (conj out (cond c (span "t-comment" c)
                                 s (span "t-string" s)
                                 k (span "t-sym" k)
                                 n (span "t-num" n)
                                 open (str (esc open) (span (if (clj-special f) "t-kw" "t-fn") f))
                                 :else (esc other)))
                 more))))))

(defn- highlight-script-line [line]
  (let [re #"(#(?![0-9A-Fa-f]{6}\b).*)|(\"[^\"]*\"?)|(^\s*)([A-Za-z]+)|(\b-?\d+(?:\.\d+)?s?\b)|(\bas\s+)([A-Za-z_][\w\-]*)|([\s\S])"]
    (loop [out [] [m & more] (matches re line)]
      (if-not m
        (apply str out)
        (let [[_ c s lead verb n as-kw nm other] m]
          (recur (conj out (cond c (span "t-comment" c)
                                 s (span "t-string" s)
                                 verb (str (esc lead) (span "t-kw" verb))
                                 n (span "t-num" n)
                                 as-kw (str (esc as-kw) (span "t-sym" nm))
                                 :else (esc other)))
                 more))))))

(defn script-mode?
  "Is the text a clanim script (not Clojure)?"
  [src]
  (let [t (str/triml (or src ""))]
    (and (seq t) (not (#{"(" ";" "[" "{"} (subs t 0 1))))))

(defn highlight-lines
  "Text -> one HTML string per line. Scripts: their ```clojure blocks as Clojure."
  [src]
  (let [lines (str/split src #"\n" -1)]
    (if-not (script-mode? src)
      (mapv highlight-clj-line lines)
      (first (reduce (fn [[out in-clj] l]
                       (let [fence? (re-matches #"\s*```.*" l)]
                         (cond fence? [(conj out (span "t-comment" l)) (not in-clj)]
                               in-clj [(conj out (highlight-clj-line l)) true]
                               :else  [(conj out (highlight-script-line l)) false])))
                     [[] false] lines)))))

;; --- the widget -------------------------------------------------------------------
(defn- el [tag css & [cls]]
  (let [e (.createElement js/document tag)]
    (set! (.. e -style -cssText) css)
    (when cls (set! (.-className e) cls))
    e))

(defn value [ed] (.-value ^js (:ta ed)))

(defn- caret-line-col [^js ta]
  (let [before (subs (.-value ta) 0 (.-selectionStart ta))
        nl (.lastIndexOf before "\n")]
    [(count (re-seq #"\n" before)) (- (count before) (inc nl))]))

(defn- render! [{:keys [ta pre gutter marks] :as ed}]
  (let [src (.-value ^js ta)
        {:keys [error current selected primary]} @marks
        selected (set selected)
        lines (highlight-lines src)]
    (set! (.-innerHTML ^js pre)
          (apply str (map-indexed (fn [i h]
                                    (let [n (inc i)
                                          cls (cond (= n error) "ce-l ce-err" (= n primary) "ce-l ce-pick"
                                                    (selected n) "ce-l ce-used" (= n current) "ce-l ce-cur" :else "ce-l")]
                                      (str "<div class=\"" cls "\">" (if (seq h) h " ") "</div>")))
                                  lines)))
    (set! (.-innerHTML ^js gutter)
          (apply str (for [n (range 1 (inc (count lines)))]
                       (str "<div data-line=\"" n "\""
                            (cond (= n error) " class=\"ce-gerr\"" (= n current) " class=\"ce-gcur\"" :else "")
                            ">" (if (= n current) "\u25B8 " "") n "</div>"))))
    ed))

(defn- sync-scroll! [{:keys [^js ta ^js pre ^js gutter]}]
  (set! (.-scrollTop pre) (.-scrollTop ta))
  (set! (.-scrollLeft pre) (.-scrollLeft ta))
  (set! (.. gutter -style -transform) (str "translateY(" (- (.-scrollTop ta)) "px)")))

(defn mark!
  "Mark lines: {:error n :current n :primary n :selected #{n ...}} (nil clears)."
  [ed m]
  (when (not= m @(:marks ed))
    (reset! (:marks ed) m)
    (render! ed)))

(defn set-value! [ed s]
  (set! (.-value ^js (:ta ed)) s)
  (render! ed)
  (sync-scroll! ed))

(defn focus! [ed] (.focus ^js (:ta ed)))

(defn insert!
  "Insert text at the caret (replacing the selection)."
  [ed s]
  (let [^js ta (:ta ed)]
    (.setRangeText ta s (.-selectionStart ta) (.-selectionEnd ta) "end")
    (render! ed)
    ((:on-change ed))
    (.focus ta)))

(defn selection [ed]
  (let [^js ta (:ta ed)] (subs (.-value ta) (.-selectionStart ta) (.-selectionEnd ta))))

(defn go-to-line!
  "Put the caret at the start of line n and scroll it into view."
  [ed n]
  (let [^js ta (:ta ed)
        lines (str/split (.-value ta) #"\n" -1)
        pos (reduce + (map #(inc (count %)) (take (dec n) lines)))]
    (.focus ta)
    (.setSelectionRange ta pos pos)
    (let [top (* (dec n) line-height) h (.-clientHeight ta)]
      (when (or (< top (.-scrollTop ta)) (> (+ top line-height) (+ (.-scrollTop ta) h)))
        (set! (.-scrollTop ta) (max 0 (- top (/ h 3))))))
    (sync-scroll! ed)))

;; --- autocomplete -------------------------------------------------------------------
(defn- word-before-caret [^js ta]
  (let [before (subs (.-value ta) 0 (.-selectionStart ta))]
    (or (re-find #"[\w\-/!?*.>]+$" before) "")))

(defn- close-ac! [{:keys [ac ^js ac-el]}]
  (reset! ac nil)
  (set! (.. ac-el -style -display) "none"))

(defn- show-ac! [{:keys [ac ^js ac-el] :as ed}]
  (let [{:keys [items sel]} @ac]
    (set! (.-innerHTML ac-el)
          (apply str (map-indexed (fn [i [w hint]]
                                    (str "<div data-i=\"" i "\"" (when (= i sel) " class=\"sel\"") ">" (esc w)
                                         (when hint (str "<span>" (esc hint) "</span>")) "</div>"))
                                  items)))
    (when-let [^js s (.querySelector ac-el ".sel")] (.scrollIntoView s #js {:block "nearest"}))
    ed))

(defn- accept-ac! [{:keys [ac ^js ta] :as ed}]
  (when-let [{:keys [items sel prefix]} @ac]
    (let [[w] (nth items sel) end (.-selectionStart ta)]
      (.setRangeText ta w (- end (count prefix)) end "end")
      (close-ac! ed)
      (render! ed)
      ((:on-change ed)))))

(defn- update-ac!
  "Suggest words that start with the word before the caret."
  [{:keys [ac ^js ac-el ^js ta words cw] :as ed}]
  (let [prefix (word-before-caret ta)
        [line col] (caret-line-col ta)
        line-text (nth (str/split (.-value ta) #"\n" -1) line "")
        first-word? (re-matches #"\s*[\w\-]*" (subs line-text 0 col))
        cands (when (pos? (count prefix)) (words {:prefix prefix :first-word? (boolean first-word?) :text (.-value ta)}))
        items (->> cands
                   (filter (fn [[w]] (and (str/starts-with? w prefix) (not= w prefix))))
                   (take 30) vec)]
    (if (empty? items)
      (close-ac! ed)
      (do (reset! ac {:items items :sel 0 :prefix prefix})
          (set! (.. ac-el -style -display) "block")
          (set! (.. ac-el -style -left) (str (+ 44 pad-x (* @cw col) (- (.-scrollLeft ta))) "px"))
          (set! (.. ac-el -style -top) (str (+ pad-y (* (inc line) line-height) (- (.-scrollTop ta)) 2) "px"))
          (show-ac! ed)))))

;; --- create -----------------------------------------------------------------------
(defn create!
  "Build the editor in `parent`. Options:
    :on-change (fn [])            text changed (typing, paste, insert)
    :words (fn [{:keys [prefix first-word? text]}]) -> [[word hint] ...] for autocomplete
    :on-gutter-click (fn [line])  a line number was clicked
    :on-key (fn [event]) -> true when it handled the key"
  [^js parent {:keys [on-change words on-gutter-click on-key]}]
  (add-style!)
  (let [wrap   (el "div" "position:relative;flex:1;display:flex;overflow:hidden;background:#1e1e1e;min-height:0")
        gwrap  (el "div" (str "width:44px;flex:none;overflow:hidden;background:#1a1a1a;border-right:1px solid #2a2a2a;"
                              "color:#5a5f66;text-align:right;user-select:none;font:" font))
        gutter (el "div" (str "padding-top:" pad-y "px") "ce-g")
        area   (el "div" "position:relative;flex:1;min-width:0;overflow:hidden")
        common (str "position:absolute;inset:0;margin:0;border:0;padding:" pad-y "px " pad-x "px;"
                    "font:" font ";tab-size:2;white-space:pre;letter-spacing:0;box-sizing:border-box")
        pre    (el "pre" (str common ";overflow:hidden;color:#d4d4d4;pointer-events:none"))
        ta     (el "textarea" (str common ";overflow:auto;resize:none;outline:0;background:transparent;color:transparent") "ce-ta")
        ac-el  (el "div" "display:none" "ce-ac")
        cw     (atom 8.4)
        ed     {:ta ta :pre pre :gutter gutter :marks (atom {}) :ac (atom nil) :ac-el ac-el :cw cw
                :on-change (or on-change (fn [])) :words (or words (constantly nil))}]
    (set! (.-spellcheck ta) false)
    (.setAttribute ta "autocapitalize" "off")
    (.setAttribute ta "autocomplete" "off")
    (.appendChild gwrap gutter)
    (.appendChild area pre)
    (.appendChild area ta)
    (doseq [c [gwrap area ac-el]] (.appendChild wrap c))
    (.appendChild parent wrap)
    (let [ctx (.getContext (.createElement js/document "canvas") "2d")]   ; width of one character
      (set! (.-font ctx) (str font-size "px Menlo,Consolas,monospace"))
      (reset! cw (.-width (.measureText ctx "0000000000")))
      (swap! cw / 10))
    (.addEventListener ta "input" (fn [_] (render! ed) (sync-scroll! ed) (update-ac! ed) ((:on-change ed))))
    (.addEventListener ta "scroll" (fn [_] (sync-scroll! ed) (close-ac! ed)))
    (.addEventListener ta "blur" (fn [_] (js/setTimeout #(close-ac! ed) 150)))
    (.addEventListener ta "click" (fn [_] (close-ac! ed)))
    (.addEventListener ac-el "mousedown"
                       (fn [^js e]
                         (.preventDefault e)
                         (when-let [i (some-> (.. e -target (closest "div[data-i]")) (.getAttribute "data-i"))]
                           (swap! (:ac ed) assoc :sel (js/parseInt i))
                           (accept-ac! ed))))
    (.addEventListener gwrap "click"
                       (fn [^js e]
                         (when-let [n (some-> (.. e -target (closest "div[data-line]")) (.getAttribute "data-line"))]
                           (when on-gutter-click (on-gutter-click (js/parseInt n))))))
    (.addEventListener ta "keydown"
                       (fn [^js e]
                         (let [k (.-key e) acv @(:ac ed)]
                           (cond
                             (and acv (#{"ArrowDown" "ArrowUp"} k))
                             (do (.preventDefault e)
                                 (swap! (:ac ed) update :sel #(mod ((if (= k "ArrowDown") inc dec) %) (count (:items acv))))
                                 (show-ac! ed))
                             (and acv (#{"Enter" "Tab"} k) (not (.-ctrlKey e)) (not (.-metaKey e)))
                             (do (.preventDefault e) (accept-ac! ed))
                             (and acv (= k "Escape"))
                             (do (.preventDefault e) (close-ac! ed))
                             (and on-key (on-key e)) nil
                             (= k "Tab")                          ; tab inserts two spaces
                             (do (.preventDefault e)
                                 (.setRangeText ta "  " (.-selectionStart ta) (.-selectionEnd ta) "end")
                                 (render! ed) ((:on-change ed)))
                             (= k "Enter")                        ; keep the indentation
                             (let [[line] (caret-line-col ta)
                                   ind (re-find #"^ *" (nth (str/split (.-value ta) #"\n" -1) line ""))
                                   ind (if (re-find #":\s*$" (subs (.-value ta) 0 (.-selectionStart ta)))
                                         (str ind "  ") ind)]
                               (.preventDefault e)
                               (.setRangeText ta (str "\n" ind) (.-selectionStart ta) (.-selectionEnd ta) "end")
                               (render! ed) (sync-scroll! ed) ((:on-change ed)))))))
    (render! ed)
    ed))
