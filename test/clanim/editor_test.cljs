(ns clanim.editor-test
  "Playground editor logic that runs without a browser page."
  (:require [cljs.test :refer [deftest is]]
            [clojure.string :as str]
            [clanim.editor :as editor]
            [clanim.script :as script]
            [clanim.sandbox :as sandbox]
            [clanim.playground]
            [clanim.inspector]))

(deftest highlighting
  (let [[l1 l2 l3] (editor/highlight-lines "circle red as c   # a comment\ntext \"hi <b>\" at 2, 3\nmove c by 1, 0")]
    (is (str/includes? l1 "<span class=\"t-kw\">circle</span>") "the verb")
    (is (str/includes? l1 "<span class=\"t-sym\">c</span>") "the name after as")
    (is (str/includes? l1 "<span class=\"t-comment\"># a comment</span>"))
    (is (str/includes? l2 "<span class=\"t-string\">\"hi &lt;b>\"</span>") "text is escaped")
    (is (str/includes? l2 "<span class=\"t-num\">2</span>"))
    (is (= 1 (count (re-seq #"t-kw" l3))) "only the first word is a verb"))
  (let [[l1] (editor/highlight-lines "(play (create :c (circle))) ; go")]
    (is (str/includes? l1 "<span class=\"t-fn\">play</span>"))
    (is (str/includes? l1 "<span class=\"t-sym\">:c</span>"))
    (is (str/includes? l1 "<span class=\"t-comment\">; go</span>")))
  (let [ls (editor/highlight-lines "title \"x\"\n```clojure\n(play (wait 1))\n```")]
    (is (str/includes? (nth ls 2) "t-fn") "Clojure blocks in a script are highlighted as Clojure"))
  (is (str/includes? (first (editor/highlight-lines "circle #FF0000")) "#FF0000")
      "a colour code is not a comment"))

(deftest script-line-times
  (let [{:keys [lines]} (script/compile "circle as c\nwait 2\ntogether:\n  move c to 1, 0\n  color c red\nat 10s: hide c")]
    (is (= {1 0 2 1 3 3 4 3 5 3 6 10} (update-vals lines #(js/Math.round %))) "an at line starts at its time")))

(deftest vocabulary
  (let [{:keys [verbs options]} (script/vocabulary)]
    (is (some #{"highlight"} verbs))
    (is (some #{"array"} verbs) "plugin commands are included")
    (is (some #{"over"} options))))

(deftest repl-sees-the-last-run
  (sandbox/run "(def k 41) (scene (play (create :c (circle))))")
  (is (= 42 (:value (sandbox/repl-eval "(inc k)"))))
  (is (= "hi\n" (:out (sandbox/repl-eval "(println \"hi\")"))))
  (is (some? (:scene (sandbox/repl-eval "(scene (wait 1))"))))
  (is (:error (sandbox/repl-eval "(no-such)"))))

(deftest timeline-helpers
  (let [with-duration @(resolve 'clanim.playground/with-duration)
        blocks @(resolve 'clanim.playground/timeline-blocks)]
    (is (= "wait 2.5" (with-duration "wait 1" 2.5)))
    (is (= "move c to 3, 0 over 2.0s" (with-duration "move c to 3, 0 over 1s" 2)))
    (is (= "circle as c over 0.8s # note" (with-duration "circle as c  # note" 0.8)) "before a comment")
    (is (= "together over 3.0s:" (with-duration "together:" 3)))
    (is (= [{:line 1 :lines [1] :start 0 :dur 1} {:line 2 :lines [2 3] :start 1 :dur 2}]
           (vec (blocks {1 0 2 1 3 1} 3))) "lines that start together share a block"))
  (doseq [[n t] (deref (resolve 'clanim.playground/templates))]
    (let [{:keys [error]} (if (script/script? t) (script/run t) (sandbox/run t))]
      (is (nil? error) (str n ": " error)))))

(deftest friendly-repl-errors
  (is (re-find #"put a space after \+, like \(\+ 1" (:error (sandbox/repl-eval "(+1 2)"))))
  (is (re-find #"must be a function" (:error (sandbox/repl-eval "((+ 1 2))"))))
  (is (re-find #"unknown name nope" (:error (sandbox/repl-eval "(nope 1)"))))
  (is (= 3 (:value (sandbox/repl-eval "(+ 1 2)")))))

(deftest repl-helpers
  (is (some #{"circle"} (:value (sandbox/repl-eval "(names)"))))
  (is (every? #(clojure.string/includes? % "circ") (:value (sandbox/repl-eval "(names \"circ\")"))))
  (is (some #(clojure.string/starts-with? % "ds/") (:value (sandbox/repl-eval "(names)"))) "plugins too")
  (is (map? (:value (sandbox/repl-eval "(objects)"))))
  (is (clojure.string/includes? (:out (sandbox/repl-eval "(help)")) "(objects)"))
  (let [out (:out (sandbox/repl-eval "(doc circle)"))]
    (is (clojure.string/includes? out "radius") "the docstring")
    (is (clojure.string/includes? out "Examples:") "and examples"))
  (is (clojure.string/includes? (:doc (meta #'clanim.core/circle)) "(circle {:radius 1.5"))
  (is (clojure.string/starts-with? (:doc (meta #'clanim.core/circle)) "(circle)  (circle {:radius})") "usage first")
  (is (clojure.string/includes? (:doc (meta #'clanim.core/axes)) "Coordinate axes") "the function's own docstring"))

(deftest heart-shape
  (let [h (clanim.core/heart {:size 3})]
    (is (:closed h))
    (is (< 2.9 (- (apply max (map first (:points h))) (apply min (map first (:points h)))) 3.1) ":size is its width"))
  (is (nil? (:error (script/run "heart red filled as h\nchange h to circle")))))

(deftest docs-show-both-styles
  (let [d (:doc (meta #'clanim.core/square))]
    (is (clojure.string/includes? d "Examples:\n  (square"))
    (is (clojure.string/includes? d "In a script:\n  square size 2")))
  (doseq [[sym v] (ns-publics 'clanim.core)
          :let [[_ scr] (clojure.string/split (or (:doc (meta v)) "") #"\n\nIn a script:\n" 2)]
          :when scr
          ex (clojure.string/split scr #"\n\n")]
    (let [src (clojure.string/join "\n" (map #(clojure.string/replace % #"^  " "") (clojure.string/split-lines ex)))
          {:keys [error line]} (script/run src)]
      (is (nil? error) (str sym " script example, line " line ": " error "\n" src)))))

(deftest inspector
  (let [sc (script/compile "title \"T\"\ncircle radius 1 at 2, 0 as c\nsquare size 4 as big\nmove c to 3, 1")
        st (clanim.anim/state-at sc (:duration sc))]
    (is (= {"title" 1 "c" 2 "big" 3} (:objects sc)) "each object remembers the line that made it")
    (is (= :c (clanim.inspector/pick st [3 1])) "the circle")
    (is (= :big (clanim.inspector/pick st [-1.5 -1.5])) "the square, where the circle isn't")
    (is (nil? (clanim.inspector/pick st [6 -3.5])))
    (is (some #(= ["at" "3.00, 1.00"] %) (clanim.inspector/describe :c (get-in st [:mobs :c]))))))
