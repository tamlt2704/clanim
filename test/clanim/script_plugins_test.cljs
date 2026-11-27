(ns clanim.script-plugins-test
  "Script commands from plugins (ds, hanzi) and Clojure blocks in the playground."
  (:require [cljs.test :refer [deftest is]]
            [clanim.anim :as a]
            [clanim.script :as script]
            [clanim.sandbox]
            [clanim.plugin.ds]
            [clanim.plugin.hanzi :as zh]
            [clanim.brand]))

(def zi (zh/data-map "目"))
(defn- mobs [sc t] (:mobs (a/state-at sc t)))
(defn- err [src] (:error (script/run src)))

(deftest arrays
  (let [sc (script/compile "array 3 1 2 as a\nswap a 0 and 1\nset a 2 to 9\nsort a")
        ms (mobs sc (:duration sc))
        by-index (into {} (for [[_ m] ms :when (= :a (get-in m [:ds :of]))] [(get-in m [:ds :index]) (get-in m [:ds :value])]))]
    (is (= {0 1 1 3 2 9} by-index) "swap, set, then sorted"))
  (is (re-find #"swap needs two positions" (err "array 1 2 3 as a\nswap a 0")))
  (is (re-find #"not an array" (err "circle as c\npointer j on c at 0"))))

(deftest stacks-graphs-trees-heaps
  (is (nil? (err "stack 1 2 as s\npush 3 onto s\npop s\nhighlight s 0")))
  (is (nil? (err "graph A-B 4, B-C, C->A as g\nhighlight g A\nhighlight g A-B\nconnect g A-C 2\nweight g A-B 1\nwalk g A B C\nunhighlight g A")))
  (is (nil? (err "tree as t:\n  A\n    B\n    C\nwalk t A C")))
  (is (re-find #"one top label" (err "tree as t:\n  A\n  B")))
  (is (nil? (err "heap 5 3 8 then pop, push 2 as h"))))

(deftest hiding-a-structure-hides-its-parts
  (let [sc (script/compile "array 1 2 3 as a\npointer j on a at 0\nhide everything")]
    (is (empty? (remove (fn [[k]] (#{"j"} (namespace k))) (mobs sc (:duration sc)))))))

(deftest chinese
  (let [sc (script/compile "picture eye as pic\nchange pic to 目 yellow\nwrite 目 at 3, 0 as mu\nhighlight mu stroke 1")]
    (is (= 5 (count (:children (get (mobs sc (:duration sc)) :mu)))) "目 has 5 strokes"))
  (is (re-find #"no picture for 'cat'" (err "picture cat")))
  (is (re-find #"no stroke data for 龘" (err "write 龘"))))

(deftest clojure-blocks-in-the-playground
  (let [sc (script/compile "circle as c\n```clojure\n(def k 2)\n```\n```clojure\n(play (shift :c [k 0 0]))\n(c2p (obj \"c\") [0 0])\n```")]
    (is (= 2 (first (:pos (get (mobs sc (:duration sc)) :c)))) "a def is seen by the next block"))
  (is (= 4 (:line (script/run "circle\n```clojure\n(play\n  (no-such-fn))\n```")))))

(deftest docs-examples-compile
  (doseq [src ["circle as c\nsquare as b\ntriangle as t\nchange c to star size 3 gold\nstar spinning\ngroup c, b and t as g\narrange g\nhighlight g\nbox g\nflash g\nwiggle g\nfocus g\nwave g\ncircle radius 2 as ring\ndot at 2, 0 as d\ntrace d\nmove d along ring\nhide d-path\nmove d to 1, 0 ease rush-into\nmove d to 0, 0 linear\nsquare as s1\nsquare as s2\narrange s1 and s2 in a column gap 0.5\ncode python at 0, 0.5 as f:\n  def double(x):\n      return x * 2      # comments are kept\n\nformula \"x^2\" as sq\nsay \"The derivative of [x squared] is [two x].\":\n  highlight sq\n  formula \"2x\" at 2, 0"
               "axes x from 0 to 4, y from 0 to 4\nplot f(x) = x\nvertical line to f at x = 2\nvertical line to f at x = 3 solid\ndot on f at x = 1 as p\nvertical line to p\nhorizontal line to p\nsweep f\ndot at 0, 0 as d\nmove d along f"
               "array 5 2 8 1 4 as a at 0, 1 size 1\nhighlight a 0 and 1 green\nunhighlight a 0 and 1\nswap a 0 and 3\nset a 2 to 7\nsort a\npointer j on a at 0\nmove j to 3\nstack 3 7 as s\npush 9 onto s\npop s\ngraph A-B 4, A-C 2, B-D as g\nhighlight g A\nhighlight g A-B\nconnect g C-D 3\nweight g A-B 9\nwalk g A C D\nheap 5 3 8 1 then pop, push 2 as h\ntree as t:\n  root\n    left\n      a\n      b\n    right\nwalk t root left b"
               "write 目 at 3, 0 stroke 0.4s size 3 as mu\ncharacter 目 at -3, 0\npicture eye as pic\nchange pic to 目 yellow\nhighlight mu stroke 2\nhide everything\nlesson 日"
               "title \"A sphere\"\n```clojure\n(set-camera {:phi (deg 70) :theta (deg -45) :projection :persp})\n(play {:run-time 2} (create :s (sphere {:radius 2 :color :blue})))\n(play {:run-time 3} (orbit-camera (deg 90)))\n(c2p (obj \"title\") [1 2])\n```\nhide title"]]
    (let [{:keys [error line]} (script/run src)]
      (is (nil? error) (str "line " line ": " error)))))

(deftest branding
  (let [intro (script/compile "text \"hi\" as hi\nwait 1")
        outro (script/compile "text \"bye\" as bye")
        main  (script/compile "circle as c\nwait 1")
        sc (clanim.brand/brand main {:intro intro :outro outro :watermark "my channel"})
        at (fn [t] (set (keys (mobs sc t))))]
    (is (< (js/Math.abs (- (:duration sc) (+ (:duration intro) (:duration main) (:duration outro)))) 1e-9))
    (is (contains? (at 1.5) :hi) "the intro plays first")
    (is (not (contains? (at (+ (:duration intro) 0.5)) :hi)) "the screen is cleared after the intro")
    (is (contains? (at (+ (:duration intro) 1.5)) :c))
    (is (contains? (at (- (:duration sc) 0.01)) :bye))
    (is (every? #(contains? (at %) clanim.brand/watermark-id) [0.5 3 (- (:duration sc) 0.01)]) "the watermark stays")))

(deftest chinese-templates
  (is (= [1 2 3 4 5] (map zh/tone ["mā" "má" "mǎ" "mà" "ma"])))
  (is (= 3 (zh/tone "ma3")))
  (is (= 2 (count (:children (zh/pinyin "shān shuǐ")))) "a syllable each")
  (let [sc (script/compile "write 目 at 3, 0 as mu\ncount strokes of mu\npinyin \"mù\" below mu as py")]
    (is (= 5 (count (:children (get (mobs sc (:duration sc)) :mu-numbers)))))
    (is (every? #(= 1 (:opacity %)) (:children (get (mobs sc (:duration sc)) :mu-numbers)))))
  (doseq [src ["compare 日 and 目" "radical 好" "write along 目" "quiz 目" "quiz 目 \"mù\" \"eye\""]]
    (is (nil? (err src)) src))
  (let [sc (script/compile "quiz 目\nclear")]
    (is (empty? (remove (fn [[k]] (namespace k)) (mobs sc (:duration sc)))) "clear removes every part of a template")))
