(ns clanim.script
  "clanim script: a plain-text language for animations, for people who don't
  write Clojure. One action per line; actions run one after another.

    title \"Area under a curve\"
    axes x from 0 to 5, y from 0 to 6
    plot f(x) = x^2/4 + 1
    label f
    area under f from 1 to 4
    say \"The shaded part is the area under f.\"

  `compile` turns the text into a scene; `run` returns {:scene s} or
  {:error message :line n}. The language is described in docs/script.md."
  (:refer-clojure :exclude [compile])
  (:require [clojure.string :as str]
            [clanim.geom :as g]
            [clanim.color :as color]
            [clanim.shapes :as s]
            [clanim.anim :as a]
            [clanim.tex :as tex]
            [clanim.annotate :as ann]
            [clanim.layout :as lay]
            [clanim.fx :as fx]
            [clanim.rate :as rate]
            [clanim.brand :as brand]
            [clanim.charts :as charts]
            [clanim.voice :as voice]))

(defn fail [msg] (throw (ex-info msg {:script true})))

;; =============================================================================
;; Math formulas: "x^2/2 + 3sin(x)" -> a function of x, and LaTeX for labels
;; =============================================================================
(def ^:private math-fns
  {"sin" js/Math.sin "cos" js/Math.cos "tan" js/Math.tan
   "asin" js/Math.asin "acos" js/Math.acos "atan" js/Math.atan
   "sqrt" js/Math.sqrt "abs" js/Math.abs "exp" js/Math.exp
   "ln" js/Math.log "log" js/Math.log10 "floor" js/Math.floor "ceil" js/Math.ceil})

(def ^:private math-tex
  {"sin" "\\sin" "cos" "\\cos" "tan" "\\tan" "asin" "\\arcsin" "acos" "\\arccos"
   "atan" "\\arctan" "ln" "\\ln" "log" "\\log"})

(def ^:private consts {"pi" js/Math.PI "e" js/Math.E "tau" (* 2 js/Math.PI)})

(defn- formula-tokens [s]
  (loop [s (str/trim s) out []]
    (if (str/blank? s)
      out
      (let [[m num id op] (re-find #"^\s*(?:(\d+\.?\d*|\.\d+)|([A-Za-z\u03c0]+)|(\*\*|[-+*/^()|\u00b7\u00d7]))" s)]
        (when-not m (fail (str "I can't read '" (first (str/trim s)) "' in the formula")))
        (recur (str/trim (subs s (count m)))
               (conj out (cond num {:num (js/parseFloat num)}
                               id  {:id (if (= id "\u03c0") "pi" id)}
                               :else {:op (case op ("**") "^" ("\u00b7" "\u00d7") "*" op)})))))))

(defn- op? [t o] (= o (:op t)))
(declare parse-sum parse-unary)

(defn- parse-atom [ts i]
  (let [t (get ts i)]
    (cond
      (nil? t) (fail "the formula ends too early")
      (:num t) [[:num (:num t)] (inc i)]
      (:id t)
      (let [id (:id t)]
        (cond
          (and (math-fns id) (op? (get ts (inc i)) "("))
          (let [[arg j] (parse-sum ts (+ i 2))]
            (when-not (op? (get ts j) ")") (fail (str "missing ) after " id "(")))
            [[:call id arg] (inc j)])
          (math-fns id) (fail (str id " needs brackets, like " id "(x)"))
          (consts id)   [[:const id] (inc i)]
          (= id "x")    [[:var] (inc i)]
          :else (fail (str "unknown name '" id "' in the formula (use x, pi, e, sin, cos, sqrt, ...)"))))
      (op? t "(") (let [[e j] (parse-sum ts (inc i))]
                    (when-not (op? (get ts j) ")") (fail "a bracket ( is not closed"))
                    [[:paren e] (inc j)])
      (op? t "|") (let [[e j] (parse-sum ts (inc i))]
                    (when-not (op? (get ts j) "|") (fail "missing the closing |"))
                    [[:call "abs" e] (inc j)])
      :else (fail (str "unexpected '" (:op t) "' in the formula")))))

(defn- parse-power [ts i]
  (let [[b j] (parse-atom ts i)]
    (if (op? (get ts j) "^")
      (let [[e k] (parse-unary ts (inc j))] [[:pow b e] k])
      [b j])))

(defn- parse-unary [ts i]
  (cond
    (op? (get ts i) "-") (let [[e j] (parse-unary ts (inc i))] [[:neg e] j])
    (op? (get ts i) "+") (parse-unary ts (inc i))
    :else (parse-power ts i)))

(defn- parse-product [ts i]
  (loop [[l j] (parse-unary ts i)]
    (let [t (get ts j)]
      (cond
        (or (op? t "*") (op? t "/"))
        (let [[r k] (parse-unary ts (inc j))] (recur [[(if (op? t "*") :mul :div) l r] k]))
        (or (:num t) (:id t) (op? t "("))                  ; 2x, 3sin(x), x(x+1)
        (let [[r k] (parse-power ts j)] (recur [[:imul l r] k]))
        :else [l j]))))

(defn- parse-sum [ts i]
  (loop [[l j] (parse-product ts i)]
    (let [t (get ts j)]
      (if (or (op? t "+") (op? t "-"))
        (let [[r k] (parse-product ts (inc j))] (recur [[(if (op? t "+") :add :sub) l r] k]))
        [l j]))))

(defn parse-formula
  "\"x^2 + 1\" -> a syntax tree. Throws with a readable message."
  [s]
  (let [ts (formula-tokens s)]
    (when (empty? ts) (fail "the formula is empty"))
    (let [[e j] (parse-sum ts 0)]
      (when (< j (count ts))
        (let [t (get ts j)] (fail (str "unexpected '" (or (:op t) (:id t) (:num t)) "' in the formula"))))
      e)))

(defn formula-fn
  "Syntax tree -> (fn [x] number)."
  [[k a b :as e]]
  (case k
    :num   (fn [_] a)
    :const (let [v (consts a)] (fn [_] v))
    :var   identity
    :paren (formula-fn a)
    :neg   (let [f (formula-fn a)] (fn [x] (- (f x))))
    :call  (let [h (math-fns a) f (formula-fn b)] (fn [x] (h (f x))))
    (let [f (formula-fn a) h (formula-fn b)]
      (case k
        :add (fn [x] (+ (f x) (h x)))
        :sub (fn [x] (- (f x) (h x)))
        (:mul :imul) (fn [x] (* (f x) (h x)))
        :div (fn [x] (/ (f x) (h x)))
        :pow (fn [x] (js/Math.pow (f x) (h x)))
        (fail (str "bad formula " (pr-str e)))))))

(defn- prec [[k]] (case k (:add :sub) 1 (:mul :imul :div :neg) 2 :pow 3 4))
(defn- unparen [[k a :as e]] (if (= k :paren) (unparen a) e))
(declare formula-tex)
(defn- wrap [e p] (if (< (prec e) p) (str "\\left(" (formula-tex e) "\\right)") (formula-tex e)))
(defn- num-tex [n] (str n))

(defn formula-tex
  "Syntax tree -> LaTeX, e.g. \"\\frac{x^{2}}{2} + 1\"."
  [[k a b :as e]]
  (case k
    :num   (num-tex a)
    :const ({"pi" "\\pi" "e" "e" "tau" "\\tau"} a)
    :var   "x"
    :paren (str "\\left(" (formula-tex a) "\\right)")
    :neg   (str "-" (wrap a 2))
    :call  (case a
             "sqrt"  (str "\\sqrt{" (formula-tex (unparen b)) "}")
             "abs"   (str "\\left|" (formula-tex (unparen b)) "\\right|")
             "exp"   (str "e^{" (formula-tex (unparen b)) "}")
             "floor" (str "\\lfloor " (formula-tex (unparen b)) " \\rfloor")
             "ceil"  (str "\\lceil " (formula-tex (unparen b)) " \\rceil")
             (str (math-tex a) "\\left(" (formula-tex (unparen b)) "\\right)"))
    :add   (str (formula-tex a) " + " (wrap b 1))
    :sub   (str (formula-tex a) " - " (wrap b 2))
    :mul   (str (wrap a 2) " \\cdot " (wrap b 2))
    :imul  (str (wrap a 2) " " (wrap b 3))
    :div   (str "\\frac{" (formula-tex (unparen a)) "}{" (formula-tex (unparen b)) "}")
    :pow   (str (wrap a 4) "^{" (formula-tex (unparen b)) "}")))

(defn- number-of
  "A number written as a formula without x: 2, -1.5, pi/2, 2*pi, sqrt(2)."
  [s]
  (let [v ((formula-fn (parse-formula s)) js/NaN)]
    (when-not (js/isFinite v) (fail (str "'" s "' is not a number")))
    v))

;; =============================================================================
;; Lines: comments, indentation, tokens
;; =============================================================================
(def ^:private quote-chars #{"\"" "\u201c" "\u201d"})

(defn- strip-comment
  "Cut a # comment (outside quotes); #RRGGBB colours stay."
  [s]
  (loop [i 0 in-q false]
    (if (>= i (count s))
      s
      (let [c (.charAt s i)]
        (cond
          (quote-chars c) (recur (inc i) (not in-q))
          (and (= c "#") (not in-q) (not (re-find #"^#[0-9A-Fa-f]{6}\b" (subs s i)))) (subs s 0 i)
          :else (recur (inc i) in-q))))))

(defn tokenize
  "Words, \"quoted text\", and the separators , and =. A bracket at the start of
  a word is dropped, so (2, 3) reads like 2, 3; sqrt(2) stays one word."
  [s]
  (loop [i 0 out [] cur nil depth 0]
    (let [flush (fn [out] (if cur (conj out {:w cur}) out))]
      (if (>= i (count s))
        (flush out)
        (let [c (.charAt s i)]
          (cond
            (and (nil? cur) (quote-chars c))
            (let [end (loop [j (inc i)]
                        (cond (>= j (count s)) (fail "a text in quotes \" is not closed")
                              (quote-chars (.charAt s j)) j
                              :else (recur (inc j))))]
              (recur (inc end) (conj out {:str (subs s (inc i) end)}) nil 0))
            (and (zero? depth) (re-matches #"\s" c)) (recur (inc i) (flush out) nil 0)
            (and (zero? depth) (#{"," "="} c))       (recur (inc i) (conj (flush out) {:p c}) nil 0)
            (= c "(") (if (nil? cur)
                        (recur (inc i) out nil 0)
                        (recur (inc i) out (str cur c) (inc depth)))
            (= c ")") (if (pos? depth)
                        (recur (inc i) out (str cur c) (dec depth))
                        (recur (inc i) (flush out) nil 0))
            :else (recur (inc i) out (str cur c) depth)))))))

(defn- header-split
  "\"at 8s: hide everything\" -> [\"at 8s\" \"hide everything\"]; nil if the
  line is not a block header (together / at / say \"...\":)."
  [text]
  (let [i (loop [i 0 in-q false]
            (when (< i (count text))
              (let [c (.charAt text i)]
                (cond (quote-chars c) (recur (inc i) (not in-q))
                      (and (= c ":") (not in-q)) i
                      :else (recur (inc i) in-q)))))]
    (cond
      (and i (re-find #"(?i)^(together|at\s)" text)) [(str/trim (subs text 0 i)) (str/trim (subs text (inc i)))]
      (and i (re-find #"(?i)^say\s" text) (= i (dec (count text)))) [(str/trim (subs text 0 i)) ""])))

(defonce ^{:doc "verb -> (fn [env tokens raw] [env unit]): commands added by plugins."} commands (atom {}))
(defonce ^{:doc "noun -> (fn [env tokens] [opts mob extra]): things that can be made or changed into."} nouns (atom {}))
(defonce ^:private raw-verbs (atom #{"code"}))   ; `verb ...:` takes the indented lines as they are

(defn register-command!
  "Add a script command (for plugins). f gets env, the tokens after the verb,
  and for {:raw true} commands the indented text under `verb ...:`; it returns
  [env unit]. See clanim.plugin.ds for examples."
  ([verb f] (register-command! verb f {}))
  ([verb f {:keys [raw]}]
   (when raw (swap! raw-verbs conj verb))
   (swap! commands assoc verb f)))

(defn register-noun!
  "Add a thing scripts can make (`noun ... as x`) and change into
  (`change x to noun ...`). f gets env and tokens and returns [opts mob] or
  [opts mob extra-object-fields]; the mob is placed by clanim."
  [noun f]
  (swap! nouns assoc noun f))

(defonce ^{:doc "Set by clanim.core: (fn [name]) -> a registered scene, for `intro` and `outro`."}
  find-scene (atom (constantly nil)))

(defonce ^{:doc "Set by clanim.sandbox: (fn []) -> (fn [src obj-fn] value), evaluates Clojure blocks."}
  clojure-session (atom nil))

(defn- indent-of [s] (count (re-find #"^ *" s)))

(defn- dedent [ls]
  (let [k (apply min 1000 (map indent-of (remove str/blank? ls)))]
    (str/join "\n" (map #(if (str/blank? %) "" (subs % (min k (count %)))) ls))))

(defn- source-lines
  "Lines -> [{:n :indent :text}]; ```clojure blocks and `code ...:` blocks keep
  their lines as :raw text."
  [src]
  (loop [ls (map-indexed (fn [i x] [(inc i) (str/replace x "\t" "  ")]) (str/split-lines src)) out []]
    (if-let [[n raw] (first ls)]
      (let [t (str/trim raw) ind (indent-of raw)]
        (if (re-matches #"```\s*(clojure|clj)?\s*" t)
          (let [[body more] (split-with (fn [[_ x]] (not= "```" (str/trim x))) (rest ls))]
            (when (empty? more) (throw (ex-info "a ```clojure block is not closed with ```" {:line n})))
            (recur (rest more) (conj out {:n n :indent ind :text "clojure" :raw (dedent (map second body)) :clojure true})))
          (let [line (str/trimr (strip-comment raw))
                tt   (str/trim line)
                v    (str/lower-case (or (re-find #"^\S+" tt) ""))]
            (cond
              (str/blank? line) (recur (rest ls) out)
              (and (@raw-verbs v) (str/ends-with? tt ":"))
              (let [body (take-while (fn [[_ x]] (or (str/blank? x) (> (indent-of x) ind))) (rest ls))
                    body (reverse (drop-while (comp str/blank? second) (reverse body)))]
                (recur (drop (inc (count body)) ls)
                       (conj out {:n n :indent ind :text (subs tt 0 (dec (count tt))) :raw (dedent (map second body))})))
              :else (recur (rest ls) (conj out {:n n :indent ind :text tt}))))))
      out)))

(defn- blocks [lines]
  (loop [ls lines out []]
    (if-let [{:keys [indent] :as l} (first ls)]
      (let [[kids more] (split-with #(> (:indent %) indent) (rest ls))]
        (recur more (conj out (assoc l :children (blocks kids)))))
      out)))

;; =============================================================================
;; Reading words
;; =============================================================================
(defn word [t] (some-> (:w t) str/lower-case))
(defn tok-str [t] (or (:w t) (some->> (:str t) (str "\"") (#(str % "\""))) (:p t)))

(defn number! [ts what]
  (let [t (first ts)]
    (when-not (:w t) (fail (str "expected a number for " what)))
    [(number-of (:w t)) (rest ts)]))

(defn point! [ts what]
  (let [[x ts] (number! ts what)]
    (when-not (= "," (:p (first ts))) (fail (str "expected a point like 2, 3 for " what)))
    (let [[y ts] (number! (rest ts) what)] [[x y] ts])))

(defn duration! [ts]
  (let [w (word (first ts))
        [_ n unit] (when w (re-matches #"(-?[\d.]+)\s*(s|sec|secs|second|seconds)?" w))]
    (when-not n (fail "expected a time, like 2s"))
    (let [ts (rest ts)]
      [(js/parseFloat n)
       (if (and (nil? unit) (#{"s" "sec" "secs" "second" "seconds"} (word (first ts)))) (rest ts) ts)])))

(defn- range! [ts what]
  ;; 0..5 | from 0 to 5 | 0 to 5
  (let [ts (if (= "from" (word (first ts))) (rest ts) ts)
        w  (:w (first ts))]
    (if-let [[_ lo hi] (and w (re-matches #"(.+?)\.\.(.+)" w))]
      [[(number-of lo) (number-of hi)] (rest ts)]
      (let [[lo ts] (number! ts what)]
        (when-not (= "to" (word (first ts))) (fail (str "expected a range like 0 to 5 for " what)))
        (let [[hi ts] (number! (rest ts) what)]
          (when-not (< lo hi) (fail (str "the range " lo " to " hi " goes backwards")))
          [[lo hi] ts])))))

(def ^:private places
  {"top" :up "bottom" :down "left" :left "right" :right "center" :center "centre" :center
   "middle" :center "top-left" :ul "top-right" :ur "bottom-left" :dl "bottom-right" :dr})

(def ^:private side-words {"above" :up "below" :down "under" :down "over" :up})

(def ^:private color-words
  (into (set (map name (keys color/palette))) ["gray"]))

(defn color-words* "Is w a colour name?" [w] (boolean (color-words w)))

(defn color-of [w]
  (cond (= w "gray") :grey
        (color-words w) (keyword w)
        (re-matches #"#[0-9a-fA-F]{6}" (or w "")) w
        :else (fail (str "'" w "' is not a colour (try " (str/join ", " (sort color-words)) ", or #FF8800)"))))

(defn name! [ts]
  (let [w (:w (first ts))]
    (when-not (and w (re-matches #"[A-Za-z_][\w\-]*" w)) (fail "expected a name"))
    [w (rest ts)]))

(defn- x-value!
  "x = 2 (or just 2)."
  [ts]
  (let [ts (if (and (= "x" (word (first ts))) (= "=" (:p (second ts)))) (drop 2 ts) ts)]
    (number! ts "x")))

(defonce ^:private last-ease (atom nil))   ; `ease ...` on the line being compiled

(defn opts!
  "Read the options after an action. `allowed` is a set of option keys."
  [ts allowed verb]
  (let [o (loop [ts ts o {}]
            (if-let [t (first ts)]
              (let [w (word t) nxt (rest ts)]
                (cond
                  (= "," (:p t)) (recur nxt o)
                  (= w "as") (let [[n r] (name! nxt)] (recur r (assoc o :as n)))
                  (= w "at")
                  (let [w2 (word (first nxt))
                        two (str w2 "-" (word (second nxt)))]
                    (cond
                      (places two) (recur (drop 2 nxt) (assoc o :at (places two)))
                      (places w2)  (recur (rest nxt) (assoc o :at (places w2)))
                      (and (= "x" w2) (= "=" (:p (second nxt))))
                      (let [[v r] (x-value! nxt)] (recur r (assoc o :x v)))
                      :else (let [[p r] (point! nxt "at")] (recur r (assoc o :at p)))))
                  (#{"color" "colour" "in"} w) (recur (rest nxt) (assoc o :color (color-of (word (first nxt)))))
                  (or (color-words w) (re-matches #"#[0-9a-fA-F]{6}" (or w ""))) (recur nxt (assoc o :color (color-of w)))
                  (= w "filled") (recur nxt (assoc o :filled true))
                  (= w "fill") (recur (rest nxt) (assoc o :fill (color-of (word (first nxt)))))
                  (#{"radius" "size" "width" "height" "length"} w)
                  (let [[v r] (number! nxt w)] (recur r (assoc o (keyword w) v)))
                  (= w "over") (let [[d r] (duration! nxt)] (recur r (assoc o :over d)))
                  (= w "slowly") (recur nxt (assoc o :over 2))
                  (= w "quickly") (recur nxt (assoc o :over 0.4))
                  (= w "from") (let [[rg r] (range! ts "from")] (recur r (assoc o :range rg)))
                  (side-words w) (let [[n r] (name! nxt)] (recur r (assoc o :rel [(side-words w) n])))
                  (and (#{"left" "right"} w) (= "of" (word (first nxt))))
                  (let [[n r] (name! (rest nxt))] (recur r (assoc o :rel [(keyword w) n])))
                  (and (= w "next") (= "to" (word (first nxt))))
                  (let [[n r] (name! (rest nxt))] (recur r (assoc o :rel [:right n])))
                  (= w "dashed") (recur nxt (assoc o :dashed true))
                  (= w "solid") (recur nxt (assoc o :solid true))
                  (#{"fading" "growing" "spinning" "drawing"} w) (recur nxt (assoc o :enter w))
                  (= w "ease") (let [r (keyword (word (first nxt)))]
                                 (when-not (rate/by-name r)
                                   (fail (str "'" (word (first nxt)) "' is not an easing; try " (str/join ", " (map name (keys rate/by-name))))))
                                 (reset! last-ease r)
                                 (recur (rest nxt) o))
                  (#{"linear" "steadily"} w) (do (reset! last-ease :linear) (recur nxt o))
                  (= w "gap") (let [[v r] (number! nxt w)] (recur r (assoc o :gap v)))
                  (= w "stroke") (let [[v r] (number! nxt w)] (recur r (assoc o :stroke-width v)))
                  (= w "z") (let [[v r] (number! nxt w)] (recur r (assoc o :z v)))
                  (= w "instantly") (recur nxt (assoc o :enter "instantly" :over 0))
                  (= w "opaque") (recur nxt (assoc o :opaque true))
                  (= w "plain") (recur nxt (assoc o :plain true))
                  :else (fail (str "I don't understand '" (tok-str t) "' here"))))
              o))]
    (let [o (cond-> o (and (= "instantly" (:enter o)) (not (allowed :enter))) (dissoc :enter))]   ; on an action: no time
    (doseq [k (keys o) :when (not (allowed k))]
      (fail (str "'" ({:as "as" :at "at" :x "at x =" :filled "filled" :rel "above/below/next to" :range "from ... to"
                      :enter "fading/growing/spinning/instantly" :stroke-width "stroke"} k (name k))
                 "' can't be used with " verb)))
    o)))

;; =============================================================================
;; Compiling: env holds the objects made so far
;; =============================================================================
(def ^:private empty-env {:axes nil :objs {} :last nil :shown [] :n {} :t 0})

(defn mob-id "The scene id of script object n: \"c\" -> :c." [n] (keyword n))

(defn obj! [env n]
  (let [n (if (= n "it") (or (:last env) (fail "'it' means the last thing made, but nothing is made yet")) n)]
    (or (get-in env [:objs n])
        (fail (str "there is nothing called '" n "'"
                   (when-let [ns (seq (keys (:objs env)))] (str " (made so far: " (str/join ", " (sort ns)) ")")))))))

(defn- fresh-name [env base] (str base (inc (get-in env [:n base] 0))))

(defn pt
  "A point in the script's coordinates: the axes' if there are axes, else the screen's."
  [env [x y]]
  (if-let [ax (:axes env)] (s/c2p ax [x y]) [x y 0]))

(defn- on-screen [m]
  (let [[fw fh] (lay/frame-size)
        half-w (- (/ fw 2) 0.2) half-h (- (/ fh 2) 0.2)
        [[x0 y0] [x1 y1]] (lay/bbox m)
        dx (cond (< x0 (- half-w)) (- (- half-w) x0) (> x1 half-w) (- half-w x1) :else 0)
        dy (cond (< y0 (- half-h)) (- (- half-h) y0) (> y1 half-h) (- half-h y1) :else 0)]
    (lay/shifted m [dx dy])))

(defn recenter
  "Move a shape's centre into :pos, so it scales and turns about its middle."
  [m]
  (let [c (g/v3 (lay/center m)) d (mapv - c (:pos m))]
    (case (:kind m)
      :curve (-> m (update :points (fn [ps] (mapv #(mapv - % d) ps)))
                 (update :holes (fn [hs] (when hs (mapv (fn [h] (mapv #(mapv - % d) h)) hs))))
                 (assoc :pos c))
      :group (-> m (update :children (fn [cs] (mapv (fn [ch] (update ch :pos #(mapv - % d))) cs)))
                 (assoc :pos c))
      m)))

(defn place
  "Apply :at / :rel options to a new mobject."
  [env m {:keys [at rel] :as opts}]
  (cond
    (keyword? at) (if (= at :center) (lay/centered-at m [0 0]) (lay/to-edge m at))
    at            (lay/centered-at m (pt env at))
    rel           (let [[d n] rel] (on-screen (lay/next-to m (:mob (obj! env n)) d (if-let [g (:gap opts)] {:buff g} {}))))
    :else         m))

(defn- math-like? [s] (or (<= (count s) 2) (re-find #"[\\^_=+\-*/<>()0-9]" s)))

(defn label-mob [s {:keys [color size]}]
  (if (math-like? s)
    (tex/tex s {:font-size (or size 40) :color (or color :white)})
    (s/text s {:font-size (or size 32) :color (or color :white)})))

(def ^:private plot-colors [:blue :yellow :green :red :purple :orange :teal :pink])

(defn unit
  "What one action compiles to: instant steps before, animations, steps after."
  [anims dur & {:keys [pre post]}]
  {:anims (vec anims) :dur dur :pre (vec pre) :post (vec post)})

(defn- unit-steps [{:keys [anims dur pre post steps]}]
  (or steps (concat pre (when (seq anims) [(apply a/play {:run-time dur} anims)]) post)))

(def ^:dynamic *line* "The script line being compiled (objects remember where they were made)." nil)

(defn define
  "Record object `n` and show it."
  [env n o]
  (-> env
      (assoc-in [:objs n] (assoc o :name n :id (mob-id n) :line (or *line* (get-in env [:objs n :line]))))
      (assoc :last n)
      (update :shown #(conj (vec (remove #{n} %)) n))))

(defn- bump [env base] (update-in env [:n base] (fnil inc 0)))

(defn new-name [env o base]
  (if-let [n (:as o)]
    (do (when (#{"it" "everything" "all"} n) (fail (str "'" n "' can't be used as a name")))
        [n env])
    [(fresh-name env base) (bump env base)]))

;; --- followers: things that sit on a graph and move with a value x -----------
(def ^:private kept-keys [:opacity :draw :scale :stroke-color :fill-color :fill-opacity :z])

(defn- follower
  "Recompute mobject `id` from tracker `tid` each frame, keeping what animations
  did to it (fades, colour, highlight). Gone if it was hidden."
  [id tid at-x]
  (a/always id (fn [st _]
                 (when-let [m (get-in st [:mobs id])]
                   (merge (at-x (a/value st tid)) (select-keys m kept-keys))))))

(defn- tracker-id [n] (keyword (str n ".x")))

;; =============================================================================
;; Actions
;; =============================================================================
(declare compile-line)

(defn- make-axes [env ts]
  (let [[xr yr ts] (loop [ts ts xr nil yr nil]
                     (let [w (word (first ts))]
                       (cond
                         (= "," (:p (first ts))) (recur (rest ts) xr yr)
                         (= w "x") (let [[r more] (range! (rest ts) "x")] (recur more r yr))
                         (= w "y") (let [[r more] (range! (rest ts) "y")] (recur more xr r))
                         :else [xr yr ts])))
        o (opts! ts #{:over :plain :width :height :color} "axes")
        [x0 x1 :as xr] (or xr [-5 5])
        [y0 y1 :as yr] (or yr [-3 3])
        step (fn [lo hi] (let [r (/ (- hi lo) 8)
                               p (js/Math.pow 10 (js/Math.floor (js/Math.log10 r)))
                               k (/ r p)]
                           (* p (cond (< k 1.5) 1 (< k 3.5) 2 (< k 7.5) 5 :else 10))))
        [fw fh] (lay/frame-size)                       ; landscape: 11 x 6
        ax (s/axes {:x xr :y yr :x-length (:width o (min 11 (- fw 3.2))) :y-length (:height o (if (> fh fw) (* 0.45 fh) (min 6 (- fh 2))))
                    :step [(step x0 x1) (step y0 y1)] :numbers (not (:plain o))
                    :color (:color o :grey) :at [0 -0.4]})
        labels (ann/axis-labels ax "x" "y")
        env (-> env (assoc :axes ax)
                (define "axes" {:kind :axes :mob ax :extra [[(keyword "axes.labels") labels]]}))]
    [env (unit [(a/create (mob-id "axes") ax) (a/fade-in (mob-id "axes.labels") labels)] (:over o 1.5))]))

(defn- ensure-axes
  "Plots need axes; make default ones if there are none yet."
  [env]
  (if (:axes env) [env nil] (make-axes env [])))

(def ^:private formula-stop
  #"(?i)\s+(?=(?:from|as|color|colour|in|over|slowly|quickly|dashed|thick|white|black|grey|gray|blue|teal|green|yellow|gold|orange|red|maroon|pink|purple|#[0-9a-f]{6})\b)")

(defn- split-formula
  "\"x^2 + 1 from 0 to 3 as g\" -> [\"x^2 + 1\" \"from 0 to 3 as g\"]."
  [s]
  (if-let [m (.exec formula-stop s)]
    [(str/trim (subs s 0 (.-index m))) (subs s (+ (.-index m) (count (aget m 0))))]
    [(str/trim s) ""]))

(defn- read-plot-head
  "\"f(x) = x^2\" | \"y = x^2\" | \"x^2\" -> [name-or-nil formula-text rest-text]."
  [text]
  (let [[_ fname body] (or (re-matches #"(?s)\s*([A-Za-z]\w*)\s*\(\s*x\s*\)\s*=(.*)" text)
                           (when-let [[_ b] (re-matches #"(?s)\s*y\s*=(.*)" text)] [nil nil b])
                           [nil nil text])
        [f more] (split-formula body)]
    [fname f more]))

(defn- plot-mob
  "The graph of f inside the axes: the longest stretch that stays within the
  y range (a path has no gaps, so 1/x shows one branch)."
  [ax f [x0 x1] color]
  (let [[y0 y1] (:y (:axes ax)) m (* 0.02 (- y1 y0))
        inside? (fn [[_ y]] (and (js/isFinite y) (<= (- y0 m) y (+ y1 m))))
        pts  (for [i (range 600) :let [x (g/lerp x0 x1 (/ i 599))]] [x (f x)])
        runs (filter #(inside? (first %)) (partition-by inside? pts))
        best (if (seq runs) (apply max-key count runs) [[x0 0] [x1 0]])]
    (when (empty? runs) (fail "the graph is outside the axes; make the y range bigger"))
    (recenter (s/path (map #(s/c2p ax %) best) {:color color}))))

(defn- build-plot [env fname ftext range color]
  (let [ast (parse-formula ftext)
        f   (formula-fn ast)
        ax  (:axes env)
        r   (or range (:x (:axes ax)))]
    {:kind :plot :f f :range r :color color
     :tex (str (if fname (str fname "(x)") "y") " = " (formula-tex ast))
     :fname fname
     :mob (plot-mob ax f r color)}))

(defn- make-plot [env rest-text]
  (let [[env pre] (ensure-axes env)
        [fname ftext more] (read-plot-head rest-text)
        o (opts! (tokenize more) #{:range :color :as :over} "plot")
        n-plots (count (filter #(= :plot (:kind %)) (vals (:objs env))))
        color (or (:color o) (plot-colors (mod n-plots (count plot-colors))))
        auto  (some #(when-not (get-in env [:objs %]) %) ["f" "g" "h"])
        [n env] (cond (:as o) [(:as o) env]
                      fname   [fname env]
                      auto    [auto env]
                      :else   (new-name env {} "plot"))
        p (build-plot env fname ftext (:range o) color)
        env (define env n p)
        u (unit [(a/create (mob-id n) (:mob p))] (:over o 2))]
    [env (if pre (assoc u :pre (concat (unit-steps pre) (:pre u))) u)]))

(defn- plot! [env n]
  (let [o (obj! env n)] (when-not (= :plot (:kind o)) (fail (str "'" n "' is not a plot"))) o))

(declare from-to!)
(defn- shape-mob [env verb ts]
  (let [base #{:as :at :rel :color :filled :fill :over :enter :stroke-width :z :gap :opaque}
        style (fn [o default]
                (cond-> {:color (or (:color o) default)}
                  (:stroke-width o) (assoc :stroke-width (:stroke-width o))
                  (:z o) (assoc :z (:z o))
                  (or (:filled o) (:fill o)) (assoc :fill-opacity 0.5)
                  (:opaque o) (assoc :fill-opacity 1)
                  (:fill o) (assoc :fill (:fill o))))]
    (case verb
      "circle"    (let [o (opts! ts (conj base :radius) verb)]
                    [o (s/circle (merge {:radius (:radius o 1)} (style o :red)))])
      "square"    (let [o (opts! ts (conj base :size) verb)]
                    [o (s/square (merge {:side (:size o 2)} (style o :blue)))])
      "rectangle" (let [o (opts! ts (conj base :width :height) verb)]
                    [o (s/rectangle (merge {:width (:width o 4) :height (:height o 2)} (style o :white)))])
      "triangle"  (let [o (opts! ts (conj base :size) verb)]
                    [o (s/triangle (merge {:radius (/ (:size o 2) 2)} (style o :yellow)))])
      "heart"     (let [o (opts! ts (conj base :size) verb)]
                    [o (s/heart (merge {:size (:size o 2)} (style o :red)))])
      "star"      (let [o (opts! ts (conj base :size) verb)]
                    [o (s/star (merge {:outer (/ (:size o 2) 2) :inner (/ (:size o 2) 5)} (style o :gold)))])
      ("dot" "point") (let [o (opts! ts (conj base :radius) verb)]
                        [o (s/dot (merge {:radius (:radius o 0.08)} (style o :white)))])
      "polygon"   (let [[pts ts] (loop [ts ts pts []]
                                   (if (and (:w (first ts)) (= "," (:p (second ts))) (re-find #"^[-\d.(]|^pi" (:w (first ts))))
                                     (let [[p r] (point! ts "polygon")] (recur r (conj pts p)))
                                     [pts ts]))
                        _ (when (< (count pts) 3) (fail "a polygon needs at least 3 corners, like: polygon 0,0 4,0 0,3"))
                        o (opts! ts (disj base :at :rel) verb)]
                    [o (s/polygon (map #(pt env %) pts) (style o :blue))])
      "path"      (let [[pts ts] (loop [ts ts pts []]
                                   (if (and (:w (first ts)) (= "," (:p (second ts))) (re-find #"^[-\d.(]|^pi" (:w (first ts))))
                                     (let [[p r] (point! ts "path")] (recur r (conj pts p)))
                                     [pts ts]))
                        _ (when (< (count pts) 2) (fail "a path needs at least 2 points, like: path 0,0 1,1 2,0"))
                        o (opts! ts (disj base :at :rel :filled :fill) verb)]
                    [o (s/path (map #(pt env %) pts) (style o :white))])
      ("line" "arrow")
      (let [[p q ts] (from-to! ts verb)
            o (opts! ts #{:as :color :dashed :over :enter} verb)
            c {:color (or (:color o) (if (= verb "arrow") :yellow :white))}]
        [o (cond (= verb "arrow") (ann/arrow (pt env p) (pt env q) c)
                 (:dashed o)      (s/dashed-line (pt env p) (pt env q) c)
                 :else            (s/line (pt env p) (pt env q) c))])
      "vector"
      (let [[q ts] (point! ts "vector")
            o (opts! ts #{:as :color :over :enter} verb)]
        [o (ann/arrow (pt env [0 0]) (pt env q) {:color (or (:color o) :yellow)})]))))

(defn appear
  "The animation that brings m in: drawn (default), or as the :enter option says."
  ([id m o] (appear id m o "drawing"))
  ([id m o default]
   (case (or (:enter o) default)
     "fading"   (a/fade-in id m)
     "growing"  (a/grow-from-center id m)
     "spinning" (fx/spin-in id m)
     "instantly" (a/anim (fn [s _] (assoc-in s [:mobs id] m)))
     (a/create id m))))

(defn- from-to! [ts verb]
  (when-not (= "from" (word (first ts))) (fail (str verb " needs: " verb " from 0,0 to 3,2")))
  (let [[p ts] (point! (rest ts) verb)]
    (when-not (= "to" (word (first ts))) (fail (str verb " needs: " verb " from 0,0 to 3,2")))
    (let [[q ts] (point! (rest ts) verb)] [p q ts])))

(def ^:private core-nouns
  ["circle" "square" "rectangle" "triangle" "star" "heart" "dot" "point" "polygon" "path" "line" "arrow" "vector"])

(defn- make-shape [env verb ts]
  (let [[o m extra] ((@nouns verb) env ts)
        m (recenter (place env m o))
        [n env] (new-name env o (if (= verb "point") "dot" verb))
        grow? (#{"dot" "point"} verb)]
    [(define env n (merge {:kind :shape :mob m} extra))
     (unit [(appear (mob-id n) m o (if grow? "growing" "drawing"))] (:over o (if grow? 0.5 1)))]))

(defn- make-dot-on
  "dot on f at x = 1: a dot that slides along f with `move p to x = 3`."
  [env ts]
  (let [[pn ts] (name! ts)
        p  (plot! env pn)
        o  (opts! ts #{:x :as :color :radius :over} "dot on")
        _  (when-not (:x o) (fail "say where on the graph: dot on f at x = 1"))
        ax (:axes env) f (:f p)
        r  (:radius o 0.1) c (or (:color o) :white)
        at-x (fn [x] (s/dot {:at (s/c2p ax [x (f x)]) :radius r :color c :z 5}))
        [n env] (new-name env o "p")
        tid (tracker-id n)]
    [(define env n {:kind :follower :tracker tid :at-x at-x :x (:x o) :mob (at-x (:x o)) :on pn})
     (unit [(a/grow-from-center (mob-id n) (at-x (:x o)))] (:over o 0.5)
           :pre [(a/add tid (a/tracker (:x o)))]
           :post [(follower (mob-id n) tid at-x)])]))

(defn- make-tangent
  "tangent to f at p (follows the dot p) | tangent to f at x = 2."
  [env ts]
  (let [[pn ts] (name! ts)
        p   (plot! env pn)
        [dot-name ts] (if (and (= "at" (word (first ts))) (not= "x" (word (second ts))))
                        (let [[d r] (name! (rest ts))] [d r])
                        [nil ts])
        dot (when dot-name (obj! env dot-name))
        _   (when (and dot (not= :follower (:kind dot))) (fail (str "'" dot-name "' is not a dot on a graph")))
        o   (opts! ts #{:x :as :color :length :over} "tangent")
        _   (when-not (or dot (:x o)) (fail "say where: tangent to f at x = 1, or tangent to f at p"))
        ax  (:axes env) f (:f p) half (/ (:length o 4) 2) c (or (:color o) :yellow) h 1e-4
        at-x (fn [x]
               (let [[px py] (s/c2p ax [x (f x)])
                     [ax0 ay0] (s/c2p ax [(- x h) (f (- x h))])
                     [ax1 ay1] (s/c2p ax [(+ x h) (f (+ x h))])
                     dx (- ax1 ax0) dy (- ay1 ay0) l (js/Math.hypot dx dy)
                     [ux uy] (if (and (js/isFinite l) (pos? l)) [(/ dx l) (/ dy l)] [1 0])]
                 (assoc (s/line [(- (* half ux)) (- (* half uy))] [(* half ux) (* half uy)] {:color c :z 4})
                        :pos [px py 0])))
        [n env] (new-name env o "tangent")
        tid (if dot (:tracker dot) (tracker-id n))
        x0  (if dot (:x dot) (:x o))]
    [(define env n {:kind :follower :tracker tid :at-x at-x :x x0 :mob (at-x x0) :on pn :owns-tracker (not dot)})
     (unit [(a/create (mob-id n) (at-x x0))] (:over o 1)
           :pre (when-not dot [(a/add tid (a/tracker x0))])
           :post [(follower (mob-id n) tid at-x)])]))

(defn- plot-label-at
  "A plot's label, placed beside the end of the drawn curve."
  [m plot dir]
  (on-screen (lay/next-to m (mapv + (:pos plot) (last (:points plot))) (or dir :ur) {:buff 0.2})))

(defn- make-label [env ts0]
  (let [[tn ts] (name! ts0)
        target (obj! env tn)
        [txt ts] (if (:str (first ts)) [(:str (first ts)) (rest ts)] [nil ts])
        dir-w (word (first ts))
        [dir ts] (cond (side-words dir-w) [(side-words dir-w) (rest ts)]
                       (#{"left" "right"} dir-w) [(keyword dir-w) (rest ts)]
                       :else [nil ts])
        o (opts! ts #{:as :color :size :over} "label")
        txt (or txt (:tex target) (fail (str "label " tn " needs a text, like: label " tn " \"A\"")))
        m0 (if (:tex target) (tex/tex txt {:font-size (or (:size o) 36) :color (or (:color o) (:color target))})
               (label-mob txt o))
        base (str (:name target) "-label")
        [n env] (if (or (:as o) (get-in env [:objs base])) (new-name env o base) [base env])]
    (case (:kind target)
      :follower
      (let [d (or dir :ur)
            at-x (fn [x] (on-screen (lay/next-to m0 (lay/center ((:at-x target) x)) d {:buff 0.3})))]
        [(define env n {:kind :follower :tracker (:tracker target) :at-x at-x :x (:x target) :mob (at-x (:x target))})
         (unit [(a/fade-in (mob-id n) (at-x (:x target)))] (:over o 0.7)
               :post [(follower (mob-id n) (:tracker target) at-x)])])
      :plot
      (let [m (plot-label-at m0 (:mob target) dir)
            env (cond-> env (nil? (first (filter :str ts0))) (assoc-in [:objs tn :label] {:name n :dir dir :opts o}))]
        [(define env n {:kind :shape :mob m}) (unit [(a/write (mob-id n) m)] (:over o 1))])
      (let [m (on-screen (lay/next-to m0 (:mob target) (or dir :up) {:buff 0.25}))]
        [(define env n {:kind :shape :mob m}) (unit [(a/write (mob-id n) m)] (:over o 1))]))))

(defn- area-mob [env o {:keys [f]} g]
  (let [[a b] (or (:range o) (fail "say where: area under f from 1 to 3"))]
    (recenter (ann/area (:axes env) f [a b] (cond-> {:color (or (:color o) :blue) :fill-opacity 0.45}
                                                  g (assoc :bounded-by (:f g)))))))

(defn- make-area [env ts]
  (let [kind (word (first ts))
        _ (when-not (#{"under" "between"} kind) (fail "write: area under f from 1 to 3, or area between f and g from 0 to 2"))
        [fname ts] (name! (rest ts))
        f (plot! env fname)
        [g ts] (if (= kind "between")
                 (do (when-not (= "and" (word (first ts))) (fail "write: area between f and g from 0 to 2"))
                     (let [[gn r] (name! (rest ts))] [(plot! env gn) r]))
                 [nil ts])
        o (opts! ts #{:range :color :as :over} "area")
        m (area-mob env o f g)
        [n env] (new-name env o "area")]
    [(define env n {:kind :area :mob m :f f :g g :color (:color o) :range (:range o)})
     (unit [(a/fade-in (mob-id n) m)] (:over o 1))]))

(defn- rects-mob [env o f]
  (let [[a b] (or (:range o) (:x (:axes (:axes env))))
        dx (or (:width o) (/ (- b a) 8))]
    (recenter (ann/riemann-rects (:axes env) (:f f) {:x-range [a b] :dx dx :color (or (:color o) :blue)
                                                    :fill-opacity 0.5}))))

(defn- make-rects [env ts]
  (when-not (= "under" (word (first ts))) (fail "write: rectangles under f from 0 to 4 width 0.5"))
  (let [[fname ts] (name! (rest ts))
        f (plot! env fname)
        o (opts! ts #{:range :width :color :as :over} "rectangles")
        m (rects-mob env o f)
        [n env] (new-name env o "rects")]
    [(define env n {:kind :rects :mob m :f f :opts o})
     (unit [(a/create (mob-id n) m)] (:over o 1.5))]))

;; --- early maths: number lines, fractions, bar charts --------------------------------------
(defn- make-number-line
  "number line from -5 to 5 [step 1] [length 10]: positions are then on the line (dot at 3, 0)."
  [env ts]
  (when-not (= "line" (word (first ts))) (fail "write: number line from -5 to 5"))
  (let [o (opts! (rest ts) #{:range :as :at :length :gap :over :color} "number line")
        nl (charts/number-line (cond-> {:x (or (:range o) [-5 5]) :length (:length o 10) :step (:gap o 1)
                                        :at (if (vector? (:at o)) (:at o) [0 -0.5])}
                                 (:color o) (assoc :color (:color o))))
        [n env] (new-name env o "numberline")]
    [(-> env (assoc :axes nl) (define n {:kind :axes :mob nl}))
     (unit [(appear (mob-id n) nl o)] (:over o 1.5))]))

(defn- fraction-of [w]
  (let [[_ a b] (re-matches #"(\d+)/(\d+)" (or w ""))]
    (when-not a (fail "write a fraction like 3/4"))
    [(js/parseInt a) (js/parseInt b)]))

(defn- fraction-mob [w style o]
  (let [[n d] (fraction-of w)]
    (when-not (and (pos? d) (<= n d)) (fail (str w " is more than a whole; use a fraction like 3/4")))
    (when (> d 24) (fail "use at most 24 parts"))
    (charts/fraction n d (cond-> {:style style}
                           (:color o) (assoc :color (:color o))
                           (:size o) (assoc :radius (/ (:size o) 2) :width (:size o) :height (/ (:size o) 4))))))

(defn- fraction-style [ts]
  (if-let [st ({"pie" :pie "bar" :bar "circle" :pie} (word (first ts)))] [st (rest ts)] [:pie ts]))

(defn- make-fraction
  "fraction 3/4 [pie | bar] [as fr]: 3 of 4 parts filled."
  [env ts]
  (let [w (:w (first ts))
        [style ts] (fraction-style (rest ts))
        o (opts! ts #{:as :at :rel :color :size :over :enter} "fraction")
        m (recenter (place env (fraction-mob w style o) o))
        [n env] (new-name env o "fraction")]
    [(define env n {:kind :fraction :mob m :style style :o o})
     (unit [(appear (mob-id n) m o)] (:over o 1))]))

(defn- chart-items [ts]
  (loop [ts ts out []]
    (let [t (first ts)]
      (cond
        (= "," (:p t)) (recur (rest ts) out)
        (and (or (:w t) (:str t)) (:w (second ts)) (js/isFinite (js/Number (:w (second ts))))
             (not (#{"as" "at" "height" "width" "color" "over"} (word t))))
        (recur (drop 2 ts) (conj out [(or (:str t) (:w t)) (js/Number (:w (second ts)))]))
        :else [out ts]))))

(defn- chart-mob [items o]
  (charts/bar-chart items (cond-> {:height (:height o 4) :width (:width o (max 4 (* 1.6 (count items))))}
                            (:color o) (assoc :color (:color o)))))

(defn- make-bar-chart
  "bar chart A 3, B 5, C 2 [as bc] [height 4]: then change bc to A 4, B 1, C 6."
  [env ts]
  (when-not (= "chart" (word (first ts))) (fail "write: bar chart A 3, B 5, C 2"))
  (let [[items ts] (chart-items (rest ts))
        _ (when (empty? items) (fail "a bar chart needs labels and numbers: bar chart A 3, B 5"))
        o (opts! ts #{:as :at :rel :height :width :color :over :enter} "bar chart")
        m (recenter (place env (chart-mob items o) o))
        [n env] (new-name env o "chart")]
    [(define env n {:kind :chart :mob m :o o :items items})
     (unit [(appear (mob-id n) m o "growing")] (:over o 1.2))]))

(defn- title-y [] (- (/ (second (lay/frame-size)) 2) 0.7))

(defn- make-format
  "format vertical | square | landscape: the shape of the video (put it first)."
  [env ts]
  (let [f (keyword (word (first ts)))]
    (when-not (lay/formats f) (fail "write: format vertical, format square, or format landscape"))
    (when (seq (:objs env)) (fail "put format on the first line, before anything is drawn"))
    (lay/use-format! f)
    [(assoc env :format f) {:steps [(a/set-format f)]}]))

(defn- make-watermark
  "watermark \"Hanzi with Tam\" (or \"logo.png\"): in the corner for the whole video."
  [env ts]
  (let [x (or (:str (first ts)) (fail "write: watermark \"your channel\""))
        o (opts! (rest ts) #{:at :size} "watermark")
        corner (if (keyword? (:at o)) (:at o) :dr)]
    [env {:steps [(a/add brand/watermark-id (brand/watermark-mob x (cond-> {:corner corner} (:size o) (assoc :size (:size o)))))]}]))

(defn- make-bookend
  "intro NAME / outro NAME: a registered scene (e.g. a defscript) before or after this one."
  [env verb ts]
  (let [n (or (:str (first ts)) (:w (first ts)) (fail (str "write: " verb " channel-intro")))
        sc (or (@find-scene n) (fail (str "there is no scene called '" n "' to use as the " verb)))]
    [(assoc env (keyword verb) sc) {:steps []}]))

(defn- make-text [env verb ts]
  (let [s (or (:str (first ts)) (fail (str verb " needs text in quotes: " verb " \"...\"")))
        o (opts! (rest ts) (if (= verb "title") #{:color :size :as :over :enter} #{:color :size :as :at :rel :over :enter}) verb)
        m (case verb
            "title" (s/text s {:font-size (:size o 52) :color (or (:color o) :white) :at [0 (title-y)] :fixed true})
            "text"  (s/text s {:font-size (:size o 40) :color (or (:color o) :white)})
            (tex/tex s {:font-size (:size o 60) :color (or (:color o) :white)}))
        m (if (= verb "title") m (place env m o))
        [n env] (if (and (= verb "title") (not (:as o))) ["title" env] (new-name env o (if (= verb "text") "text" "eq")))]
    [(define env n {:kind (if (= verb "text") :text :formula) :mob m :style o :verb verb})
     (unit [(appear (mob-id n) m o)] (:over o (if (= verb "formula") 1.5 1)))]))

(defn- make-brace [env ts]
  (let [[tn ts] (name! ts)
        target (obj! env tn)
        side (or (side-words (word (first ts))) ({"left" :left "right" :right} (word (first ts))))
        ts (if side (rest ts) ts)
        [txt ts] (if (:str (first ts)) [(:str (first ts)) (rest ts)] [nil ts])
        o (opts! ts #{:as :color :over} "brace")
        b (ann/brace (:mob target) (or side :down) {:color (or (:color o) :white)})
        m (recenter (s/group (cond-> [b] txt (conj (ann/brace-label b (label-mob txt o))))))
        [n env] (new-name env o "brace")]
    [(define env n {:kind :shape :mob m}) (unit [(a/create (mob-id n) m)] (:over o 1))]))

(defn- make-grid [env ts]
  (let [o (opts! ts #{:over :color} "grid")
        m (assoc (ann/number-plane (cond-> {} (:color o) (assoc :color (color/->rgb (:color o))))) :z -1)]
    [(define env "grid" {:kind :grid :mob m}) (unit [(a/create (mob-id "grid") m)] (:over o 1.5))]))

;; --- actions on things that exist ---------------------------------------------
(def ^:private option-words
  #{"over" "slowly" "quickly" "in" "color" "colour" "as" "at" "to" "by" "from" "gap" "linear" "steadily"
    "ease" "fading" "growing" "spinning" "drawing" "stroke" "instantly" "opaque" "whole" "with"})

(defn names!
  "a, b and c -> [[\"a\" \"b\" \"c\"] rest]: names up to the first option word."
  [_env ts]
  (loop [ts ts out []]
    (let [t (first ts) w (word t)]
      (cond
        (or (= "," (:p t)) (= "and" w)) (recur (rest ts) out)
        (and w (re-matches #"[A-Za-z_][\w\-]*" (:w t)) (not (option-words w)) (not (color-words w)))
        (recur (rest ts) (conj out (:w t)))
        :else [out ts]))))

(defn all-ids [o] (concat [(:id o)] (map first (:extra o)) (:extra-ids o)))

(defn- fade-family
  "Fade out and remove mobject `id` and every part named :id/... (plugin
  structures such as arrays and graphs keep their parts that way)."
  [id]
  (let [nm (name id)]
    (a/anim (fn [s al]
              (reduce (fn [s k]
                        (if (or (= k id) (= nm (namespace k)))
                          (if (>= al 1) (update s :mobs dissoc k) (update-in s [:mobs k :opacity] * (- 1 al)))
                          s))
                      s (keys (:mobs s)))))))

(defn- hide [env ts]
  (let [[ns ts] (names! env ts)
        o (opts! ts #{:over} "hide")
        everything? (some #{"everything" "all"} ns)
        ns (if everything? (:shown env) ns)
        _ (when (and (empty? ns) (not everything?)) (fail "hide what? e.g. hide f, or hide everything"))
        objs (map #(obj! env %) ns)
        names (set (map :name objs))]
    [(cond-> (update env :shown #(vec (remove names %)))
       (some #(and (= :axes (:kind %)) (identical? (:mob %) (:axes env))) objs) (dissoc :axes))   ; back to screen positions
     (unit (for [ob objs id (all-ids ob)] (if (:family ob) (fade-family id) (a/fade-out id))) (:over o 0.7)
           :pre (mapcat :before-hide objs)
           :post (for [ob objs :when (= :trace (:kind ob))] (a/untrace (:id ob))))]))

(defn- show [env ts]
  (let [[ns ts] (names! env ts)
        o (opts! ts #{:over} "show")
        _ (when (empty? ns) (fail "show what? e.g. show f"))
        objs (map #(obj! env %) ns)
        _ (doseq [ob objs :when (not (or (:mob ob) (:at-x ob)))]
            (fail (str "'" (:name ob) "' can't be shown again once hidden")))]
    [(update env :shown #(into (vec (remove (set (map :name objs)) %)) (map :name objs)))
     (unit (for [ob objs
                 [id m] (cons [(:id ob) (if (= :follower (:kind ob)) ((:at-x ob) (:x ob)) (:mob ob))] (:extra ob))]
             (a/fade-in id m))
           (:over o 0.7))]))

(defn- attention [env verb ts]
  (let [[ns ts] (names! env ts)
        o (opts! ts #{:over :color} verb)
        _ (when (empty? ns) (fail (str verb " what? e.g. " verb " f")))
        c (or (:color o) :yellow)]
    [env (unit (for [n ns :let [id (:id (obj! env n))]]
                 (case verb
                   "highlight" (a/indicate id {:color c})
                   "box"       (fx/circumscribe id {:color c})
                   "flash"     (fx/flash id {:color c})
                   "wiggle"    (fx/wiggle id)
                   "focus"     (fx/focus-on id)
                   "sweep"     (fx/show-passing-flash id {:color c})
                   "wave"      (fx/apply-wave id)))
               (:over o 1))]))

(defn- update-obj [env n f] (update-in env [:objs n :mob] f))

(defn- move [env ts]
  (let [[n ts] (name! ts)
        ob (obj! env n)
        n (:name ob)
        w (word (first ts))]
    (if (= :follower (:kind ob))
      (let [ts (if (= w "to") (rest ts) ts)
            _ (when-not (and (= "x" (word (first ts))) (= "=" (:p (second ts))))
                (fail (str "'" n "' sits on a graph; move it with: move " n " to x = 3")))
            [x ts] (x-value! ts)
            o (opts! ts #{:over} "move")]
        [(-> env (assoc-in [:objs n :x] x)
             (update :objs (fn [objs] (into {} (for [[k v] objs] [k (if (= (:tracker v) (:tracker ob)) (assoc v :x x) v)])))))
         (unit [(a/set-value (:tracker ob) x)] (:over o 1.5))])
      (if (= w "along")
        (let [[pn ts] (name! (rest ts))
              path (:mob (obj! env pn))
              _ (when-not (= :curve (:kind path)) (fail (str "'" pn "' is not a line or curve to move along")))
              o (opts! ts #{:over} "move")
              end (a/point-at path 1)]
          [(update-obj env n #(assoc % :pos end))
           (unit [(a/move-along-path (:id ob) path)] (:over o 2))])
      (let [m (:mob ob)
            [delta ts] (case w
                         "by" (let [[d r] (point! (rest ts) "move by")]
                                [(mapv - (take 2 (pt env d)) (take 2 (pt env [0 0]))) r])
                         "to" (let [nxt (rest ts) w2 (word (first nxt))
                                    two (str w2 "-" (word (second nxt)))]
                                (cond
                                  (places two) [(mapv - (lay/center (place env m {:at (places two)})) (lay/center m)) (drop 2 nxt)]
                                  (places w2)  [(mapv - (lay/center (place env m {:at (places w2)})) (lay/center m)) (rest nxt)]
                                  :else (let [[p r] (point! nxt "move to")]
                                          [(mapv - (take 2 (pt env p)) (lay/center m)) r])))
                         (let [o (opts! ts #{:rel :over} "move")]
                           (if (:rel o)
                             [(mapv - (lay/center (place env m o)) (lay/center m))
                              (when (:over o) [{:w "over"} {:w (str (:over o) "s")}])]
                             (fail (str "write: move " n " to 2, 1 | move " n " by 1, 0 | move " n " to top | move " n " below b")))))
            o (opts! ts #{:over} "move")
            d (conj (vec (take 2 delta)) 0)]
        [(update-obj env n #(lay/shifted % d))
         (unit (for [id (all-ids ob)] (a/shift id d)) (:over o 1))])))))

(defn- change [env raw]
  (let [[_ n0 after] (or (re-matches #"(?s)\s*(\S+)\s*(?:[Tt][Oo]\b)?(.*)" raw) (fail "change what? e.g. change eq to \"x = 2\""))
        ob (obj! env n0)
        n (:name ob)
        ts (tokenize after)
        swap (fn [env m over] [(assoc-in env [:objs n :mob] m) (unit [(a/transform (:id ob) m)] (or over 1.5))])
        w (word (first ts))
        noun (cond (#{:plot :follower :axes} (:kind ob)) nil
                   (@nouns w) w
                   (and (@nouns "character") (re-matches #"[\u3400-\u9fff]" (or (:w (first ts)) ""))) "character")]
    (if noun
      (let [[o m extra] ((@nouns noun) env (if (= noun w) (rest ts) ts))
            m (recenter (if (or (:at o) (:rel o)) (place env m o) (lay/centered-at m (lay/center (:mob ob)))))
            [env u] (swap env m (:over o))]
        [(update-in env [:objs n] merge {:kind :shape} extra) u])
    (case (:kind ob)
      (:formula :text)
      (let [s (or (:str (first ts)) (fail (str "write: change " n " to \"...\"")))
            o (opts! (rest ts) #{:over :color} "change")
            st (merge (:style ob) (select-keys o [:color]))
            m (if (= :text (:kind ob))
                (s/text s {:font-size (:size st 40) :color (or (:color st) :white)})
                (tex/tex s {:font-size (:size st 60) :color (or (:color st) :white)}))
            m (if (= "title" (:verb ob)) (assoc m :pos [0 (title-y) 0] :fixed true) (lay/centered-at m (lay/center (:mob ob))))]
        (if (= :formula (:kind ob))                          ; matching parts move into place
          [(-> env (assoc-in [:objs n :style] st) (assoc-in [:objs n :mob] m))
           (unit [(a/transform-matching (:id ob) m)] (or (:over o) 1.5))]
          (swap (assoc-in env [:objs n :style] st) m (:over o))))
      :plot
      (let [[fname ftext more] (read-plot-head after)
            o (opts! (tokenize more) #{:range :color :over} "change")
            p (build-plot env (or fname (:fname ob)) ftext (or (:range o) (:range ob)) (or (:color o) (:color ob)))]
        (let [[env u] (swap env (:mob p) (:over o))
              {ln :name :keys [dir] lo :opts} (:label ob)
              lab (when (and ln (some #{ln} (:shown env)))      ; a default label follows the formula
                    (plot-label-at (tex/tex (:tex p) {:font-size (or (:size lo) 36) :color (or (:color lo) (:color p))})
                                   (:mob p) dir))]
          [(cond-> (update-in env [:objs n] merge (dissoc p :mob))
             lab (assoc-in [:objs ln :mob] lab))
           (cond-> u lab (update :anims conj (a/transform (mob-id ln) lab)))]))
      :rects
      (let [o (merge (:opts ob) (opts! ts #{:range :width :color :over} "change"))
            m (rects-mob env o (:f ob))]
        (swap (assoc-in env [:objs n :opts] o) m (:over o)))
      :fraction
      (let [w (:w (first ts))
            [style ts] (fraction-style (rest ts))
            o (merge (:o ob) (opts! ts #{:color :over} "change"))
            m (lay/centered-at (fraction-mob w style o) (lay/center (:mob ob)))]
        (swap (assoc-in env [:objs n :o] o) (recenter m) (:over o)))
      :chart
      (let [[items ts] (chart-items ts)
            _ (when (empty? items) (fail (str "write: change " n " to A 4, B 1")))
            o (merge (:o ob) (opts! ts #{:over :color} "change") {:max nil})
            m (lay/centered-at (chart-mob items o) (lay/center (:mob ob)))]
        (swap (assoc-in env [:objs n :items] items) (recenter m) (:over o)))
      :area
      (let [o (merge (select-keys ob [:range :color]) (opts! ts #{:range :color :over} "change"))]
        (swap env (area-mob env o (:f ob) (:g ob)) (:over o)))
      (fail (str "change works on shapes, formulas, text, plots, areas and rectangles; '" n "' is a " (name (:kind ob))))))))

(defn- recolor
  "color c red (outline and fill) | color c red filled (only the fill, half see-through)."
  [env ts]
  (let [[n ts] (name! ts) ob (obj! env n)
        c (color-of (word (first ts)))
        o (opts! (rest ts) #{:over :filled} "color")]
    (if (:filled o)
      (let [op (let [cur (:fill-opacity (:mob ob) 0)] (if (pos? cur) cur 0.5))]   ; keep a fill's opacity
        [(update-obj env (:name ob) #(assoc % :fill-color (color/->rgb c) :fill-opacity op))
         (unit [(a/set-fill (:id ob) c {:opacity op})] (:over o 1))])
      [(update-obj env (:name ob) #(s/colorize % {:color c}))
       (unit [(a/set-color (:id ob) c)] (:over o 1))])))

(defn- replace-with
  "replace a with square [options] as b: a morphs into the new shape, which is b from then on."
  [env ts]
  (let [[n ts] (name! ts) ob (obj! env n)
        _ (when-not (= "with" (word (first ts))) (fail (str "write: replace " n " with square as b")))
        noun (word (second ts))
        _ (when-not (@nouns noun) (fail (str "'" noun "' is not a shape to replace with")))
        [o m extra] ((@nouns noun) env (drop 2 ts))
        m (recenter (if (or (:at o) (:rel o)) (place env m o) (lay/centered-at m (lay/center (:mob ob)))))
        [nn env] (new-name env o noun)
        env (-> env (update :objs dissoc (:name ob)) (update :shown #(vec (remove #{(:name ob)} %))))]
    [(define env nn (merge {:kind :shape :mob m} extra))
     (unit [(a/replacement-transform (:id ob) (mob-id nn) m)] (:over o 1.5))]))

(defn- align-cmd
  "align t left with c: line t's left edge up with c's (also right, top, bottom)."
  [env ts]
  (let [[n ts] (name! ts) ob (obj! env n)
        d ({"left" :left "right" :right "top" :up "bottom" :down} (word (first ts)))
        _ (when-not d (fail (str "write: align " n " left with c (or right, top, bottom)")))
        ts (if (#{"with" "to"} (word (second ts))) (drop 2 ts) (rest ts))
        [tn ts] (name! ts) target (obj! env tn)
        o (opts! ts #{:over} "align")
        m2 (lay/align-to (:mob ob) (:mob target) d)
        delta (conj (vec (take 2 (mapv - (lay/center m2) (lay/center (:mob ob))))) 0)]
    [(update-obj env (:name ob) (constantly m2))
     (unit (for [id (all-ids ob)] (a/shift id delta)) (:over o 1))]))

(defn- counter-cmd
  "counter from 0 to 100 [over 4s] [size 120] [as n]: a number that counts (two decimals, like
  Manim's DecimalNumber; `whole` for whole numbers)."
  [env ts]
  (let [whole? (some #(= "whole" (word %)) ts)
        ts (remove #(= "whole" (word %)) ts)
        o (opts! ts #{:range :size :color :as :at :over} "counter")
        [a b] (or (:range o) [0 100])
        fmt (fn [v] (if whole? (str (js/Math.round v)) (.toFixed v 2)))
        [n env] (new-name env o "counter")
        tid (tracker-id n)
        at (if (vector? (:at o)) (take 2 (pt env (:at o))) [0 0])
        at-x (fn [v] (lay/centered-at (s/text (fmt v) {:font-size (:size o 120) :color (or (:color o) :white)}) at))]
    [(define env n {:kind :follower :tracker tid :at-x at-x :x a :mob (at-x a)})
     (unit [(a/set-value tid b)] (:over o 4)
           :pre [(a/add tid (a/tracker a)) (a/add (mob-id n) (at-x a)) (follower (mob-id n) tid at-x)])]))


(defn- rescale [env ts]
  (let [[n ts] (name! ts) ob (obj! env n)
        [k ts] (number! (if (= "by" (word (first ts))) (rest ts) ts) "scale")
        o (opts! ts #{:over} "scale")]
    [(update-obj env (:name ob) #(update % :scale * k))
     (unit [(a/scale (:id ob) k)] (:over o 1))]))

(defn- turn [env ts]
  (let [[n ts] (name! ts) ob (obj! env n)
        [d ts] (number! (if (= "by" (word (first ts))) (rest ts) ts) "rotate")
        ts (if (#{"degrees" "degree" "deg"} (word (first ts))) (rest ts) ts)
        o (opts! ts #{:over} "rotate")
        r (* d (/ js/Math.PI 180))]
    [(update-obj env (:name ob) #(update-in % [:rot 2] + r))
     (unit [(a/rotate (:id ob) r)] (:over o 1))]))

(defn- wait-for [env ts]
  (let [[d ts] (if (seq ts) (duration! ts) [1 ts])]
    (when (seq ts) (fail (str "I don't understand '" (tok-str (first ts)) "' here")))
    [env {:steps [(a/wait d)]}]))

(defn- say-line [ts]
  (let [s (or (:str (first ts)) (fail "say needs text in quotes: say \"Hello\""))]
    (when (seq (rest ts)) (fail (str "I don't understand '" (tok-str (second ts)) "' after say")))
    (str/replace s #"[\[\]]" "")))

(defn- make-group
  "group a, b and c as g: one thing from several (they move, colour and hide together)."
  [env ts]
  (let [[ns ts] (names! env ts)
        o (opts! ts #{:as} "group")
        _ (when (< (count ns) 2) (fail "group needs two or more things: group a, b and c as g"))
        objs (mapv #(obj! env %) ns)
        _ (doseq [ob objs :when (or (not (:mob ob)) (#{:follower :axes :trace} (:kind ob)) (:family ob))]
            (fail (str "'" (:name ob) "' can't be put in a group")))
        g (recenter (s/group (mapv :mob objs)))
        [n env] (new-name env o "group")
        gone (set (map :name objs))
        env (-> env (update :objs #(apply dissoc % gone)) (update :shown #(vec (remove gone %))))]
    [(define env n {:kind :shape :mob g})
     {:steps (concat (for [ob objs id (all-ids ob)] (a/remove-mob id)) [(a/add (mob-id n) g)])}]))

(defn- arrange
  "arrange a, b and c in a row | in a column [gap 0.5] [at x, y]; or arrange g (a group)."
  [env ts]
  (let [[ns ts] (names! env ts)
        _ (when (empty? ns) (fail "arrange what? e.g. arrange a, b and c in a row"))
        [dir ts] (if (= "in" (word (first ts)))
                   (let [ts (rest ts) ts (if (= "a" (word (first ts))) (rest ts) ts)]
                     (case (word (first ts))
                       ("row" "line") [:right (rest ts)]
                       "column" [:down (rest ts)]
                       (fail "write: in a row, or in a column")))
                   [:right ts])
        o (opts! ts #{:gap :at :over} "arrange")
        at (if (vector? (:at o)) (take 2 (pt env (:at o))) [0 0])
        opt {:buff (:gap o 0.5) :at at}
        objs (mapv #(obj! env %) ns)]
    (if (= 1 (count objs))
      (let [ob (first objs) m (:mob ob)]
        (when-not (= :group (:kind m)) (fail (str "arrange needs several things, or a group; '" (:name ob) "' is neither")))
        (let [m2 (lay/arrange m dir opt)]
          [(update-obj env (:name ob) (constantly m2)) (unit [(a/transform (:id ob) m2)] (:over o 1))]))
      (let [placed (lay/arrange (map :mob objs) dir opt)
            ds (map (fn [ob m2] (conj (vec (mapv - (lay/center m2) (lay/center (:mob ob)))) 0)) objs placed)]
        [(reduce (fn [env [ob d]] (update-obj env (:name ob) #(lay/shifted % d))) env (map vector objs ds))
         (unit (for [[ob d] (map vector objs ds) id (all-ids ob)] (a/shift id d)) (:over o 1))]))))

(defn- make-guide
  "vertical line to f at x = 2 | vertical line to p (follows p); horizontal likewise."
  [env verb ts]
  (when-not (= "line" (word (first ts))) (fail (str "write: " verb " line to f at x = 2")))
  (let [ts (rest ts)
        ts (if (#{"to" "from" "on"} (word (first ts))) (rest ts) ts)
        [tn ts] (name! ts)
        target (obj! env tn)
        o (opts! ts #{:x :as :color :solid :over} (str verb " line"))
        ax (or (:axes env) (fail "lines to a graph need axes"))
        plot (case (:kind target)
               :plot target
               :follower (or (get-in env [:objs (:on target)]) (fail (str "'" tn "' is not on a graph")))
               (fail (str "'" tn "' is not a graph or a dot on a graph")))
        f (:f plot) c (or (:color o) :yellow)
        mk (if (:solid o) s/line s/dashed-line)
        at-x (fn [x] (if (= verb "vertical")
                       (mk (s/c2p ax [x 0]) (s/c2p ax [x (f x)]) {:color c})
                       (mk (s/c2p ax [0 (f x)]) (s/c2p ax [x (f x)]) {:color c})))
        [n env] (new-name env o (if (= verb "vertical") "vline" "hline"))]
    (if (= :follower (:kind target))
      [(define env n {:kind :follower :tracker (:tracker target) :at-x at-x :x (:x target) :mob (at-x (:x target)) :on (:on target)})
       (unit [(a/create (mob-id n) (at-x (:x target)))] (:over o 0.7)
             :post [(follower (mob-id n) (:tracker target) at-x)])]
      (let [x (or (:x o) (fail (str "say where: " verb " line to " tn " at x = 2")))
            m (at-x x)]
        [(define env n {:kind :shape :mob m}) (unit [(a/create (mob-id n) m)] (:over o 0.7))]))))

(defn- make-trace
  "trace p [color] [as path]: draw the path p leaves behind from now on."
  [env ts]
  (let [[tn ts] (name! ts)
        target (obj! env tn)
        o (opts! ts #{:as :color} "trace")
        base (str (:name target) "-path")
        [n env] (if (or (:as o) (get-in env [:objs base])) (new-name env o base) [base env])]
    [(define env n {:kind :trace})
     {:steps [(a/trace (mob-id n) (:id target) {:color (or (:color o) :yellow) :stroke-width 3})]}]))

(def ^:private languages {"clojure" :clojure "python" :python "kotlin" :kotlin "java" :java
                          "javascript" :javascript "js" :javascript})

(defn- make-code
  "code python [as c] [at ...]: followed by the indented code."
  [env ts raw]
  (when (str/blank? raw) (fail "code needs the code itself, indented on the lines below `code python:`"))
  (let [[lang ts] (if-let [l (languages (word (first ts)))] [l (rest ts)] [:clojure ts])
        o (opts! ts #{:as :at :rel :size :over :enter} "code")
        m (place env (s/code raw {:language lang :font-size (:size o 26)}) o)
        [n env] (new-name env o "code")]
    [(define env n {:kind :shape :mob m})
     (unit [(appear (mob-id n) m o)] (:over o (min 4 (max 1 (* 0.25 (count (str/split-lines raw)))))))]))

(def ^:private verbs
  ["title" "text" "formula" "math" "axes" "grid" "plot" "circle" "square" "rectangle" "triangle"
   "star" "heart" "dot" "point" "polygon" "line" "arrow" "vector" "label" "area" "rectangles" "tangent"
   "brace" "show" "hide" "clear" "move" "change" "color" "colour" "scale" "rotate" "highlight"
   "box" "flash" "wiggle" "focus" "sweep" "wave" "wait" "pause" "say" "together" "at"
   "group" "arrange" "vertical" "horizontal" "trace" "code" "format" "watermark" "intro" "outro"
   "number" "fraction" "bar" "replace" "align" "counter" "background" "path"])

(defn- distance [a b]
  (peek (reduce (fn [prev ca]
                  (reduce (fn [row [j cb]]
                            (conj row (min (inc (peek row)) (inc (prev (inc j)))
                                           (+ (prev j) (if (= ca cb) 0 1)))))
                          [(inc (first prev))] (map-indexed vector b)))
                (vec (range (inc (count b)))) a)))

(defn- unknown-verb [w]
  (let [best (apply min-key #(distance w %) (concat verbs (keys @commands) (keys @nouns)))]
    (fail (str "I don't know '" w "'"
               (when (<= (distance w best) 2) (str ". Did you mean '" best "'?"))))))

(defn- dispatch [env verb rest-text ts raw]
  (case verb
    "plot"   (make-plot env rest-text)
    "change" (change env rest-text)
    ("title" "text" "formula" "math") (make-text env (if (= verb "math") "formula" verb) ts)
    "axes"   (make-axes env ts)
    "grid"   (make-grid env ts)
    "format" (make-format env ts)
    "replace" (replace-with env ts)
    "align"  (align-cmd env ts)
    "counter" (counter-cmd env ts)
    "background" [env {:steps [(a/set-background (color-of (word (first ts))))]}]
    "number" (make-number-line env ts)
    "fraction" (make-fraction env ts)
    "bar"    (make-bar-chart env ts)
    "watermark" (make-watermark env ts)
    ("intro" "outro") (make-bookend env verb ts)
    ("dot" "point") (if (= "on" (word (first ts)))
                      (make-dot-on env (rest ts))
                      (make-shape env verb ts))
    "tangent" (make-tangent env (if (#{"to" "on"} (word (first ts))) (rest ts) ts))
    "label"  (make-label env ts)
    "area"   (make-area env ts)
    "rectangles" (make-rects env ts)
    "brace"  (make-brace env ts)
    "hide"   (hide env ts)
    "clear"  (hide env (cons {:w "everything"} ts))
    "show"   (show env ts)
    "move"   (move env ts)
    ("color" "colour") (recolor env ts)
    "scale"  (rescale env ts)
    "rotate" (turn env ts)
    ("highlight" "box" "flash" "wiggle" "focus" "sweep" "wave") (attention env verb ts)
    ("wait" "pause") (wait-for env ts)
    "say"    [env {:steps (voice/say (say-line ts)) :say (say-line ts)}]
    "group"  (make-group env ts)
    "arrange" (arrange env ts)
    ("vertical" "horizontal") (make-guide env verb ts)
    "trace"  (make-trace env ts)
    "code"   (make-code env ts raw)
    (cond
      (@commands verb) ((@commands verb) env ts raw)
      (@nouns verb)    (make-shape env verb ts)
      :else            (unknown-verb verb))))

(defn compile-line
  "One line -> [env' unit]. `raw` is the indented text of a `code ...:` style block.
  A verb the first-named object knows (e.g. `swap a 1 and 2` on an array) goes to it."
  ([env text] (compile-line env text nil))
  ([env text raw]
   (reset! last-ease nil)
   (let [[_ verb-raw rest-text] (re-matches #"(?s)(\S+)\s*(.*)" text)
         verb (str/lower-case verb-raw)
         ts   (when-not (#{"plot" "change"} verb) (tokenize rest-text))
         ob   (get-in env [:objs (:w (first ts))])
         own  (get-in ob [:verbs verb])
         [env u] (or (when own (own env ob (rest ts)))
                     (dispatch env verb rest-text ts raw))
         ease @last-ease]
     [env (cond-> u ease (update :anims #(mapv (fn [an] (a/with-rate an ease)) %)))])))

(defn- step-time [steps] (reduce + (map :dur (filter map? (tree-seq sequential? seq steps)))))

(defn- at-line [e n] (if (:line (ex-data e)) e (ex-info (ex-message e) {:line n})))

(declare compile-blocks)

(defn- compile-kids
  "Lines under together: / say \"...\": -> units (animations only, or says)."
  [env kids]
  (reduce (fn [[env us] {:keys [text children raw] :as k}]
            (when (seq children) (throw (at-line (ex-info "blocks can't be nested here" {}) (:n k))))
            (let [[env u] (binding [*line* (:n k)] (try (compile-line env text raw) (catch :default e (throw (at-line e (:n k))))))]
              (when (and (:steps u) (not (:say u)))
                (throw (at-line (ex-info (str "'" (first (str/split text #"\s")) "' can't run at the same time as other things; put it on its own line") {}) (:n k))))
              [env (conj us u)]))
          [env []] kids))

(defn- compile-together
  "Children run at the same time. A `say` inside narrates while they play."
  [env header kids]
  (when (empty? kids) (fail "together needs indented lines under it"))
  (let [o (opts! (rest (tokenize header)) #{:over} "together")
        [env units] (compile-kids env kids)
        said  (seq (keep :say units))
        anim-units (remove :say units)
        d (or (:over o)
              (when said (voice/duration {:text (str/join " " said)}))
              (apply max 0 (map :dur anim-units)))
        body (concat (mapcat :pre anim-units)
                     (when (seq (mapcat :anims anim-units))
                       [(apply a/play {:run-time d} (mapcat :anims anim-units))])
                     (mapcat :post anim-units))]
    [env {:steps (if said (voice/voiceover (str/join " " said) body) body)}]))

(defn- compile-say
  "say \"The derivative of [x squared] is [two x].\": with one indented action
  per [bracketed] part; each starts on its words."
  [env header kids]
  (let [ts (tokenize (subs header 3))
        line (or (:str (first ts)) (fail "say needs text in quotes"))
        _ (when (seq (rest ts)) (fail (str "I don't understand '" (tok-str (second ts)) "' after say")))
        spans (count (re-seq #"\[[^\[\]]*\]" line))
        _ (when (not= spans (count kids))
            (fail (str "this say has " spans " [bracketed] part" (when (not= 1 spans) "s") " but "
                       (count kids) " indented action" (when (not= 1 (count kids)) "s") "; give one action per part")))
        [env units] (compile-kids env kids)
        _ (when (some :say units) (fail "a say can't go inside another say"))]
    [env {:steps (concat (mapcat :pre units)
                         (apply voice/say line (for [u units] (a/lagged-start (:anims u) {:lag-ratio 0})))
                         (mapcat :post units))}]))

(defn- step? [x] (and (map? x) (contains? x :dur) (contains? x :anims)))

(defn- compile-clojure
  "A ```clojure block: its steps (play ...), (wait ...) run here. It sees the
  script's things by name, :c for c, and (obj \"axes\") gives a thing itself."
  [env {:keys [n raw]}]
  (let [i (:block-i env 0)
        obj-fn (fn [nm] (:mob (obj! env (if (keyword? nm) (name nm) (str nm)))))
        compiled (get-in env [:opts :blocks i])
        [env ev] (cond compiled [env nil]
                       (:session env) [env (:session env)]
                       @clojure-session (let [sess (@clojure-session)] [(assoc env :session sess) sess])
                       :else (fail "Clojure blocks run in the playground or in a defscript file"))
        v (try (if compiled (compiled obj-fn) (ev raw obj-fn))
               (catch :default e
                 (let [l (:line (ex-data e))]
                   (throw (ex-info (str "in the Clojure block: " (ex-message e)) {:line (if l (+ n l) n)})))))
        steps (filterv step? (tree-seq sequential? seq v))]
    [(assoc env :block-i (inc i)) {:steps steps}]))

(defn- compile-block [env {:keys [n text children raw clojure] :as line}]
  (binding [*line* n]
  (try
    (cond
      clojure (compile-clojure env line)
      raw     (compile-line env text raw)
      :else
      (if-let [[header inline] (header-split text)]
        (let [kids (concat (when (seq inline) [{:n n :text inline :children []}]) children)]
          (cond
            (re-find #"(?i)^together" header) (compile-together env header kids)
            (re-find #"(?i)^say" header)      (compile-say env header kids)
            :else
            (let [[secs more] (duration! (rest (tokenize header)))
                  _ (when (seq more) (fail (str "I don't understand '" (tok-str (first more)) "' in at")))
                  _ (when (< secs (- (:t env) 1e-6))
                      (fail (str "at " secs "s is too early: the script is already at " (.toFixed (:t env) 1) "s")))
                  gap [(a/wait (- secs (:t env)))]
                  _ (when (empty? kids) (fail "at needs something to do, like: at 5s: hide everything"))
                  [env2 steps] (compile-blocks (update env :t + (step-time gap)) kids)]
              [(assoc env2 :t (:t env)) {:steps (concat gap steps)}])))
        (do (when (seq children) (fail "indented lines must come after a line ending with ':' (together: or at 5s:)"))
            (compile-line env text))))
    (catch :default e (throw (at-line e n))))))

(defn- line-nums [b] (cons (:n b) (mapcat line-nums (:children b))))

(defn- compile-blocks [env bs]
  (reduce (fn [[env steps] b]
            (let [env (update env :lines (fn [m] (reduce #(assoc %1 %2 (:t env)) (or m {}) (line-nums b))))
                  [env u] (compile-block env b)
                  st (unit-steps u)]
              [(update env :t + (step-time st)) (into steps st)]))
          [env []] bs))

(defn compile
  "Script text -> clanim scene. Throws ex-info with {:line n} on mistakes.
  Option :blocks holds compiled ```clojure blocks (defscript makes them)."
  ([src] (compile src {}))
  ([src opts]
   (let [bs (blocks (source-lines src))
         before @lay/current-format]
     (when (empty? bs) (fail "the script is empty"))
     (lay/use-format! :landscape)                           ; a script picks its own with `format`
     (try
       (let [[env steps] (compile-blocks (assoc empty-env :opts opts) bs)
             sc (apply a/scene steps)
             {:keys [intro outro]} env
             shift (if intro (:duration intro) 0)]
         (assoc (if (or intro outro) (brand/brand sc {:intro intro :outro outro}) sc)
                :lines (update-vals (:lines env) #(+ % shift))
                :objects (into {} (for [[n o] (:objs env) :when (:line o)] [n (:line o)]))))   ; name -> line that made it
       (finally (lay/use-format! before))))))   ; :lines {line-number start-time}

(def ^:private option-vocab
  ["as" "at" "to" "by" "from" "over" "slowly" "quickly" "linear" "ease" "color" "filled" "fill"
   "radius" "size" "width" "height" "length" "gap" "dashed" "solid" "plain" "fading" "growing"
   "spinning" "above" "below" "left of" "right of" "next to" "everything" "and" "along" "in a row"
   "in a column" "top" "bottom" "left" "right" "center" "top-left" "top-right" "bottom-left" "bottom-right"])

(defn vocabulary
  "Words for an editor's autocomplete: {:verbs [...] :options [...]}."
  []
  {:verbs (sort (distinct (concat verbs (keys @commands) (keys @nouns))))
   :options (concat option-vocab (sort color-words))})

(defn run
  "{:scene s} or {:error message :line n}."
  [src]
  (try {:scene (compile src)}
       (catch :default e {:error (ex-message e) :line (:line (ex-data e))})))

(defn script?
  "Does this text look like a script (and not Clojure code)?"
  [src]
  (let [t (str/triml (or src ""))]
    (and (seq t) (not (#{"(" ";" "[" "{"} (subs t 0 1))))))

(doseq [v core-nouns] (register-noun! v (fn [env ts] (shape-mob env v ts))))
