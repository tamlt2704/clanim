(ns clanim.ds-test
  (:require [cljs.test :refer [deftest is testing]]
            [clanim.core :as m]
            [clanim.plugin.ds :as ds]))

(defn at [sc t id] (vec (take 2 (get-in (m/state-at sc t) [:mobs id :pos]))))
(defn idx [sc t id] (get-in (m/state-at sc t) [:mobs id :ds :index]))

(deftest array-swap
  (let [sc (m/scene (ds/array :a [5 2 8] {:at [0 0] :cell 1})
                    (m/play (ds/swap :a 0 2))
                    (m/play (ds/swap :a 0 1)))]          ; index 0 now holds the old index-2 element
    (is (= [-1 0] (at sc 0 :a/e0)))
    (is (= [1 0] (at sc 1 :a/e0)) "element 0 moved to slot 2")
    (is (= 2 (idx sc 1 :a/e0)))
    (is (= [0 0] (at sc 2 :a/e2)) "the second swap moved the element now at index 0")
    (is (> (second (at sc 0.5 :a/e0)) 0) "it arcs over")))

(deftest highlights
  (let [sc (m/scene (ds/array :a [1 2]) (m/play (ds/highlight :a 1)))]
    (is (= (m/rgb :yellow) (get-in (m/state-at sc 1) [:mobs :a/e1 :children 0 :fill-color])))))

(deftest stacks
  (let [sc (m/scene (ds/stack :s [3]) (m/play (ds/push :s 7)) (m/play (ds/pop :s)) (m/play (ds/pop :s)))]
    (is (some? (get-in (m/state-at sc 1) [:mobs :s/e1])) "pushed")
    (is (nil? (get-in (m/state-at sc 2) [:mobs :s/e1])) "popped")
    (is (nil? (get-in (m/state-at sc 3) [:mobs :s/e0])) "popped the first one too")
    (is (= 0 (get-in (m/state-at sc 3) [:mobs :s :ds :n])))))

(deftest graphs
  (let [sc (m/scene (ds/graph :g {:nodes [:A :B :C] :edges [[:A :B 4]]})
                    (m/play (ds/show-edge :g :C :B 2))
                    (m/play (ds/set-weight :g :A :B 9))
                    (ds/traverse :g [:A :B :C]))
        end (:mobs (m/state-at sc 99))]
    (is (some? (end (ds/edge-id :g :B :C false))) "edge added (undirected id is sorted)")
    (is (= "9" (:text (end :g/edge-A-B-w))) "weight changed")
    (is (= (m/rgb :green) (get-in end [(ds/node-id :g :C) :children 0 :fill-color])) "traversed to C")))

(deftest heaps
  (let [sc  (m/scene (ds/heap :h [5 3 8 1] [[:pop]]))
        end (:mobs (m/state-at sc 99))
        root-y (apply max (keep (fn [[k mb]] (when (= "h" (namespace k)) (when (= :group (:kind mb)) (second (:pos mb))))) end))
        at-root (some (fn [[k mb]] (when (and (= :group (:kind mb)) (= root-y (second (:pos mb)))) mb)) end)]
    (is (nil? (end :h/v3)) "1 (the minimum) was popped")
    (is (= "3" (get-in at-root [:children 1 :text])) "3 is the new root")))

(deftest trees
  (let [sc (m/scene (ds/tree :t [:A [:B] [:C]]))
        p  (fn [k] (get-in (m/state-at sc 0) [:mobs (ds/node-id :t k) :pos]))]
    (is (> (second (p :A)) (second (p :B))) "children below")
    (is (< (first (p :B)) (first (p :A)) (first (p :C))) "parent centred over its children")))
