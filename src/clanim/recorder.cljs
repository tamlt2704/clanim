(ns clanim.recorder
  "Voice recorder for narration: read each `say` / `voiceover` line into the
  microphone, so the video has your voice instead of silence.

  Clips are kept in the browser (IndexedDB) and can be saved to a folder: one
  <key>.webm per line plus durations.json. Put that folder at public/voice/ and
  every page (and the batch export) uses the recordings. A clip belongs to its
  words and language, so a line that appears in many scenes is recorded once."
  (:require [clojure.string :as str]
            [clanim.voice :as voice]))

;; --- IndexedDB: key -> {:blob :dur :text :lang} -----------------------------------------
(def ^:private db-name "clanim-voice")

(defn- db []
  (js/Promise.
   (fn [ok fail]
     (let [^js req (.open js/indexedDB db-name 1)]
       (set! (.-onupgradeneeded req) #(.createObjectStore (.-result req) "clips"))
       (set! (.-onsuccess req) #(ok (.-result req)))
       (set! (.-onerror req) #(fail (.-error req)))))))

(defn- store [mode f]
  (-> (db) (.then (fn [^js d] (js/Promise. (fn [ok fail]
                                              (let [tx (.transaction d "clips" mode)
                                                    ^js req (f (.objectStore tx "clips"))]
                                                (set! (.-onsuccess req) #(ok (.-result req)))
                                                (set! (.-onerror req) #(fail (.-error req))))))))))

(defn- put! [k v] (store "readwrite" #(.put % v k)))
(defn- del! [k] (store "readwrite" #(.delete % k)))
(defn- all-keys [] (store "readonly" #(.getAllKeys %)))
(defn- get* [k] (store "readonly" #(.get % k)))

(defn- use-blob! [k ^js blob dur]
  (voice/register-clip! k (js/URL.createObjectURL blob) dur))

(defn load!
  "Register every clip kept in this browser. A promise."
  []
  (if-not (exists? js/indexedDB)
    (js/Promise.resolve nil)
    (-> (all-keys)
        (.then (fn [ks]
                 (js/Promise.all
                  (into-array (for [k ks]
                                (-> (get* k) (.then (fn [^js v] (use-blob! k (.-blob v) (.-dur v))))))))))
        (.catch (fn [e] (js/console.warn "clanim recorder: no stored clips" e))))))

(defn- blob-duration [^js blob]
  (let [ctx (js/AudioContext.)]
    (-> (.arrayBuffer blob) (.then #(.decodeAudioData ctx %))
        (.then (fn [^js b] (.close ctx) (.-duration b))))))

;; --- recording ----------------------------------------------------------------------------
(defonce ^:private recording (atom nil))   ; {:key :rec :stream}

(defn recording-key [] (:key @recording))

(defn start!
  "Record line {:text :lang} from the microphone until stop!. on-done gets the key."
  [line on-done]
  (when-not @recording
    (-> (.getUserMedia (.-mediaDevices js/navigator) #js {:audio true})
        (.then (fn [^js stream]
                 (let [k (voice/clip-key line)
                       mime (if (.isTypeSupported js/MediaRecorder "audio/webm;codecs=opus") "audio/webm;codecs=opus" "")
                       rec (js/MediaRecorder. stream (if (seq mime) #js {:mimeType mime} #js {}))
                       chunks (array)]
                   (set! (.-ondataavailable rec) #(.push chunks (.-data %)))
                   (set! (.-onstop rec)
                         (fn [_]
                           (doseq [^js t (.getTracks stream)] (.stop t))
                           (let [blob (js/Blob. chunks #js {:type "audio/webm"})]
                             (-> (blob-duration blob)
                                 (.then (fn [d]
                                          (use-blob! k blob d)
                                          (put! k #js {:blob blob :dur d :text (:text line) :lang (or (:lang line) "en-US")})))
                                 (.then #(on-done k))))))
                   (.start rec)
                   (reset! recording {:key k :rec rec}))))
        (.catch (fn [e] (js/alert (str "No microphone: " (.-message e))))))))

(defn stop! []
  (when-let [{:keys [^js rec]} @recording]
    (reset! recording nil)
    (.stop rec)))

(defn delete! [line]
  (let [k (voice/clip-key line)]
    (swap! voice/clips dissoc k)
    (del! k)))

(defn play! [line]
  (when-let [{:keys [url]} (voice/clip-for line)]
    (.play (js/Audio. url))))

;; --- folders: share recordings with every page and the batch export -------------------------
(defn save-folder!
  "Write every clip of this browser to a folder the user picks (choose public/voice/).
  Keeps clips already there; updates durations.json."
  []
  (-> (.showDirectoryPicker js/window #js {:mode "readwrite"})
      (.then
       (fn [^js dir]
         (let [write! (fn [name data]
                        (-> (.getFileHandle dir name #js {:create true})
                            (.then #(.createWritable %))
                            (.then (fn [^js w] (-> (.write w data) (.then #(.close w)))))))
               old (-> (.getFileHandle dir "durations.json")
                       (.then #(.getFile %)) (.then #(.text %)) (.then #(js->clj (js/JSON.parse %)))
                       (.catch (fn [_] {})))]
           (-> (js/Promise.all #js [old (all-keys)])
               (.then (fn [[old ks]]
                        (-> (js/Promise.all (into-array (for [k ks] (-> (get* k) (.then (fn [^js v] (-> (write! (str k ".webm") (.-blob v)) (.then (fn [_] [k (.-dur v)])))))))))
                            (.then (fn [pairs]
                                     (let [durs (into old (js->clj pairs))]
                                       (-> (write! "durations.json" (js/JSON.stringify (clj->js durs) nil 1))
                                           (.then (fn [_] (count pairs))))))))))))))))

(defn load-folder!
  "Use the clips of a folder (one written by save-folder!). A promise of how many."
  []
  (-> (.showDirectoryPicker js/window)
      (.then (fn [^js dir]
               (-> (.getFileHandle dir "durations.json") (.then #(.getFile %)) (.then #(.text %))
                   (.then (fn [txt]
                            (let [durs (js->clj (js/JSON.parse txt))]
                              (js/Promise.all
                               (into-array
                                (for [[k d] durs]
                                  (-> (.getFileHandle dir (str k ".webm")) (.then #(.getFile %))
                                      (.then (fn [^js f] (use-blob! k f d) (put! k #js {:blob f :dur d}) 1))
                                      (.catch (fn [_] 0))))))))))))
      (.then (fn [ns] (reduce + ns)))))

(defn lines
  "The narration lines of a scene, once each: [{:text :lang :key :recorded :dur}]."
  [scene]
  (->> (voice/narration scene)
       (filter :text)
       (map (fn [{:keys [text lang dur] :as l}]
              (let [c (voice/clip-for l)]
                {:text text :lang (or lang "en-US") :key (voice/clip-key l)
                 :recorded (boolean c) :dur (or (:dur c) dur)})))
       (reduce (fn [out l] (if (some #(= (:key %) (:key l)) out) out (conj out l))) [])))

(defn summary [scene]
  (let [ls (lines scene) n (count (filter :recorded ls))]
    (str n " of " (count ls) " lines recorded")))

(defn esc [s] (-> (str s) (str/replace "&" "&amp;") (str/replace "<" "&lt;")))
