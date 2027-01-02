// Draws the comparison for SoftGlobe.ts away from the page's own thread, one picture for each message.
import { loadGlb, pixels } from "../../soft/glb";
import { Ball, type Moment, type Trail } from "./ball";

export type ToWorker = { plane: string; whole: string; lamps: string; secs: number; big: number } | { trails: Trail[] } | Moment;
export type FromWorker = { ready: boolean } | { w: number; h: number; data: ArrayBuffer; ms: number };
const me = self as unknown as { postMessage(m: FromWorker, t?: Transferable[]): void; onmessage: ((e: MessageEvent<ToWorker>) => void) | null };
const picture = async (url: string) => { const r = await fetch(url); if (!r.ok) throw new Error(url); return pixels(await createImageBitmap(await r.blob()), 2048); };
let ball: Ball | null = null, trails: Trail[] = [];
me.onmessage = ({ data: m }) => {
  if ("trails" in m) { trails = m.trails; ball?.fly(trails); return; }
  if ("plane" in m) {
    // Without the lamps the night side is only dark.
    Promise.all([loadGlb(m.plane), picture(m.whole), picture(m.lamps).catch(() => null)]).then(([plane, whole, lamps]) => { ball = new Ball(plane, whole, lamps, m.secs, m.big); ball.fly(trails); me.postMessage({ ready: true }); }, () => me.postMessage({ ready: false }));
    return;
  }
  if (!ball) return;
  const t = performance.now(), px = ball.draw(m); me.postMessage({ w: m.w, h: m.h, data: px.buffer as ArrayBuffer, ms: performance.now() - t }, [px.buffer]);
};
