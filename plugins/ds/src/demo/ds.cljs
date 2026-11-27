(ns demo.ds
  "Examples for the data-structures plugin."
  (:require [clanim.core :refer [defscene]]
            [clanim.plugin.ds :as ds]))

(defscene ds-array
  (play (write :title (title "Bubble sort" {:font-size 40})))
  (ds/array :a [5 2 8 1 4] {:at [0 0] :cell 1})
  (ds/pointer :i :a 0 "j")
  ;; plain Clojure works out the swaps; the plugin animates them
  (let [v (atom [5 2 8 1 4])]
    (for [pass (range 4) j (range (- 4 pass))]
      (let [swap? (> (@v j) (@v (inc j)))]
        (when swap? (swap! v assoc j (@v (inc j)) (inc j) (@v j)))
        [(play {:run-time 0.3} (ds/move-pointer :i j) (ds/highlight :a j) (ds/highlight :a (inc j)))
         (when swap? (play {:run-time 0.5} (ds/swap :a j (inc j))))
         (play {:run-time 0.2} (ds/unhighlight :a j) (ds/unhighlight :a (inc j)))])))
  (play (ds/highlight :a 0 {:color :green}) (ds/highlight :a 1 {:color :green}) (ds/highlight :a 2 {:color :green})
        (ds/highlight :a 3 {:color :green}) (ds/highlight :a 4 {:color :green})))

(defscene ds-stack
  (play (write :title (title "Stack" {:font-size 40})))
  (ds/stack :s [3 7])
  (play (ds/push :s 1))
  (play (ds/push :s 9))
  (play (ds/highlight :s 3))
  (play (ds/pop :s))
  (play (ds/pop :s))
  (wait 0.5))

(defscene ds-heap
  (play (write :title (title "Min-heap: push 5 3 8 1 6, then pop" {:font-size 34})))
  (ds/heap :h [5 3 8 1 6] [[:pop] [:push 2]] {:at [0 2]})
  (wait))

(defscene ds-tree
  (ds/tree :t [:A [:B [:D] [:E]] [:C [:F] [:G]]] {:at [0 2.6] :dx 1.3 :dy 1.6})
  (play (ds/highlight-node :t :A))
  (ds/traverse :t [:A :B :E] {:color :orange})
  (ds/traverse :t [:A :C :G] {:color :teal})
  (wait))

(defscene ds-graph
  (ds/graph :g {:nodes {:A [-4 1] :B [-1.5 2.5] :C [-1.5 -1] :D [1.5 2] :E [1.5 -1.5] :F [4 0.5]}
                :edges [[:A :B 4] [:A :C 2] [:B :D 5] [:C :E 3] [:C :B 1] [:D :F 2] [:E :F 6]]})
  (play (ds/highlight-node :g :A))
  (play (ds/show-edge :g :E :D 1))                          ; a new edge with a weight
  (play (ds/set-weight :g :E :F 9))                         ; change a weight
  (ds/traverse :g [:A :C :E :D :F])                         ; the path, node by node
  (play (ds/highlight-node :g :F {:color :red}))
  (wait))
