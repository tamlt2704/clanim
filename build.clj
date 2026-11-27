(ns build
  "Build jars: the clanim library and each plugin.
    clojure -T:build all        ; target/clanim-<version>.jar and target/<plugin>-<version>.jar
    clojure -T:build lib        ; only clanim
    clojure -T:build plugins    ; only the plugins
  The version comes from the VERSION environment variable (default 0.1.0-SNAPSHOT).
  The jars contain ClojureScript sources; shadow-cljs compiles them in your project."
  (:require [clojure.tools.build.api :as b]
            [clojure.java.io :as io]))

(def version (or (System/getenv "VERSION") "0.1.0-SNAPSHOT"))

(defn- build-jar [{:keys [lib root description]}]
  (let [class-dir (str "target/" (name lib) "/classes")
        basis     (b/create-basis {:project (str root "/deps.edn")})
        src-dirs  (mapv #(str root "/" %) (:paths (read-string (slurp (str root "/deps.edn")))))
        jar-file  (format "target/%s-%s.jar" (name lib) version)]
    (b/delete {:path class-dir})
    (b/write-pom {:class-dir class-dir :lib lib :version version :basis basis :src-dirs src-dirs
                  :pom-data  [[:description description]]})
    (b/copy-dir {:src-dirs src-dirs :target-dir class-dir})
    (b/jar {:class-dir class-dir :jar-file jar-file})
    (println "wrote" jar-file)
    jar-file))

(defn lib [_]
  (build-jar {:lib 'clanim/clanim :root "."
              :description "Manim-style math animation for ClojureScript: 2D and 3D, REPL, export."}))

(defn plugins [_]
  (doall
   (for [dir (sort (.listFiles (io/file "plugins")))
         :when (.exists (io/file dir "plugin.edn"))
         :let [{:keys [name description]} (read-string (slurp (io/file dir "plugin.edn")))]]
     (build-jar {:lib (symbol "clanim" name) :root (str "plugins/" (.getName dir)) :description description}))))

(defn all [_]
  (b/delete {:path "target"})
  (lib nil)
  (plugins nil))
