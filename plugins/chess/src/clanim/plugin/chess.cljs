(ns clanim.plugin.chess
  "Chess for clanim: a board, pieces from a FEN position, and animated moves.

    (:require [clanim.plugin.chess :as chess])

    (defscene opening
      (chess/setup chess/start)                       ; board + pieces
      (chess/moves chess/start [\"e2e4\" \"e7e5\" \"g1f3\" \"b8c6\" \"f1b5\"]))

  Pieces are mobjects with ids :piece-<square> from the starting position, so
  you can also animate them yourself: (indicate (chess/piece-id \"e1\")).
  Options (all functions): :size (board width, default 6), :at [x y],
  :light / :dark square colours, :coords true for a-h / 1-8 labels."
  (:require [clojure.string :as str]
            [clanim.core :as m]))

(def start "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1")

(def ^:private defaults {:size 6 :at [0 0] :light "#EEEED2" :dark "#769656" :coords true})

(def ^:private glyphs
  {\K "\u2654" \Q "\u2655" \R "\u2656" \B "\u2657" \N "\u2658" \P "\u2659"
   \k "\u265A" \q "\u265B" \r "\u265C" \b "\u265D" \n "\u265E" \p "\u265F"})

(defn square-center
  "Scene point at the centre of a square like \"e4\"."
  ([sq] (square-center sq {}))
  ([sq opts]
   (let [{:keys [size at]} (merge defaults opts)
         cell (/ size 8)
         file (- (int (.charCodeAt sq 0)) 97)
         rank (dec (js/parseInt (subs sq 1)))]
     [(+ (first at) (* cell (- file 3.5))) (+ (second at) (* cell (- rank 3.5)))])))

(defn board
  "The 64 squares (and optional coordinates) as one group."
  ([] (board {}))
  ([opts]
   (let [{:keys [size light dark coords] :as o} (merge defaults opts)
         cell (/ size 8)
         sqs  (for [f (range 8) r (range 8)]
                (m/square {:side cell :at (square-center (str (char (+ 97 f)) (inc r)) o)
                           :color (if (even? (+ f r)) dark light) :fill-opacity 1 :stroke-width 0}))
         labels (when coords
                  (concat
                   (for [f (range 8)]
                     (m/text (str (char (+ 97 f))) {:font-size 22 :color :grey
                                                    :at (mapv + (square-center (str (char (+ 97 f)) 1) o) [0 (* -0.7 cell)])}))
                   (for [r (range 8)]
                     (m/text (str (inc r)) {:font-size 22 :color :grey
                                            :at (mapv + (square-center (str "a" (inc r)) o) [(* -0.75 cell) 0])}))))]
     (m/group (concat sqs labels)))))

(defn parse-fen
  "FEN -> {\"e1\" \\K, ...} (only the piece placement field is used)."
  [fen]
  (into {}
        (for [[ri row] (map-indexed vector (str/split (first (str/split fen #" ")) #"/"))
              :let [rank (- 8 ri)]
              [file c] (loop [cs (seq row) file 0 out []]
                         (if-let [c (first cs)]
                           (if (re-matches #"\d" (str c))
                             (recur (rest cs) (+ file (js/parseInt (str c))) out)
                             (recur (rest cs) (inc file) (conj out [file c])))
                           out))]
          [(str (char (+ 97 file)) rank) c])))

(defn piece-id
  "Id of the piece that started on `sq`: :piece-e2."
  [sq]
  (keyword (str "piece-" sq)))

(defn piece
  "A piece mobject: c is a FEN letter (K Q R B N P white, lower case black)."
  ([c sq] (piece c sq {}))
  ([c sq opts]
   (let [{:keys [size] :as o} (merge defaults opts)]
     (m/text (glyphs c) {:font-size (* 0.95 (/ size 8) 80) :color "#111111"
                         :at (square-center sq o) :z 1}))))

(defn setup
  "Steps that show the board and the pieces of a FEN position."
  ([fen] (setup fen {}))
  ([fen opts]
   [(m/add :board (board opts))
    (for [[sq c] (parse-fen fen)] (m/add (piece-id sq) (piece c sq opts)))]))

(defn moves
  "Steps that play moves like \"e2e4\" from a FEN position: the piece slides
  over, a captured piece fades out. Castling moves the rook too. Pawns that
  reach the last rank become queens (or the letter after the move: \"e7e8n\")."
  ([fen mvs] (moves fen mvs {}))
  ([fen mvs {:keys [run-time] :or {run-time 0.8} :as opts}]
   (let [occupant (into {} (for [[sq _] (parse-fen fen)] [sq (piece-id sq)]))
         letters  (parse-fen fen)]
     (loop [[mv & more] mvs occ occupant lt letters steps []]
       (if-not mv
         steps
         (let [from (subs mv 0 2) to (subs mv 2 4) promo (get mv 4)
               id   (occ from) victim (occ to)
               c    (lt from)
               castle (when (and (#{\K \k} c) (= 2 (js/Math.abs (- (.charCodeAt to 0) (.charCodeAt from 0)))))
                        (let [r (subs from 1)] (if (= \g (first to)) [(str "h" r) (str "f" r)] [(str "a" r) (str "d" r)])))
               promote (when (and (#{\P \p} c) (#{"1" "8"} (subs to 1)))
                         (let [q (or promo \q)] (if (= c \P) (first (str/upper-case q)) (first (str/lower-case q)))))
               step (m/play {:run-time run-time}
                            (m/move-to id (square-center to opts))
                            (when victim (m/fade-out victim))
                            (when castle (m/move-to (occ (first castle)) (square-center (second castle) opts))))
               step (update step :anims #(vec (remove nil? %)))
               occ' (cond-> (-> occ (dissoc from) (assoc to id))
                      castle (-> (dissoc (first castle)) (assoc (second castle) (occ (first castle)))))
               lt'  (cond-> (-> lt (dissoc from) (assoc to (or promote c)))
                      castle (-> (dissoc (first castle)) (assoc (second castle) (lt (first castle)))))]
           (recur more occ' lt'
                  (cond-> (conj steps step)
                    promote (conj (m/play {:run-time 0.4} (m/transform id (piece promote to opts))))))))))))

(m/register-plugin! 'clanim.plugin.chess
                    {'start start 'board board 'square-center square-center 'parse-fen parse-fen
                     'piece-id piece-id 'piece piece 'setup setup 'moves moves})
