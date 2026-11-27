(ns demo.algo
  "Examples for the algorithms plugin (with the ds plugin)."
  (:require [clanim.core :refer [defscene]]
            [clanim.plugin.algo :as algo]
            [clanim.plugin.ds :as ds]))

(def binary-search-src
  "def search(nums, target):
    lo, hi = 0, len(nums) - 1
    while lo <= hi:
        mid = (lo + hi) // 2
        if nums[mid] == target:
            return mid
        if nums[mid] < target:
            lo = mid + 1
        else:
            hi = mid - 1
    return -1")

(defscene binary-search
  (play (write :title (title "704. Binary Search   target = 9" {:font-size 34})))
  (algo/code-panel :code binary-search-src {:at [-3.6 -0.6] :font-size 18})
  (ds/array :a [-1 0 3 5 9 12] {:at [2.6 0.8] :cell 0.8})
  (algo/vars :v {:lo 0 :hi 5 :mid "-"} {:at [2.2 -1.4]})
  ;; plain Clojure runs the search and emits one step per line it executes
  (let [nums [-1 0 3 5 9 12] target 9]
    (loop [lo 0 hi 5 steps [(algo/step :code 2)]]
      (let [steps (conj steps (algo/step :code 3))]
        (if (> lo hi)
          steps
          (let [mid (quot (+ lo hi) 2)
                steps (conj steps (algo/step :code 4 (algo/set-var :v :mid mid) (ds/highlight :a mid)))
                steps (conj steps (algo/step :code 5))]
            (cond
              (= (nums mid) target) (conj steps (algo/step :code 6 (ds/highlight :a mid {:color :green})))
              (< (nums mid) target) (recur (inc mid) hi (conj steps (algo/step :code 7)
                                                              (algo/step :code 8 (algo/set-var :v :lo (inc mid)) (ds/unhighlight :a mid))))
              :else (recur lo (dec mid) (conj steps (algo/step :code 7) (algo/step :code 10 (algo/set-var :v :hi (dec mid))
                                                                                           (ds/unhighlight :a mid))))))))))
  (wait))

(def walls #{[1 1] [1 2] [1 3] [3 3] [3 4] [3 5] [2 5] [0 5] [4 1]})

(defscene bfs-grid
  (play (write :title (title "BFS: shortest path on a grid" {:font-size 34})))
  (algo/grid :g 6 8 {:cell 0.8 :at [0 -0.5] :walls walls :labels {[0 0] "S" [5 7] "G"}})
  (algo/bfs :g 6 8 [0 0] [5 7] {:walls walls})
  (wait))
