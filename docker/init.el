;;; init.el --- Emacs for clanim: CIDER, clojure-mode, paredit  -*- lexical-binding: t -*-
(require 'package)
(setq package-archives '(("gnu" . "https://elpa.gnu.org/packages/")
                         ("nongnu" . "https://elpa.nongnu.org/nongnu/")
                         ("melpa-stable" . "https://stable.melpa.org/packages/")))
(package-initialize)
(dolist (p '(clojure-mode cider paredit))
  (unless (package-installed-p p)
    (unless package-archive-contents (package-refresh-contents))
    (package-install p)))

(setq inhibit-startup-screen t
      cider-repl-display-help-banner nil
      cider-offer-to-open-cljs-app-in-browser nil
      cider-shadow-default-options ":app"          ; the build to connect to, without asking
      cider-repl-pop-to-buffer-on-connect 'display-only)
(dolist (h '(clojure-mode-hook clojurescript-mode-hook cider-repl-mode-hook emacs-lisp-mode-hook))
  (add-hook h #'paredit-mode))
(show-paren-mode 1)
(xterm-mouse-mode 1)

(defun clanim-connect ()
  "Connect CIDER to the ClojureScript REPL of the running clanim build."
  (interactive)
  (cider-connect-cljs (list :host "localhost" :port 7888 :cljs-repl-type 'shadow)))

;; Started by docker/start.sh with CLANIM_CONNECT=1: open a scene file and connect.
(when (getenv "CLANIM_CONNECT")
  (add-hook 'emacs-startup-hook
            (lambda ()
              (find-file "/work/clanim/src/demo/scenes.cljs")
              (clanim-connect))))
