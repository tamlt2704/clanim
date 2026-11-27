(ns clanim.player
  "Playback, on-screen controls, mouse orbit and video export.

  Controls: space play/pause, left/right step, r restart, v reset view, e export.
  Mouse: drag to orbit, wheel to zoom, double-click to reset. The mouse view is
  for preview only; exported video uses the scene's own camera."
  (:require [clojure.string :as str]
            ["mp4-muxer" :as mux]
            [clanim.anim :refer [state-at]]
            [clanim.render :as r]
            [clanim.layout :as layout]
            [clanim.voice :as voice]))

(defonce state     (atom {:t 0 :playing true}))
(defonce registry  (atom []))          ; [[name scene] ...] in definition order
(defonce current   (atom nil))         ; name of the scene being shown
(defonce app       (atom nil))
(defonce ui        (atom nil))
(defonce view      (atom {:dphi 0 :dtheta 0 :zoom 1}))
(defonce exporting (atom nil))          ; nil, or {:frame i :frames n}
(defonce last-ms   (atom nil))
(defonce parent    (atom nil))          ; element the canvas goes in (body by default)

(def embed?
  "index.html?embed#name: no control bar, autoplay, loop. Used by the docs page."
  (and (exists? js/location) (some? (re-find #"embed" (.-search js/location)))))

(defn current-scene []
  (some (fn [[n sc]] (when (= n @current) sc)) @registry))

(defn duration [] (or (:duration (current-scene)) 0))

(declare refresh-picker!)

(defn register!
  "Add or replace a named scene. `defscene` calls this, so saving a file
  updates the scene in place. The first registered scene is shown first."
  [name sc]
  (swap! registry (fn [r]
                    (if (some #(= name (first %)) r)
                      (mapv #(if (= name (first %)) [name sc] %) r)
                      (conj r [name sc]))))
  (when-not @current (reset! current name))
  (swap! state update :t min (duration))
  (refresh-picker!)
  sc)

(defn show!
  "Show a scene: a registered name (\"intro\"), or a scene value from the REPL."
  [x]
  (let [name (if (string? x) x (do (register! "repl" x) "repl"))]
    (when (some #(= name (first %)) @registry)
      (reset! current name)
      (set! (.-hash js/location) name)
      (swap! state assoc :t 0 :playing true)
      (refresh-picker!))))

;; ---------------------------------------------------------------
;; Playback
;; ---------------------------------------------------------------
(declare stop-sound!)

(defn seek!
  "Jump to time t (seconds) and pause."
  [t]
  (stop-sound!)
  (swap! state assoc :t (max 0 (min t (duration))) :playing false))

(defn restart! [] (swap! state assoc :t 0 :playing true))

(defn toggle! []
  (swap! state (fn [{:keys [t] :as s}]
                 (if (>= t (duration))
                   (assoc s :t 0 :playing true)      ; at the end: replay
                   (update s :playing not)))))

(defn reset-view! [] (reset! view {:dphi 0 :dtheta 0 :zoom 1}))

(defn- preview-camera [cam]
  (let [{:keys [dphi dtheta zoom]} @view]
    (-> cam (update :phi + dphi) (update :theta + dtheta) (update :zoom * zoom))))

(defn- fmt [x] (.toFixed x 2))

(defn- update-ui! [t]
  (when-let [{:keys [^js play ^js slider ^js label]} @ui]
    (set! (.-textContent play) (if (:playing @state) "\u23F8" "\u25B6"))
    (set! (.-max slider) (duration))
    (set! (.-value slider) t)
    (set! (.-textContent label)
          (if-let [{:keys [frame frames]} @exporting]
            (str "exporting " frame " / " frames)
            (str (fmt t) " / " (fmt (duration)) " s   "
                 (js/Math.round (:fps @state 0)) " fps")))))

(defn- update-sound-button! []
  (when-let [^js b (.getElementById js/document "sound-on")]
    (let [needs (and embed? (seq (voice/narration (current-scene)))
                     (not (re-find #"[?&]t=" (.-search js/location)))      ; not for still pictures
                     (not (some-> js/navigator .-userActivation .-hasBeenActive)))]
      (set! (.. b -style -display) (if needs "block" "none")))))

(defn render-frame!
  "Draw the scene at time t."
  [t]
  (update-sound-button!)
  (when-let [a @app]
    (when-let [sc (current-scene)]
      (r/render! a (cond-> (assoc (state-at sc t) :frame (layout/formats (:format sc :landscape)))
                     (not @exporting) (update :camera preview-camera)))
      (update-ui! t))))

;; ---------------------------------------------------------------
;; Sound: speech (Web Speech API) and audio files, started and stopped with playback
;; ---------------------------------------------------------------
(defonce sound (atom {:active #{} :els {}}))

(defn- synth [] (when (exists? js/speechSynthesis) js/speechSynthesis))

(defn- audio-el [i {:keys [src volume loop]}]
  (or (get-in @sound [:els i])
      (let [^js el (js/Audio. src)]
        (set! (.-volume el) (or volume 1))
        (set! (.-loop el) (boolean loop))
        (swap! sound assoc-in [:els i] el)
        el)))

(defn- speak! [{:keys [text rate lang voice]}]
  (when-let [^js sy (synth)]
    (let [u (js/SpeechSynthesisUtterance. text)
          v (some #(when (or (= voice (.-name %)) (and (not voice) lang (= lang (.-lang %)))) %) (.getVoices sy))]
      (set! (.-rate u) (or rate 1))
      (when lang (set! (.-lang u) lang))
      (when v (set! (.-voice u) v))
      (.speak sy u))))

(defn stop-sound! []
  (some-> (synth) .cancel)
  (doseq [^js el (vals (:els @sound))] (.pause el))
  (swap! sound assoc :active #{}))

(defn- sync-sound!
  "Start the sounds whose time has come, stop the ones that are over."
  [t]
  (let [items (voice/narration (current-scene))]
    (doseq [[i {:keys [start dur src text] :as it}] (map-indexed vector items)]
      (let [^js el  (when src (audio-el i it))
            len     (or dur (when el (let [d (.-duration el)] (when (pos? d) d))) 1e9)
            on?     (and (>= t start) (or (:loop it) (< t (+ start len))))
            active? (contains? (:active @sound) i)]
        (cond
          (and on? (not active?))
          (do (swap! sound update :active conj i)
              (cond
                el   (do (set! (.-currentTime el) (- t start)) (.play el))
                text (when (< (- t start) 0.5) (speak! it))))   ; speech can't start mid-line

          (and (not on?) active?)
          (do (swap! sound update :active disj i)
              (when el (.pause el))))))))

(defn tick! [ms]
  (let [dt (/ (- ms (or @last-ms ms)) 1000)]
    (reset! last-ms ms)
    (when (pos? dt)                                  ; smoothed frame rate for the control bar
      (swap! state update :fps #(+ (or % 60) (* 0.05 (- (/ 1 dt) (or % 60))))))
    (when-not @exporting
      (when (:playing @state)
        (swap! state (fn [{:keys [t] :as s}]
                       (let [t' (+ t dt)]
                         (if (>= t' (duration))
                           (assoc s :t (duration) :playing false :hold 0)   ; play once, stop at the end
                           (assoc s :t t'))))))
      ;; embedded: hold the last frame for a moment, then loop
      (when (and embed? (not (:playing @state)) (>= (:t @state) (duration)))
        (swap! state update :hold + dt)
        (when (> (:hold @state) 1.5) (restart!)))
      (if (:playing @state) (sync-sound! (:t @state)) (when (seq (:active @sound)) (stop-sound!)))
      (render-frame! (:t @state)))
    ;; Wrap in fn: it looks up tick! on every call, so redefining tick! takes effect.
    (js/requestAnimationFrame (fn [ms] (tick! ms)))))

;; ---------------------------------------------------------------
;; App lifecycle
;; ---------------------------------------------------------------
(defn start! [] (reset! app (r/setup! (or @parent (.-body js/document)))))

(defn stop! [] (when-let [a @app] (r/teardown! a) (reset! app nil)))

;; ---------------------------------------------------------------
;; Benchmark: index.html?bench (this scene) or ?bench=all
;; ---------------------------------------------------------------
(defn- now [] (js/performance.now))

(defn- bench-scene
  "Render `frames` evenly spaced frames of scene `sc` as fast as possible.
  The GPU is waited for after every frame (gl.finish), so times are real."
  [sc frames]
  (let [a @app ^js gl (.getContext ^js (:renderer a))
        d (:duration sc)]
    (loop [i 0 st 0 rd 0]
      (if (< i frames)
        (let [t  (* d (/ i (max 1 (dec frames))))
              t0 (now) s (state-at sc t) t1 (now)
              _  (r/render! a s) _ (.finish gl) t2 (now)]
          (recur (inc i) (+ st (- t1 t0)) (+ rd (- t2 t1))))
        {:state-ms (/ st frames) :render-ms (/ rd frames)}))))

(defn bench!
  "Benchmark scenes (all registered ones, or just the current one); show and
  return the results. Each frame: state = computing the scene, render = drawing."
  ([] (bench! false))
  ([all?]
   (let [names (if all? (map first @registry) [@current])
         rows  (vec (for [n names :let [sc (some (fn [[k v]] (when (= k n) v)) @registry)]]
                      (assoc (bench-scene sc 120) :scene n)))
         fmt2  #(.toFixed % 2)
         text  (str "scene                              state ms   render ms   max fps\n"
                    (apply str (for [{:keys [scene state-ms render-ms]} rows]
                                 (str (.padEnd (str scene) 34) (.padStart (fmt2 state-ms) 9)
                                      (.padStart (fmt2 render-ms) 12)
                                      (.padStart (str (js/Math.round (/ 1000 (+ state-ms render-ms)))) 10) "\n")))
                    "\n" (.-userAgent js/navigator) "\n" (some-> js/document (.createElement "canvas") (.getContext "webgl2")
                                                              (#(let [^js gl %
                                                                      ext (.getExtension gl "WEBGL_debug_renderer_info")]
                                                                  (when ext (.getParameter gl (.-UNMASKED_RENDERER_WEBGL ext)))))))
         pre   (.createElement js/document "pre")]
     (set! (.-id pre) "bench")
     (set! (.. pre -style -cssText) "position:fixed;inset:20px;overflow:auto;margin:0;padding:16px;background:rgba(10,12,16,.94);color:#d7dbe0;font:13px/1.5 Menlo,Consolas,monospace;z-index:20")
     (set! (.-textContent pre) text)
     (.appendChild (.-body js/document) pre)
     (js/console.log text)
     (set! (.-clanimBench js/window) (clj->js rows))
     rows)))

;; ---------------------------------------------------------------
;; Video export
;; ---------------------------------------------------------------
(defn- download! [blob filename]
  (let [url (.createObjectURL js/URL blob)
        a   (.createElement js/document "a")]
    (set! (.-href a) url)
    (set! (.-download a) filename)
    (.click a)
    (js/setTimeout #(.revokeObjectURL js/URL url) 1000)))

(defn- export-realtime!
  "Fallback for browsers without WebCodecs: record the canvas in real time."
  ([{:keys [fps width height] :or {fps 60 width 1920 height 1080}}]
   (when (and @app (not @exporting))
     (let [a      @app
           canvas (.. ^js (:renderer a) -domElement)
           mime   (first (filter #(.isTypeSupported js/MediaRecorder %)
                                 ["video/mp4;codecs=avc1.640028" "video/mp4"
                                  "video/webm;codecs=vp9" "video/webm"]))
           ext    (if (str/starts-with? mime "video/mp4") "mp4" "webm")
           frames (js/Math.ceil (* fps (duration)))
           items  (voice/narration (current-scene))
           actx   (when (some :src items) (js/AudioContext.))
           dest   (when actx (.createMediaStreamDestination actx))
           tracks (concat (.getVideoTracks (.captureStream canvas fps))
                          (when dest (.getAudioTracks (.-stream dest))))
           rec    (js/MediaRecorder. (js/MediaStream. (into-array tracks))
                                     #js {:mimeType mime :videoBitsPerSecond 16000000})
           audios (vec (for [{:keys [src volume loop]} items]
                         (when (and src actx)
                           (let [^js el (js/Audio. src)]
                             (set! (.-volume el) (or volume 1))
                             (set! (.-loop el) (boolean loop))
                             (.connect (.createMediaElementSource actx el) dest)
                             el))))
           chunks (array)]
       (stop-sound!)
       (when (some :text items)
         (js/console.info "clanim export: browser speech cannot be recorded; give voiceover/say an :audio file for sound. Captions are exported (and a .srt file)."))
       (swap! state assoc :playing false)
       (reset! exporting {:frame 0 :frames frames})
       (r/set-size! a width height 1)
       (set! (.-ondataavailable rec)
             (fn [^js e] (when (pos? (.. e -data -size)) (.push chunks (.-data e)))))
       (set! (.-onstop rec)
             (fn [_]
               (download! (js/Blob. chunks #js {:type mime}) (str (or @current "scene") "." ext))
               (let [captions (voice/srt (current-scene))]
                 (when (seq captions)
                   (download! (js/Blob. #js [captions] #js {:type "text/plain"}) (str (or @current "scene") ".srt"))))
               (doseq [^js el audios :when el] (.pause el))
               (some-> actx .close)
               (reset! exporting nil)
               (stop!) (start!)))                 ; restore the on-screen size
       (.start rec)
       (letfn [(step [i]
                 (if (> i frames)
                   (js/setTimeout #(.stop rec) 300)
                   (do (swap! exporting assoc :frame i)
                       (doseq [[j {:keys [start]}] (map-indexed vector items)     ; start sounds on their frame
                               :let [^js el (nth audios j)]
                               :when (and el (<= start (/ i fps)) (< (/ i fps) (+ start (/ 1 fps))))]
                         (.play el))
                       (render-frame! (/ i fps))
                       (js/setTimeout #(step (inc i)) (/ 1000 fps)))))]
         (step 0))))))

;; --- frame-exact export: WebCodecs encodes each frame, mp4-muxer writes the file ----------
(defonce ^:private channel (js/MessageChannel.))
(defonce ^:private waiting (atom []))
(defonce ^:private _wake (set! (.. channel -port1 -onmessage)
                               (fn [_] (let [fs @waiting] (reset! waiting []) (doseq [f fs] (f))))))

(defn- sleep
  "A promise that resolves after ms; 0 = as soon as the browser has looked at its other work,
  without setTimeout's 4 ms minimum (that alone was a third of export time)."
  [ms]
  (js/Promise. (fn [ok] (if (pos? ms)
                          (js/setTimeout ok ms)
                          (do (swap! waiting conj ok) (.postMessage (.-port2 channel) nil))))))

(defn- first-supported
  "The first config the encoder accepts (a promise of it, or nil)."
  [^js Encoder configs]
  (reduce (fn [p cfg] (.then p (fn [found] (or found (-> (.isConfigSupported Encoder (clj->js cfg))
                                                         (.then #(when (.-supported %) cfg))
                                                         (.catch (fn [_] nil)))))))
          (js/Promise.resolve nil) configs))

(defn- mix-audio
  "All sound files of the scene, mixed at their start times into one buffer (a promise)."
  [items total rate]
  (let [ctx (js/OfflineAudioContext. 2 (max 1 (js/Math.ceil (* total rate))) rate)]
    (-> (js/Promise.all
         (into-array
          (for [{:keys [src start volume loop]} items :when src]
            (-> (js/fetch src) (.then #(.arrayBuffer %)) (.then #(.decodeAudioData ctx %))
                (.then (fn [buf]
                         (let [^js node (.createBufferSource ctx) ^js gain (.createGain ctx)]
                           (set! (.-buffer node) buf)
                           (set! (.-loop node) (boolean loop))
                           (set! (.. gain -gain -value) (or volume 1))
                           (.connect node gain) (.connect gain (.-destination ctx))
                           (.start node start)
                           (when loop (.stop node total)))))
                (.catch (fn [e] (js/console.warn "clanim export: could not use sound" src e)))))))
        (.then #(.startRendering ctx)))))

(defn- encode-audio! [^js enc ^js buf]
  (let [n (.-length buf) rate (.-sampleRate buf) chunk 4096
        l (.getChannelData buf 0) r (.getChannelData buf (min 1 (dec (.-numberOfChannels buf))))]
    (doseq [i (range 0 n chunk)]
      (let [m (min chunk (- n i)) data (js/Float32Array. (* 2 m))]
        (.set data (.subarray l i (+ i m)) 0)
        (.set data (.subarray r i (+ i m)) m)
        (.encode enc (js/AudioData. #js {:format "f32-planar" :sampleRate rate :numberOfFrames m
                                         :numberOfChannels 2 :timestamp (js/Math.round (/ (* i 1e6) rate)) :data data}))))))

(defn- export-frames!
  [{:keys [fps width height] :or {fps 60 width 1920 height 1080}}]
  (let [a @app
        canvas (.. ^js (:renderer a) -domElement)
        frames (js/Math.ceil (* fps (duration)))
        items  (voice/narration (current-scene))
        sounds (filter :src items)
        name   (or @current "scene")
        rate   48000
        fail!  (fn [e] (js/console.error "clanim export failed" e)
                 (reset! exporting nil) (stop!) (start!)
                 (throw e))]
    (stop-sound!)
    (swap! state assoc :playing false)
    (reset! exporting {:frame 0 :frames frames})
    (r/set-size! a width height 1)
    (when (some #(and (:text %) (not (:src %))) items)
      (js/console.info "clanim export: lines without a recording are silent in the video (record them with the voice recorder). Captions are exported (and a .srt file)."))
    (-> (js/Promise.all
         #js [(first-supported js/VideoEncoder              ; the graphics chip's own encoder first
                               (for [hw ["prefer-hardware" "no-preference"]
                                     c ["avc1.640034" "avc1.64002a" "avc1.640028" "avc1.4d0028" "avc1.42001f"]]
                                 {:codec c :width width :height height :bitrate 12000000 :framerate fps
                                  :hardwareAcceleration hw :latencyMode "realtime"}))
              (when (and (seq sounds) (exists? js/AudioEncoder))
                (first-supported js/AudioEncoder (for [c ["mp4a.40.2" "opus"]]
                                                   {:codec c :sampleRate rate :numberOfChannels 2 :bitrate 160000})))
              (when (seq sounds) (mix-audio sounds (duration) rate))])
        (.then
         (fn [[vcfg acfg mixed]]
           (when-not vcfg (throw (js/Error. "this browser can't encode H.264 video")))
           (let [muxer (mux/Muxer. (clj->js (cond-> {:target (mux/ArrayBufferTarget.)
                                                     :video {:codec "avc" :width width :height height}
                                                     :fastStart "in-memory"}
                                              acfg (assoc :audio {:codec (if (= "opus" (:codec acfg)) "opus" "aac")
                                                                  :numberOfChannels 2 :sampleRate rate}))))
                 venc (js/VideoEncoder. #js {:output (fn [c m] (.addVideoChunk muxer c m)) :error fail!})
                 aenc (when acfg (js/AudioEncoder. #js {:output (fn [c m] (.addAudioChunk muxer c m)) :error fail!}))]
             (.configure venc (clj->js vcfg))
             (when aenc (.configure aenc (clj->js acfg)) (encode-audio! aenc mixed))
             (letfn [(encode! [i]
                       (let [f (js/VideoFrame. canvas #js {:timestamp (js/Math.round (/ (* i 1e6) fps))
                                                           :duration (js/Math.round (/ 1e6 fps))})]
                         (.encode venc f #js {:keyFrame (zero? (mod i (* 2 fps)))})
                         (.close f)))
                     (step [i]
                       (cond
                         (> i frames) (js/Promise.resolve nil)
                         :else
                         (do (swap! exporting assoc :frame i)
                             (render-frame! (/ i fps))
                             (if (pos? @r/loading)                   ; an image is still loading: draw this frame again soon
                               (.then (sleep 40) #(step i))
                               (do (encode! i)
                                   (.then (sleep (if (> (.-encodeQueueSize venc) 6) 15 0))   ; let the encoder keep up
                                          #(step (inc i))))))))]
               (-> (step 0)
                   (.then #(.flush venc))
                   (.then #(when aenc (.flush aenc)))
                   (.then (fn [_]
                            (.finalize muxer)
                            (download! (js/Blob. #js [(.. muxer -target -buffer)] #js {:type "video/mp4"}) (str name ".mp4"))
                            (let [captions (voice/srt (current-scene))]
                              (when (seq captions)
                                (download! (js/Blob. #js [captions] #js {:type "text/plain"}) (str name ".srt"))))
                            (reset! exporting nil)
                            (stop!) (start!))))))))
        (.catch fail!))))

(defn export!
  "Render the whole scene to a video file and download it (plus .srt captions).
  Each frame is drawn at its exact time t = i/fps and encoded (WebCodecs), so the
  video is smooth however slow the computer; sound files and recorded narration
  are mixed into it. Options: {:fps 60 :width 1920 :height 1080}. Browsers without
  WebCodecs record the canvas in real time instead."
  ([] (export! {}))
  ([opts]
   (when (and @app (not @exporting))
     (let [[w h] (case (:format (current-scene)) :vertical [1080 1920] :square [1080 1080] [1920 1080])
           opts  (merge {:width w :height h} opts)]          ; the video has the scene's shape
     (if (and (exists? js/VideoEncoder) (exists? js/VideoFrame))
       (export-frames! opts)                       ; a promise, settled when the file is saved
       (export-realtime! opts))))))

;; ---------------------------------------------------------------
;; Controls: keyboard, mouse, on-screen bar
;; ---------------------------------------------------------------
(defn on-key [^js e]
  (when-not (#{"INPUT" "TEXTAREA" "SELECT"} (.. e -target -tagName))
    (case (.-key e)
      " "          (do (.preventDefault e) (toggle!))
      "ArrowLeft"  (seek! (- (:t @state) 0.25))
      "ArrowRight" (seek! (+ (:t @state) 0.25))
      "r"          (restart!)
      "v"          (reset-view!)
      "e"          (export!)
      nil)))

(defonce drag (atom nil))

(defn- on-ui? [^js e] (not= "CANVAS" (.. e -target -tagName)))   ; only the canvas orbits

(defn on-pointer-down [^js e]
  (when-not (on-ui? e) (reset! drag [(.-clientX e) (.-clientY e)])))

(defn on-pointer-move [^js e]
  (when-let [[x0 y0] @drag]
    (let [dx (- (.-clientX e) x0) dy (- (.-clientY e) y0)]
      (swap! view #(-> % (update :dtheta - (* dx 0.008)) (update :dphi + (* dy 0.008))))
      (reset! drag [(.-clientX e) (.-clientY e)]))))

(defn on-pointer-up [_] (reset! drag nil))

(defn on-wheel [^js e]
  (when-not (on-ui? e)
    (swap! view update :zoom * (js/Math.exp (* -0.001 (.-deltaY e))))))

(defn- el [tag css & [text]]
  (let [e (.createElement js/document tag)]
    (set! (.. e -style -cssText) css)
    (when text (set! (.-textContent e) text))
    e))

(defn refresh-picker!
  "Rebuild the scene drop-down from the registry."
  []
  (when-let [{:keys [^js picker]} @ui]
    (set! (.-innerHTML picker) "")
    (doseq [[n _] @registry]
      (let [o (.createElement js/document "option")]
        (set! (.-value o) n)
        (set! (.-textContent o) n)
        (.appendChild picker o)))
    (set! (.-value picker) (or @current ""))))

(defn- make-ui! []
  (let [btn    "background:#333;color:#ddd;border:0;border-radius:4px;padding:4px 10px;font:14px sans-serif;cursor:pointer"
        bar    (el "div" "position:absolute;left:0;right:0;bottom:0;display:flex;gap:8px;align-items:center;padding:6px 10px;background:rgba(20,20,20,.85);z-index:10")
        picker (el "select" (str btn ";padding:4px 6px"))
        play   (el "button" btn "\u25B6")
        slider (el "input" "flex:1")
        label  (el "span" "color:#aaa;font:13px monospace;min-width:150px")
        viewb  (el "button" btn "reset view")
        expb   (el "button" btn "export video")]
    (set! (.-id bar) "controls")
    (when embed? (set! (.. bar -style -display) "none"))
    (set! (.-type slider) "range")
    (set! (.-min slider) 0)
    (set! (.-step slider) 0.01)
    (when @parent (set! (.. picker -style -display) "none"))   ; playground: it has its own menu
    (.addEventListener picker "change" (fn [_] (show! (.-value picker))))
    (.addEventListener play "click" (fn [_] (toggle!)))
    (.addEventListener slider "input" (fn [_] (seek! (js/parseFloat (.-value slider)))))
    (.addEventListener viewb "click" (fn [_] (reset-view!)))
    (.addEventListener expb "click" (fn [_] (export!)))
    (let [snd (el "button" "position:absolute;right:10px;top:10px;z-index:11;display:none;background:rgba(88,196,221,.9);color:#001;border:0;border-radius:5px;padding:5px 10px;font:13px sans-serif;cursor:pointer" "\uD83D\uDD0A sound on")]
      (set! (.-id snd) "sound-on")
      (.addEventListener snd "click" (fn [_] (set! (.. snd -style -display) "none") (restart!)))
      (.appendChild (or @parent (.-body js/document)) snd))
    (doseq [c [picker play slider label viewb expb]] (.appendChild bar c))
    (.appendChild (or @parent (.-body js/document)) bar)
    {:picker picker :play play :slider slider :label label}))

(defn init!
  "Start the player. Options: {:parent element} to draw inside an element
  (the playground) instead of the whole page."
  ([] (init! {}))
  ([opts]
  (when-not @app
    (reset! parent (:parent opts))
    (reset! ui (make-ui!))
    (let [h (subs (.-hash js/location) 1)]          ; #name in the URL picks a scene
      (when (some #(= h (first %)) @registry) (reset! current h)))
    (refresh-picker!)
    (when-let [[_ t pct] (re-find #"[?&]t=([\d.]+)(%25|%)?" (.-search js/location))]   ; ?t=2.5 or ?t=60%
      (seek! (if pct (* (duration) (/ (js/parseFloat t) 100)) (js/parseFloat t))))
    (start!)
    (.addEventListener js/window "keydown" (fn [e] (on-key e)))
    (.addEventListener js/window "pointerdown" (fn [e] (on-pointer-down e)))
    (.addEventListener js/window "pointermove" (fn [e] (on-pointer-move e)))
    (.addEventListener js/window "pointerup" (fn [e] (on-pointer-up e)))
    (.addEventListener js/window "wheel" (fn [e] (on-wheel e)))
    (.addEventListener js/window "dblclick" (fn [e] (when-not (on-ui? e) (reset-view!))))
    (.addEventListener js/window "resize" (fn [_] (when-not @exporting (stop!) (start!))))
    (.addEventListener js/window "hashchange"                       ; #name in the address bar switches scene
                       (fn [_] (let [h (js/decodeURIComponent (subs (.-hash js/location) 1))]
                                 (when (and (not= h @current) (some #(= h (first %)) @registry)) (show! h)))))
    (js/requestAnimationFrame (fn [ms] (tick! ms)))
    (when-let [[_ v] (re-find #"[?&]bench(?:=(\w+))?" (.-search js/location))]   ; ?bench or ?bench=all
      (swap! state assoc :playing false)
      (js/setTimeout #(bench! (= v "all")) 100)))))

(defn reload!
  "Called after every hot reload: rebuild three.js objects so setup changes apply."
  []
  (when-not @exporting
    (stop!)
    (start!)))
