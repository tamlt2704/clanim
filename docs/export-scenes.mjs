// Record registered scenes to video files (for a video channel).
//   node docs/export-scenes.mjs <name-prefix> [out-dir] [options]
//   node docs/export-scenes.mjs zh- videos --workers 4    # all Chinese lessons, 4 at a time
// Options:
//   --workers N     make N videos at the same time, each in its own browser
//   --fps N         frames per second (default 60)
//   --software      draw without the graphics card (slower; the default on Linux and in Docker)
//   --intro NAME --outro NAME --watermark "text"   brand every video (registered scene names)
// Needs the app running (shadow.cmd watch app, or any server hosting it; CLANIM_URL to change it).
// Each frame is rendered and encoded at its exact time, so videos are smooth on any machine.
// Files: <scene>.mp4 and <scene>.srt captions. Narration has sound when a line is recorded
// (the playground's Voice panel, saved to public/voice/) or has an :audio file.
import { resolve } from "node:path";
import { defaultChrome, launch, progressLine, runPool } from "./browser-pool.mjs";

const argv = process.argv.slice(2);
const flagValue = n => { const i = argv.indexOf(n); return i >= 0 ? argv[i + 1] : null; };
const positional = argv.filter((a, i) => !a.startsWith("--") && !(i > 0 && argv[i - 1].startsWith("--") && !["--software", "--gpu"].includes(argv[i - 1])));
const prefix = positional[0] || "";
const out = resolve(positional[1] || "videos");
const software = argv.includes("--software") || process.platform === "linux";
const workers = Number(flagValue("--workers") || 1);
const fps = Number(flagValue("--fps") || 60);
const brand = [flagValue("--intro"), flagValue("--outro"), flagValue("--watermark")];
const url = process.env.CLANIM_URL || "http://localhost:8080/index.html";
const launchOpts = { chrome: defaultChrome(), gpu: !software, url, ready: "typeof clanim !== 'undefined' && !!clanim.player" };

// which scenes
const first = await launch(launchOpts);
const names = JSON.parse(await first.evaluate(
  "JSON.stringify(cljs.core.clj__GT_js(cljs.core.map.call(null, cljs.core.first, cljs.core.deref(clanim.player.registry))))"));
first.close();
const todo = names.filter(n => n.startsWith(prefix));
console.log(`${todo.length} scenes -> ${out}  (${Math.min(workers, todo.length)} at a time, ${software ? "software" : "GPU"} rendering)`);

const t0 = Date.now();
const progress = progressLine();
await runPool({
  items: todo, workers, launchOpts,
  job: async (b, name) => {
    const t = Date.now();
    if (brand.some(Boolean)) await b.evaluate(`void clanim.boot.brand_scene(${[name, ...brand].map(x => JSON.stringify(x)).join(", ")})`);
    await b.evaluate(`void clanim.player.show_BANG_.call(null, ${JSON.stringify(name)})`);
    const stop = progress.watch(b, name);
    try {
      await b.evaluate(`clanim.player.export_BANG_.call(null, cljs.core.PersistentArrayMap.fromArray([cljs.core.keyword("fps"), ${fps}], true)).then(() => 1)`);
    } finally { stop(); }
    const got = await b.collect(name, ["mp4", "srt"], out);
    progress.log(`  ${name}  ${((Date.now() - t) / 1000).toFixed(0)} s${got.length ? "" : "  (no file!)"}`);
  }
});
console.log(`done in ${((Date.now() - t0) / 1000).toFixed(0)} s`);
process.exit(0);
