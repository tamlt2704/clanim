# clanim plugins

Plugins are optional extras. Install clanim first, then add only the plugins you want.
Each plugin is a folder here with its own `deps.edn`, a namespace `clanim.plugin.<name>`,
a `plugin.edn` description and an example scene.

| Plugin | Namespace | What it adds | Example |
|---|---|---|---|
| chess | `clanim.plugin.chess` | Board, FEN positions, animated moves (captures, castling, promotion) | `chess/src/demo/chess.cljs` |
| ds | `clanim.plugin.ds` | Data structures: array (highlight, swap, set-value, pointer), stack (push, pop), heap (animated sift), tree, graph (highlight node/edge, show-edge, weights, traverse) | `ds/src/demo/ds.cljs` |
| physics | `clanim.plugin.physics` (alias `phys`) | Bouncing balls (gravity, walls, collisions), pendulum, spring, orbits; simulated once, played with `run` | `physics/src/demo/physics.cljs` |
| geo | `clanim.plugin.geo` | Maps from GeoJSON: polygons with holes, lines, points; equirectangular or Mercator, fitted to a box; per-feature styles, colour scales, labels, highlight | `geo/src/demo/geo.cljs` |
| hanzi | `clanim.plugin.hanzi` (alias `zh`) | Chinese characters: stroke-order writing with a brush, pictograms that morph into characters, 106 ready-made lessons (`clanim.plugin.hanzi-lessons`, batch export with `docs/export-scenes.mjs`). Needs `npm install hanzi-writer-data@2.0.1` (Arphic Public License) | `hanzi/src/demo/hanzi.cljs` |
| cloud | `clanim.plugin.cloud` | AWS/Kubernetes diagrams: region, VPC, AZ, EKS cluster, nodes, pods, containers, LB, DB, S3; schedule, fail, link, request flow, kubectl terminal | `cloud/src/demo/cloud.cljs` |
| algo | `clanim.plugin.algo` | Algorithm walkthroughs: code with the current line highlighted, variables, grids with BFS and shortest paths (use with ds) | `algo/src/demo/algo.cljs` |

## Install a plugin

Add it next to clanim in your project's `deps.edn`:

```clojure
{:deps {clanim/clanim {:local/root "path/to/clanim"}
        clanim/chess  {:local/root "path/to/clanim/plugins/chess"}}}
```

Once clanim is in a git repository you can depend on it by commit instead:

```clojure
clanim/clanim {:git/url "https://your.git/host/clanim.git" :git/sha "<commit>"}
clanim/chess  {:git/url "https://your.git/host/clanim.git" :git/sha "<commit>" :deps/root "plugins/chess"}
```

Then require it and use it in a scene:

```clojure
(ns my.scenes
  (:require [clanim.core :refer [defscene]]
            [clanim.plugin.chess :as chess]))

(defscene opening
  (chess/setup chess/start)
  (chess/moves chess/start ["e2e4" "e7e5" "g1f3"]))
```

Installed plugins also work in the playground, under their short name (`chess/board`).

## Write a plugin

1. Make `plugins/<name>/` with `deps.edn` (`{:paths ["src"]}`) and `plugin.edn`.
2. Write `src/clanim/plugin/<name>.cljs`. Build on `clanim.core`: return mobjects
   (maps), animations, or lists of steps, so users can mix them with everything else.
3. Register the public functions for the playground at the end of the namespace:
   `(m/register-plugin! 'clanim.plugin.<name> {'board board ...})`.
4. Add an example `defscene` in `src/demo/<name>.cljs`, and tests.
5. Add a row to the table above.
