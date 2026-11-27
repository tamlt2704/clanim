(ns clanim.api-dump-test
  "Writes docs/api.json (every clanim.core function's docstring) for docs/build.py's API page."
  (:require [cljs.test :refer [deftest is]]
            [clanim.core]))

(deftest write-api-json
  (let [entries (for [[sym v] (sort-by (comp str key) (ns-publics 'clanim.core))
                      :let [{:keys [doc]} (meta v)]]
                  {:name (str sym) :doc (or doc "")})]
    (is (< 100 (count entries)))
    (when (exists? js/require)
      ((.-writeFileSync (js/require "fs")) "docs/api.json" (js/JSON.stringify (clj->js entries) nil 1)))))
