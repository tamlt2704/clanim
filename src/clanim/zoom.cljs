(ns clanim.zoom
  "A zoomed inset (Manim's ZoomedScene): the scene inside :frame is drawn again,
  magnified, in the :display rectangle. Both are [center-x center-y width height]
  in scene units. Animate it like any mobject: `transform` to a new zoomed-view
  moves, resizes or pops the display out."
  (:require [clanim.shapes :refer [base]]))

(defn zoomed-view
  [{:keys [frame display] :or {frame [0 0 1.8 0.3] display [3.6 2 6 1]}}]
  (merge base {:kind :zoom :frame frame :display display}))

(defn pop-out-from
  "The display collapsed onto the frame (the start of Manim's pop-out animation)."
  [zv]
  (assoc zv :display (:frame zv)))
