// Rendering benchmark in real time (no virtual clock): starts headless Chrome,
// opens index.html?bench=all, waits for the results and prints them.
//   node docs/bench.mjs [chrome-path] [url]
// Needs the dev server (shadow.cmd watch app) or any server hosting the app.
// Headless Chrome draws with SwiftShader (on the CPU) unless you pass --gpu as the 3rd argument.
import { spawn } from "node:child_process";

const chrome = process.argv[2] || "C:/Program Files/Google/Chrome/Application/chrome.exe";
const url = process.argv[3] || "http://localhost:8080/index.html?bench=all";
const gpu = process.argv[4] === "--gpu";
const port = 9333;
const args = ["--headless=new", `--remote-debugging-port=${port}`, "--window-size=1280,720",
              "--user-data-dir=" + process.cwd() + "/out/bench-profile", "about:blank"];
if (!gpu) args.unshift("--use-angle=swiftshader", "--enable-unsafe-swiftshader");
const proc = spawn(chrome, args, { stdio: "ignore" });

const sleep = ms => new Promise(r => setTimeout(r, ms));
let target;
for (let i = 0; i < 50 && !target; i++) {
  await sleep(200);
  try { target = (await (await fetch(`http://127.0.0.1:${port}/json/list`)).json()).find(t => t.type === "page"); } catch {}
}
const ws = new WebSocket(target.webSocketDebuggerUrl);
await new Promise(r => ws.addEventListener("open", r));
let id = 0; const waiting = new Map();
ws.addEventListener("message", e => { const m = JSON.parse(e.data); waiting.get(m.id)?.(m); });
const send = (method, params = {}) => new Promise(r => { const i = ++id; waiting.set(i, r); ws.send(JSON.stringify({ id: i, method, params })); });

await send("Page.navigate", { url });
const start = Date.now();
let text = null;
while (!text && Date.now() - start < 15 * 60 * 1000) {
  await sleep(2000);
  const r = await send("Runtime.evaluate", { expression: "document.getElementById('bench')?.textContent || null", returnByValue: true });
  text = r.result?.result?.value;
}
console.log(text || "timed out");
ws.close(); proc.kill();
process.exit(0);
