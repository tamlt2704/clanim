(ns clanim.tex
  "LaTeX -> mobjects. MathJax renders TeX to SVG paths (no LaTeX install, works
  in Node too); each glyph becomes a filled curve with holes, grouped like
  Manim's MathTex so `write` traces it and `transform` morphs it."
  (:require [clojure.string]
            ["mathjax-full/js/mathjax.js" :refer [mathjax]]
            ["mathjax-full/js/input/tex.js" :refer [TeX]]
            ["mathjax-full/js/output/svg.js" :refer [SVG]]
            ["mathjax-full/js/adaptors/liteAdaptor.js" :refer [liteAdaptor]]
            ["mathjax-full/js/handlers/html.js" :refer [RegisterHTMLHandler]]
            ["mathjax-full/js/input/tex/AllPackages.js" :refer [AllPackages]]
            [clanim.geom :as g]
            [clanim.svg :as svg]
            [clanim.shapes :as shapes]
            [clanim.annotate :as annotate]))

(defonce ^:private engine
  (delay
    (let [adaptor (liteAdaptor)]
      (RegisterHTMLHandler adaptor)
      {:adaptor adaptor
       :doc (.document mathjax "" #js {:InputJax  (TeX. #js {:packages AllPackages})
                                      :OutputJax (SVG. #js {:fontCache "none"})})})))

(defn- walk
  "Collect [matrix kind attrs] for every path and rect in the SVG tree."
  [^js adaptor node m]
  (let [kind (.kind adaptor node)
        attr #(.getAttribute adaptor node %)
        m    (svg/mul m (svg/parse-transform (attr "transform")))]
    (case kind
      "path" [[m :path (attr "d")]]
      "rect" [[m :rect (mapv #(js/parseFloat (or (attr %) "0")) ["x" "y" "width" "height"])]]
      (if (= "#text" kind)
        []
        (mapcat #(walk adaptor % m) (.childNodes adaptor node))))))

(defn glyph-contours
  "TeX string -> [{:outline pts :holes [pts]}] in em units, y up."
  [tex]
  (let [{:keys [^js adaptor ^js doc]} @engine
        node  (.convert doc tex #js {:display true})
        parts (walk adaptor node svg/identity-matrix)
        flip  (fn [m pts] (mapv (fn [p] (let [[x y] (svg/apply-matrix m p)] [(/ x 1000) (/ y -1000)])) pts))]
    (vec (mapcat (fn [[m kind v]]
                   (case kind
                     :path (map (fn [{:keys [outline holes]}]
                                  {:outline (flip m outline) :holes (mapv #(flip m %) holes)})
                                (svg/group-contours (svg/parse-path v)))
                     :rect (let [[x y w h] v]
                             [{:outline (flip m [[x y] [(+ x w) y] [(+ x w) (+ y h)] [x (+ y h)]]) :holes []}])))
                 parts))))

(defonce ^:private cache (atom {}))

(defn- contours-of [s] (or (@cache s) ((swap! cache assoc s (glyph-contours s)) s)))

(declare tex)

(defn- split-parts
  "Group glyphs by part: each part is rendered alone to count its glyphs, then
  the glyphs of the whole formula are taken in order. nil if counts differ."
  [m parts]
  (let [counts (map #(count (contours-of %)) parts)]
    (when (= (reduce + counts) (count (:children m)))
      (let [cs (:children m)
            groups (loop [cs cs [n & more] counts out []]
                     (if n (recur (drop n cs) more (conj out (vec (take n cs)))) out))]
        (assoc m :children (mapv #(shapes/group %) groups))))))

(defn tex
  "A LaTeX formula (Manim's MathTex), as a group of glyph shapes.
    (tex \"e^{i\\\\pi} + 1 = 0\" {:font-size 48 :color :yellow :at [0 1]})
  Give a vector of strings to get one sub-group per part, like
  MathTex(\"a\", \"b\"): (part (tex [\"a^2\" \"+\" \"b^2\"]) 2) is the b^2.
  In Clojure strings backslashes are doubled: \"\\\\frac{a}{b}\"."
  ([s] (tex s {}))
  ([s {:keys [font-size color] :or {font-size 48 color :white} :as opts}]
   (if (sequential? s)
     (let [whole (tex (apply str (interpose " " s)) opts)]
       (or (split-parts whole s) whole))
   (let [contours (contours-of s)
         em       (* 0.62 (/ font-size 48))                ; world units per em
         all      (mapcat :outline contours)
         [x0 x1]  (if (seq all) (apply (juxt min max) (map first all)) [0 0])
         [y0 y1]  (if (seq all) (apply (juxt min max) (map second all)) [0 0])
         cx       (/ (+ x0 x1) 2) cy (/ (+ y0 y1) 2)
         place    (fn [pts] (mapv (fn [[x y]] [(* em (- x cx)) (* em (- y cy))]) pts))
         glyphs   (mapv (fn [{:keys [outline holes]}]
                          (assoc (shapes/mobject (place outline) true
                                                 {:color color :fill-opacity 1 :stroke-width 1.5})
                                 :holes (mapv #(g/resample (mapv g/v3 (place %)) true 64) holes)))
                        contours)]
     (shapes/group glyphs (dissoc opts :color :font-size))))))

(def latex-logo
  "The LaTeX logo built from kerns, since MathJax has no \\LaTeX."
  "\\mathrm{L\\kern-.36em\\raise.21em{\\scriptstyle A}\\kern-.15em T\\kern-.1667em\\lower.5ex{E}\\kern-.125em X}")

(defn- text->tex [line]
  (let [pieces (clojure.string/split line #"\\LaTeX" -1)]
    (apply str (interpose latex-logo (map #(if (seq %) (str "\\text{" % "}") "") pieces)))))

(defn tex-text
  "Text set by LaTeX (Manim's Tex): (tex-text \"This is some \\\\LaTeX\"). \\\\ breaks
  lines (centred); $...$ is not supported, use `tex` for maths."
  ([s] (tex-text s {}))
  ([s opts]
   (let [lines (clojure.string/split s #"\s*\\\\\s*")]
     (tex (if (= 1 (count lines))
            (text->tex (first lines))
            (str "\\begin{array}{c}" (apply str (interpose "\\\\" (map text->tex lines))) "\\end{array}"))
          opts))))

(annotate/set-tex-fn! tex)
