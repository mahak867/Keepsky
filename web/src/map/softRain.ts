// The weather over the flight map for a browser without a graphics chip: the same drops, mist, rain and snow as in rain.ts,
// with a plain 2D canvas.
import { Drizzle } from "../sky/scene/drizzle";
import type { Falling, MapRain } from "./rain";

/** The copy of the map that the drops show is small: nobody can read it in a drop. */
const COPY = 0.5;
type Same = Pick<MapRain, "resize" | "set" | "look" | "wipe" | "end">;
export class SoftRain implements Same {
  private g: CanvasRenderingContext2D; private glass = new Drizzle(1, 1, 1); private copy = document.createElement("canvas"); private size = { w: 0, h: 0 }; private fresh = true; private frame = 0; private last = 0; private slow = 0; private ended = false; private shown = true; private fall: Falling | null = null; private dark = true;
  private watch = typeof IntersectionObserver === "function" ? new IntersectionObserver(([e]) => { this.shown = Boolean(e?.isIntersecting); this.go(); }) : null;
  constructor(private canvas: HTMLCanvasElement, private calm: boolean) {
    const g = canvas.getContext("2d"); if (!g) throw new Error("2d"); this.g = g;
    this.watch?.observe(canvas); document.addEventListener("visibilitychange", this.go); window.addEventListener("deviceorientation", this.tilt);
  }
  resize(w: number, h: number): void {
    // The whole map is painted again for every step, so a dense screen gets a little less than all its points.
    const dpr = Math.min(1.5, devicePixelRatio || 1); this.size = { w, h }; this.canvas.width = Math.round(w * dpr); this.canvas.height = Math.round(h * dpr); this.copy.width = Math.max(1, Math.round(w * COPY)); this.copy.height = Math.max(1, Math.round(h * COPY));
    this.glass.resize(w, h, dpr); this.fresh = true; this.once();
  }
  set(f: Falling, dark: boolean): void { this.fall = f; this.dark = dark; this.fresh = true; this.once(); this.go(); }
  look(layers: (HTMLCanvasElement | null)[], under: string): void {
    const g = this.copy.getContext("2d")!, { width: w, height: h } = this.copy; if (w < 2) return;
    g.fillStyle = under; g.fillRect(0, 0, w, h); for (const l of layers) if (l?.width) g.drawImage(l, 0, 0, w, h);
    this.fresh = true; this.once();
  }
  wipe(x: number, y: number): void { this.glass.wet?.wipe(x, y, 26); this.fresh = true; this.once(); }
  private tilt = (e: DeviceOrientationEvent): void => { if (e.gamma === null || e.beta === null) return; const r = Math.PI / 180, x = Math.sin(e.gamma * r), y = Math.sin(e.beta * r), n = Math.max(0.35, Math.hypot(x, y)); this.glass.lean = { x: x / n, y: y / n }; };
  private paint(dt: number): void {
    const { g, fall: f, size: { w, h } } = this; if (!f || !w) return;
    const tint: [number, number, number] = f.kind === "rain" ? (this.dark ? [0.4, 0.46, 0.54] : [0.62, 0.67, 0.73]) : [0.78, 0.81, 0.85];
    // Snow doesn't bead on the glass, and fog only mists it.
    if (f.kind === "fog") { g.setTransform(1, 0, 0, 1, 0, 0); g.clearRect(0, 0, this.canvas.width, this.canvas.height); g.fillStyle = `rgba(${tint.map((x) => Math.round(x * 255)).join()},${(0.12 + 0.2 * f.amount).toFixed(3)})`; g.fillRect(0, 0, this.canvas.width, this.canvas.height); return; }
    this.glass.draw(g, this.copy, this.fresh, dt, { rain: f.amount, snow: f.kind === "snow", tint, wind: 10, still: this.calm || this.slow >= 99, over: true }); this.fresh = false;
    // Under a rain cloud some of the light goes too. Behind what is already there, so the drops stay bright.
    if (f.kind === "rain") { g.save(); g.setTransform(1, 0, 0, 1, 0, 0); g.globalCompositeOperation = "destination-over"; g.fillStyle = `rgba(${tint.map((x) => Math.round(x * 140)).join()},${(f.amount * (this.dark ? 0.07 : 0.2)).toFixed(3)})`; g.fillRect(0, 0, this.canvas.width, this.canvas.height); g.restore(); }
  }
  private once(): void { if (this.fall && (this.calm || this.slow >= 99 || this.fall.kind === "fog") && !this.frame) this.frame = requestAnimationFrame(() => { this.frame = 0; if (!this.ended) this.paint(0); }); }
  private go = (): void => {
    if (this.ended || !this.fall || this.fall.kind === "fog" || this.calm || this.slow >= 99 || this.frame || document.hidden || !this.shown) return;
    this.last = 0; const step = (t: number) => {
      this.frame = 0; if (this.ended || document.hidden || !this.shown || this.fall?.kind === "fog") return;
      const gone = this.last ? t - this.last : 33;
      // About 30 pictures a second. A device that can't keep up gets still drops instead.
      if (gone >= 30) { this.slow = this.slow * 0.95 + Math.min(gone, 300) * 0.05; this.last = t; if (this.slow > 90) this.slow = 99; this.paint(this.slow >= 99 ? 0 : Math.min(gone, 60) / 1000); if (this.slow >= 99) return; }
      this.frame = requestAnimationFrame(step);
    }; this.frame = requestAnimationFrame(step);
  };
  end(): void { this.ended = true; cancelAnimationFrame(this.frame); this.watch?.disconnect(); document.removeEventListener("visibilitychange", this.go); window.removeEventListener("deviceorientation", this.tilt); this.canvas.width = this.canvas.height = 1; }
}
