// One picture of the satellite globe, for a card or a poster: the same Earth, light and city lamps as the moving one.
import { subsolarPoint } from "../core/geo";
import { globeFor, type Globe } from "./earth";
import type { Camera, Size } from "./logic";

/** The moment nearest midsummer noon in which the sun stands over this longitude. */
export function whenSunOver(lon: number, year = 2026): number {
  const t = Date.UTC(year, 5, 21, 12) / 1000, off = ((subsolarPoint(t).lon - lon + 540) % 360) - 180;
  return t + off * 240;
}
export interface Still { size: Size; /** Canvas points for each of `size`'s. */ scale: number; cx: number; cy: number; cam: Camera; secs: number }
/** `whole` is false when some of the sharp pieces or the lights are missing. */
export interface StillGlobe { picture: HTMLCanvasElement; whole: boolean }
/** Rejects where the browser can't draw it or the pictures can't be had. Waits for the sharp pieces and the lights, up
 *  to `patience` ms, then goes on with what there is. */
export function globeStill(o: Still, patience = 9_000): Promise<StillGlobe> {
  return new Promise((ok, no) => {
    const own = document.createElement("canvas"), out = document.createElement("canvas");
    own.width = out.width = Math.round(o.size.w * o.scale); own.height = out.height = Math.round(o.size.h * o.scale);
    let earth: Globe | null = null, over = false, any = false, whole = false;
    const paint = (moving: boolean) => earth!.draw(o.size, o.scale, o.cx, o.cy, o.cam, o.secs, moving);
    const stop = (e?: unknown) => { if (over) return; over = true; clearTimeout(late); earth?.end(); if (e) no(e instanceof Error ? e : new Error("globe")); else ok({ picture: out, whole }); };
    // Copied in the same turn as it is drawn: the graphics chip may clear its canvas after that.
    // Twice only: once to ask for what the view needs, and once with all of it.
    const more = () => { if (over || !earth) return; if (!any) { any = true; paint(false); } if (earth.settled) { whole = earth.complete; paint(false); keep(); } };
    const keep = () => { const g = out.getContext("2d"); if (!g) { stop(new Error("canvas")); return; } g.drawImage(own, 0, 0); stop(); };
    const late = setTimeout(() => { if (!any || !earth?.ready) { stop(new Error("late")); return; } paint(true); keep(); }, patience);
    globeFor(own, more, () => stop(new Error("lost")), (e) => { if (over) { e.end(); return; } earth = e; e.start().catch(stop); }, (e) => stop(e ?? new Error("globe")));
  });
}
