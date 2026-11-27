(ns clanim.brand
  "Channel branding: an intro and outro around a lesson, and a watermark.

    (brand lesson {:intro channel-intro :outro channel-outro :watermark \"Hanzi with Tam\"})

  `join` plays scenes one after another, clearing the screen between them."
  (:require [clojure.string :as str]
            [clanim.anim :as a]
            [clanim.shapes :as s]
            [clanim.solids :as solids]
            [clanim.layout :as lay]))

(def watermark-id ::watermark)

(defn clear-screen
  "A step that removes everything and resets the camera and light."
  []
  {:dur 0 :anims [(a/anim (fn [st _] (merge st (select-keys a/empty-state [:mobs :camera :light :always :traces :background]))))]})

(defn join
  "One scene from several, in order, the screen cleared between them. The first
  one's format is kept."
  [& scenes]
  (let [scenes (remove nil? scenes)]
    (apply a/scene (concat [(a/set-format (:format (first scenes) :landscape))]
                           (interpose (clear-screen) (map :steps scenes))))))

(defn watermark-mob
  "Text (or a .png / .jpg logo) in the bottom-right corner, half transparent."
  [x {:keys [corner opacity size] :or {corner :dr opacity 0.55 size 26}}]
  (let [m (if (re-find #"(?i)\.(png|jpe?g|webp)$" x)
            (solids/image x {:width 1.6 :height 0.9})
            (s/text x {:font-size size :color :white}))]
    (assoc (lay/to-corner m corner {:buff 0.25}) :opacity opacity :z 100 :fixed true)))

(defn brand
  "The scene with an intro before it, an outro after it and a watermark on top
  (each optional): {:intro scene :outro scene :watermark \"text or logo.png\"}."
  [sc {:keys [intro outro watermark] :as opts}]
  (let [wm (when (and watermark (not (str/blank? watermark)))
             (a/add watermark-id (watermark-mob watermark opts)))
        with-wm (fn [part] (when part (update part :steps #(vec (concat (when wm [wm]) %)))))]
    (join (with-wm intro) (with-wm sc) (with-wm outro))))
