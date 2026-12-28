// Deterministic HyperFrames-style renderer: Bun + Chromium CDP + FFmpeg (zero npm dependencies!)
import { spawn } from "bun";
import { resolve } from "node:path";

const WIDTH = 1920;
const HEIGHT = 1080;
const FPS = 30;
const DURATION = 36.0;
const TOTAL_FRAMES = Math.round(FPS * DURATION);
const PORT = 9229;

const htmlUrl = `file://${resolve("demo-mvp/index.html")}`;
const audioPath = resolve("demo-mvp/out/audio.wav");
const outMp4 = resolve("demo-mvp/out/ada-product-demo-mvp.mp4");

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

// 1. Launch headless Chromium with CDP
const userDataDir = resolve("demo-mvp/out/.chrome-profile");
const chrome = spawn([
  "chromium",
  "--headless=new",
  "--no-sandbox",
  "--disable-gpu-sandbox",
  "--disable-dev-shm-usage",
  "--allow-file-access-from-files",
  "--force-device-scale-factor=1",
  `--window-size=${WIDTH},${HEIGHT}`,
  `--remote-debugging-port=${PORT}`,
  `--user-data-dir=${userDataDir}`,
  "about:blank",
], { stdout: "ignore", stderr: "ignore" });

async function waitForTarget(): Promise<string> {
  for (let i = 0; i < 60; i++) {
    try {
      const res = await fetch(`http://127.0.0.1:${PORT}/json/list`);
      if (res.ok) {
        const list = (await res.json()) as Array<{ type: string; webSocketDebuggerUrl?: string }>;
        const page = list.find((t) => t.type === "page" && t.webSocketDebuggerUrl);
        if (page?.webSocketDebuggerUrl) return page.webSocketDebuggerUrl;
      }
    } catch {}
    await sleep(150);
  }
  throw new Error("Timed out waiting for Chromium CDP endpoint");
}

let ffmpegProc: ReturnType<typeof spawn> | null = null;
let ws: WebSocket | null = null;

try {
  const wsUrl = await waitForTarget();
  ws = new WebSocket(wsUrl);
  await new Promise<void>((res, rej) => {
    ws!.onopen = () => res();
    ws!.onerror = (e) => rej(e);
  });

  let nextId = 1;
  const pending = new Map<number, { res: (v: any) => void; rej: (e: any) => void }>();
  ws.onmessage = (ev) => {
    const msg = JSON.parse(String(ev.data));
    if (msg.id && pending.has(msg.id)) {
      const p = pending.get(msg.id)!;
      pending.delete(msg.id);
      if (msg.error) p.rej(new Error(JSON.stringify(msg.error)));
      else p.res(msg.result);
    }
  };
  const send = (method: string, params: Record<string, any> = {}) =>
    new Promise<any>((res, rej) => {
      const id = nextId++;
      pending.set(id, { res, rej });
      ws!.send(JSON.stringify({ id, method, params }));
    });

  await send("Page.enable");
  await send("Emulation.setDeviceMetricsOverride", {
    width: WIDTH,
    height: HEIGHT,
    deviceScaleFactor: 1,
    mobile: false,
  });

  await send("Page.navigate", { url: htmlUrl });
  // Wait for fonts & images to finish loading
  await sleep(1200);
  await send("Runtime.evaluate", {
    expression: `Promise.all([document.fonts.ready, ...Array.from(document.images).map(i => i.complete ? Promise.resolve() : new Promise(r => { i.onload = r; i.onerror = r; }))]).then(() => document.images.length)`,
    awaitPromise: true,
    returnByValue: true,
  });

  // Check loaded fonts & images
  const diag = await send("Runtime.evaluate", {
    expression: `JSON.stringify({ imgs: Array.from(document.images).map(i => ({ s: i.getAttribute('src'), ok: i.naturalWidth > 0 })), fonts: Array.from(document.fonts).map(f => f.family + ':' + f.status) })`,
    returnByValue: true,
  });
  console.log("Diagnostics:", diag.result.value);

  // Start FFmpeg accepting MJPEG pipe on stdin + audio.wav
  ffmpegProc = spawn([
    "ffmpeg", "-y",
    "-f", "image2pipe",
    "-framerate", String(FPS),
    "-vcodec", "mjpeg",
    "-i", "-",
    "-i", audioPath,
    "-c:v", "libx264",
    "-preset", "medium",
    "-crf", "18",
    "-pix_fmt", "yuv420p",
    "-c:a", "aac",
    "-b:a", "192k",
    "-shortest",
    "-movflags", "+faststart",
    outMp4,
  ], {
    stdin: "pipe",
    stdout: "ignore",
    stderr: "pipe",
  });

  const t0 = performance.now();
  for (let frame = 0; frame < TOTAL_FRAMES; frame++) {
    const t = frame / FPS;
    await send("Runtime.evaluate", {
      expression: `window.seekToTime(${t.toFixed(5)}); void 0;`,
    });
    const shot = await send("Page.captureScreenshot", {
      format: "jpeg",
      quality: 94,
    });
    const bytes = Buffer.from(shot.data, "base64");
    ffmpegProc.stdin.write(bytes);
    if (frame % 150 === 0 || frame === TOTAL_FRAMES - 1) {
      const elapsed = ((performance.now() - t0) / 1000).toFixed(1);
      console.log(`Frame ${frame + 1}/${TOTAL_FRAMES} (t=${t.toFixed(1)}s) — ${elapsed}s elapsed`);
    }
  }
  ffmpegProc.stdin.end();
  const code = await ffmpegProc.exited;
  if (code !== 0) {
    const errText = await new Response(ffmpegProc.stderr).text();
    throw new Error(`FFmpeg failed (${code}): ${errText}`);
  }
  console.log(`Done! Rendered ${outMp4}`);
} finally {
  try { ws?.close(); } catch {}
  try { chrome.kill(); } catch {}
}
