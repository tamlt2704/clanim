(ns clanim.voice-test
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [clanim.core :as m]
            [clanim.voice :as v]))

(defn close? [a b] (< (js/Math.abs (- a b)) 1e-6))

(deftest durations
  (is (close? (+ 0.4 (/ 10 2.6)) (v/duration {:text "one two three four five six seven eight nine ten"})))
  (is (= 3 (v/duration {:text "anything" :dur 3})))
  (is (= "a b" (v/plain-text "a <bookmark mark='x'/> b"))))

(deftest voiceover-waits-for-the-narration
  (let [sc (m/scene (m/voiceover {:text "w w w w w w w w w w" :dur 4} (m/play (m/create :c (m/circle)))))]
    (is (= 4 (:duration sc)) "1 s of animation, padded to the 4 s narration")
    (is (= [{:text "w w w w w w w w w w" :dur 4 :start 0}] (v/narration sc)))
    (is (some? (get-in (m/state-at sc 2) [:mobs v/caption-id])) "caption shown while speaking")
    (is (nil? (get-in (m/state-at sc 4) [:mobs v/caption-id])) "and removed after")))

(deftest bookmarks
  (let [sc (m/scene (m/voiceover {:text "a b c d <bookmark mark='x'/> e f g h" :dur 4.4}
                                 (m/wait-until-bookmark "x")
                                 (m/play (m/create :s (m/square)))))]
    ;; 8 words over 4 s of speech (after a 0.2 s lead): word 5 starts at 0.2 + 4 * 4/8 = 2.2
    (is (nil? (get-in (m/state-at sc 2.1) [:mobs :s])))
    (is (some? (get-in (m/state-at sc 2.3) [:mobs :s])))))

(deftest say-brackets
  (let [{:keys [text spans]} (v/say-timing "The derivative of [x squared] is [two x]." {:dur 3.4})]
    (is (= "The derivative of x squared is two x." text))
    (is (= 2 (count spans)))
    (is (close? (+ 0.2 (* 3 (/ 3 8))) (ffirst spans)) "starts at its first word (word 4 of 8)"))
  (let [sc (m/scene (m/add :sq (m/square))
                    (m/say {:dur 3.4} "The derivative of [x squared] is [two x]."
                           (m/set-color :sq :red) (m/create :d (m/circle))))]
    (is (zero? (get-in (m/state-at sc 1.0) [:mobs :d :draw])) "second animation waits for its words")
    (is (pos? (get-in (m/state-at sc 2.6) [:mobs :d :draw]))))
  (is (thrown? js/Error (m/say "one [two" (m/wait))))
  (is (thrown? js/Error (m/say "[a] and [b]" (m/indicate :x))) "one animation per bracket"))

(deftest sounds-and-captions
  (let [sc (m/scene (m/add-sound "theme.mp3" {:loop true :volume 0.3})
                    (m/play (m/create :c (m/circle)) (m/sound "click.wav"))
                    (m/say {:dur 2} "Hello there."))]
    (is (= ["theme.mp3" "click.wav"] (keep :src (v/narration sc))))
    (is (str/includes? (v/srt sc) "00:00:01,000 --> 00:00:03,000\nHello there."))))

(deftest recorded-clips
  (let [line {:text "A recorded line." :lang "en-US"}
        k (v/clip-key line)]
    (is (= k (v/clip-key {:text "  A recorded   line. "})) "same words and language, same clip")
    (is (not= k (v/clip-key {:text "A recorded line." :lang "zh-CN"})))
    (v/register-clip! k "voice/x.webm" 3.25)
    (is (= 3.25 (v/duration line)) "the recording's length sets the timing")
    (let [sc (m/scene (v/voiceover "A recorded line." (m/wait 1)))
          [item] (v/narration sc)]
      (is (= "voice/x.webm" (:src item)) "the player and export use the clip")
      (is (= 3.25 (:duration sc))))
    (swap! v/clips dissoc k))
  (let [[item] (v/narration (m/scene (v/voiceover {:text "Hi." :audio "hi.mp3"} (m/wait 1))))]
    (is (= "hi.mp3" (:src item)) ":audio files are played")))
