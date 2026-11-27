(ns clanim.voice
  "Voiceover, like the Manim Voiceover plugin: narration drives the timing.

    (voiceover \"This circle is drawn as I speak.\"
      (play (create :c (circle))))

    ;; use the narration length, like tracker.duration
    (voiceover \"A slow square.\"
      (fn [{:keys [duration]}] [(play {:run-time duration} (create :s (square)))]))

    ;; bookmarks: start an animation at a word
    (voiceover \"First a circle, <bookmark mark='sq'/> then a square.\"
      (play (create :c (circle)))
      (wait-until-bookmark \"sq\")
      (play (create :s (square))))

  The block lasts at least as long as the narration (it waits for it to end).
  Options instead of a plain string: {:text :caption :audio :dur :rate :lang :voice}.
    :audio  a recorded file (mp3/wav); needed for sound in exported video
    :dur    its length in seconds (otherwise estimated from the words)
    :rate   speech speed for the browser voice (1 = normal); :lang \"en-US\"; :voice name
    :caption text shown at the bottom (defaults to :text); false for none
  Without :audio the browser speaks the text (Web Speech API: free, offline,
  uses the voices installed on the computer). The timing is pure, so seeking
  and tests work; the player starts and stops the sound."
  (:require [clojure.string :as str]
            [clanim.anim :as anim]
            [clanim.rate]
            [clanim.shapes :as shapes]))

(def ^:private bookmark-re #"<bookmark\s+mark\s*=\s*['\"]([^'\"]+)['\"]\s*/>")

(defn plain-text [s] (str/trim (str/replace (str/replace s bookmark-re " ") #"\s+" " ")))

(defn- words [s] (count (re-seq #"\S+" s)))

(def words-per-second
  "Typical browser speech at rate 1 (about 155 words a minute)."
  2.6)

;; --- recorded clips: a narration line can have a recording of it ---------------------
(defn clip-key
  "The name of a line's recording: language and text, hashed. Same line, same clip,
  whichever scene says it."
  [{:keys [text lang]}]
  (let [s (str (or lang "en-US") "|" (plain-text (str text)))
        h (reduce (fn [h c] (bit-or 0 (+ (* h 31) (.charCodeAt c 0)))) 7 s)]
    (str "v" (.toString (js/Math.abs h) 36) (.toString (count s) 36))))

(defonce ^{:doc "clip-key -> {:url :dur}: recordings the player and export use instead of browser speech."}
  clips (atom {}))

(defn register-clip!
  "Use a recording for a line: (register-clip! (clip-key {:text \"Hello.\"}) url seconds)."
  [k url dur]
  (swap! clips assoc k {:url url :dur dur}))

(defn clip-for [line] (get @clips (clip-key line)))

(defn load-clip-folder!
  "Clips listed in <base>/durations.json ({key seconds}), read when the page loads so
  scenes built afterwards get the recorded lengths. The voice recorder writes that
  folder (public/voice/ is served as voice/)."
  ([] (load-clip-folder! "voice/"))
  ([base]
   (when (exists? js/XMLHttpRequest)
     (try
       (let [x (js/XMLHttpRequest.)]
         (.open x "GET" (str base "durations.json") false)          ; sync: before scenes are built
         (.send x nil)
         (when (= 200 (.-status x))
           (doseq [[k d] (js->clj (js/JSON.parse (.-responseText x)))]
             (register-clip! k (str base k ".webm") d))))
       (catch :default _ nil)))))

(defonce ^:private loaded-folder (load-clip-folder!))

(defn duration
  "Narration length: :dur if given, the recording's length if there is one, else
  estimated from the word count."
  [{:keys [text dur rate] :as line}]
  (or dur
      (:dur (clip-for line))
      (+ 0.4 (/ (words (plain-text text)) (* words-per-second (or rate 1))))))

(defn bookmarks
  "{mark seconds-from-start}: each bookmark's time, by its word position."
  [{:keys [text] :as opts}]
  (let [d     (duration opts)
        total (max 1 (words (plain-text text)))]
    (loop [s text out {}]
      (if-let [m (re-find bookmark-re s)]
        (let [before (subs s 0 (str/index-of s (first m)))
              n      (words (plain-text before))]
          (recur (subs s (+ (count before) (count (first m))))
                 (assoc out (second m) (+ 0.2 (* (- d 0.4) (/ n total))))))
        out))))

(defn- wrap [s n]
  (str/join "\n" (reduce (fn [lines w]
                           (let [l (peek lines)]
                             (if (and l (<= (+ (count l) 1 (count w)) n))
                               (conj (pop lines) (str l " " w))
                               (conj lines w))))
                         [] (str/split s #"\s+"))))

(def caption-id :clanim.voice/caption)

(defn caption
  "The subtitle mobject (pinned to the bottom of the screen)."
  [s]
  (shapes/text (wrap s 60) {:font-size 28 :at [0 -3.35] :fixed true :z 100}))

(defn wait-until-bookmark
  "Inside a voiceover: wait until the narration reaches <bookmark mark='...'/>."
  [mark]
  {:dur 0 :anims [] :bookmark mark})

(defn voiceover
  "Narrate while the given steps play. See the namespace doc."
  [opts & body]
  (let [opts  (if (string? opts) {:text opts} opts)
        text  (plain-text (:text opts))
        d     (duration opts)
        marks (bookmarks opts)
        body  (if (fn? (first body)) ((first body) {:duration d :bookmarks marks}) body)
        steps (filter map? (tree-seq sequential? seq body))
        ;; turn wait-until-bookmark markers into waits, from the time elapsed so far
        [steps elapsed] (reduce (fn [[out t] st]
                                  (if-let [mk (:bookmark st)]
                                    (let [w (max 0 (- (get marks mk t) t))]
                                      [(conj out (anim/wait w)) (+ t w)])
                                    [(conj out st) (+ t (:dur st))]))
                                [[] 0] steps)
        cap   (get opts :caption text)]
    (concat
     [(assoc (anim/wait 0) :voice (assoc (select-keys opts [:audio :rate :lang :voice]) :text text :dur d))]
     (when cap [(anim/add caption-id (caption cap))])
     steps
     (when (< elapsed d) [(anim/wait (- d elapsed))])     ; wait for the narration to finish
     (when cap [(anim/remove-mob caption-id)]))))

;; --- say: ManimGX style ----------------------------------------------------------
(def ^:private bracket-re #"\[([^\[\]]*)\]")

(defn say-timing
  "For a line with [bracketed] spans: {:text spoken-text :dur d :spans [[start len] ...]}.
  Each span starts at its first word and lasts for its words (at least 0.5 s)."
  [line opts]
  (let [spoken (plain-text (str/replace line bracket-re "$1"))
        d      (duration (assoc opts :text spoken))
        total  (max 1 (words spoken))
        per    (/ (- d 0.4) total)
        spans  (loop [s line out []]
                 (if-let [m (re-find bracket-re s)]
                   (let [i      (str/index-of s (first m))
                         before (words (plain-text (str/replace (str (subs line 0 (- (count line) (count s))) (subs s 0 i))
                                                                bracket-re "$1")))
                         n      (max 1 (words (second m)))]
                     (recur (subs s (+ i (count (first m))))
                            (conj out [(+ 0.2 (* before per)) (max 0.5 (* n per))])))
                   out))]
    (when (some #(re-find #"[\[\]]" %) (str/split (str/replace line bracket-re "") #"\s+"))
      (throw (ex-info "say: brackets come in pairs and don't nest" {:line line})))
    {:text spoken :dur (max d (reduce max 0 (map #(apply + %) spans))) :spans spans}))

(defn say
  "Speak a line and play animations on its [bracketed] words, in order
  (ManimGX's self.say):
    (say \"The derivative of [x squared] is [two x].\" (indicate :sq) (write :d (tex \"2x\")))
  Each animation starts with the first of its words and lasts for them; the
  line waits until it ends. Options as a first map: :audio :dur :rate :lang :voice :caption."
  [& args]
  (let [[opts line anims] (if (map? (first args))
                            [(first args) (second args) (drop 2 args)]
                            [{} (first args) (rest args)])
        {:keys [text dur spans]} (say-timing line opts)
        _ (when-let [bad (first (remove :f anims))]
            (throw (ex-info "say takes animations (like (indicate :x)), not steps like (play ...) or (wait); use voiceover for steps"
                            {:got bad})))
        _ (when (not= (count spans) (count anims))
            (throw (ex-info (str "say: " (count spans) " bracketed spans but " (count anims) " animations")
                            {:line line})))
        timed (mapv (fn [{:keys [f rate] :as an} [t0 len]]
                      (assoc an :rate :linear
                             :f (fn [s a] (f s ((clanim.rate/->fn rate) (clanim.rate/clamp01 (/ (- (* a dur) t0) len)))))))
                    anims spans)
        cap (get opts :caption text)]
    (concat
     [(assoc (anim/wait 0) :voice (assoc (select-keys opts [:audio :rate :lang :voice]) :text text :dur dur))]
     (when cap [(anim/add caption-id (caption cap))])
     [{:dur dur :rate :linear :anims timed}]
     (when cap [(anim/remove-mob caption-id)]))))

;; --- sounds -----------------------------------------------------------------------
(defn sound
  "A sound file to play with an animation: (play (fade-in :d (dot)) (sound \"click.wav\")).
  Options: {:volume 0..1 :loop true}."
  ([src] (sound src {}))
  ([src opts]
   (assoc (anim/anim (fn [s _] s)) :sound (assoc opts :src src))))

(defn add-sound
  "Start a sound now and keep going (music): (add-sound \"theme.mp3\" {:volume 0.3 :loop true})."
  ([src] (add-sound src {}))
  ([src opts]
   (assoc (anim/wait 0) :sounds [(assoc opts :src src)])))

(defn narration
  "Everything audible in a compiled scene, for the player:
  [{:start s :text ... :dur ...} or {:start s :src ... :volume :loop}]."
  [{:keys [steps starts]}]
  (vec (mapcat (fn [i st]
                 (concat
                  (when-let [v (:voice st)]
                    [(let [src (or (:audio v) (:url (clip-for v)))]
                       (cond-> (assoc v :start (starts i)) src (assoc :src src)))])
                  (for [snd (concat (:sounds st) (keep :sound (:anims st)))] (assoc snd :start (starts i)))))
               (range) steps)))

(defn srt
  "Captions of a scene as SubRip (.srt) text."
  [sc]
  (let [ts (fn [t] (let [ms (js/Math.round (* 1000 t))
                         p  (fn [n w] (.padStart (str n) w "0"))]
                     (str (p (quot ms 3600000) 2) ":" (p (mod (quot ms 60000) 60) 2) ":"
                          (p (mod (quot ms 1000) 60) 2) "," (p (mod ms 1000) 3))))]
    (str/join "\n" (map-indexed (fn [i {:keys [start dur text]}]
                                  (str (inc i) "\n" (ts start) " --> " (ts (+ start dur)) "\n" text "\n"))
                                (filter :text (narration sc))))))
