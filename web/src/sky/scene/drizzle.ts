// Rain and snow over the sky scene with a plain 2D canvas: drops that sit and run on the glass with the view upside down
// in them, a little mist, and streaks or flakes falling in front. The looks and numbers are the glass shader's in glsl.ts.
import { Wet } from "./wet";

const canvas = (w: number, h: number): [HTMLCanvasElement, CanvasRenderingContext2D] => { const c = document.createElement("canvas"); c.width = Math.max(1, Math.round(w)); c.height = Math.max(1, Math.round(h)); return [c, c.getContext("2d")!]; };
const hash = (n: number) => { const s = Math.sin(n) * 43758.5453; return s - Math.floor(s); }, smooth = (a: number, b: number, x: number) => { const t = Math.max(0, Math.min(1, (x - a) / (b - a))); return t * t * (3 - 2 * t); };
/** What lies over every drop: a bright spot up and to the left, and a darker rim that makes it round. */
function bead(): HTMLCanvasElement {
  const n = 48, [c, g] = canvas(n, n), d = g.createImageData(n, n), l = Math.hypot(0.45, 0.6, 0.65);
  for (let j = 0; j < n; j++) for (let i = 0; i < n; i++) {
    const x = ((i + 0.5) / n) * 2 - 1, y = 1 - ((j + 0.5) / n) * 2, r = Math.hypot(x, y); if (r > 1) continue; const k = 0.35 + 0.65 * r * r, a = x * k, b = y * k, m = Math.hypot(a, b, 0.75);
    const shine = Math.max(0, (a * -0.45 + b * 0.6 + 0.75 * 0.65) / (m * l)) ** 34 * 0.75, dark = smooth(0.45, 1.1, Math.hypot(a, b)) * 0.38, alpha = shine + dark - shine * dark, o = (j * n + i) * 4; d.data[o] = d.data[o + 1] = d.data[o + 2] = alpha ? (shine / alpha) * 255 : 0; d.data[o + 3] = alpha * 255 * smooth(1, 0.94, r);
  }
  g.putImageData(d, 0, 0); return c;
}
const DEPTHS = [[26, 1.5, 0.16, 0.34, 0], [52, 1.15, 0.12, 0.2, 3.1], [96, 0.85, 0.09, 0.12, 7.7]] as const, FLAKES = [[11, 0.05, 1], [19, 0.034, 0.8], [34, 0.02, 0.6]] as const;
/** As many points of the screen as the patterns are made for. */
const UNIT = 420;

export class Drizzle {
  wet: Wet | null = null; lean = { x: 0.05, y: 1 }; private time = 0; private drop = bead(); private mini = canvas(1, 1); private mist = canvas(32, 48); private misted = canvas(1, 1); private mistAt = 0; private flakes: HTMLCanvasElement[] | null = null;
  constructor(private w: number, private h: number, private dpr: number) {}
  resize(w: number, h: number, dpr: number): void { this.w = w; this.h = h; this.dpr = dpr; this.wet = null; this.flakes = null; }
  /** Draws over `g`, which already has the picture `behind` on it. `dt` 0 keeps everything where it is. */
  draw(g: CanvasRenderingContext2D, behind: HTMLCanvasElement, fresh: boolean, dt: number, shot: { rain: number; snow: boolean; tint: [number, number, number]; wind: number; still: boolean; /** Only what is wet, for a canvas that lies over the picture itself. */ over?: boolean }): void {
    const { w, h, dpr } = this, { rain, snow, tint } = shot, css = (k: number) => tint.map((x) => Math.round(Math.min(1, x * k) * 255)).join(); this.time += dt;
    g.save(); g.setTransform(dpr, 0, 0, dpr, 0, 0); if (shot.over) g.clearRect(0, 0, w, h);
    if (!snow) {
      if (!this.wet) { this.wet = new Wet(w, h); this.wet.soak(rain); fresh = true; } const wet = this.wet; if (dt) wet.step(dt, rain, this.lean);
      // The mist: a little of the grey air on the glass, gone where a drop ran or a finger went. It changes slowly, so the picture with it is kept for a while.
      const [base, bg] = this.misted;
      if (fresh || this.time - this.mistAt > 0.3 || this.time < this.mistAt) {
        this.mistAt = this.time; if (base.width !== behind.width || base.height !== behind.height) { base.width = behind.width; base.height = behind.height; } if (shot.over) bg.clearRect(0, 0, base.width, base.height); else bg.drawImage(behind, 0, 0);
        const [mc, mg] = this.mist, md = mg.createImageData(wet.cols, wet.rows); for (let i = 0; i < wet.mist.length; i++) { for (let c = 0; c < 3; c++) md.data[i * 4 + c] = tint[c]! * 255; md.data[i * 4 + 3] = wet.mist[i]! * 0.45 * 255; } mg.putImageData(md, 0, 0); bg.drawImage(mc, 0, 0, base.width, base.height);
      }
      g.drawImage(base, 0, 0, w, h);
      // Each drop shows a wide piece of the view, small and upside down, taken from a small copy of it.
      const [sc, sg] = this.mini, k = 0.16; if (fresh) { sc.width = Math.round(w * k); sc.height = Math.round(h * k); sg.imageSmoothingQuality = "high"; sg.drawImage(behind, 0, 0, sc.width, sc.height); }
      const reach = w * 0.085 * 0.8 * k;
      for (const d of wet.drops) {
        const r = d.r * 0.97, cx = Math.max(reach, Math.min(sc.width - reach, d.x * k)), cy = Math.max(reach, Math.min(sc.height - reach, d.y * k)), a = d.seed * 10;
        g.save(); g.translate(d.x, d.y); g.beginPath();
        // Not quite round.
        for (let i = 0; i < 12; i++) { const t = (i / 12) * Math.PI * 2, q = r / (1 + 0.1 * Math.sin(t * 2 + a * 2) + 0.06 * Math.sin(t * 3 + a * 5)); if (i) g.lineTo(Math.cos(t) * q, -Math.sin(t) * q * 1.12); else g.moveTo(Math.cos(t) * q, 0); }
        g.closePath(); g.clip(); g.save(); g.scale(-1, -1); g.drawImage(sc, cx - reach, cy - reach, reach * 2, reach * 2, -r * 1.15, -r * 1.25, r * 2.3, r * 2.5); g.restore(); g.drawImage(this.drop, -r * 1.06, -r * 1.16, r * 2.12, r * 2.32);
        // On a dark map a drop shows by the light it gathers at its lower rim.
        if (shot.over && tint[0] < 0.5 && r > 2) { g.beginPath(); g.ellipse(0, 0, r * 0.84, r * 0.92, 0, Math.PI * 0.12, Math.PI * 0.72); g.strokeStyle = "rgba(214,230,250,.34)"; g.lineWidth = r * 0.24; g.lineCap = "round"; g.stroke(); }
        g.restore();
      }
      if (!shot.still) this.fall(g, rain, css(1.2), Math.max(-0.5, Math.min(0.5, 0.08 + shot.wind / 220)));
    } else this.snow(g, rain);
    g.restore();
  }
  /** Three depths of thin streaks, each column on its own beat. A streak is drawn in three pieces that get brighter towards its upper end. */
  private fall(g: CanvasRenderingContext2D, rain: number, air: string, lean: number): void {
    const H = this.h / UNIT, rows = [0.22, 0.55, 0.9]; g.lineCap = "butt"; g.lineWidth = 1;
    for (const [cells, pace, len, strong, off] of DEPTHS) {
      const ways = rows.map(() => new Path2D()), first = Math.floor((off + Math.min(0, (H + off) * lean)) * cells) - 1, last = Math.ceil((this.w / UNIT + off + Math.max(0, (H + off) * lean)) * cells) + 1;
      for (let id = first; id <= last; id++) {
        const r = hash(id + cells), long = 0.55 + r * 0.35, speed = pace * (0.8 + r * 0.5), base = this.time * speed + r * 7, mid = (id + 0.5 + (r - 0.5) * 0.4) / cells;
        // y counts up from the bottom, as in the shader, and a streak fades in over the last part of each beat.
        for (let n = Math.floor(off * long + base); n <= Math.ceil((H + off) * long + base); n++) {
          if (hash(id * 1.7 + n) < 0.42) continue;
          for (let i = 0; i < 3; i++) { const a = (n + 1 - len + (len * i) / 3 - base) / long - off, b = (n + 1 - len + (len * (i + 1)) / 3 - base) / long - off; if (b < 0 || a > H) continue; const x = (y: number) => (mid - (y + off) * lean - off) * UNIT; ways[i]!.moveTo(x(a), this.h - a * UNIT); ways[i]!.lineTo(x(b), this.h - b * UNIT); }
        }
      }
      ways.forEach((p, i) => { g.strokeStyle = `rgba(${air.split(",").map((v) => Math.min(255, Number(v) + 41)).join()},${Math.min(1, strong * rain * 1.25 * rows[i]! * 0.85).toFixed(3)})`; g.stroke(p); });
    }
  }
  private snow(g: CanvasRenderingContext2D, rain: number): void {
    if (!this.flakes) { const [one, o] = canvas(32, 32), f = o.createRadialGradient(16, 16, 2, 16, 16, 16); for (const [at, a] of [[0, 1], [0.25, 0.85], [0.5, 0.5], [0.75, 0.15], [1, 0]] as const) f.addColorStop(at, `rgba(245,250,255,${a})`); o.fillStyle = f; o.fillRect(0, 0, 32, 32); this.flakes = FLAKES.map(([cells], n) => {
      const step = UNIT / cells, many = Math.ceil(1000 / step / 4) * 4, [c, q] = canvas(many * step * this.dpr, many * step * this.dpr); q.scale(this.dpr, this.dpr); q.scale((many * step * this.dpr) / c.width, 1);
      for (let j = 0; j < many; j++) for (let i = 0; i < many; i++) { const r = hash((i + n * 50) * 17.3 + j * 91.7); if (r < 0.45) continue; const s = 0.13 * (0.5 + r) * step; q.drawImage(one, (i + 0.5 + (hash(r * 91) - 0.5) * 0.5) * step - s, (j + 0.5 + (hash(r * 47) - 0.5) * 0.5) * step - s, s * 2, s * 2); }
      return c;
    }); }
    this.flakes.forEach((c, n) => {
      const [, pace, strong] = FLAKES[n]!, side = c.width / this.dpr, tall = c.height / this.dpr, whole = (v: number) => Math.round(v * this.dpr) / this.dpr, y = whole((this.time * pace * UNIT) % tall), x = Math.sin(this.time * (0.5 + n * 0.2) + n * 2) * (UNIT / FLAKES[n]![0]) * 0.2; g.globalAlpha = Math.min(1, strong * (0.35 + rain * 0.6));
      for (let a = y - tall; a < this.h; a += tall) for (let b = whole(x - side * 0.1 - n * 40); b < this.w; b += side) g.drawImage(c, b, a, side, tall);
    });
    g.globalAlpha = 1;
  }
}
