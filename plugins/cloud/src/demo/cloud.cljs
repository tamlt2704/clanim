(ns demo.cloud
  "Example for the cloud plugin: pods on an EKS cluster, a node failure, failover."
  (:require [clanim.core :refer [defscene]]
            [clanim.plugin.cloud :as cloud]))

(defscene eks
  (play (create :region (cloud/frame :region {:size [13.4 7.2] :at [0 -0.3] :label "AWS · eu-west-1"})))
  (play (create :cluster (cloud/frame :cluster {:size [9 4.4] :at [1.6 -1] :label "EKS cluster"})))
  (play (create :n1 (cloud/frame :node {:size [3.9 3.3] :at [-0.6 -1.3] :label "node-1 (EC2)"}))
        (create :n2 (cloud/frame :node {:size [3.9 3.3] :at [3.8 -1.3] :label "node-2 (EC2)"})))
  (play (fade-in :user (cloud/component :user {:at [-5.3 1.8]}))
        (fade-in :lb (cloud/component :lb {:at [-5.3 -1.3] :label "load balancer" :size [1.4 0.75]})))
  (cloud/link :l1 :user :lb)
  (play {:run-time 2 :rate :linear}
        (write :term (cloud/terminal ["kubectl apply -f web.yaml   # 3 replicas"] {:at [1.6 2.25] :font-size 20})))
  ;; three pods appear, the scheduler places them on the nodes
  (for [[i node] (map-indexed vector [:n1 :n2 :n1])
        :let [id (keyword (str "web" i))]]
    [(play {:run-time 0.4} (fade-in id (cloud/component :pod {:label (str "web-" i) :at [1.6 1.25]})))
     (play {:run-time 0.7} (cloud/schedule id node))])
  (cloud/link :l2 :lb :web0)
  (play {:run-time 1.4} (cloud/request [:user :lb :web0]))
  ;; node-1 fails: its pods are rescheduled on node-2, traffic follows
  (play (cloud/fail :n1))
  (play (cloud/schedule :web0 :n2) (cloud/schedule :web2 :n2))
  (play {:run-time 1.4} (cloud/request [:user :lb :web0]))
  (wait))
