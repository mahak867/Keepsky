// The 3D plane where there is no graphics chip: a worker draws it, and the page only puts the finished pictures up. While
// it turns they are a little less sharp; a moment after it stops comes the sharp one.
import { modelFor } from "../../sky/scene/models";
import type { Finish, V3 } from "../../soft/model";
import { REST, type SunFrom } from "./look";
import type { FromWorker, ToWorker } from "./soft.worker";
import type { Stage } from "./stage";
import type { Which } from "./studio";

interface Look { look: "dark" | "light"; tail: string; calm: boolean; lost: () => void }
/** Where the plane is now, and whether it will have moved on by the next picture. */
type Pose = (now: number) => { yaw: number; lift: number; come: number; moving: boolean };

/** A colour as the page writes it, in linear light. */
function linear(css: string): V3 {
  const g = document.createElement("canvas").getContext("2d"); if (!g) return [0.012, 0.06, 0.32];
  g.fillStyle = css; const n = parseInt(g.fillStyle.slice(1), 16); return [16, 8, 0].map((s) => { const c = ((n >> s) & 255) / 255; return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4; }) as V3;
}
/** How many pictures a second the worker should manage while the plane moves. */
const RATE = 30;
/** Resolves once the first picture is up. `ask` has it drawn again, as often as the worker keeps up. */
function show(canvas: HTMLCanvasElement, type: string, which: Which, o: Look, pose: Pose): Promise<{ ask(): void; end(): void }> {
  const worker = new Worker(new URL("./soft.worker.ts", import.meta.url), { type: "module" }), g = canvas.getContext("2d");
  return new Promise((done, fail) => {
    let ready = false, busy = false, asked = false, moving = false, fine = false, shown = false, over = false, frame = 0, rest = 0, /** How many points it draws in a millisecond. */ pace = 0;
    const end = () => { over = true; cancelAnimationFrame(frame); clearTimeout(rest); watch.disconnect(); worker.terminate(); }, lost = () => { if (over) return; end(); if (shown) o.lost(); else fail(new Error("plane")); };
    /** `last`: nothing moves any more, so this one may take its time. */
    const draw = (now: number, last = false) => {
      frame = 0; clearTimeout(rest); if (over || busy || !ready) return;
      const p = pose(now), wide = canvas.clientWidth, high = canvas.clientHeight, most = Math.min(devicePixelRatio || 1, 2); if (!wide || !high) return;
      fine = last && !p.moving; asked = false; moving = p.moving;
      // In steps, so that it doesn't flicker between one size and the next.
      const can = pace ? Math.sqrt((pace * 1000) / RATE / (wide * high)) : 0.75, ratio = fine ? most : Math.min(most, can > 1.5 ? 1.5 : can > 1 ? 1 : can > 0.75 ? 0.75 : 0.6), finish: Finish = !fine ? 2 : most > 1.4 ? 4 : 8;
      busy = true; worker.postMessage({ yaw: p.yaw, lift: p.lift, come: p.come, w: Math.round(wide * ratio), h: Math.round(high * ratio), finish } satisfies ToWorker);
    };
    const ask = () => { asked = true; if (!frame && !over) frame = requestAnimationFrame((t) => draw(t)); };
    worker.onerror = worker.onmessageerror = lost;
    worker.onmessage = ({ data: m }: MessageEvent<FromWorker>) => {
      if (over) return;
      if ("ready" in m) { if (!m.ready) return lost(); ready = true; draw(performance.now()); return; }
      busy = false; canvas.width = m.w; canvas.height = m.h; g?.putImageData(new ImageData(new Uint8ClampedArray(m.data), m.w, m.h), 0, 0);
      if (!fine) { const now = (m.w * m.h) / Math.max(1, m.ms); pace = pace ? pace * 0.7 + now * 0.3 : now; }
      if (!shown) { shown = true; done({ ask, end }); }
      // Straight on with the next one where the worker only just keeps up; else with the screen's own rhythm.
      if (moving || asked) { if (m.ms > 14) { cancelAnimationFrame(frame); draw(performance.now()); } else ask(); } else if (!fine) rest = window.setTimeout(() => draw(performance.now(), true), 110);
    };
    const watch = new ResizeObserver(() => { if (ready) ask(); }); watch.observe(canvas);
    if (!g) return lost();
    worker.postMessage({ url: `/planes/${modelFor(type)!}.glb`, look: o.look, tail: linear(o.tail), which } satisfies ToWorker);
  });
}

export async function softStage(canvas: HTMLCanvasElement, type: string, o: Look): Promise<Stage> {
  let yaw = REST, lift = 13, speed = 0, last = 0, intro = o.calm ? 1 : 0;
  const s = await show(canvas, type, { kind: "stage" }, o, (now) => {
    // Slow pictures don't slow the plane down: it turns by the clock.
    const dt = Math.min(0.1, last ? (now - last) / 1000 : 0.016); last = now;
    if (intro < 1) intro = Math.min(1, intro + dt / 1.7);
    if (speed) { yaw += speed * dt; speed *= Math.exp(-3.2 * dt); if (Math.abs(speed) < 2) speed = 0; }
    const moving = intro < 1 || speed !== 0; if (!moving) last = 0;
    return { yaw, lift, come: 1 - (1 - intro) ** 4, moving };
  });
  return {
    turn(by) { intro = 1; speed = 0; yaw += by; s.ask(); },
    tip(by) { lift = Math.max(3, Math.min(62, lift + by)); s.ask(); },
    let(v) { if (!o.calm) { speed = Math.max(-420, Math.min(420, v)); s.ask(); } },
    get yaw() { return ((yaw % 360) + 360) % 360; },
    end: s.end,
  };
}
export async function softAbove(canvas: HTMLCanvasElement, type: string, sun: SunFrom, o: Look): Promise<{ end(): void }> {
  let start = 0;
  return show(canvas, type, { kind: "above", sun }, o, (now) => { start ||= now; const t = o.calm ? 1 : Math.min(1, (now - start) / 1500); return { yaw: 0, lift: 0, come: 1 - (1 - t) ** 3, moving: t < 1 }; });
}
