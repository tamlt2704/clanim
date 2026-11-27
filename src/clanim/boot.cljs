(ns clanim.boot
  "Entry point: playground.html gets the playground, any other page the player."
  (:require [clojure.string :as str]
            [clanim.player :as player]
            [clanim.recorder :as recorder]
            [clanim.script :as script]
            [clanim.brand :as brand]
            [clanim.voice]
            [clanim.playground :as playground]))

(defn init! []
  (if (str/includes? (.-pathname js/location) "playground")
    (playground/init!)
    (do (player/init!)
        (recorder/load!))))          ; narration recorded in this browser

(declare register-script)

(defn ^:export render
  "For render.mjs: compile a script, show it and export it as <name>.mp4 (+ .srt).
  Returns a promise of {ok: true} or {error: message, line: n}."
  [name src ^js opts]
  (let [^js r (register-script name src opts)]
    (if (.-error r)
      (js/Promise.resolve r)
      (-> (js/Promise.resolve
           (player/export! (cond-> {}
                             (.-fps opts) (assoc :fps (.-fps opts))
                             (.-width opts) (assoc :width (.-width opts) :height (.-height opts)))))
          (.then (fn [_] #js {:ok true :duration (.-duration r)}))
          (.catch (fn [e] #js {:error (str "export failed: " (.-message e))}))))))

(defn ^:export register-script
  "Compile a script (with opts.intro / outro / watermark) and register it as scene `name`.
  -> {ok, duration} or {error, line}."
  [name src ^js opts]
  (let [parts (for [[k s] [[:intro (.-intro opts)] [:main src] [:outro (.-outro opts)]] :when s]
                [k (script/run s)])
        bad (some (fn [[k r]] (when (:error r) [k r])) parts)
        {:keys [error line]} (second bad)
        got (into {} (map (fn [[k r]] [k (:scene r)]) parts))
        scene (when-not bad
                (cond-> (:main got)
                  (or (:intro got) (:outro got) (.-watermark opts))
                  (brand/brand {:intro (:intro got) :outro (:outro got) :watermark (.-watermark opts)})))]
    (if error
      #js {:error (str (when (not= :main (first bad)) (str "in the " (cljs.core/name (first bad)) ": ")) error) :line line}
      (do (player/register! name scene)
          (player/show! name)
          #js {:ok true :duration (:duration scene)}))))

(defn ^:export brand-scene
  "For export-scenes.mjs: wrap registered scene `name` with registered scenes as intro
  and outro (names or nil) and a watermark text (or nil), in place."
  [name intro outro watermark]
  (let [find #(some (fn [[k sc]] (when (= k %) sc)) @player/registry)]
    (when-let [sc (find name)]
      (player/register! name (brand/brand sc {:intro (some-> intro find) :outro (some-> outro find)
                                              :watermark watermark})))))

(defn ^:export info
  "{duration, srt, format} of scene `name`, for the exporters."
  [name]
  (player/show! name)
  (let [sc (player/current-scene)]
    #js {:duration (:duration sc) :srt (clanim.voice/srt sc) :format (cljs.core/name (:format sc :landscape))}))

(defn ^:export progress
  "For render.mjs and export-scenes.mjs: [frame frames] of the export running now, or null."
  []
  (when-let [{:keys [frame frames]} @player/exporting] #js [frame frames]))
