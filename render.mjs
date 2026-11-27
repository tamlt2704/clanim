// Render clanim scripts to video, no editor needed:
//
//   node render.mjs lesson1.txt                     -> lesson1.mp4 + lesson1.srt next to it
//   node render.mjs lessons/ --out videos           -> every .txt in lessons/
//   node render.mjs lessons/ --workers 4            -> 4 videos at a time
//
// Options:
//   --out DIR      where the videos go (default: next to each script)
//   --fps N        frames per second (default 60)
//   --size WxH     video size (default: 1920x1080, or 1080x1920 / 1080x1080 for format vertical / square)
//   --workers N    make N videos at the same time, each in its own browser (for a folder of scripts)
//   --software     draw without the graphics card (slower; the default on Linux and in Docker)
//   --url URL      a running clanim page (default: serve dist/app/, made by build-static)
//   --chrome PATH  Chrome or Chromium (default: $CHROME, or the usual install place)
//   --intro FILE   a script played before each one (your channel intro)
//   --outro FILE   a script played after each one
//   --watermark T  text (or a logo .png in the page's folder) in the corner throughout
//
// Frames are rendered at their exact times, so the video is smooth on any computer.
// Narration is silent unless the lines are recorded (playground: Voice, saved to
// public/voice/, which build-static copies) or the script uses :audio files.
import { createServer } from "node:http";
import { existsSync, readFileSync, readdirSync, statSync } from "node:fs";
import { basename, dirname, extname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { defaultChrome, progressLine, runPool } from "./docs/browser-pool.mjs";

if (!globalThis.WebSocket) { console.error(`render.mjs needs Node 22 or newer (this is ${process.version}).`); process.exit(1); }
const args = process.argv.slice(2);
const opt = (name, dflt) => { const i = args.indexOf(name); if (i < 0) return dflt; const v = args[i + 1]; args.splice(i, 2); return v; };
const flag = name => { const i = args.indexOf(name); if (i < 0) return false; args.splice(i, 1); return true; };
const out = opt("--out"), fps = Number(opt("--fps", 60)), size = opt("--size");
const workers = Number(opt("--workers", 1));
let url = opt("--url");
const software = flag("--software") || process.platform === "linux";
flag("--gpu");                                                     // the default now; still accepted
const chrome = opt("--chrome", defaultChrome());
const intro = opt("--intro"), outro = opt("--outro"), watermark = opt("--watermark");
const readIf = f => f ? readFileSync(f, "utf8") : null;
const brandOpts = { intro: readIf(intro), outro: readIf(outro), watermark: watermark || null };
const [width, height] = size ? size.split("x").map(Number) : [null, null];

const files = args.flatMap(a => statSync(a).isDirectory()
  ? readdirSync(a).filter(f => f.endsWith(".txt")).sort().map(f => join(a, f)) : [a]);
if (!files.length) { console.log("usage: node render.mjs script.txt [more.txt | folder] [--out dir] [--workers 4] [--fps 60] [--size 1920x1080]"); process.exit(1); }

// --- serve dist/app/ unless a page was given ---------------------------------------------
const types = { ".html": "text/html", ".js": "text/javascript", ".json": "application/json", ".png": "image/png",
                ".webm": "audio/webm", ".mp3": "audio/mpeg", ".wav": "audio/wav", ".css": "text/css" };
let server;
if (!url) {
  const root = resolve(dirname(fileURLToPath(import.meta.url)), "dist/app");
  if (!existsSync(join(root, "index.html"))) {
    console.error("No dist/app/: run build-static first (or give --url http://localhost:8080/index.html)."); process.exit(1);
  }
  server = createServer((req, res) => {
    const p = join(root, decodeURIComponent(req.url.split("?")[0]).replace(/\.\./g, ""));
    const f = existsSync(p) && statSync(p).isDirectory() ? join(p, "index.html") : p;
    if (!existsSync(f)) { res.writeHead(404); return res.end(); }
    res.writeHead(200, { "content-type": types[extname(f)] || "application/octet-stream" });
    res.end(readFileSync(f));
  });
  await new Promise(r => server.listen(0, "127.0.0.1", r));
  url = `http://127.0.0.1:${server.address().port}/index.html`;
}

let failed = 0;
const t0 = Date.now();
const progress = progressLine();
await runPool({
  items: files, workers,
  launchOpts: { chrome, gpu: !software, url, ready: "typeof clanim !== 'undefined' && !!clanim.boot && !!clanim.boot.render" },
  job: async (b, file) => {
    const name = basename(file, extname(file)).replace(/[^\w\-]/g, "_");
    const t = Date.now();
    const stop = progress.watch(b, name);
    const r = await b.evaluate(`clanim.boot.render(${JSON.stringify(name)}, ${JSON.stringify(readFileSync(file, "utf8"))},
      Object.assign({fps: ${fps}${width ? `, width: ${width}, height: ${height}` : ""}}, ${JSON.stringify(brandOpts)}))`).finally(stop);
    if (r.error) { failed++; progress.log(`${file}${r.line ? `, line ${r.line}` : ""}: ${r.error}`); return; }
    const [mp4] = await b.collect(name, ["mp4", "srt"], resolve(out || dirname(file)));
    progress.log(`${file} -> ${mp4}  (${r.duration.toFixed(1)} s of video in ${((Date.now() - t) / 1000).toFixed(1)} s)`);
  }
});
if (files.length > 1) console.log(`${files.length} scripts in ${((Date.now() - t0) / 1000).toFixed(0)} s on ${Math.min(workers, files.length)} browser(s)`);
server?.close();
process.exit(failed ? 1 : 0);
