(ns clanim.cloud-test
  (:require [cljs.test :refer [deftest is]]
            [clanim.core :as m]
            [clanim.plugin.cloud :as cloud]))

(deftest scheduling
  (let [sc (m/scene (m/add :n (cloud/frame :node {:size [3.9 3.3]}))
                    (m/add :a (cloud/component :pod {:at [0 3]}))
                    (m/add :b (cloud/component :pod {:at [0 3]}))
                    (m/play (cloud/schedule :a :n))
                    (m/play (cloud/schedule :b :n)))
        st (m/state-at sc 2)
        pa (get-in st [:mobs :a :pos]) pb (get-in st [:mobs :b :pos])]
    (is (= :n (get-in st [:mobs :a :cloud :node])))
    (is (= 1 (get-in st [:mobs :b :cloud :slot])) "second pod takes the next slot")
    (is (< (first pa) (first pb)) "side by side")
    (is (< (second pa) 1.65) "inside the node")))

(deftest failure-and-links
  (let [sc (m/scene (m/add :u (cloud/component :user {:at [-3 0]}))
                    (m/add :p (cloud/component :pod {:at [3 0]}))
                    (cloud/link :l :u :p)
                    (m/play (cloud/fail :p))
                    (m/play (cloud/request [:u :p])))]
    (is (some? (get-in (m/state-at sc 1) [:mobs :p/failed])) "cross drawn")
    (is (some? (get-in (m/state-at sc 1) [:mobs :l])) "arrow between them")
    (is (some #(= "clanim.cloud" (namespace %)) (keys (:mobs (m/state-at sc 1.5)))) "request dot travelling")))
