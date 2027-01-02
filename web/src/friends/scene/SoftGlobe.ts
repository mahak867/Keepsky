// The comparison in 3D where there is no graphics chip: a worker draws it (ball.ts) and the page only puts the finished
// pictures up, about thirty a second. It answers to the same calls as Globe.ts.
import { EDITION } from "../../map/earth";
import type { FromWorker, ToWorker } from "./globe.worker";
import { type GlobeLike, lengths, sinkFor, STILL } from "./path";

/** At least this long between two pictures, in milliseconds: thirty a second is smooth, and leaves the computer some rest. */
const BEAT = 30;
export class SoftGlobe implements GlobeLike {
  private worker = new Worker(new URL("./globe.worker.ts", import.meta.url), { type: "module" }); private g: CanvasRenderingContext2D;
  private small = Math.min(innerWidth, innerHeight) < 600; private big = this.small ? 0.4 : 0.34; private w = 0; private h = 0; private spin = 0; private t = 0; private opened = 0; private was = 0;
  private running = false; private ended = false; private ready: ((ok: boolean) => void) | null = null; private loaded = false; private busy = false; private asked = false; private fine = false; private frame = 0; private rest = 0; private sent = 0;
  /** What this computer can do: the share of the crystals, and how long a picture takes. */ private share = 0.5; private ms = 0; private held = false;
  constructor(private canvas: HTMLCanvasElement, laps: [number, number], private secs: number, private lost: () => void) {
    const g = canvas.getContext("2d"); if (!g) { this.worker.terminate(); throw new Error("canvas"); } this.g = g;
    this.worker.onerror = this.worker.onmessageerror = () => this.fail(); this.worker.onmessage = (e: MessageEvent<FromWorker>) => this.got(e.data); this.fly(laps);
  }
  private say(m: ToWorker): void { this.worker.postMessage(m); }
  private fail(): void { if (this.ended) return; this.end(); if (this.ready) this.ready(false); else this.lost(); }
  load(): Promise<void> {
    return new Promise((ok, no) => {
      this.ready = (good) => { this.ready = null; if (good) ok(); else no(new Error("globe")); };
      const url = (name: string) => `/data/satellite/${name}.webp?v=${EDITION}`; this.say({ plane: "/planes/B789.glb", whole: url("base"), lamps: url("lights"), secs: this.secs, big: this.big });
    });
  }
  /** Other distances, such as one year's: the contrails grow anew. */
  fly(laps: [number, number]): void {
    const long = lengths(laps), sink = sinkFor(Math.max(...long)), each = this.small ? 8_000 : 15_000, most = this.small ? 18_000 : 45_000;
    this.say({ trails: long.map((l) => ({ long: l, sink, count: Math.round(Math.min(most, Math.max(700, (l / (Math.PI * 2)) * each))) })) }); this.opened = this.held ? 1 : 0; this.ask();
  }
  size(w: number, h: number): void { this.w = w; this.h = h; this.ask(); }
  turn(by: number): void { this.spin += by; this.ask(); }
  still(t: number): void { this.pause(); this.t = t; this.opened = 1; this.ask(); }
  play(): void { if (this.running) return; if (this.held) { this.opened = 1; this.ask(); return; } this.running = true; this.was = 0; this.ask(); }
  pause(): void { this.running = false; }
  private ask(): void { this.asked = true; clearTimeout(this.rest); if (!this.frame && !this.busy && !this.ended && this.loaded) this.frame = requestAnimationFrame((now) => this.draw(now)); }
  /** `last`: nothing moves any more, so this one is as sharp as the screen and has every crystal. */
  private draw(now: number, last = false): void {
    this.frame = 0; if (this.ended || this.busy || !this.w || !this.h) return;
    if (!last && now - this.sent < BEAT && this.running) { this.frame = requestAnimationFrame((t) => this.draw(t)); return; }
    if (this.running) { const passed = this.was ? Math.min(0.1, (now - this.was) / 1000) : 0; this.was = now; this.t += passed; this.opened = Math.min(1, this.opened + passed / 2.4); }
    const most = Math.min(devicePixelRatio || 1, 2), ratio = last ? most : Math.min(most, 1); this.fine = last; this.asked = false; this.busy = true; this.sent = now;
    this.say({ t: this.t, grown: 1 - (1 - this.opened) ** 3, spin: this.spin, w: Math.round(this.w * ratio), h: Math.round(this.h * ratio), share: last ? 1 : this.share, fine: last });
  }
  private got(m: FromWorker): void {
    if (this.ended) return;
    if ("ready" in m) { if (!m.ready) return this.fail(); this.loaded = true; if (this.w && this.h) this.draw(performance.now()); else this.ready?.(true); return; }
    this.busy = false; this.canvas.width = m.w; this.canvas.height = m.h; this.g.putImageData(new ImageData(new Uint8ClampedArray(m.data), m.w, m.h), 0, 0);
    // Only now is there something to show in place of the drawn one.
    this.ready?.(true);
    if (!this.fine) this.ease(m.ms);
    if (this.running || this.asked) this.ask(); else if (!this.fine) this.rest = window.setTimeout(() => { if (!this.running) this.draw(performance.now(), true); }, 110);
  }
  /** As many crystals as leave it smooth. Where even few are too many it stops as a picture, so the rest of the computer stays quick. */
  private ease(ms: number): void {
    // The first pictures are always slow.
    if (++this.seen < 12) return; this.ms = this.ms ? this.ms * 0.9 + ms * 0.1 : ms; if (this.seen % 20) return;
    if (this.ms > 34) { if (this.share > 0.26) this.share = Math.max(0.25, this.share * 0.75); else if (this.ms > 90 && this.running) { this.held = true; this.pause(); this.t = STILL; this.opened = 1; } } else if (this.ms < 20) this.share = Math.min(1, this.share * 1.2);
  }
  private seen = 0;
  end(): void { this.ended = true; this.pause(); cancelAnimationFrame(this.frame); clearTimeout(this.rest); this.worker.terminate(); }
}
