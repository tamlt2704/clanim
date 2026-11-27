(ns clanim.plugin.hanzi
  "Chinese characters for clanim: write them stroke by stroke in the right order,
  and morph pictures into the characters they came from.

    (:require [clanim.plugin.hanzi :as zh])

    (def mu (zh/data \"目\"))                 ; stroke data, read at compile time

    (defscene eye
      (add :eye (zh/pictogram :eye {:at [-3 0]}))
      (zh/write :mu mu {:at [3 0]})           ; steps: one stroke after another
      (play (transform :eye (zh/character mu {:at [-3 0]}))))

  Stroke data comes from the npm package hanzi-writer-data (derived from the
  Make Me a Hanzi project, Arphic Public License): npm install hanzi-writer-data@2.0.1."
  (:require-macros [clanim.plugin.hanzi])
  (:require [clojure.string :as str]
            [clanim.core :as m]
            [clanim.anim :as anim]
            [clanim.geom :as g]
            [clanim.svg :as svg]
            [clanim.script :as sc]
            [clanim.plugin.hanzi-lessons :as lessons]))

(defonce known (atom {}))   ; char -> data, for every character compiled in

(defn remember! [d] (swap! known assoc (:char d) d) d)

(defn- lookup [c]
  (or (@known c)
      (throw (ex-info (str "No stroke data for " c " in this build. Use (zh/data \"" c "\") in compiled code.") {:char c}))))

(def ^:private box 1024)
(def ^:private center [512 388])        ; middle of the character box (data y runs -124 .. 900)

(defn- to-scene [[x y] size [ax ay]]
  (let [k (/ size box) [cx cy] center]
    [(+ ax (* k (- x cx))) (+ ay (* k (- y cy)))]))

(defn character
  "A character as a group of filled strokes (in stroke order).
  Options: :size 3 (height in scene units), :at [x y], :color :white."
  ([data] (character data {}))
  ([{:keys [strokes medians char]} {:keys [size at color] :or {size 3 at [0 0] color :white}}]
   ;; built around its own centre, placed with the group's :pos (so rotate/scale work in place)
   (assoc (m/group (for [d strokes]
                     (let [{:keys [outline holes]} (first (svg/group-contours (svg/parse-path d)))]
                       (assoc (m/polygon (map #(to-scene % size [0 0]) outline)
                                         {:color color :fill-opacity 1 :stroke-width 1})
                              :holes (mapv (fn [h] (mapv #(conj (to-scene % size [0 0]) 0) h)) holes))))
                   {:at at})
          :hanzi {:char char :medians medians :size size :color color})))

(defn- rate-clamp [x] (max 0 (min 1 x)))

(defn- brush-id [id i] (keyword "clanim.hanzi" (str (name id) "-brush-" i)))

(defn- stroke-anim
  "Stroke i: a brush moves along the stroke's centre line, then the stroke fills in."
  [id i]
  (anim/anim
   (fn [s a]
     (if-let [{{:keys [medians size color]} :hanzi at :pos} (get-in s [:mobs id])]
       (let [bid (brush-id id i)
             fill (rate-clamp (/ (- a 0.65) 0.35))]
         (cond-> (assoc-in s [:mobs id :children i :opacity] fill)
           (< a 1) (assoc-in [:mobs bid]
                             (assoc (m/path (map #(to-scene % size at) (nth medians i))
                                            {:color color :stroke-width (* 100 (/ size box) 95) :detail 64})
                                    :draw (min 1 (/ a 0.7)) :opacity (- 1 fill) :z 1))
           (>= a 1) (update :mobs dissoc bid)))
       s))
   {:rate :linear}))

(defn write
  "Steps that write a character stroke by stroke, in stroke order.
  Options as for `character`, plus :stroke-time 0.6 (seconds per stroke)."
  ([id data] (write id data {}))
  ([id data {:keys [stroke-time] :or {stroke-time 0.6} :as opts}]
   (let [ch (character data opts)]
     (cons (m/add id (update ch :children (fn [cs] (mapv #(assoc % :opacity 0) cs))))
           (for [i (range (count (:children ch)))]
             (m/play {:run-time stroke-time} (stroke-anim id i)))))))

(defn highlight-stroke
  "Colour stroke i of a written character (e.g. to point at the radical)."
  ([id i] (highlight-stroke id i :yellow))
  ([id i color] (m/in-part id i #(m/set-color % color))))

;; --- pictograms: simple drawings of what early characters showed ---------------------
(declare pictogram*)

(defn pictogram
  "A simple drawing of the thing a character came from: :eye (目), :mouth (口),
  :sun (日), :mountain (山), :person (人), :tree (木), :moon (月).
  Options: :size 3, :at [x y], :color :white."
  ([kind] (pictogram kind {}))
  ([kind {:keys [size at color] :or {size 3 at [0 0] color :white}}]
   (assoc (pictogram* kind (/ size 3) color) :pos (conj (vec (take 2 at)) 0))))

(defn- pictogram* [kind k color]
  (let [at [0 0] [ax ay] at
         p (fn [pts] (map (fn [[x y]] [(+ ax (* k x)) (+ ay (* k y))]) pts))
         st {:color color :stroke-width 5}]
     (case kind
       :eye      (m/group [(m/ellipse (merge st {:width (* k 3) :height (* k 1.6) :at at}))
                           (m/circle (merge st {:radius (* k 0.5) :at at :fill-opacity 0.8}))
                           (m/dot {:radius (* k 0.15) :at at :color :black})])
       :mouth    (m/group [(m/ellipse (merge st {:width (* k 2.4) :height (* k 1.2) :at at}))
                           (m/path (p [[-1 0] [-0.5 0.2] [0 0.25] [0.5 0.2] [1 0]]) st)])
       :sun      (m/group [(m/circle (merge st {:radius (* k 1.2) :at at}))
                           (m/dot {:radius (* k 0.18) :at at :color color})])
       :mountain (m/group [(m/path (p [[-1.6 -1] [-0.9 0.1] [-0.5 -0.4] [0 1.2] [0.5 -0.4] [0.9 0.1] [1.6 -1]]) st)
                           (m/line (first (p [[-1.6 -1]])) (first (p [[1.6 -1]])) st)])
       :person   (m/group [(m/circle (merge st {:radius (* k 0.35) :at (first (p [[0.15 1.1]]))}))
                           (m/path (p [[0.15 0.75] [0 0.1] [-0.9 -1.2]]) st)
                           (m/path (p [[0 0.1] [0.9 -1.2]]) st)])
       :tree     (m/group [(m/line (first (p [[0 -1.3]])) (first (p [[0 1.3]])) st)
                           (m/line (first (p [[-1.3 0.5]])) (first (p [[1.3 0.5]])) st)
                           (m/path (p [[0 0.3] [-1.1 -0.9]]) st) (m/path (p [[0 0.3] [1.1 -0.9]]) st)
                           (m/path (p [[0 -1.3] [-0.5 -1.6]]) st) (m/path (p [[0 -1.3] [0.5 -1.6]]) st)])
       :moon     (m/group [(m/path (concat (p (for [t (range 0 33)] (let [a (+ (* -0.45 js/Math.PI) (* 0.9 js/Math.PI (/ t 32)))]
                                                                     [(* 1.2 (js/Math.cos a)) (* 1.2 (js/Math.sin a))])))
                                           (p (for [t (range 32 -1 -1)] (let [a (+ (* -0.45 js/Math.PI) (* 0.9 js/Math.PI (/ t 32)))]
                                                                         [(- (* 1.2 (js/Math.cos a)) 0.6) (* 1.0 (js/Math.sin a))]))))
                                   st)]))))

;; --- drawings from data, and ready-made lessons -----------------------------------
(defn- catmull [pts]
  (let [pts (vec pts) n (count pts)
        p (fn [i] (pts (max 0 (min (dec n) i))))]
    (vec (concat
          (for [i (range (dec n)) s (range 12)]
            (let [t (/ s 12) [p0 p1 p2 p3] [(p (dec i)) (p i) (p (inc i)) (p (+ i 2))]
                  f (fn [a b c d] (* 0.5 (+ (* 2 b) (* t (- c a)) (* t t (+ (* 2 a) (* -5 b) (* 4 c) (- d)))
                                            (* t t t (+ (- a) (* 3 b) (* -3 c) d)))))]
              [(f (first p0) (first p1) (first p2) (first p3)) (f (second p0) (second p1) (second p2) (second p3))]))
          [(peek pts)]))))

(defn drawing
  "A group from drawing data (see clanim.plugin.hanzi-lessons), built around
  its centre and placed at :at. Options: :size 3, :at, :color :white."
  ([spec] (drawing spec {}))
  ([spec {:keys [size at color] :or {size 3 at [0 0] color :white}}]
   (let [k (/ size 3)
         p (fn [[x y]] [(* k x) (* k y)])
         st {:color color :stroke-width 5}
         prim (fn [[op & args]]
                (case op
                  :line    (m/line (p (first args)) (p (second args)) st)
                  :path    (m/path (map p (first args)) st)
                  :curve   (m/path (map p (catmull (first args))) st)
                  :closed  (m/polygon (map p (first args)) st)
                  :fill    (m/polygon (map p (first args)) (assoc st :fill-opacity 0.8))
                  :circle  (m/circle (assoc st :radius (* k (second args)) :at (p (first args))))
                  :disc    (m/circle (assoc st :radius (* k (second args)) :at (p (first args)) :fill-opacity 1))
                  :ellipse (let [[c w h] args] (m/ellipse (assoc st :width (* k w) :height (* k h) :at (p c))))
                  :arc     (let [[c r a0 a1] args]
                             (m/path (for [i (range 49)] (let [a (* (/ js/Math.PI 180) (+ a0 (* (- a1 a0) (/ i 48))))]
                                                           (mapv + (p c) [(* k r (js/Math.cos a)) (* k r (js/Math.sin a))])))
                                     st))
                  :rect    (let [[c w h] args] (m/rectangle (assoc st :width (* k w) :height (* k h) :at (p c))))))]
     (assoc (m/group (map prim spec)) :pos (conj (vec (take 2 at)) 0)))))

;; --- pinyin with tone colours and contours; stroke numbers -----------------------------------
(def tone-colors
  "Tone 1 red, 2 orange, 3 green, 4 blue, neutral grey (like Pleco and Hanping)."
  {1 "#FC6255" 2 "#FF862F" 3 "#83C167" 4 "#58C4DD" 5 "#9AA0A6"})

(def ^:private tone-marks
  {1 "āēīōūǖĀĒĪŌŪǕ" 2 "áéíóúǘÁÉÍÓÚǗ" 3 "ǎěǐǒǔǚǍĚǏǑǓǙ" 4 "àèìòùǜÀÈÌÒÙǛ"})

(defn tone
  "The tone of a pinyin syllable: 1-4 from its mark (or a final digit, ma3), else 5 (neutral)."
  [syl]
  (or (some (fn [[t cs]] (when (some #(str/includes? cs %) (map str syl)) t)) tone-marks)
      (when-let [d (re-find #"[1-5]$" syl)] (js/parseInt d))
      5))

(def ^:private tone-contours   ; pitch, 1 (low) to 5 (high), along the syllable (Chao tone letters)
  {1 [[0 5] [1 5]] 2 [[0 3] [1 5]] 3 [[0 2] [0.45 1] [1 4]] 4 [[0 5] [1 1]] 5 [[0.4 3] [0.6 3]]})

(defn pinyin
  "Pinyin in tone colours, a pitch contour drawn over each syllable (:contours false
  to leave them out). \"shān shuǐ\" is two syllables. Options: :size 40, :at [x y]."
  ([py] (pinyin py {}))
  ([py {:keys [size at contours] :or {size 40 at [0 0] contours true}}]
   (let [syls (remove str/blank? (str/split (str/trim py) #"[\s']+"))
         em (* size 0.0125)
         parts (for [syl syls :let [t (tone syl) c (tone-colors t)
                                    w (* 0.55 em (count syl)) h (* 0.45 em)
                                    txt (m/text syl {:font-size size :color c})]]
                 (m/group (cond-> [txt]
                            contours (conj (m/path (for [[u p] (tone-contours t)]
                                                     [(* w (- u 0.5)) (+ (* 0.75 em) (* h (/ (dec p) 4)))])
                                                   {:color c :stroke-width 3})))))]
     (m/centered-at (m/group (m/arrange parts :right {:buff (* 0.35 em)})) at))))

(def ^:private pinyin-mob pinyin)   ; for code where `pinyin` is a local (a lesson's text)

(defn stroke-numbers
  "Numbers 1, 2, 3 ... at the start of each stroke of a character mobject (from
  `character` or `write`), in its place. Options: :color :yellow, :size 22."
  ([ch] (stroke-numbers ch {}))
  ([{:keys [pos scale children] {:keys [medians size]} :hanzi} {:keys [color font-size] :or {color :yellow font-size 22}}]
   (let [off (or (:pos (first children)) [0 0 0]) k (or scale 1)]
     (assoc (m/group (map-indexed (fn [i med]
                                    (let [[x y] (to-scene (first med) size [0 0])]
                                      (m/text (str (inc i)) {:font-size font-size :color color :z 3
                                                             :at [(* k (+ x (first off) -0.12)) (* k (+ y (second off) 0.12))]})))
                                  medians))
            :pos pos))))

(defn- plain-pinyin [py]
  (apply str (map #(get {\ā "a" \á "a" \ǎ "a" \à "a" \ē "e" \é "e" \ě "e" \è "e" \ī "i" \í "i" \ǐ "i" \ì "i"
                         \ō "o" \ó "o" \ǒ "o" \ò "o" \ū "u" \ú "u" \ǔ "u" \ù "u" \ǚ "v" \ü "v" \ǜ "v" \ǘ "v"} % %)
                  py)))

(defn lesson-name
  "Scene name for lesson number n: \"zh-012-mu\"."
  [n {:keys [pinyin]}]
  (str "zh-" (.padStart (str n) 3 "0") "-" (plain-pinyin pinyin)))

(defn lesson
  "Steps for one lesson from clanim.plugin.hanzi-lessons. `zi` maps characters
  to stroke data (zh/data-map). A pictograph lesson draws the picture, morphs it
  into the character, writes the character in stroke order and shows pinyin
  and meaning. A compound lesson writes the parts and joins them.
  Options: :number (shown in the title), :voice true (English narration plus a
  Mandarin voice reading the character; give :audio files for exported sound)."
  ([entry zi] (lesson entry zi {}))
  ([{:keys [char pinyin meaning pic parts story]} zi {:keys [number voice]}]
   (let [d       (zi char)
         title   (m/title (str (when number (str number ". ")) char "   " pinyin "   " meaning) {:font-size 34})
         label   (m/group (m/arrange [(pinyin-mob pinyin {:size 40}) (m/text (str "· " meaning) {:font-size 40})]
                                     :right {:buff 0.3 :at [3 -2.3]}))
         say-zh  (fn [steps] (if voice (m/voiceover {:text char :lang "zh-CN" :rate 0.8 :caption (str char "  " pinyin)} steps) steps))
         say-en  (fn [txt steps] (if voice (m/voiceover {:text txt :lang "en-US"} steps) steps))]
     (if pic
       [(m/play {:run-time 0.8} (m/write :title title))
        (say-en (str "This picture means " meaning ".")
                [(m/play {:run-time 1.5} (m/create :pic (drawing pic {:size 3 :at [-3.2 0.2]})))
                 (m/play {:run-time 0.6} (m/fade-in :meaning (m/text meaning {:font-size 34 :at [-3.2 -2.2]}) {:shift [0 -0.3]}))])
        (m/wait 0.3)
        (say-en "Over time, it became a character."
                [(m/play {:run-time 1.6} (m/transform :pic (character d {:at [-3.2 0.2] :color :yellow})))])
        (say-zh [(write :zi d {:at [3 0.2] :size 3.4 :stroke-time 0.45})
                 (m/play {:run-time 0.8} (m/write :label label))])
        (m/wait 1.5)]
       (let [[a b] parts]
         [(m/play {:run-time 0.8} (m/write :title title))
          (say-en (str story ".")
                  [(write :a (zi a) {:at [-4.6 0.2] :size 2.4 :stroke-time 0.3})
                   (m/play {:run-time 0.4} (m/fade-in :plus (m/text "+" {:font-size 60 :at [-3 0.2]})))
                   (write :b (zi b) {:at [-1.4 0.2] :size 2.4 :stroke-time 0.3})
                   (m/play {:run-time 0.6} (m/fade-in :story (m/text story {:font-size 28 :at [-3 -2.2]})))])
          (say-zh [(m/play {:run-time 1.6}
                           (m/transform :a (character d {:at [3 0.2] :size 3.4 :color :yellow}))
                           (m/transform :b (character d {:at [3 0.2] :size 3.4 :color :yellow}))
                           (m/fade-out :plus))
                   (m/remove-mob :b)
                   (m/play {:run-time 0.8} (m/write :label label))])
          (m/wait 1.5)])))))

(m/register-plugin! 'clanim.plugin.hanzi
                    {'character character 'write write 'highlight-stroke highlight-stroke 'pictogram pictogram
                     'drawing drawing 'lesson lesson 'lesson-name lesson-name
                     ;; macros are not available in the playground: look characters up instead
                     'data lookup 'data-map (fn [s] (into {} (for [c (map str (seq s))] [c (lookup c)])))}
                    {:alias 'zh})

;; --- clanim script commands ---------------------------------------------------------
;;   write 目 at 3, 0 [size 3] [yellow] [stroke 0.5s] as mu   (stroke by stroke)
;;   character 目 at 3, 0 as mu                                 (all at once)
;;   picture eye at -3, 0 as pic      picture 马                 (a drawing; see `pictogram` / lessons)
;;   change pic to 目                  highlight mu stroke 2      lesson 日
(def ^:private kinds #{"eye" "mouth" "sun" "mountain" "person" "tree" "moon"})

(defn- char! [ts]
  (let [c (:w (first ts))]
    (when-not (and c (re-matches #"[\u3400-\u9fff\uf900-\ufaff]" c))
      (sc/fail "expected one Chinese character, like 目"))
    (when-not (@known c)
      (sc/fail (str "no stroke data for " c " in this build (" (count @known) " characters are compiled in)")))
    [(@known c) (rest ts)]))

(def ^:private stroke-verbs
  {"highlight" (fn [env ob ts]
                 (when (= "stroke" (sc/word (first ts)))
                   (let [[i r] (sc/number! (rest ts) "stroke")
                         o (sc/opts! r #{:color :over} "highlight stroke")]
                     [env (sc/unit [(highlight-stroke (:id ob) (dec i) (or (:color o) :yellow))] (:over o 0.6))])))})

(defn- stroke-time! [ts]
  (let [i (first (keep-indexed (fn [i t] (when (= "stroke" (sc/word t)) i)) ts))]
    (if i
      (let [[d r] (sc/duration! (drop (inc i) ts))] [d (concat (take i ts) r)])
      [nil ts])))

(sc/register-noun! "character"
  (fn [_env ts]
    (let [[d ts] (char! ts)
          o (sc/opts! ts #{:as :at :rel :color :size :over :enter} "character")]
      [o (character d {:size (:size o 3) :color (or (:color o) :white)}) {:verbs stroke-verbs}])))

(sc/register-noun! "picture"
  (fn [_env ts]
    (let [w (:w (first ts))
          pic (when w (:pic (first (filter #(= w (:char %)) lessons/all))))
          _ (when-not (or (kinds w) pic)
              (sc/fail (str "no picture for '" w "'; try " (str/join ", " (sort kinds))
                            ", or a character with a lesson drawing, like 马")))
          o (sc/opts! (rest ts) #{:as :at :rel :color :size :over :enter} "picture")
          opt {:size (:size o 3) :color (or (:color o) :white)}]
      [o (if (kinds w) (pictogram (keyword w) opt) (drawing pic opt))])))

;; --- lesson templates ----------------------------------------------------------------
(defn- entry [c] (first (filter #(= c (:char %)) lessons/all)))

(defn- caption-for
  "Pinyin (tone colours) and meaning under a character, from the lessons or given text."
  [c [py meaning] at]
  (let [{p :pinyin mn :meaning} (entry c)
        py (or py p) mn (or meaning mn)]
    (when (or py mn)
      (m/group (m/arrange (remove nil? [(when py (pinyin py {:size 36}))
                                        (when mn (m/text (str (when py "· ") mn) {:font-size 34}))])
                          :right {:buff 0.25 :at at})))))

(defn- strings [ts] [(keep :str ts) (remove :str ts)])

(defn- named [env base] (let [[n env] (sc/new-name env {} base)] [(sc/mob-id n) n env]))

(defn- compare-cmd
  "compare 日 月: both written side by side, with pinyin and meaning."
  [env ts _]
  (let [[a ts] (char! ts) [b ts] (char! (if (= "and" (sc/word (first ts))) (rest ts) ts))
        _ (sc/opts! ts #{} "compare")
        [ia na env] (named env "left") [ib nb env] (named env "right") [iv nv env] (named env "vs")
        [ica _ env] (named env "left-caption") [icb _ env] (named env "right-caption")
        cap-a (caption-for (:char a) nil [-3.2 -2.2]) cap-b (caption-for (:char b) nil [3.2 -2.2])]
    [(-> env (sc/define na {:kind :shape :mob (character a {:at [-3.2 0.4] :size 3})})
             (sc/define nb {:kind :shape :mob (character b {:at [3.2 0.4] :size 3})})
             (sc/define nv {:kind :shape :mob (m/text "vs" {:font-size 40 :at [0 0.4] :color :grey})})
             (sc/define (name ica) {:kind :shape :mob cap-a})
             (sc/define (name icb) {:kind :shape :mob cap-b}))
     {:steps (concat (write ia a {:at [-3.2 0.4] :size 3 :stroke-time 0.35})
                     [(m/play {:run-time 0.5} (m/fade-in iv (m/text "vs" {:font-size 40 :at [0 0.4] :color :grey})))]
                     (write ib b {:at [3.2 0.4] :size 3 :stroke-time 0.35})
                     [(apply m/play {:run-time 0.8} (remove nil? [(when cap-a (m/fade-in ica cap-a)) (when cap-b (m/fade-in icb cap-b))]))])}]))

(defn- radical-cmd
  "radical 好: write it, then light up the radical's strokes and show the parts."
  [env ts _]
  (let [[d ts] (char! ts)
        o (sc/opts! ts #{:color} "radical")
        [id n env] (named env "zi") [il _ env] (named env "radical-label")
        rad (:radical d)
        {:keys [parts story meaning]} (entry (:char d))
        label (m/text (cond parts (str (:char d) " = " (str/join " + " parts) (when story (str "   " story)))
                            meaning (str (:char d) " · " meaning "   (radical in colour)")
                            :else "the radical, in colour")
                      {:font-size 34 :at [0 -2.6]})]
    (when-not (seq rad) (sc/fail (str "no radical data for " (:char d))))
    [(-> env (sc/define n {:kind :shape :mob (character d {:at [0 0.5] :size 3.6}) :verbs stroke-verbs})
             (sc/define (name il) {:kind :shape :mob label}))
     {:steps (concat (write id d {:at [0 0.5] :size 3.6 :stroke-time 0.35})
                     [(apply m/play {:run-time 1} (for [i rad] (highlight-stroke id i (or (:color o) :orange))))
                      (m/play {:run-time 0.8} (m/write il label))])}]))

(defn- write-along
  "write along 目: a faint guide, then each stroke numbered and drawn slowly, with a pause."
  [env ts]
  (let [[st ts] (stroke-time! ts)
        [d ts] (char! ts)
        o (sc/opts! ts #{:as :size} "write along")
        size (:size o 3.6) at [0 0.2]
        [n env] (sc/new-name env o "zi")
        id (sc/mob-id n) [ig _ env] (named env "guide")
        nums (stroke-numbers (character d {:size size :at at}))
        guide (assoc (character d {:size size :at at :color :grey}) :opacity 0.18)
        [w0 & strokes] (write id d {:at at :size size :stroke-time (or st 0.9)})]
    [(-> env (sc/define n {:kind :shape :mob (character d {:size size :at at}) :verbs stroke-verbs})
             (sc/define (name ig) {:kind :shape :mob guide
                                   :extra-ids (for [i (range (count (:children nums)))] (keyword (str n "-num" i)))}))
     {:steps (concat [(m/play {:run-time 0.6} (m/fade-in ig guide)) w0]
                     (mapcat (fn [i step]
                               [(m/play {:run-time 0.3} (m/fade-in (keyword (str n "-num" i)) (nth (:children nums) i)))
                                step (m/wait 0.8)])
                             (range) strokes))}]))

(defn- quiz-cmd
  "quiz 目 (or quiz 目 \"mù\" \"eye\"): the character, a 3-2-1 countdown, then the answer."
  [env ts _]
  (let [[d ts] (char! ts)
        [given ts] (strings ts)
        o (sc/opts! ts #{:over} "quiz")
        cap (or (caption-for (:char d) given [0 -2.4])
                (sc/fail (str "no lesson data for " (:char d) "; write: quiz " (:char d) " \"pinyin\" \"meaning\"")))
        [id n env] (named env "zi") [iq _ env] (named env "question") [ic _ env] (named env "count") [ia _ env] (named env "answer")
        ch (character d {:at [0 0.6] :size 3.6})
        num (fn [k] (m/text (str k) {:font-size 72 :color :yellow :at [4.5 0.6]}))
        per (/ (:over o 3) 3)]
    [(-> env (sc/define n {:kind :shape :mob ch :verbs stroke-verbs})
             (sc/define (name ia) {:kind :shape :mob cap}))
     {:steps (concat [(m/play {:run-time 0.8} (m/fade-in id ch))
                      (m/play {:run-time 0.6} (m/write iq (m/text "What does it mean?" {:font-size 36 :at [0 -2.4]})))
                      (m/play {:run-time 0.3} (m/fade-in ic (num 3)))]
                     (for [k [2 1]] [(m/wait (- per 0.3)) (m/play {:run-time 0.3} (m/transform ic (num k)))])
                     [(m/wait (- per 0.3))
                      (m/play {:run-time 0.4} (m/fade-out ic) (m/fade-out iq))
                      (m/play {:run-time 0.8} (m/fade-in ia cap) (m/indicate id))])}]))

(doseq [[v f] [["compare" compare-cmd] ["radical" radical-cmd] ["quiz" quiz-cmd]]]
  (sc/register-command! v f))

(sc/register-command! "write"
  (fn [env ts _]
    (if (= "along" (sc/word (first ts)))
      (write-along env (rest ts))
    (let [[st ts] (stroke-time! ts)
          [d ts] (char! ts)
          o (sc/opts! ts #{:as :at :rel :color :size} "write")
          opt {:size (:size o 3) :color (or (:color o) :white)}
          placed (sc/place env (character d opt) o)
          [n env] (sc/new-name env o "zi")
          at (vec (take 2 (:pos placed)))]
      [(sc/define env n {:kind :shape :mob placed :verbs stroke-verbs})
       {:steps (write (sc/mob-id n) d (cond-> (assoc opt :at at) st (assoc :stroke-time st)))}]))))

(sc/register-noun! "pinyin"
  (fn [_env ts]
    (let [py (or (:str (first ts)) (sc/fail "write: pinyin \"mù\" below mu"))
          o (sc/opts! (rest ts) #{:as :at :rel :size :plain :over :enter} "pinyin")]
      [o (pinyin py {:size (:size o 40) :contours (not (:plain o))})])))

(sc/register-command! "count"
  (fn [env ts _]
    (let [ts (if (= "strokes" (sc/word (first ts))) (rest ts) (sc/fail "write: count strokes of mu"))
          ts (if (= "of" (sc/word (first ts))) (rest ts) ts)
          [n ts] (sc/name! ts)
          ob (sc/obj! env n)
          _ (when-not (get-in ob [:mob :hanzi]) (sc/fail (str "'" n "' is not a Chinese character")))
          o (sc/opts! ts #{:as :color :over} "count strokes")
          nums (stroke-numbers (:mob ob) (if (:color o) {:color (:color o)} {}))
          base (str (:name ob) "-numbers")
          [nn env] (if (or (:as o) (get-in env [:objs base])) (sc/new-name env o base) [base env])
          id (sc/mob-id nn) k (count (:children nums))]
      [(sc/define env nn {:kind :shape :mob nums})
       (sc/unit [(m/animation (fn [st a]                        ; the numbers appear one after another
                                (reduce (fn [st i] (assoc-in st [:mobs id :children i :opacity] (rate-clamp (- (* a k) i))))
                                        st (range k)))
                              {:rate :linear})]
                (:over o (max 1 (* 0.35 k)))
                :pre [(m/add id (update nums :children (fn [cs] (mapv #(assoc % :opacity 0) cs))))])])))

(sc/register-command! "lesson"
  (fn [env ts _]
    (let [c (:w (first ts))
          e (or (first (filter #(= c (:char %)) lessons/all))
                (sc/fail (str "there is no lesson for '" c "' (" (count lessons/all) " lessons, e.g. 日 月 山 明 休)")))
          o (sc/opts! (rest ts) #{:as} "lesson")
          [n env] (sc/new-name env o "lesson")]
      [(sc/define env n {:kind :lesson :extra-ids [:title :pic :meaning :zi :label :a :b :plus :story]})
       {:steps (lesson e @known {:voice true})}])))
