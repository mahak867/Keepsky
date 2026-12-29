// Weather over the flight map, as if you looked at it through a window: drops that bend the map behind them, mist, and
// rain or snow falling past. A finger dragged across the map wipes the glass, and the drops run the way a phone leans.
import { noGraphicsCard } from "../sky/scene/pace";
import { CanvasTexture, LinearFilter, WebGLRenderer } from "three";
import { Pane } from "../sky/scene/pane";

export interface Falling { kind: "rain" | "snow" | "fog"; /** 0 to 1. */ amount: number }
/** The copy of the map that the drops bend is small: nobody can read it in a drop. */
const COPY = 0.5;
export class MapRain {
  private gl: WebGLRenderer; private pane: Pane; private copy = document.createElement("canvas"); private behind = new CanvasTexture(this.copy); private frame = 0; private last = 0; private slow = 0; private ended = false; private shown = true; private set_ = false; private fall: Falling = { kind: "rain", amount: 0 };
  private watch = typeof IntersectionObserver === "function" ? new IntersectionObserver(([e]) => { this.shown = Boolean(e?.isIntersecting); this.go(); }) : null;
  constructor(canvas: HTMLCanvasElement, private calm: boolean) {
    this.gl = new WebGLRenderer({ canvas, alpha: true, premultipliedAlpha: true, antialias: false, powerPreference: "low-power", failIfMajorPerformanceCaveat: !import.meta.env.DEV });
    if (!import.meta.env.DEV && noGraphicsCard(this.gl.getContext())) { this.gl.dispose(); this.gl.forceContextLoss(); throw new Error("no graphics card"); }
    this.pane = new Pane(this.gl, true); this.pane.u.still.value = calm ? 1 : 0; this.behind.minFilter = this.behind.magFilter = LinearFilter; this.behind.generateMipmaps = false;
    this.watch?.observe(canvas); document.addEventListener("visibilitychange", this.go); window.addEventListener("deviceorientation", this.tilt);
  }
  resize(w: number, h: number): void { this.gl.setPixelRatio(Math.min(2, devicePixelRatio || 1)); this.gl.setSize(w, h, false); this.pane.resize(w, h); this.copy.width = Math.round(w * COPY); this.copy.height = Math.round(h * COPY); this.behind.dispose(); this.once(); }
  set(f: Falling, dark: boolean): void {
    if (!this.set_) { this.set_ = true; this.pane.resize(this.pane.u.screen.value.x, this.pane.u.screen.value.y); }
    this.fall = f; const u = this.pane.u; u.rain.value = f.kind === "fog" ? 0 : f.amount; u.flakes.value = f.kind === "snow" ? 1 : 0; u.tint.value.setRGB(...(f.kind === "rain" ? (dark ? [0.4, 0.46, 0.54] : [0.62, 0.67, 0.73]) : [0.78, 0.81, 0.85]) as [number, number, number]); this.once(); this.go();
  }
  /** Takes a fresh copy of the map. Called right after it was painted, while its pictures can still be read. */
  look(layers: (HTMLCanvasElement | null)[], under: string): void {
    const g = this.copy.getContext("2d")!, { width: w, height: h } = this.copy; if (!w) return;
    g.fillStyle = under; g.fillRect(0, 0, w, h); for (const l of layers) if (l?.width) g.drawImage(l, 0, 0, w, h);
    this.behind.needsUpdate = true; this.once();
  }
  /** A finger on the glass. */
  wipe(x: number, y: number): void { this.pane.wet?.wipe(x, y, 26); this.once(); }
  private tilt = (e: DeviceOrientationEvent): void => { if (e.gamma === null || e.beta === null) return; const r = Math.PI / 180, x = Math.sin(e.gamma * r), y = Math.sin(e.beta * r), n = Math.max(0.35, Math.hypot(x, y)); this.pane.lean = { x: x / n, y: y / n }; };
  private paint(dt: number): void {
    // Snow doesn't bead on the glass, and fog only mists it.
    const { kind, amount } = this.fall; this.pane.u.time.value += dt; this.pane.draw(this.behind, dt, kind === "rain" ? amount : 0);
    if (kind !== "rain") this.pane.wet?.mist.fill(kind === "fog" ? 0.34 : 0.05);
  }
  private once(): void { if (this.set_ && (this.calm || this.slow > 60)) { cancelAnimationFrame(this.frame); this.frame = requestAnimationFrame(() => { this.frame = 0; if (!this.ended) { this.paint(0); if (this.fall.kind !== "rain") this.paint(0); } }); } }
  private go = (): void => {
    if (this.ended || !this.set_ || this.calm || this.frame || document.hidden || !this.shown) return;
    this.last = 0; const step = (t: number) => {
      this.frame = 0; if (this.ended || document.hidden || !this.shown) return;
      const gone = this.last ? t - this.last : 33;
      // About 30 frames a second. A device that can't keep up gets still drops instead.
      if (gone >= 30) { this.slow = this.slow * 0.95 + Math.min(gone, 300) * 0.05; this.last = t; this.paint(Math.min(gone, 60) / 1000); if (this.slow > 90) { this.slow = 99; this.pane.u.still.value = 1; this.paint(0); return; } }
      this.frame = requestAnimationFrame(step);
    }; this.frame = requestAnimationFrame(step);
  };
  end(): void { this.ended = true; cancelAnimationFrame(this.frame); this.watch?.disconnect(); document.removeEventListener("visibilitychange", this.go); window.removeEventListener("deviceorientation", this.tilt); this.behind.dispose(); this.pane.end(); this.gl.dispose(); }
}
