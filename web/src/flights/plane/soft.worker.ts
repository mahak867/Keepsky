// Draws the plane for soft.ts away from the page's own thread, one picture for each message.
import { loadGlb } from "../../soft/glb";
import type { V3 } from "../../soft/model";
import { Studio, type Shot, type Which } from "./studio";

export type ToWorker = { url: string; look: "dark" | "light"; tail: V3; which: Which } | Shot;
export type FromWorker = { ready: boolean } | { w: number; h: number; data: ArrayBuffer; ms: number };
const say = self as unknown as { postMessage(m: FromWorker, t?: Transferable[]): void; onmessage: ((e: MessageEvent<ToWorker>) => void) | null };
let studio: Studio | null = null;
say.onmessage = ({ data: m }) => {
  if ("url" in m) { loadGlb(m.url).then((mesh) => { studio = new Studio(mesh, m.look, m.tail, m.which); say.postMessage({ ready: true }); }, () => say.postMessage({ ready: false })); return; }
  if (!studio) return;
  const t = performance.now(), px = studio.draw(m); say.postMessage({ w: m.w, h: m.h, data: px.buffer as ArrayBuffer, ms: performance.now() - t }, [px.buffer]);
};
