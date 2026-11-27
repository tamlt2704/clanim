(ns clanim.tex-test
  (:require [cljs.test :refer [deftest is testing]]
            [clanim.svg :as svg]
            [clanim.tex :as tex]
            [clanim.layout]))

(deftest path-parsing
  (is (= [[[0 0] [10 0] [10 10]]] (svg/parse-path "M0 0 L10 0 L10 10 Z")))
  (is (= [[[0 0] [10 0] [10 10]]] (svg/parse-path "m0 0 l10 0 v10z")) "relative commands")
  (is (= 9 (count (first (svg/parse-path "M0 0 Q5 10 10 0")))) "quadratic flattened")
  (is (= [1 0 0 1 5 7] (svg/parse-transform "translate(5,7)")))
  (is (= [2 0 0 -2 10 0] (svg/parse-transform "translate(10 0) scale(2,-2)"))))

(deftest holes
  (let [outer [[0 0] [10 0] [10 10] [0 10]]
        hole  [[3 3] [3 6] [6 6] [6 3]]]                    ; opposite winding
    (is (= [{:outline outer :holes [hole]}] (svg/group-contours [outer hole])))))

(deftest tex-glyphs
  (let [cs (tex/glyph-contours "x^2")]
    (is (= 2 (count cs)) "x and 2"))
  (testing "o and 8 have holes"
    (is (= [1] (map (comp count :holes) (tex/glyph-contours "o"))))
    (is (= 2 (count (:holes (first (tex/glyph-contours "8")))))))
  (testing "fraction bar is a rect"
    (is (= 3 (count (tex/glyph-contours "\\frac{a}{b}")))))
  (let [m (tex/tex "e^{i\\pi}+1=0")]
    (is (= :group (:kind m)))
    (is (<= 6 (count (:children m))))
    (is (every? #(and (:closed %) (= 1 (:fill-opacity %))) (:children m)))
    (let [xs (mapcat #(map first (:points %)) (:children m))]
      (is (< (js/Math.abs (+ (apply min xs) (apply max xs))) 1e-3) "centred")
      (is (< 2 (- (apply max xs) (apply min xs)) 4) "about 3 units wide at font-size 48"))))

(deftest tex-parts
  (let [eq (tex/tex ["\\frac{d}{dx}f(x)g(x)=" "f(x)\\frac{d}{dx}g(x)" "+" "g(x)\\frac{d}{dx}f(x)"])
        l  (resolve 'clanim.layout/part)
        bx (resolve 'clanim.layout/bbox)]
    (is (= 4 (count (:children eq))) "one sub-group per part")
    (is (every? #(= :group (:kind %)) (:children eq)))
    (let [[[a0] [a1]] (@bx (@l eq 1)) [[b0] [b1]] (@bx (@l eq 3))]
      (is (< a1 b0) "part 1 is left of part 3"))))
