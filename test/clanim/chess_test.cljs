(ns clanim.chess-test
  (:require [cljs.test :refer [deftest is]]
            [clanim.core :as m]
            [clanim.plugin.chess :as chess]))

(deftest fen
  (let [p (chess/parse-fen chess/start)]
    (is (= 32 (count p)))
    (is (= \K (p "e1")))
    (is (= \p (p "d7")))))

(deftest moves
  (let [sc  (m/scene (chess/setup chess/start)
                     (chess/moves chess/start ["e2e4" "d7d5" "e4d5" "e1g1"]))   ; capture, then castle
        end (:mobs (m/state-at sc 99))
        at  (fn [id] (vec (take 2 (:pos (end id)))))]
    (is (= (chess/square-center "d5") (at (chess/piece-id "e2"))) "pawn captured on d5")
    (is (nil? (end (chess/piece-id "d7"))) "captured pawn removed")
    (is (= (chess/square-center "g1") (at (chess/piece-id "e1"))) "king castled")
    (is (= (chess/square-center "f1") (at (chess/piece-id "h1"))) "rook moved with it")))

(deftest promotion
  (let [fen "8/P7/8/8/8/8/8/k6K w - - 0 1"
        sc  (m/scene (chess/setup fen) (chess/moves fen ["a7a8"]))]
    (is (= "\u2655" (:text (get-in (m/state-at sc 99) [:mobs (chess/piece-id "a7")]))) "becomes a white queen")))
