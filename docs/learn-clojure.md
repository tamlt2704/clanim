# Learn Clojure (for Java developers), from Hello World to clanim

You know Java. You have never written Clojure. By the end of this guide you will run
Clojure from Emacs, work the way Clojure programmers do (in the REPL), and write your
own clanim animations.

Each part ends with something that runs. Type the code yourself; it sticks better.

| Part | You will |
|---|---|
| [Why Clojure?](#why-clojure) | the reasons, with Java side by side |
| [0. Install](#0-install) | Java, the Clojure CLI, Emacs with CIDER |
| [1. Hello, world](#1-hello-world) | run Clojure three ways |
| [2. Read Clojure](#2-read-clojure-in-10-minutes) | the syntax, compared with Java |
| [3. The REPL in Emacs](#3-the-repl-in-emacs) | evaluate code from your editor |
| [4. Data and functions](#4-data-and-functions) | maps, vectors, `map`/`filter`/`reduce`, no classes |
| [5. Things Java does differently](#5-things-java-does-differently) | immutability, `nil`, loops, state, interop |
| [6. ClojureScript](#6-clojurescript) | the same language in the browser |
| [7. Your first clanim project](#7-your-first-clanim-project) | a scene in the browser, driven from Emacs |
| [8. Grow the scene](#8-grow-the-scene) | animations, groups, functions that build scenes |
| [Cheat sheets](#cheat-sheets) | Java to Clojure, Emacs keys |

---

## Why Clojure?

Clojure is a Lisp that runs on the JVM (and, as ClojureScript, in the browser). You keep
the JVM, its libraries and its tooling, and you get a smaller language built around plain
data and functions. Below are the main reasons people switch, each with Java side by side.

### 1. Data is just data

A Java program describes data with classes: fields, constructor, getters, `equals`,
`hashCode`, `toString`. Clojure uses maps and vectors, which already have all of that.

```java
// Java (even with a record, every shape of data needs its own type)
record Order(String id, String customer, List<Item> items, String status) {}
record Item(String sku, int qty, double price) {}
```

```clojure
;; Clojure: no type to declare. Print it, compare it, save it as JSON/EDN as-is.
(def order {:id "A-17" :customer "ann" :status :open
            :items [{:sku "pen" :qty 3 :price 1.5}
                    {:sku "pad" :qty 1 :price 4.0}]})

(get-in order [:items 0 :sku])                    ;=> "pen"
(assoc order :status :paid)                       ; a new order, status changed
(update-in order [:items 0 :qty] inc)             ; a new order, first qty + 1
```

Because every piece of data uses the same few structures, the same ~100 core functions
(`get`, `assoc`, `update`, `map`, `filter`, `group-by`, ...) work on all of it. In Java each
class brings its own API to learn.

### 2. Less code for the same job

Total value per customer of the open orders:

```java
// Java
Map<String, Double> totals = orders.stream()
    .filter(o -> o.status().equals("open"))
    .collect(Collectors.groupingBy(Order::customer,
        Collectors.summingDouble(o -> o.items().stream()
            .mapToDouble(i -> i.qty() * i.price()).sum())));
```

```clojure
;; Clojure
(defn order-total [o]
  (reduce + (map #(* (:qty %) (:price %)) (:items o))))

(defn open-totals [orders]
  (let [by-customer (->> orders
                         (filter #(= :open (:status %)))
                         (group-by :customer))]
    (update-vals by-customer #(reduce + (map order-total %)))))

(open-totals [order])                             ;=> {"ann" 8.5}
```

Same idea as streams, but streams are an add-on in Java; in Clojure this is the normal way
to write everything.

### 3. The REPL: change a running program

In Java the loop is edit, compile, restart, click back to where you were, check. In Clojure
you send one function to the running program from your editor (one key in Emacs) and see the
result immediately. The program keeps its state; only the function changes.

For clanim this means: the browser keeps showing your animation, you change a colour or a
timing in Emacs, press `C-c C-c`, and the scene updates without a reload. Part 3 and Part 7
show how.

### 4. Immutable values make concurrency and debugging simpler

A Java object can be changed by anyone holding a reference, so you defend it with copies,
`final`, `synchronized` or locks. Clojure values never change, so they can be shared freely
between threads. When you do need changing state, you put it in one `atom` and update it
with a function:

```java
// Java
private int hits = 0;
public synchronized void hit() { hits++; }
```

```clojure
;; Clojure: thread-safe, no lock to forget
(def hits (atom 0))
(swap! hits inc)

;; 1000 updates from 10 threads, no lost writes
(let [fs (doall (for [_ (range 10)]
                  (future (dotimes [_ 100] (swap! hits inc)))))]
  (run! deref fs)
  @hits)                                          ;=> 1001
```

Debugging is easier for the same reason: a value you printed a minute ago is still the
same value.

### 5. Pure functions are easy to test

A function that only reads its arguments and returns a value needs no mocks, no setup and
no teardown:

```clojure
(order-total order)                               ;=> 8.5
(= {"ann" 8.5} (open-totals [order]))             ;=> true

;; as a unit test
(require '[clojure.test :refer [deftest is run-tests]])
(deftest totals
  (is (= 8.5 (order-total order)))
  (is (= {} (open-totals [(assoc order :status :paid)]))))
(run-tests)                                       ; Ran 1 tests ... 0 failures
```

clanim is built this way: a scene is a function from *time* to *what is on screen*. That's
why you can jump to any second of an animation, scrub backwards, export frames, and test a
scene without a browser (see `test/clanim/`).

### 6. You keep Java

Every Java library works from Clojure (`(LocalDate/now)`, `(.getYear d)`, see Part 5), and
a Clojure project builds to a normal jar. You don't give up Maven Central, your JDK or your
deployment. ClojureScript does the same for JavaScript: clanim uses three.js and MathJax
directly.

### 7. Code is data (macros)

Clojure code is written as lists and vectors, so programs can build code. That's how
libraries add new syntax without waiting for a new language version. clanim's `defscene` is
a macro: it defines a scene *and* registers it with the player, in one line.

### When Clojure is a worse fit

To be fair:

- **Hiring and team size.** Fewer developers know it than Java.
- **Static types.** There's no compiler checking types. You rely on the REPL, tests and
  optional tools (`clojure.spec`, Malli, clj-kondo for linting).
- **Error messages** can be long Java stack traces; read from the top for your own namespace.
- **Startup time** of the JVM makes Clojure poor for tiny command-line tools (Babashka fixes
  that for scripts).
- **Heavy numeric loops** need type hints to reach Java speed.

For exploring ideas, working with data, and anything where seeing results immediately
matters (like animation), the trade is usually worth it.

---

## 0. Install

You need three things: **Java 17+**, the **Clojure CLI** (`clojure` / `clj`), and
**Emacs 29+** (it has `use-package` built in).

**Java.** `java -version` should print 17 or newer (Temurin is a good choice).

**Clojure CLI.**

- Linux / WSL: the official installer
  ```sh
  curl -L -O https://github.com/clojure/brew-install/releases/latest/download/linux-install.sh
  chmod +x linux-install.sh && sudo ./linux-install.sh
  ```
- macOS: `brew install clojure/tools/clojure`
- Windows: [deps.clj](https://github.com/borkdude/deps.clj) is a single-file Clojure CLI.
  This repository already has it: wherever this guide says `clojure`, you can run
  `java -jar .tools\deps.jar` instead (behind a company proxy, also
  `set JAVA_TOOL_OPTIONS=-Djavax.net.ssl.trustStoreType=WINDOWS-ROOT`, like `shadow.cmd` does).

Check: `clojure -M -e "(println (+ 1 2))"` prints `3`. The first run downloads Clojure itself.

> Pick one place to work: either everything in Windows (Windows Emacs, Windows Java) or
> everything in WSL. Mixing them works, but ports and paths get confusing.

**Emacs packages.** Put this in `~/.emacs.d/init.el` and restart Emacs:

```elisp
(require 'package)
(add-to-list 'package-archives '("melpa" . "https://melpa.org/packages/") t)
(package-initialize)

(use-package clojure-mode :ensure t)            ; syntax, indentation
(use-package cider :ensure t                     ; the REPL integration
  :config (setq cider-repl-display-help-banner nil))
(use-package paredit :ensure t                   ; keeps parentheses balanced
  :hook ((clojure-mode clojurescript-mode cider-repl-mode emacs-lisp-mode) . paredit-mode))
```

**A ready-made config.** clanim has one: copy `docs/emacs/init.el` to `~/.emacs.d/init.el`. It
installs CIDER, clojure-mode and paredit, and adds `M-x clanim-connect` (also `C-c c`), which connects
to a running clanim build on `localhost:7888` without any questions. Behind a company proxy that
re-signs HTTPS, put the company's root certificates in `~/.emacs.d/certs/company-ca.pem` first
(clanim's `docker/certs/README.md` shows how to export them on Windows).

**Emacs in WSL, build on Windows.** WSL reaches Windows' `localhost` only with mirrored networking:
put `networkingMode=mirrored` under `[wsl2]` in `C:\Users\<you>\.wslconfig` and run `wsl --shutdown`
once. Or run the build in Docker (`docker/README.md`) and connect to it the same way.

Paredit feels strange for a day, then you won't want to live without it: you can never
have unbalanced parentheses. `C-)` pulls the next form into the current list ("slurp"),
`C-}` pushes the last one out ("barf"). If it annoys you at first, remove that block.

---

## 1. Hello, world

**From the command line**

```sh
clojure -M -e '(println "Hello, world!")'
```

Note where the parentheses are: `(println "Hello, world!")` is Java's
`System.out.println("Hello, world!")`. The function name moves *inside* the parentheses.

**From a file.** Save as `hello.clj`, run `clojure -M hello.clj`:

```clojure
(println "Hello, world!")
```

No class, no `main`, no semicolons. A Clojure file is a list of expressions, run top to bottom.

**As a project with a main function** (the Java-like way). Make this layout:

```
hello/
  deps.edn             {:paths ["src"]}
  src/hello/core.clj
```

```clojure
;; src/hello/core.clj
(ns hello.core)            ; namespace = Java package + class; file path matches it

(defn -main [& args]       ; like public static void main(String... args)
  (println (str "Hello, " (or (first args) "world") "!")))
```

```sh
clojure -M -m hello.core          # Hello, world!
clojure -M -m hello.core Tam      # Hello, Tam!
```

`deps.edn` is your `pom.xml`, much shorter: `:paths` is the source folders, and later
`:deps` lists libraries.

---

## 2. Read Clojure in 10 minutes

**Everything is `(function arg1 arg2 ...)`.** There are no operators, no statements; only
expressions that return values.

| Java | Clojure |
|---|---|
| `1 + 2 * 3` | `(+ 1 (* 2 3))` |
| `a > b` | `(> a b)` |
| `Math.max(a, b)` | `(max a b)` |
| `s.toUpperCase()` | `(.toUpperCase s)` or `(clojure.string/upper-case s)` |
| `x == null` | `(nil? x)` |
| `"a" + b` | `(str "a" b)` |

**Values you will see**

```clojure
42  3.14  1/3                 ; numbers (1/3 is an exact fraction)
"text"                        ; string (Java String)
\a                            ; character
true false nil                ; nil is Java's null
:name                         ; keyword: a name that stands for itself, used as map keys
[1 2 3]                       ; vector (like ArrayList, but immutable)
{:name "Ada" :age 36}         ; map (like HashMap, immutable)
#{1 2 3}                      ; set
'(1 2 3)                      ; list (the quote stops it being called as a function)
```

Commas are whitespace: `{:a 1, :b 2}` is the same as `{:a 1 :b 2}`.

**Naming things**

```clojure
(def pi-ish 3.14)                    ; a global constant (like static final)

(defn area [r]                       ; a function: name, [parameters], body
  (* pi-ish r r))                    ; the last expression is the return value

(area 2)                             ;=> 12.56

(let [w 3                            ; local names, like final local variables
      h 4]
  (* w h))                           ;=> 12
```

**Choices**

```clojure
(if (> x 0) "positive" "not positive")     ; if is an expression, like ?: in Java

(when (> x 0)                              ; if without else; can hold several expressions
  (println "positive")
  :done)

(cond                                      ; if / else if / else
  (< x 0) "negative"
  (= x 0) "zero"
  :else   "positive")
```

**Anonymous functions** (Java lambdas)

```clojure
(fn [x] (* x x))     ; x -> x * x
#(* % %)             ; the same, short form: % is the argument (%1 %2 for several)
```

That's most of the syntax. The rest of the language is functions.

---

## 3. The REPL in Emacs

The REPL (Read-Eval-Print Loop) is how Clojure is written: you keep a program running and
send it one expression at a time from your editor. No compile-restart cycle.

1. Open `hello/src/hello/core.clj` in Emacs.
2. `M-x cider-jack-in` (or `C-c C-x j j`). CIDER starts Clojure for this project and opens a
   REPL buffer. The first time takes a minute.
3. Put the cursor after `(println "hi")` anywhere in the file and press `C-x C-e`: the result
   shows inline. Try it on `(+ 1 2)`, on `(area 2)` after evaluating the `defn`.

The keys you'll use all the time:

| Keys | Does |
|---|---|
| `C-x C-e` | evaluate the expression before the cursor |
| `C-M-x` | evaluate the top-level form the cursor is in (a whole `defn`) |
| `C-c C-k` | evaluate (load) the whole file |
| `C-c C-z` | jump between the file and the REPL buffer |
| `C-c C-d C-d` | documentation for the name under the cursor |
| `M-.` / `M-,` | jump to a definition / jump back |
| `C-c C-p` | evaluate and pretty-print the result in a buffer |
| `C-c C-q` | quit the REPL |

The workflow: change a `defn`, `C-M-x`, call it with `C-x C-e`, repeat. You'll rarely restart.

Try it now: add `(defn greet [name] (str "Hello, " name))` to the file, `C-M-x` it, then
type `(greet "you")` in the REPL buffer.

---

## 4. Data and functions

In Java you'd write classes. In Clojure you mostly use **maps** and **functions on them**.

```clojure
(def ada {:name "Ada" :born 1815 :langs ["math" "English"]})

(:name ada)                   ;=> "Ada"      a keyword is a function that looks itself up
(get ada :born)               ;=> 1815
(assoc ada :born 1816)        ;=> a NEW map with :born changed; ada itself is unchanged
(update ada :born inc)        ;=> new map with (inc 1815)
(dissoc ada :langs)           ;=> new map without :langs
(get-in ada [:langs 0])       ;=> "math"
```

**Collections and the big three**

```clojure
(def nums [1 2 3 4 5 6])

(map inc nums)                ;=> (2 3 4 5 6 7)       apply to each
(filter even? nums)           ;=> (2 4 6)             keep some
(reduce + nums)               ;=> 21                  combine all
(conj nums 7)                 ;=> [1 2 3 4 5 6 7]     add (at the end, for vectors)
(count nums) (first nums) (rest nums) (nth nums 2)
(range 5)                     ;=> (0 1 2 3 4)
(into {} [[:a 1] [:b 2]])     ;=> {:a 1, :b 2}
```

**`for`** builds a sequence (it is not a loop statement):

```clojure
(for [x (range 3)
      y [:a :b]]
  [x y])
;=> ([0 :a] [0 :b] [1 :a] [1 :b] [2 :a] [2 :b])
```

**Threading macros** turn nested calls into a pipeline, like Java streams:

```clojure
;; Java: nums.stream().filter(n -> n % 2 == 0).map(n -> n * n).reduce(0, Integer::sum)
(->> nums
     (filter even?)
     (map #(* % %))
     (reduce +))              ;=> 56

;; -> puts the value first instead of last: good for maps
(-> ada (assoc :field "computing") (update :born inc))
```

**Destructuring** pulls values out of maps and vectors by shape:

```clojure
(let [{:keys [name born]} ada      ; name = (:name ada), born = (:born ada)
      [a b & more] nums]           ; a = 1, b = 2, more = (3 4 5 6)
  (str name " " born " " a b))

(defn describe [{:keys [name born]}]   ; works in parameters too
  (str name " was born in " born))
```

---

## 5. Things Java does differently

**Immutable by default.** `assoc`, `conj`, `update` return new values; nothing changes in
place. It's cheap (the new value shares structure with the old). You stop worrying about who
else holds a reference.

**No loops with counters.** Use `map`/`filter`/`reduce`/`for`. When you really need a loop:

```clojure
(loop [i 0 acc []]                 ; i and acc start at 0 and []
  (if (< i 5)
    (recur (inc i) (conj acc (* i i)))   ; jump back to loop with new values
    acc))                          ;=> [0 1 4 9 16]

(doseq [x [1 2 3]] (println x))   ; for side effects (printing), like a for-each
```

**Truthiness.** Only `false` and `nil` are false. `0`, `""` and empty lists are true.

**Equality.** `=` compares values (like `.equals`), for any data: `(= [1 2] [1 2])` is `true`.

**Changing state on purpose: atoms.**

```clojure
(def counter (atom 0))     ; a box holding a value
(swap! counter inc)        ; change it with a function: now 1
@counter                   ;=> 1   (@ reads it, like .get())
(reset! counter 10)
```

**Errors**

```clojure
(try
  (/ 1 0)
  (catch ArithmeticException e (str "oops: " (.getMessage e)))
  (finally (println "done")))
```

**Java interop** (on the JVM). Any Java class works:

```clojure
(import 'java.time.LocalDate)
(LocalDate/now)                          ; static method: Class/method
(.getYear (LocalDate/now))               ; instance method: (.method object args)
(java.util.ArrayList.)                   ; new ArrayList()  (trailing dot = new)
(Math/sqrt 2.0)
```

**Namespaces and requires** (Java imports):

```clojure
(ns my.app
  (:require [clojure.string :as str]     ; like import, with a short alias
            [clojure.set :refer [union]])) ; bring one name in unqualified

(str/upper-case "hi")
(union #{1} #{2})
```

**Where are the classes?** Use maps for data, functions for behaviour. For polymorphism there
are `defprotocol`/`defrecord` and `defmulti`; you won't need them for clanim.

---

## 6. ClojureScript

ClojureScript is Clojure compiled to JavaScript: the same syntax, functions and data, running
in the browser. clanim is written in it. The differences you'll meet:

| JVM Clojure | ClojureScript |
|---|---|
| Java classes, `(Math/sqrt 2)` | JavaScript: `(js/Math.sqrt 2)`, `js/console`, `js/document` |
| `(.method obj)` | the same, on JS objects |
| | `(.-prop obj)` reads a property, `(set! (.-prop obj) v)` sets it |
| | `#js {:a 1}` makes a JS object; `(clj->js m)` / `(js->clj o)` convert |
| `clojure` runs it | **shadow-cljs** compiles it and serves it to the browser |

The REPL now lives **in the browser tab**: shadow-cljs compiles your code, the page runs it, and
Emacs talks to the page through shadow-cljs. Keep the tab open.

---

## 7. Your first clanim project

clanim is a Manim-style animation library: you describe a scene as steps, and it plays in the
browser. Full setup notes are in [setup.html](setup.html) (Getting started); this is the short
path for Emacs.

**Files** (next to this repository, so the relative path works):

```
my-anim/
  deps.edn
  shadow-cljs.edn
  public/index.html        copy from clanim/public/index.html
  src/my/scenes.cljs
```

```clojure
;; deps.edn
{:paths ["src"]
 :deps  {clanim/clanim        {:local/root "../clj-three-demo"}   ; this repository
         thheller/shadow-cljs {:mvn/version "2.28.20"}
         cider/cider-nrepl    {:mvn/version "0.64.1"}}}           ; so CIDER can do completion, docs, M-.
```

```clojure
;; shadow-cljs.edn
{:deps     true
 :dev-http {8080 "public"}
 :builds
 {:app {:target     :browser
        :output-dir "public/js"
        :asset-path "js"
        :modules    {:main {:entries [my.scenes] :init-fn clanim.boot/init!}}
        :devtools   {:after-load clanim.player/reload!}}}}
```

```clojure
;; src/my/scenes.cljs
(ns my.scenes
  (:require [clanim.core :refer [defscene]]))

(defscene hello
  (play (create :c (circle {:radius 1.5 :color :blue :fill-opacity 0.5})))
  (play (transform :c (square {:side 3 :color :green :fill-opacity 0.5})))
  (play (rotate :c (/ tau 4))))
```

Also run `npm install three@0.170.0 mathjax-full@3.2.2 polygon-clipping@0.15.7 process@0.11.10`
in `my-anim/` (shadow-cljs would also install them from clanim's `deps.cljs`).

**Run it.** In a terminal in `my-anim/`:

```sh
clojure -M -m shadow.cljs.devtools.cli watch app
```

Wait for `Build completed`, open <http://localhost:8080/index.html>: a blue circle becomes a
green square and turns. (Warnings mentioning `piggieback` are harmless with shadow-cljs.)

**Connect Emacs.** Open `src/my/scenes.cljs`, then `M-x cider-connect-cljs`:
host `localhost`, port: the number in `.shadow-cljs/nrepl.port`, REPL type `shadow`, build
`:app`. A REPL buffer opens, connected to the browser tab.

Now the loop that makes this fun:

1. Change `:blue` to `:red` in the file and save: the browser updates (hot reload).
2. Or don't save: put the cursor in the `defscene` and press `C-M-x`. Same result.
3. In the REPL buffer (or with `C-x C-e` on these lines in a scratch file):

```clojure
(require '[clanim.core :as m])
(m/seek! 1.5)                       ; jump to 1.5 s, paused
(m/state-at my.scenes/hello 1.5)    ; the whole frame as data: every shape, the camera
(m/show! "hello")                   ; play it again
```

`state-at` is the heart of clanim: a scene is a function from time to plain data. You can look
at any moment as a map, which is the Clojure way of debugging.

**No Emacs at hand?** Two other ways to the same REPL:

- In a second terminal, with the watch running and the page open: `clojure -M:repl` (on Windows
  `java -jar .tools\deps.jar -M:repl`), then `(shadow.cljs.devtools.api/repl :app)`. Type forms; they
  run in the browser. (In your own project, add the `:repl` alias from clanim's `deps.edn`.)
- Docker: `docker run -it -p 127.0.0.1:8080:8080 -p 127.0.0.1:7888:7888 clanim` gives Emacs, CIDER and the REPL already
  connected (see `docker/README.md` in clanim).
- The playground (`http://localhost:8080/playground.html`) has a **REPL** button (Ctrl+`). It runs
  in the page, sees what your playground code defined, and needs no build at all.

---

## 8. Grow the scene

Each exercise builds on the last. Use `C-M-x` after each change.

**Several animations at once.** Everything inside one `play` runs together:

```clojure
(defscene two
  (play (create :a (circle {:color :blue :at [-2 0]}))
        (create :b (star {:color :gold :at [2 0]})))
  (play {:run-time 2}                       ; options map first: slower
        (shift :a [0 1.5])
        (rotate :b tau)))
```

**Text and LaTeX**

```clojure
(defscene math
  (play (write :t (title "Pythagoras")))
  (play (write :eq (tex "a^2 + b^2 = c^2" {:font-size 72}))))   ; backslashes are doubled: "\\pi"
```

**Plain Clojure builds scenes.** A scene is a list of steps, so `for` and `let` work inside it:

```clojure
(defscene row
  (for [i (range 5)]
    (play {:run-time 0.4}
          (create (keyword (str "d" i)) (dot {:radius 0.3 :at [(- (* 1.5 i) 3) 0] :color :teal})))))
```

**Write your own helpers.** Ordinary functions that return shapes or steps:

```clojure
(ns my.scenes
  (:require [clanim.core :as m :refer [defscene]]))

(defn labelled-circle [id label at]
  [(m/play (m/create id (m/circle {:at at :color :blue :fill-opacity 0.4})))
   (m/play (m/write (keyword (str (name id) "-label"))
                    (m/next-to (m/text label {:font-size 28}) (m/circle {:at at}) :down)))])

(defscene labels
  (labelled-circle :a "first" [-3 0])
  (labelled-circle :b "second" [3 0]))
```

Outside `defscene` the API needs the `m/` prefix; inside it, names are available directly.

**3D**

```clojure
(defscene ball
  (set-camera {:phi (deg 65) :theta (deg -45) :projection :persp})
  (play (create :s (sphere {:radius 1.5 :texture {:checker [:blue :teal]}})))
  (play {:run-time 3} (orbit-camera (deg 180))))
```

**A plugin.** Add `clanim/ds {:local/root "../clj-three-demo/plugins/ds"}` to `deps.edn`
(restart the watch), then:

```clojure
(ns my.scenes
  (:require [clanim.core :refer [defscene]]
            [clanim.plugin.ds :as ds]))

(defscene swap-demo
  (ds/array :a [5 2 8 1])
  (play (ds/highlight :a 0) (ds/highlight :a 3))
  (play (ds/swap :a 0 3)))
```

**Export a video**: press `e` in the player, or `(m/export!)` in the REPL.

Where to go next: the [Features](features.html) page shows every animation with its code, the
[Manim gallery](gallery.html) has 27 complete scenes to read and change, and the playground
(`playground.html`) runs code without any setup.

---

## Cheat sheets

### Java to Clojure

| Java | Clojure |
|---|---|
| `int x = 5;` | `(def x 5)` / `(let [x 5] ...)` |
| `int add(int a, int b) { return a + b; }` | `(defn add [a b] (+ a b))` |
| `add(1, 2)` | `(add 1 2)` |
| `x -> x * 2` | `(fn [x] (* x 2))` / `#(* % 2)` |
| `if (a) b; else c;` | `(if a b c)` |
| `switch` | `(case k :a 1 :b 2 0)` / `cond` |
| `new ArrayList<>(List.of(1,2))` | `[1 2]` |
| `map.put("k", v)` | `(assoc m :k v)` (returns a new map) |
| `map.get("k")` | `(:k m)` / `(get m :k)` |
| `list.stream().map(f).collect(...)` | `(map f xs)` / `(mapv f xs)` for a vector |
| `for (int i = 0; i < n; i++)` | `(dotimes [i n] ...)` / `(for [i (range n)] ...)` |
| `s.length()` | `(count s)` |
| `obj.method(arg)` | `(.method obj arg)` |
| `Class.staticMethod()` | `(Class/staticMethod)` |
| `class Point { int x, y; }` | `{:x 1 :y 2}` |
| `null` | `nil` |
| `throw new RuntimeException("x")` | `(throw (ex-info "x" {:some :data}))` |

### Emacs / CIDER

| Keys | Does |
|---|---|
| `M-x cider-jack-in` | start a Clojure REPL for this project |
| `M-x cider-connect-cljs` | connect to a running shadow-cljs (`shadow`, build `:app`) |
| `C-x C-e` | evaluate the expression before the cursor |
| `C-M-x` | evaluate the top-level form |
| `C-c C-k` | load the file |
| `C-c C-z` | file ⇄ REPL |
| `C-c C-d C-d` | docs |
| `M-.` / `M-,` | go to definition / back |
| `C-)` / `C-}` | paredit: slurp / barf |
| `C-c C-q` | quit the REPL |

### When something goes wrong

| You see | It means |
|---|---|
| `Unable to resolve symbol: foo` | not defined yet (evaluate its `defn`), a typo, or missing `:require` |
| `Wrong number of args (2) passed to` | the call doesn't match the function's parameter list |
| `class java.lang.Long cannot be cast to class clojure.lang.IFn` | something like `(5)`: a value was called as a function, usually an extra `(` |
| `EOF while reading` | unbalanced parentheses or quotes (paredit prevents this) |
| CIDER `No linked REPL` | connect first (`cider-connect-cljs`), and keep the browser tab open |

### More to read

- [Clojure for the Brave and True](https://www.braveclojure.com/) (free online book)
- [ClojureDocs](https://clojuredocs.org/) (every core function, with examples)
- [CIDER documentation](https://docs.cider.mx/)
- [shadow-cljs User's Guide](https://shadow-cljs.github.io/docs/UsersGuide.html)
