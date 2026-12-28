// Fast deterministic v2 walkthrough renderer (Bun + Chromium CDP + FFmpeg, zero blur filters!)
import { spawn } from "bun";
import { resolve } from "node:path";
import { readFileSync, writeFileSync, readdirSync, rmSync, mkdirSync } from "node:fs";

const WIDTH = 1920;
const HEIGHT = 1080;
const FPS = 30;
const INTRO_DUR = 2.6;
const OUTRO_DUR = 2.8;
const LIVE_TRIM = 19.4; // flawless live Redmi 4X segment (Home -> Actions -> Timer -> Mic -> Persona -> Drawer -> Goals)
const SETTINGS_HOLD = 3.0; // clean 9:41 Redmi 4X Settings beat
const PORT = 9231;

const clipMp4 = resolve("demo-mvp/out/redmi_walkthrough.mp4");
const eventsJson = resolve("demo-mvp/out/redmi_events.json");
const framesDir = resolve("demo-mvp/out/clip_frames");
const outMp4 = resolve("demo-mvp/out/ada-walkthrough-v2.mp4");
const audioWav = resolve("demo-mvp/out/audio_v2.wav");
const timelineJs = resolve("demo-mvp/out/timeline_data.js");
const htmlUrl = `file://${resolve("demo-mvp/walkthrough.html")}`;

// 1. Measure real clip duration (trimmed cleanly to LIVE_TRIM)
const clipDur = LIVE_TRIM + SETTINGS_HOLD;
console.log(`Walkthrough clip duration: ${LIVE_TRIM.toFixed(2)}s live + ${SETTINGS_HOLD.toFixed(2)}s settings = ${clipDur.toFixed(2)}s`);

// 2. Extract exact 30fps native 720x1280 JPEG frames from live segment
rmSync(framesDir, { recursive: true, force: true });
mkdirSync(framesDir, { recursive: true });
const extProc = spawn([
  "ffmpeg", "-y", "-i", clipMp4, "-t", String(LIVE_TRIM),
  "-vf", `fps=${FPS},scale=720:1280:flags=lanczos`,
  "-q:v", "2",
  `${framesDir}/f_%04d.jpg`,
], { stdout: "ignore", stderr: "ignore" });
const extCode = await extProc.exited;
if (extCode !== 0) throw new Error(`Frame extraction failed (${extCode})`);
const frameCount = readdirSync(framesDir).filter((f) => f.endsWith(".jpg")).length;
console.log(`Extracted ${frameCount} crisp frames from Redmi 4X recording`);

// 3. Write timeline_data.js
const events = JSON.parse(readFileSync(eventsJson, "utf8"));
const demoData = {
  introDur: INTRO_DUR,
  clipDur,
  outroDur: OUTRO_DUR,
  frameCount,
  frameDir: "./out/clip_frames",
  events,
};
writeFileSync(timelineJs, `window.DEMO_DATA = ${JSON.stringify(demoData, null, 2)};\n`);

// 4. Generate audio_v2.wav synced to exact real tap timestamps
const audProc = spawn(["python3", "demo-mvp/generate_audio_v2.py", eventsJson, String(INTRO_DUR), String(clipDur), String(OUTRO_DUR)], { stdout: "inherit", stderr: "inherit" });
if ((await audProc.exited) !== 0) throw new Error("Audio generation failed");

const TOTAL_DUR = INTRO_DUR + clipDur + OUTRO_DUR;
const TOTAL_FRAMES = Math.round(FPS * TOTAL_DUR);
console.log(`Rendering ${TOTAL_FRAMES} frames (${TOTAL_DUR.toFixed(2)}s @ ${FPS}fps)...`);

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));
const userDataDir = resolve("demo-mvp/out/.chrome-profile-v2");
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

let ws: WebSocket | null = null;
let ffmpegProc: ReturnType<typeof spawn> | null = null;

try {
  const wsUrl = await waitForTarget();
  ws = new WebSocket(wsUrl);
  await new Promise<void>((res, rej) => { ws!.onopen = () => res(); ws!.onerror = rej; });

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
  await send("Emulation.setDeviceMetricsOverride", { width: WIDTH, height: HEIGHT, deviceScaleFactor: 1, mobile: false });
  await send("Page.navigate", { url: htmlUrl });
  await sleep(900);
  await send("Runtime.evaluate", { expression: `document.fonts.ready`, awaitPromise: true });

  ffmpegProc = spawn([
    "ffmpeg", "-y",
    "-f", "image2pipe",
    "-framerate", String(FPS),
    "-vcodec", "mjpeg",
    "-i", "-",
    "-i", audioWav,
    "-c:v", "libx264",
    "-preset", "medium",
    "-crf", "18",
    "-pix_fmt", "yuv420p",
    "-c:a", "aac",
    "-b:a", "192k",
    "-shortest",
    "-movflags", "+faststart",
    outMp4,
  ], { stdin: "pipe", stdout: "ignore", stderr: "pipe" });

  const t0 = performance.now();
  for (let frame = 0; frame < TOTAL_FRAMES; frame++) {
    const t = frame / FPS;
    // Seek & wait for the swapped <img> frame to decode cleanly before capturing
    await send("Runtime.evaluate", {
      expression: `(() => { window.seekToTime(${t.toFixed(5)}); const img = document.getElementById('screen-img'); return img.complete ? Promise.resolve() : new Promise(r => { img.onload = r; img.onerror = r; }); })()`,
      awaitPromise: true,
    });
    const shot = await send("Page.captureScreenshot", { format: "jpeg", quality: 93 });
    ffmpegProc.stdin.write(Buffer.from(shot.data, "base64"));
    if (frame % 120 === 0 || frame === TOTAL_FRAMES - 1) {
      const elapsed = ((performance.now() - t0) / 1000).toFixed(1);
      console.log(`Frame ${frame + 1}/${TOTAL_FRAMES} (t=${t.toFixed(1)}s) — ${elapsed}s elapsed`);
    }
  }
  ffmpegProc.stdin.end();
  const code = await ffmpegProc.exited;
  if (code !== 0) {
    throw new Error(`FFmpeg failed (${code}): ${await new Response(ffmpegProc.stderr).text()}`);
  }
  console.log(`Done! Rendered ${outMp4}`);
} finally {
  try { ws?.close(); } catch {}
  try { chrome.kill(); } catch {}
  rmSync(userDataDir, { recursive: true, force: true });
}
