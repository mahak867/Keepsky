// Films the real pages, picture by picture, for the launch video (never merged). Time only moves when asked, so the
// pictures show the motion as designed on machines without a graphics card.
import { spawnSync } from "node:child_process";
import { mkdirSync, rmSync } from "node:fs";
import { chromium, expect, test, type Page } from "@playwright/test";
import { stubFeed } from "./stub";

const only = process.env.SHOTS ?? "", ask = /90-film-(\d+)-(\d+)(?:-(tall|wide)-(page|app))?/.exec(only), FPS = Number(ask?.[1] ?? 15), SHARP = Number(ask?.[2] ?? 1);
const SHAPES = { tall: { width: 540, height: 960, scale: 1 * SHARP, touch: true }, wide: { width: 1440, height: 810, scale: SHARP === 1 ? 1 : 4 / 3, touch: false } } as const;
interface Hands { manual: boolean; go(ms: number): void }
const hands = () => {
  const w = window as unknown as Hands & Window & typeof globalThis, real = requestAnimationFrame.bind(w), began = performance.now(), day = Date.now(), wait = setTimeout.bind(w), drop = clearTimeout.bind(w);
  let now = began, last = began, asked = new Map<number, FrameRequestCallback>(), n = 1e6; const late = new Map<number, { at: number; f: () => void }>(), true_ = performance.now.bind(performance);
  w.manual = false; performance.now = () => now; Date.now = () => day + (now - began);
  w.requestAnimationFrame = (f) => { asked.set(++n, f); return n; }; w.cancelAnimationFrame = (i) => { asked.delete(i); };
  w.setTimeout = ((f: TimerHandler, ms = 0, ...a: unknown[]) => { if (!w.manual || typeof f !== "function") return wait(f, ms, ...a); late.set(++n, { at: now + ms, f: () => (f as (...x: unknown[]) => void)(...a) }); return n; }) as typeof setTimeout;
  w.clearTimeout = ((i: number) => { late.delete(i); drop(i); }) as typeof clearTimeout;
  const turn = () => { const all = asked; asked = new Map(); for (const f of all.values()) f(now); };
  const held = new WeakSet<Animation>();
  const hold = () => { for (const a of document.getAnimations()) if (!held.has(a) && a.playState === "running") { held.add(a); a.pause(); } };
  const loop = () => { const t = true_(); if (!w.manual) { now += Math.min(100, t - last); turn(); } else hold(); last = t; real(loop); };
  real(loop);
  w.go = (ms) => {
    hold(); now += ms; for (const [i, l] of [...late]) if (l.at <= now) { late.delete(i); l.f(); }
    for (const a of document.getAnimations()) if (held.has(a) && a.playState === "paused") { const end = Number(a.effect?.getComputedTiming().endTime), to = Number(a.currentTime) + ms; if (to >= end) a.finish(); else a.currentTime = to; }
    turn(); hold();
  };
};
const ease = (u: number) => { const v = Math.min(1, Math.max(0, u)); return v * v * (3 - 2 * v); };

const PART = ask?.[4] ?? "";
for (const [shape, s] of Object.entries(SHAPES)) if (ask && (!ask[3] || ask[3] === shape)) test(`90-film-${shape}`, async () => {
  test.setTimeout(1_050_000);
  const b = await chromium.launch(), folder = `film-${shape}`; mkdirSync(folder, { recursive: true }); let n = 0;
  const open = async () => {
    const c = await b.newContext({ baseURL: "http://localhost:8787", storageState: { cookies: [], origins: [] }, viewport: { width: s.width, height: s.height }, deviceScaleFactor: s.scale, hasTouch: s.touch, isMobile: s.touch, colorScheme: "dark", locale: "en-GB", timezoneId: "Europe/London", serviceWorkers: "block", bypassCSP: true });
    const p = await c.newPage(); p.setDefaultTimeout(60_000); p.on("pageerror", (e) => console.log(`FILM ${shape}: ${e.message}`)); await p.addInitScript(hands); return p;
  };
  /** Films `seconds`; `move` runs before each picture with the seconds gone by. */
  const film = async (p: Page, seconds: number, move?: (t: number) => Promise<unknown>) => { for (let i = 0; i < seconds * FPS; i++) { if (move) await move(i / FPS); await p.evaluate((ms) => (window as unknown as Hands).go(ms), 1000 / FPS); await p.screenshot({ path: `${folder}/${String(n++).padStart(4, "0")}.jpg`, type: "jpeg", quality: 95 }); } };
  const still = (p: Page) => p.evaluate(() => { (window as unknown as Hands).manual = true; });
  const at = (p: Page, y: number) => p.evaluate((to) => scrollTo({ top: to, behavior: "instant" }), y);

  // 1. The launch page: its own opening, then the way down.
  if (PART !== "app") {
  const page = await open(); await page.goto("/early-access#sunrise"); await page.addStyleTag({ content: "::-webkit-scrollbar{display:none}" });
  await page.evaluate(() => new Promise<void>((done) => { const e = document.documentElement, look = () => { if (e.classList.contains("loading")) return; (window as unknown as Hands).manual = true; done(); }; new MutationObserver(look).observe(e, { attributes: true }); look(); }));
  const dark = await page.evaluate(() => document.querySelector<HTMLElement>("#dark")!.offsetHeight - innerHeight);
  const STOPS: [number, number][] = [[0, 0], [2.4, 0], [3.5, 0.24], [4.1, 0.26], [5.2, 0.46], [6.6, 0.5], [7.4, 0.66], [8.4, 0.7]];
  const along = (t: number) => { const i = Math.max(1, STOPS.findIndex(([x]) => x >= t)), a = STOPS[i - 1]!, z = STOPS[i] ?? a; return a[1] + (z[1] - a[1]) * ease((t - a[0]) / (z[0] - a[0] || 1)); };
  await film(page, 8.4, (t) => at(page, along(t) * dark)); await page.context().close(); }

  if (PART !== "page") {
  // 2. The app itself: the Earth, a tap on the flight, its window, the sunny side.
  const app = await open(); await stubFeed(app, true); await app.clock.setFixedTime("2026-12-25T10:00:00Z").catch(() => undefined);
  await app.addInitScript(() => { localStorage.setItem("contrail.settings", JSON.stringify({ feedRules: 1, theme: "dark" })); localStorage.setItem("contrail.theme", "dark"); });
  await app.goto("/"); await expect(app.locator(".fl-hero").first()).toBeVisible(); await app.waitForTimeout(6000); await still(app);
  await film(app, 1.1);
  await app.getByRole("link", { name: /VL 12/ }).first().evaluate((e: HTMLElement) => e.click()); await film(app, 2.6);
  const way = await app.evaluate(() => { const sun = document.querySelector(".sun"), box = sun?.closest(".fl-detail, .panel, .fl-panel, [data-scroll]") as HTMLElement | null, scrolls = box && box.scrollHeight > box.clientHeight + 40 ? box : null; if (scrolls) scrolls.dataset.film = "1"; const r = sun?.getBoundingClientRect(); return r ? r.top + (scrolls ? scrolls.scrollTop : scrollY) - innerHeight * 0.28 : 0; });
  console.log(`FILM ${shape}: way ${way}`);
  await film(app, 2.4, (t) => app.evaluate((y) => { const e = document.querySelector<HTMLElement>("[data-film]"); if (e) e.scrollTop = y; else scrollTo({ top: y, behavior: "instant" }); }, way * ease(t / 1.7)));

  // 3. Back to the page's own ending.
  await app.context().close();
  const page = await open(); await page.goto("/early-access#sunrise"); await page.addStyleTag({ content: "::-webkit-scrollbar{display:none}" }); await expect(page.locator("html")).not.toHaveClass(/loading/, { timeout: 60_000 }); await page.waitForTimeout(2500); await still(page);
  const end = await page.evaluate(() => document.querySelector("#end")!.getBoundingClientRect().top + scrollY); await at(page, end); await film(page, 0.1); n -= Math.ceil(0.1 * FPS);
  await film(page, 2.6, (t) => at(page, end + 60 * ease(t / 2.6)));
  }
  await b.close();
  mkdirSync("screens", { recursive: true });
  // H.264 in a file the log step hands over (it only takes these two endings).
  const r = spawnSync("sh", ["-c", `which ffmpeg || (sudo apt-get update -qq && sudo apt-get install -y -qq ffmpeg) >/dev/null 2>&1; ffmpeg -y -loglevel error -framerate ${FPS} -i ${folder}/%04d.jpg -c:v libx264 -preset medium -crf 13 -pix_fmt yuv420p screens/part.mp4 && mv screens/part.mp4 screens/90-film-${shape}-${PART || "all"}.webm`], { encoding: "utf8" });
  console.log(`FILM ${shape} ${PART}: ${n} pictures, ${r.status} ${r.stderr.slice(-300)}`); rmSync(folder, { recursive: true }); expect(r.status).toBe(0);
});
});
