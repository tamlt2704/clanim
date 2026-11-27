(ns clanim.code
  "A small regex syntax highlighter. Pure: source -> lines of [text css-color] runs."
  (:require [clojure.string :as str]))

(def theme
  "VS Code Dark+ colours."
  {:comment "#6A9955" :string "#CE9178" :keyword "#569CD6" :symbol "#9CDCFE"
   :number "#B5CEA8" :plain "#D4D4D4"})

(def languages
  {:clojure {:comment ";"  :symbols true
             :keywords #{"def" "defn" "defn-" "defonce" "let" "fn" "if" "when" "when-not" "cond"
                         "do" "loop" "recur" "ns" "case" "and" "or" "not" "nil" "true" "false"
                         "->" "->>" "doseq" "for"}}
   :python  {:comment "#"
             :keywords #{"def" "return" "if" "elif" "else" "for" "while" "in" "import" "from"
                         "class" "lambda" "None" "True" "False" "and" "or" "not" "with" "as"
                         "self" "yield" "try" "except"}}
   :kotlin  {:comment "//"
             :keywords #{"fun" "val" "var" "class" "object" "if" "else" "when" "for" "while"
                         "return" "import" "package" "true" "false" "null" "data" "private"}}
   :java    {:comment "//"
             :keywords #{"class" "public" "private" "static" "void" "int" "double" "boolean"
                         "if" "else" "for" "while" "return" "new" "import" "package" "true"
                         "false" "null" "final" "var"}}
   :shell {:comment "#"
           :keywords #{"kubectl" "docker" "aws" "eksctl" "helm" "apply" "get" "run" "build" "push"
                       "scale" "delete" "create" "describe" "logs" "sudo" "cd" "ls" "echo" "export"}}
   :javascript {:comment "//"
                :keywords #{"function" "const" "let" "var" "if" "else" "for" "while" "return"
                            "import" "from" "export" "class" "new" "true" "false" "null"
                            "undefined" "await" "async"}}})

(defn- token-re [{:keys [comment symbols]}]
  (re-pattern
   (str "(" (str/replace comment #"[/#;]" #(str "\\" %)) ".*)"          ; 1 comment
        "|(\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^'\\\\]|\\\\.)*')"               ; 2 string
        "|" (if symbols "(:[\\w\\-?!*>/.]+)" "(?!x)(x)")                  ; 3 :keyword
        "|(\\b\\d+(?:\\.\\d+)?\\b)"                                       ; 4 number
        "|([A-Za-z_][\\w\\-?!*>]*)"                                       ; 5 word
        "|(\\s+|.)")))                                                    ; 6 anything else

(defn- classify [lang [_ comment string sym number word]]
  (cond
    comment :comment
    string  :string
    sym     :symbol
    number  :number
    (and word (contains? (:keywords lang) word)) :keyword
    :else   :plain))

(defn highlight
  "Return a vector of lines; each line a vector of [text css-color]."
  [src language]
  (let [lang (get languages language (:clojure languages))
        re   (token-re lang)]
    (mapv (fn [line]
            (mapv (fn [m] [(first m) (theme (classify lang m))])
                  (re-seq re line)))
          (str/split src #"\n" -1))))
