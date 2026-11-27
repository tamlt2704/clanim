(ns demo.chess
  "Example for the chess plugin."
  (:require [clanim.core :refer [defscene]]
            [clanim.plugin.chess :as chess]))

(defscene chess-opening
  (play (write :title (title "Ruy Lopez" {:at [0 3.6] :font-size 40})))
  (chess/setup chess/start {:size 6 :at [0 -0.3]})
  (wait 0.5)
  (chess/moves chess/start ["e2e4" "e7e5" "g1f3" "b8c6" "f1b5" "a7a6" "b5c6" "d7c6" "e1g1"]
               {:size 6 :at [0 -0.3]})
  (play (indicate (chess/piece-id "e1")))
  (wait))
