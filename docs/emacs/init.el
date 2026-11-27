;;; init.el --- Emacs for Clojure and clanim (CIDER, clojure-mode, paredit)  -*- lexical-binding: t -*-
;; Set up for clanim; see clanim's docs/learn-clojure.md. M-x clanim-connect connects to a running build.

;; --- the company network re-signs HTTPS: trust its certificates (plus the usual ones) ---------------
(with-eval-after-load 'gnutls
  (add-to-list 'gnutls-trustfiles (expand-file-name "certs/company-ca.pem" user-emacs-directory)))

;; --- packages -------------------------------------------------------------------------------------
(require 'package)
(setq package-archives '(("gnu" . "https://elpa.gnu.org/packages/")
                         ("nongnu" . "https://elpa.nongnu.org/nongnu/")
                         ("melpa-stable" . "https://stable.melpa.org/packages/")
                         ("melpa" . "https://melpa.org/packages/"))
      package-archive-priorities '(("melpa-stable" . 10) ("gnu" . 5) ("nongnu" . 5) ("melpa" . 0)))
(package-initialize)
(dolist (p '(clojure-mode cider paredit))        ; install what is missing, once
  (unless (package-installed-p p)
    (unless package-archive-contents (package-refresh-contents))
    (package-install p)))

(use-package clojure-mode)                       ; syntax, indentation
(use-package paredit                             ; keeps brackets balanced
  :hook ((clojure-mode clojurescript-mode cider-repl-mode emacs-lisp-mode) . paredit-mode))
(use-package cider                               ; the REPL
  :config
  (setq cider-repl-display-help-banner nil
        cider-offer-to-open-cljs-app-in-browser nil
        cider-shadow-default-options ":app"      ; clanim's build, without asking
        cider-repl-pop-to-buffer-on-connect 'display-only
        cider-save-file-on-load t
        cider-eldoc-display-for-symbol-at-point t))

;; --- comfort ----------------------------------------------------------------------------------------
(setq inhibit-startup-screen t
      ring-bell-function #'ignore
      completion-styles '(basic partial-completion flex))
(show-paren-mode 1)
(column-number-mode 1)
(which-key-mode 1)                               ; shows what keys do (built into Emacs 30)
(global-completion-preview-mode 1)               ; inline completion as you type (Emacs 30)
(unless (display-graphic-p) (xterm-mouse-mode 1))

;; --- clanim -----------------------------------------------------------------------------------------
(defgroup clanim nil "The clanim animation library." :group 'tools)
(defcustom clanim-nrepl-host "localhost"
  "Where clanim's build runs: localhost (Windows with mirrored WSL networking, Docker, or WSL itself)."
  :type 'string)
(defcustom clanim-nrepl-port 7888 "clanim's nREPL port (shadow-cljs.edn :nrepl)." :type 'integer)

(defun clanim-connect ()
  "Connect CIDER to the ClojureScript REPL of the running clanim build (shadow-cljs, build :app).
Start the build first (shadow.cmd watch app, or the Docker image) and keep a browser tab open."
  (interactive)
  (cider-connect-cljs (list :host clanim-nrepl-host :port clanim-nrepl-port :cljs-repl-type 'shadow)))

(global-set-key (kbd "C-c c") #'clanim-connect)
;; Once connected:  C-c C-e eval before point,  C-M-x eval the form,  C-c C-k load the file,
;;                  C-c C-d C-d docs (with examples) for the name at point,  C-c C-z the REPL.
