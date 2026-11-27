// A pool of headless Chrome processes for making videos: each one exports whole videos, one
// after another, taking the next from a shared queue (render.mjs, docs/export-scenes.mjs: --workers N).
// Each Chrome loads the app once, so a batch of many videos keeps every browser busy.
import { spawn } from "node:child_process";
import { copyFileSync, existsSync, mkdirSync, rmSync } from "node:fs";
import { cpus, tmpdir } from "node:os";
import { join } from "node:path";

const sleep = ms => new Promise(r => setTimeout(r, ms));
export const defaultChrome = () => process.env.CHROME ||
  (process.platform === "win32" ? "C:/Program Files/Google/Chrome/Application/chrome.exe"
   : process.platform === "darwin" ? "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" : "chromium");
export const maxWorkers = () => Math.max(1, Math.min(6, Math.floor(cpus().length / 3)));

/** A headless Chrome on `url` with its own profile and download folder, driven over DevTools.
 *  gpu: use the graphics card (fast); false: software rendering (works everywhere, slow). */
export async function launch({ chrome = defaultChrome(), gpu = true, url, ready = "typeof clanim !== 'undefined' && !!clanim.boot" }) {
  const port = 9400 + Math.floor(Math.random() * 1500);
  const profile = join(tmpdir(), `clanim-pool-${port}`), dl = join(tmpdir(), `clanim-pool-dl-${port}`);
  mkdirSync(dl, { recursive: true });
  const args = ["--headless=new", `--remote-debugging-port=${port}`, `--user-data-dir=${profile}`, "--window-size=1280,720",
                "--autoplay-policy=no-user-gesture-required", "--no-first-run", "about:blank"];
  if (!gpu) args.unshift("--use-angle=swiftshader", "--enable-unsafe-swiftshader");
  if (process.platform === "linux") args.unshift("--no-sandbox", "--disable-dev-shm-usage");
  const proc = spawn(chrome, args, { stdio: "ignore" });
  let page;
  for (let i = 0; i < 100 && !page; i++) {
    await sleep(200);
    try { page = (await (await fetch(`http://127.0.0.1:${port}/json/list`)).json()).find(t => t.type === "page"); } catch {}
  }
  if (!page) { proc.kill(); throw new Error(`could not start Chrome (${chrome}); give --chrome PATH`); }
  const ws = new WebSocket(page.webSocketDebuggerUrl);
  let id = 0; const waiting = new Map();
  ws.addEventListener("message", e => { const m = JSON.parse(e.data); waiting.get(m.id)?.(m); });
  await new Promise(r => ws.addEventListener("open", r));
  const send = (method, params = {}) => new Promise(r => { const i = ++id; waiting.set(i, r); ws.send(JSON.stringify({ id: i, method, params })); });
  const evaluate = async expr => {
    const r = await send("Runtime.evaluate", { expression: expr, awaitPromise: true, returnByValue: true });
    if (r.error) throw new Error(r.error.message);
    if (r.result.exceptionDetails) throw new Error(r.result.exceptionDetails.exception?.description || "page error");
    return r.result.result.value;
  };
  await send("Browser.setDownloadBehavior", { behavior: "allow", downloadPath: dl });
  await send("Page.navigate", { url: url + (url.includes("?") ? "&" : "?") + "embed" });
  for (let i = 0; i < 150; i++) { await sleep(200); try { if (await evaluate(ready)) break; } catch {} }
  /** Move downloaded <name>.<ext> files to dir (waits for the files the page saves). */
  const collect = async (name, exts, dir) => {
    mkdirSync(dir, { recursive: true });
    const got = [];
    for (const ext of exts) {
      const f = join(dl, `${name}.${ext}`);
      for (let i = 0; i < (ext === exts[0] ? 600 : 30) && !existsSync(f); i++) await sleep(100);
      if (existsSync(f)) { await sleep(200); copyFileSync(f, join(dir, `${name}.${ext}`)); rmSync(f); got.push(join(dir, `${name}.${ext}`)); }
    }
    return got;
  };
  return { evaluate, collect, close: () => { ws.close(); proc.kill(); try { rmSync(dl, { recursive: true, force: true }); } catch {} } };
}

/** Show the progress of the videos being made, on one line that redraws itself:
 *    rubik-cube 45% (812/1800, 34 fps, 29 s left)
 *  progress.watch(browser, name) while a video exports; progress.done(name) when it is saved. */
export function progressLine() {
  const live = new Map();                                              // name -> {frame, frames, t0}
  const tty = process.stdout.isTTY;
  let last = 0;
  const draw = () => {
    const parts = [...live].map(([n, { frame, frames, t0 }]) => {
      const fps = frame / Math.max(0.001, (Date.now() - t0) / 1000);
      const left = fps > 0 ? Math.round((frames - frame) / fps) : "?";
      return `${n} ${Math.floor(100 * frame / Math.max(1, frames))}% (${frame}/${frames}, ${fps.toFixed(0)} fps, ${left} s left)`;
    });
    if (tty) process.stdout.write(`\r\x1b[K${parts.join("   ")}`);
    else if (Date.now() - last > 5000 && parts.length) { last = Date.now(); console.log(`  ${parts.join("   ")}`); }
  };
  return {
    watch(b, name) {
      const t0 = Date.now();
      const timer = setInterval(async () => {
        try {
          const p = await b.evaluate("clanim.boot.progress && clanim.boot.progress()");
          if (p) { live.set(name, { frame: p[0], frames: p[1], t0: live.get(name)?.t0 ?? t0 }); draw(); }
        } catch {}
      }, 500);
      return () => { clearInterval(timer); live.delete(name); if (tty) process.stdout.write("\r\x1b[K"); };
    },
    /** console.log that does not mix with the progress line */
    log(msg) { if (tty) process.stdout.write("\r\x1b[K"); console.log(msg); draw(); }
  };
}

/** Run job(browser, item) for every item on `workers` browsers at once. */
export async function runPool({ items, workers = 1, launchOpts, job }) {
  const queue = [...items];
  const n = Math.max(1, Math.min(workers, queue.length));
  const browsers = await Promise.all(Array.from({ length: n }, () => launch(launchOpts)));
  try {
    await Promise.all(browsers.map(async b => { while (queue.length) await job(b, queue.shift()); }));
  } finally { browsers.forEach(b => b.close()); }
}
