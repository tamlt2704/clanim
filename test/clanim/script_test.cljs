(ns clanim.script-test
  "The plain-text script language (clanim.script)."
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [clanim.anim :as a]
            [clanim.layout :as lay]
            [clanim.shapes :as s]
            [clanim.script :as script]))

(defn- f-of [src] (script/formula-fn (script/parse-formula src)))
(defn- near? [a b] (< (js/Math.abs (- a b)) 1e-6))
(defn- mob [sc t n] (get-in (a/state-at sc t) [:mobs (keyword n)]))
(defn- err [src] (script/run src))

(deftest formulas
  (testing "values"
    (is (near? 9 ((f-of "x^2") 3)))
    (is (near? 17 ((f-of "2x^3 + 1") 2)))
    (is (near? -9 ((f-of "-x^2") 3)))
    (is (near? 0.25 ((f-of "2^-2") 0)))
    (is (near? 12 ((f-of "x(x+1)") 3)))
    (is (near? 1 ((f-of "sin(pi/2)") 0)))
    (is (near? 3 ((f-of "|x|") -3)))
    (is (near? 2 ((f-of "sqrt(x)") 4)))
    (is (near? 6 ((f-of "3sin(x) + 6") 0)))
    (is (near? 2 ((f-of "(x+1)/2") 3))))
  (testing "LaTeX"
    (is (= "\\frac{x^{2}}{2} + 1" (script/formula-tex (script/parse-formula "x^2/2 + 1"))))
    (is (= "2 x^{3}" (script/formula-tex (script/parse-formula "2x^3"))))
    (is (= "\\sqrt{x + 1}" (script/formula-tex (script/parse-formula "sqrt(x+1)"))))
    (is (= "\\left(x - 2\\right)^{2}" (script/formula-tex (script/parse-formula "(x - 2)^2"))))
    (is (= "3 \\sin\\left(x\\right)" (script/formula-tex (script/parse-formula "3sin(x)")))))
  (testing "mistakes"
    (is (thrown-with-msg? js/Error #"unknown name 'y'" (script/parse-formula "y + 1")))
    (is (thrown-with-msg? js/Error #"not closed" (script/parse-formula "(x + 1")))
    (is (thrown-with-msg? js/Error #"needs brackets" (script/parse-formula "sin x")))))

(deftest lines-run-in-order
  (let [sc (script/compile "circle as c\nwait 2\nsquare as s over 0.5")]
    (is (near? 3.5 (:duration sc)))
    (is (mob sc 1.5 "c"))
    (is (nil? (mob sc 1.5 "s")))
    (is (mob sc 3.5 "s"))))

(deftest together-and-at
  (let [sc (script/compile "circle as a\nsquare as b\ntogether over 2s:\n  move a to 3, 0\n  move b by 0, 2\nat 10s: hide everything")]
    (is (near? 10.7 (:duration sc)) "1 + 1 + 2, then a wait until 10 s, then a 0.7 s hide")
    (is (near? 3 (first (:pos (mob sc 4 "a")))))
    (is (near? 2 (second (lay/center (mob sc 4 "b")))))
    (is (mob sc 9.9 "a"))
    (is (empty? (:mobs (a/state-at sc 10.7))))))

(deftest at-too-early
  (is (= 2 (:line (err "circle\nat 0.5s: hide everything"))))
  (is (re-find #"too early" (:error (err "circle\nat 0.5s: hide everything")))))

(deftest axes-coordinates
  (let [sc (script/compile "axes x from 0 to 10, y from 0 to 5\ndot at 10, 5 as p")
        p  (mob sc 2 "p")]
    (is (near? 5.5 (first (:pos p))) "x = 10 is the right end of 11 units wide axes")
    (is (near? 2.6 (second (:pos p))) "y = 5 is the top of 6 units tall axes centred at -0.4")))

(deftest dot-on-a-graph-follows-its-x
  (let [sc (script/compile "axes x from -1 to 5, y from -1 to 6\nplot f(x) = x^2/4\ndot on f at x = 0 as p\nlabel p \"P\"\ntangent to f at p\nmove p to x = 4 over 2s")
        end (:duration sc)
        p   (mob sc end "p")
        ax  (s/axes {:x [-1 5] :y [-1 6] :x-length 11 :y-length 6 :at [0 -0.4]})
        [ex ey] (s/c2p ax [4 4])]
    (is (near? ex (first (:pos p))))
    (is (near? ey (second (:pos p))))
    (testing "the tangent moves with the dot and has the slope of f"
      (let [t (mob sc end "tangent1")
            [[x0 y0] [x1 y1]] [(first (:points t)) (last (:points t))]
            slope-screen (/ (- y1 y0) (- x1 x0))
            units (/ (/ 6 7) (/ 11 6))]                       ; screen y per screen x for axes units
        (is (near? ex (first (:pos t))))
        (is (< (js/Math.abs (- slope-screen (* 2 units))) 1e-3) "f'(4) = 2")))
    (testing "the label follows"
      (is (< (- ex 0.1) (first (lay/center (mob sc end "p-label"))))))))

(deftest change-morphs-the-same-object
  (let [sc (script/compile "formula \"a^2\" as eq\nchange eq to \"b^2 + c\"")
        before (count (:children (mob sc 1.4 "eq")))
        after  (count (:children (mob sc 3 "eq")))]
    (is (< before after))
    (is (near? 3 (:duration sc)))))

(deftest change-plot-keeps-brackets
  (let [sc (script/compile "plot f(x) = x\nchange f to f(x) = (x - 1)^2")]
    (is (some? (mob sc (:duration sc) "f")))))

(deftest auto-axes-and-names
  (let [sc (script/compile "plot y = x^2\nplot y = x\nhighlight f and g\nhighlight it")]
    (is (mob sc 0.5 "axes") "plot makes axes when there are none")
    (is (mob sc (:duration sc) "g"))))

(deftest helpful-errors
  (is (= {:error "I don't know 'cirlce'. Did you mean 'circle'?" :line 2} (err "title \"x\"\ncirlce")))
  (is (re-find #"nothing called 'q'.*made so far: c" (:error (err "circle as c\nhighlight q"))))
  (is (re-find #"not a colour" (:error (err "circle color blu"))))
  (is (re-find #"can't be used with text" (:error (err "text \"hi\" radius 2"))))
  (is (re-find #"sits on a graph" (:error (err "plot f(x) = x\ndot on f at x = 1 as p\nmove p to 2, 2"))))
  (is (= 3 (:line (err "circle\ntogether:\n  wait 1")))))

(deftest comments-colours-and-quotes
  (let [sc (script/compile "# a comment\ncircle #FF0000 as c   # red\ntext \"say # hi\" as t")]
    (is (= "say # hi" (:text (mob sc 2 "t"))))
    (is (near? 1 (first (:stroke-color (mob sc 2 "c")))))))

(deftest say-narrates
  (let [sc (script/compile "circle as c\nsay \"Hello there, this is a circle.\"\ntogether:\n  say \"Now it moves.\"\n  move c to 3, 0")
        voices (keep :voice (:steps sc))]
    (is (= 2 (count voices)))
    (is (near? 3 (first (:pos (mob sc (:duration sc) "c")))))))

(deftest script-or-clojure
  (is (script/script? "title \"hi\""))
  (is (script/script? "# comment\ncircle"))
  (is (not (script/script? "(scene (play))")))
  (is (not (script/script? ";; clojure\n(scene)"))))

(deftest plot-label-follows-change
  (let [sc (script/compile "axes x from -3 to 3, y from -2 to 4\nplot f(x) = x^2\nlabel f\nchange f to f(x) = x^3")
        glyph (fn [t] (:points (last (:children (mob sc t "f-label")))))]
    (is (some? (glyph 4.4)))
    (is (not= (glyph 4.4) (glyph (:duration sc))) "the exponent 2 became a 3")))

(deftest plots-stay-inside-the-axes
  (let [sc (script/compile "axes x from 0 to 5, y from 0 to 6\nplot f(x) = x^2")
        f  (mob sc 5 "f")
        top (+ (second (:pos f)) (apply max (map second (:points f))))]
    (is (< top 2.75) "x^2 stops near y = 6, the top of the axes (screen y 2.6)")))

(deftest docs-examples-compile
  (doseq [src ["title \"Area under a curve\"\naxes x from 0 to 5, y from 0 to 6\nplot f(x) = x^2/4 + 1\nlabel f\nrectangles under f from 1 to 4 width 0.5 as r\nsay \"We can estimate.\"\nchange r width 0.1\ntogether:\n  hide r\n  area under f from 1 to 4"
               "axes x -1..5 y 0..10 plain\nplot f(x) = x^2 - 2x\nplot g(x) = 1/x from 0.2 to 5 red\nlabel f \"f\"\ndot on f at x = 1 as p\nlabel p \"P\"\ntangent to f at p\ntangent to f at x = 2\nmove p to x = 4\narea between f and g from 1 to 2\nchange f to f(x) = x^3\nplot y = sin(x)\nplot h(x) = 3sin(x) + |x| - sqrt(abs(x)) + e^-x + ln(x+2) + 2pi"
               "grid\ntitle \"Pythagoras\"\ntext \"Hello\" at top-left size 32\nformula \"a^2 + b^2 = c^2\" as eq\nchange eq to \"c = 5\"\nbrace eq below \"sum\"\ncircle at 1, 2 radius 1.5 blue filled as c\nsquare size 2\nrectangle width 4 height 2\ntriangle size 3\nstar\ndot at 2, 3 yellow\npolygon 0,0 4,0 4,3 filled\nline from 0,0 to 3,4\nline from 0,0 to 3,-4 dashed\narrow from 0,0 to 3,4\nvector 3, 1\nmove c to 2, 1\nmove c by 1, 0\nmove c to top\nmove c below eq over 2s\nscale c 2\nrotate c 90\ncolor c red\nhighlight c\nbox c\nflash c\nwiggle c\nhide c\nshow c slowly\nhide eq and c\nwait 2\nat 60s: hide everything\nat 62s:\n  say \"Thanks!\"\nclear"]]
    (let [{:keys [error line]} (script/run src)]
      (is (nil? error) (str "line " line ": " error)))))

;; --- features added for the examples ----------------------------------------------------
(deftest shapes-change-into-shapes
  (let [sc (script/compile "circle as c at 2, 1\nchange c to square size 3 green")
        c  (mob sc (:duration sc) "c")]
    (is (near? 3 (lay/width c)))
    (is (near? 2 (first (lay/center c))) "keeps its place")
    (is (near? 1 (second (lay/center c))))))

(deftest group-and-arrange
  (let [sc (script/compile "circle radius 0.5 as a\nsquare size 1 as b\narrange a and b in a row gap 1\ngroup a and b as g\nmove g by 0, 2")
        end (a/state-at sc (:duration sc))]
    (is (nil? (get-in end [:mobs :a])) "a is now inside g")
    (is (= 2 (count (:children (get-in end [:mobs :g])))))
    (is (near? 2 (second (lay/center (get-in end [:mobs :g])))))
    (is (near? 3 (lay/width (get-in end [:mobs :g]))) "1 + gap 1 + 1"))
  (is (re-find #"in a row, or in a column" (:error (err "circle as a\nsquare as b\narrange a and b in a pile")))))

(deftest vertical-line-follows-a-dot
  (let [sc (script/compile "axes x from 0 to 4, y from 0 to 4\nplot f(x) = x\ndot on f at x = 1 as p\nvertical line to p\nmove p to x = 3")
        l  (mob sc (:duration sc) "vline1")
        [x0] (s/c2p (s/axes {:x [0 4] :y [0 4] :x-length 11 :y-length 6 :at [0 -0.4]}) [3 0])]
    (is (< (js/Math.abs (- x0 (first (lay/center l)))) 0.05))))

(deftest trace-and-move-along
  (let [sc (script/compile "circle radius 2 as ring\ndot at 2, 0 as d\ntrace d\nmove d along ring over 2s\nhide d-path")
        t  (- (:duration sc) 0.8)]
    (is (some? (mob sc t "d-path")) "the trail is drawn")
    (is (< (js/Math.abs (- 2 (first (:pos (mob sc t "d"))))) 0.05) "back where it started")
    (is (nil? (mob sc (:duration sc) "d-path")) "hide removes the trail")))

(deftest say-with-brackets
  (let [sc (script/compile "formula \"x^2\" as sq\nsay \"The derivative of [x squared] is [two x].\":\n  highlight sq\n  formula \"2x\" at 2, 0 as d")]
    (is (some :voice (:steps sc)))
    (is (some? (mob sc (:duration sc) "d"))))
  (is (re-find #"2 \[bracketed\] parts but 1 indented action"
               (:error (err "circle as c\nsay \"[a] and [b]\":\n  highlight c")))))

(deftest code-blocks-keep-their-lines
  (let [sc (script/compile "code python as c:\n  def f(x):\n      return x  # comment\n\ntext \"after\" as t")]
    (is (= "def f(x):\n    return x  # comment" (:code (mob sc (:duration sc) "c"))))
    (is (some? (mob sc (:duration sc) "t")) "the script goes on after the block")))

(deftest easing-and-entrances
  (let [sc (script/compile "circle as c\nmove c to 4, 0 over 2s linear\nsquare as s spinning")]
    (is (near? 2 (first (:pos (mob sc 2 "c")))) "linear: half way at half time")
    (is (= :linear (get-in sc [:steps 1 :anims 0 :rate]))))
  (is (re-find #"not an easing" (:error (err "circle as c\nmove c to 1, 0 ease wobbly")))))

(deftest compiled-clojure-blocks
  (let [sc (script/compile "circle as c\n```clojure\n(clanim.anim/play (clanim.anim/shift :c [3 0 0]))\n```\nwait 1"
                           {:blocks [(fn [obj] (is (some? (obj "c"))) [(a/play (a/shift :c [3 0 0]))])]})]
    (is (near? 3 (first (:pos (mob sc (:duration sc) "c")))) "the block moves the script's c")
    (is (near? 3 (:duration sc))))
  (is (re-find #"not closed" (:error (err "circle\n```clojure\n(play)")))))

(deftest formats
  (let [sc (script/compile "format vertical\ntitle \"Tall\"\ncircle as c\nmove c to top")]
    (is (= :vertical (:format sc)))
    (is (near? (- (/ (* 8 (/ 16 9)) 2) 0.7) (second (:pos (mob sc 1 "title")))) "the title sits at the top of a tall frame")
    (is (< 5 (second (lay/center (mob sc (:duration sc) "c")))) "top is higher in a vertical frame")
    (is (= :landscape @lay/current-format) "the format is put back after compiling"))
  (is (= :landscape (:format (script/compile "circle"))))
  (is (re-find #"first line" (:error (err "circle\nformat square")))))

(deftest early-maths
  (let [sc (script/compile "number line from 0 to 10\ndot at 10, 0 as d")]
    (is (near? 5 (first (:pos (mob sc (:duration sc) "d")))) "10 is the right end of a 10 long line"))
  (let [sc (script/compile "number line from 0 to 10\nclear\ndot at 1, 0 as d")]
    (is (near? 1 (first (:pos (mob sc (:duration sc) "d")))) "after clear, positions are on the screen again"))
  (let [sc (script/compile "fraction 3/4 as f\nchange f to 1/2 bar")
        f (mob sc (:duration sc) "f")]
    (is (= 2 (count (:children f))))
    (is (= [0.85 0] (map :fill-opacity (:children f)))))
  (let [sc (script/compile "bar chart A 3, B 6 as c\nchange c to A 6, B 3")
        [a b] (:children (mob sc (:duration sc) "c"))]
    (is (near? (lay/height a) 4) "A is now the tallest")
    (is (near? (lay/height b) 2)))
  (is (re-find #"more than a whole" (:error (err "fraction 5/4")))))
