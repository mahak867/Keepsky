// The satellite globe for browsers that refuse WebGL: the same Earth as earth.ts, worked out by the processor. Workers
// each draw a band of rows (softGlobe.ts) and this side puts the bands on the canvas, so the page stays quick to answer.
// While the globe moves the picture has as many points as this device can draw in time, and all of them once it rests.
// A picture takes a few frames to come, so `draw` says which camera the one on the canvas is for: what goes over it, the
// routes and names, is drawn for that one too and never slips against the land. Only loaded where WebGL was refused.
import { subsolarPoint, type Coord } from "../core/geo";
import { CLOSEST, CLOSEST_PLAIN, fileOf, middleOf, pointOf, squaresIn, starAt, turnOf, type Globe } from "./earth";
import type { Camera, Size } from "./logic";
import type { FromWorker, ToWorker } from "./softEarth.worker";
import { AIR, ALL, BRIGHT, CLOSE, CLOSE_ACROSS, SHARP_ACROSS, WHOLE, type Look, type Part } from "./softGlobe";

interface View { size: Size; dpr: number; cx: number; cy: number; cam: Camera; secs: number; moving: boolean }
interface Picture { view: View; scale: number; w: number; h: number; parts: Part[]; bands: (ImageBitmap | null)[]; /** Drawn for looking at closely, so it has asked for what it lacks. */ still: boolean; missing: number[][] }
interface Job { id: number; picture: Picture; look: Look; left: number; /** How long each band took. */ ms: number[]; /** Only these bands are drawn again. */ only: number[] | null }
interface Hand { worker: Worker; coming: Set<number>; /** A square has come since it last drew. */ dirty: boolean; drew: number }

/** Time for one picture while it moves, in milliseconds: with the rest of the work about 30 a second. The globe
 *  that turns by itself takes a tenth of a second over each of the screen's points, so its pictures may take longer and be
 *  sharper, and there needn't be more than one every `APART`: it turns for as long as the page is open. */
const IN_TIME = 26, IN_TIME_SLOW = 60, APART = 40;
const SHARPNESS = [1, 0.8, 0.65, 0.5, 0.4, 0.3] as const;
/** How many points for each of the screen's, along one side: as many as can be drawn in time. It only goes back up with
 *  room to spare, or it would keep changing. `cost` is for every point of the screen, in milliseconds. */
export function sharpnessFor(cost: number, last: number, time = IN_TIME): number {
  const best = Math.sqrt(time / Math.max(cost, 0.01)), fits = (s: number) => s <= (s > last ? best / 1.2 : best);
  return SHARPNESS.find(fits) ?? SHARPNESS.at(-1)!;
}
/** How many points of a `w` by `h` picture the globe and its air cover in each row; all of them while the sun shows. */
export function rowsOf(w: number, h: number, x: number, y: number, r: number, star: boolean): Float64Array {
  const out = new Float64Array(h), far = r * (1 + AIR);
  for (let i = 0; i < h; i++) {
    const d = i + 0.5 - y, half = d * d < far * far ? Math.sqrt(far * far - d * d) : 0;
    out[i] = Math.max(0, Math.min(w, x + half) - Math.max(0, x - half)) + (star ? w * 0.3 : 0);
  }
  return out;
}
/** Cuts the rows into bands that take as long as each other; `shares` is how much of the work each worker gets. */
export function bandsOf(rows: Float64Array, w: number, x: number, r: number, star: boolean, shares: number[]): Part[] {
  const far = r * (1 + AIR), left = star ? 0 : Math.min(w, Math.max(0, Math.floor(x - far))), right = star ? w : Math.max(left, Math.min(w, Math.ceil(x + far)));
  const all = rows.reduce((a, b) => a + b, 0), whole = shares.reduce((a, b) => a + b, 0), out: Part[] = [];
  let at = 0, done = 0, goal = 0, foot = rows.length;
  while (at < foot && !rows[at]) at++;
  while (foot > at && !rows[foot - 1]) foot--;
  shares.forEach((s, i) => {
    const from = at; goal += (s / whole) * all;
    while (at < foot && (i === shares.length - 1 || done < goal)) done += rows[at++]!;
    out.push({ x: left, y: from, w: right - left, h: at - from });
  });
  return out;
}
const sameCam = (a: Camera, b: Camera) => a === b || (a.lat === b.lat && a.lon === b.lon && a.k === b.k);
/** The sun moves a point of the screen in about a minute, so half of one is the same moment. */
const sameView = (a: View, b: View) => sameCam(a.cam, b.cam) && a.size.w === b.size.w && a.size.h === b.size.h && a.dpr === b.dpr && a.cx === b.cx && a.cy === b.cy && Math.abs(a.secs - b.secs) < 30;
/** Whether the globe has hardly turned from one view to the next: less than a point and a half of the page. */
export function slowly(a: Camera, b: Camera): boolean {
  const d = Math.PI / 180, lon = ((b.lon - a.lon + 540) % 360) - 180;
  return a.k === b.k && Math.hypot(lon * Math.cos(a.lat * d), b.lat - a.lat) * d * a.k < 1.5;
}
const nameOf = (id: number): string => {
  if (id < CLOSE) return `${Math.floor((id % SHARP_ACROSS) / 2)}-${Math.floor(id / SHARP_ACROSS / 2)}`;
  const n = id < BRIGHT ? id - CLOSE : id - BRIGHT;
  return `${id < BRIGHT ? "close" : "lamps"}/${n % CLOSE_ACROSS}-${Math.floor(n / CLOSE_ACROSS)}`;
};

export class SoftEarth implements Globe {
  private g: CanvasRenderingContext2D;
  private hands: Hand[] = [];
  private shares: number[];
  private want: View | null = null;
  private job: Job | null = null;
  private jobs = 0;
  private began = 0;
  private soon: ReturnType<typeof setTimeout> | undefined;
  private picture: Picture | null = null;
  /** The newest picture isn't on the canvas yet. */
  private fresh = false;
  private whole = false;
  private lamps = false;
  private lampsTried = false;
  private told = false;
  private have = { whole: 0, lamps: 0 };
  private made: Partial<Record<"whole" | "lamps", { ok: () => void; no: (e: Error) => void }>> = {};
  private files = new Map<string, Promise<Blob>>();
  private inHand = new Set<string>();
  private failed = new Map<string, number>();
  /** Milliseconds one worker needs for a million points, moving and at rest. */
  private rate = [70, 90];
  private sharpness = 1;
  private roomy: boolean;
  private room: number;
  private gone = false;

  constructor(private canvas: HTMLCanvasElement, private drawn: () => void, private lost: () => void) {
    const g = canvas.getContext("2d");
    if (!g) throw new Error("canvas");
    this.g = g;
    const n = navigator as { connection?: { saveData?: boolean }; deviceMemory?: number };
    // As in earth.ts: no sharp pieces on a phone short of memory, nor when saving data.
    this.roomy = !n.connection?.saveData && (n.deviceMemory ?? 8) >= 3;
    this.room = Math.min(screen.width, screen.height) < 700 || (n.deviceMemory ?? 8) < 8 ? 24 : 40;
    // One processor core stays free for the page.
    const count = this.roomy ? Math.min(4, Math.max(2, (navigator.hardwareConcurrency || 4) - 1)) : 2;
    for (let i = 0; i < count; i++) {
      const worker = new Worker(new URL("./softEarth.worker.ts", import.meta.url), { type: "module" });
      this.hands.push({ worker, coming: new Set(), dirty: false, drew: 0 });
      worker.onmessage = (e: MessageEvent<FromWorker>) => { if (!this.gone) this.hear(i, e.data); else if (e.data.kind === "drawn") e.data.picture?.close(); };
      worker.onerror = (e) => { e.preventDefault(); if (this.gone) return; for (const m of Object.values(this.made)) m.no(new Error("worker")); const any = this.whole; this.end(); if (any) this.lost(); };
    }
    this.shares = this.hands.map(() => 1);
  }
  get ready(): boolean { return this.picture !== null; }
  get closest(): number { return this.roomy ? CLOSEST : CLOSEST_PLAIN; }
  /** The picture for the last view asked for is there, with every square that could be had. */
  get settled(): boolean { return this.lampsTried && !this.job && this.hands.every((h) => !h.coming.size && !h.dirty) && Boolean(this.picture && this.want && this.picture.still && sameView(this.picture.view, this.want)); }
  get complete(): boolean { return this.settled && this.lamps && this.picture!.missing.every((m) => !m.length); }

  async start(): Promise<void> {
    await this.make("whole", "base");
    if (this.gone) return;
    this.whole = true; this.pump(); this.drawn();
    void this.light();
  }
  /** As in earth.ts: without the lights the dark side is only dark, so a failure is tried again later and never said. */
  private async light(tries = 3): Promise<void> {
    try { await this.make("lamps", "lights"); this.lamps = true; for (const h of this.hands) h.dirty = true; }
    catch { if (tries > 1 && !this.gone) setTimeout(() => { if (!this.gone) void this.light(tries - 1); }, 20_000); }
    if (this.gone) return;
    this.lampsTried = true; this.pump(); this.drawn();
  }
  /** Unpacked by one worker, which hands the others a copy each. */
  private async make(what: "whole" | "lamps", name: string): Promise<void> {
    const blob = await fileOf(name);
    if (this.gone) return;
    this.have[what] = 0;
    await new Promise<void>((ok, no) => { this.made[what] = { ok, no }; this.say(0, { kind: "make", what, blob, copies: this.hands.length - 1 }); });
  }
  private say(i: number, m: ToWorker, move: Transferable[] = []): void { this.hands[i]!.worker.postMessage(m, move); }

  private hear(i: number, m: FromWorker): void {
    const hand = this.hands[i]!;
    if (m.kind === "made") {
      m.copies.forEach((made, n) => { this.say(n + 1, { kind: "take", what: m.what, made }, ("lit" in made ? [made.px.buffer, made.lit.buffer] : [made.px.buffer]) as ArrayBuffer[]); });
      this.count(m.what);
    } else if (m.kind === "have") this.count(m.what);
    else if (m.kind === "bad") this.made[m.what]?.no(new Error(m.what));
    else if (m.kind === "had") { hand.coming.delete(m.id); if (m.ok) hand.dirty = true; else this.failed.set(nameOf(m.id), performance.now()); this.pump(); this.tell(); }
    else this.band(i, m.job, m.picture, m.ms, m.need);
  }
  private count(what: "whole" | "lamps"): void { if (++this.have[what] === this.hands.length) this.made[what]?.ok(); }

  private band(i: number, id: number, bitmap: ImageBitmap | null, ms: number, need: number[]): void {
    const job = this.job;
    if (!job || job.id !== id) { bitmap?.close(); return; }
    const p = job.picture;
    job.ms[i] = ms; p.bands[i] = bitmap; p.missing[i] = need; this.hands[i]!.drew = performance.now();
    for (const square of need) this.serve(i, square, p.still);
    if (--job.left) return;
    this.job = null;
    const old = this.picture;
    // Bands that were not drawn again go on into the new picture.
    for (const [n, b] of (old?.bands ?? []).entries()) if (job.only && !job.only.includes(n)) { p.bands[n] = b; p.missing[n] = old!.missing[n]!; } else b?.close();
    this.picture = p; this.fresh = true;
    if (!job.only) this.learn(job);
    // The next one is under way before this one is shown.
    this.pump(); this.told = this.settled; this.drawn();
  }
  /** What this picture took sets how sharp the next moving one is, and who gets how many rows. */
  private learn(job: Job): void {
    const rows = rowsOf(job.look.w, job.look.h, job.look.x * (job.look.w / job.look.pw), job.look.y * (job.look.h / job.look.ph), job.look.r * job.picture.scale, job.look.star.shows > 0);
    const points = rows.reduce((a, b) => a + b, 0) / 1e6, n = job.ms.length, sum = job.ms.reduce((a, b) => a + b, 0), slowest = Math.max(...job.ms), kind = job.look.moving ? 0 : 1;
    // Small pictures say little about the large one.
    if (points > 0.02) this.rate[kind] = this.rate[kind]! * 0.7 + ((slowest * n) / points) * 0.3;
    if (sum > 4 && slowest > (1.25 * sum) / n) this.shares = this.shares.map((s, i) => Math.min(2, Math.max(0.5, 0.1 + 0.9 * s * Math.sqrt(sum / n / Math.max(0.5, job.ms[i]!)))));
  }
  /** Gets a square to a worker. While the globe moves, only ones that need no fetching. */
  private serve(i: number, id: number, fetching: boolean): void {
    const hand = this.hands[i]!, name = nameOf(id);
    if (hand.coming.has(id) || performance.now() - (this.failed.get(name) ?? -1e9) < 20_000 || (!fetching && !this.inHand.has(name))) return;
    let file = this.files.get(name);
    if (!file) { this.files.set(name, (file = fileOf(name))); file.then(() => this.inHand.add(name), () => { this.files.delete(name); this.failed.set(name, performance.now()); }); }
    hand.coming.add(id);
    file.then((blob) => { if (!this.gone) this.say(i, { kind: "square", id, blob }); }, () => { hand.coming.delete(id); if (!this.gone) { this.pump(); this.tell(); } });
  }
  /** Says so once when the last of it has come or failed. */
  private tell(): void { const now = this.settled; if (now && !this.told) this.drawn(); this.told = now; }

  /** Starts the next picture, if there is one to draw. */
  private pump(): void {
    const v = this.want, done = this.picture;
    if (!v || !this.whole || this.gone) return;
    if (this.job) {
      // Only a slow one at rest is given up for a newer view: moving ones are nearly there, and each of them shows.
      if (!this.job.picture.still || sameView(this.job.picture.view, v)) return;
      for (const b of this.job.picture.bands) b?.close();
      this.job = null;
    }
    if (done && sameView(done.view, v)) {
      if (v.moving) return;
      if (done.still) {
        const only = this.hands.flatMap((h, i) => (h.dirty && (!h.coming.size || performance.now() - h.drew > 250) ? [i] : []));
        if (only.length) this.begin({ ...done, bands: [], missing: [] }, only);
        return;
      }
      this.begin(this.blank(v, 1, true), null);
      return;
    }
    const slow = v.moving && Boolean(done) && slowly(done!.view.cam, v.cam), wait = this.began + APART - performance.now();
    if (slow && wait > 0) { clearTimeout(this.soon); this.soon = setTimeout(() => this.pump(), wait); return; }
    const points = rowsOf(Math.round(v.size.w * v.dpr), Math.round(v.size.h * v.dpr), v.cx * v.dpr, v.cy * v.dpr, v.cam.k * v.dpr, starAt(v.cam, subsolarPoint(v.secs)).shows > 0).reduce((a, b) => a + b, 0) / 1e6;
    const cost = (kind: number) => (this.rate[kind]! * points) / this.hands.length;
    // A slow sharp one gets a rough one before it, but not when only the sun has moved on: that would be a step back.
    if (v.moving || (cost(1) > 70 && !(done && sameCam(done.view.cam, v.cam)))) { this.sharpness = sharpnessFor(cost(0), this.sharpness, slow ? IN_TIME_SLOW : IN_TIME); this.begin(this.blank(v, this.sharpness, false), null); }
    else this.begin(this.blank(v, 1, true), null);
  }
  private blank(view: View, scale: number, still: boolean): Picture { return { view, scale, still, w: Math.max(1, Math.round(view.size.w * view.dpr * scale)), h: Math.max(1, Math.round(view.size.h * view.dpr * scale)), parts: [], bands: [], missing: [] }; }
  private begin(p: Picture, only: number[] | null): void {
    const { view: v } = p, sun = subsolarPoint(v.secs), star = starAt(v.cam, sun), r = v.cam.k * v.dpr, pw = Math.round(v.size.w * v.dpr), ph = Math.round(v.size.h * v.dpr), near = this.roomy && r > WHOLE / (2 * Math.PI);
    const look: Look = { w: p.w, h: p.h, pw, ph, x: v.cx * v.dpr, y: v.cy * v.dpr, r, turn: turnOf(v.cam), sun: pointOf(sun), star: { x: star.x, y: star.y, shows: star.shows }, near, lit: this.lamps, moving: !p.still, worth: this.worthHaving(v, r, near, p.still, sun) };
    if (!only) p.parts = bandsOf(rowsOf(p.w, p.h, look.x * (p.w / pw), look.y * (p.h / ph), r * p.scale, star.shows > 0), p.w, look.x * (p.w / pw), r * p.scale, star.shows > 0, this.shares);
    const who = only ?? this.hands.map((_, i) => i), id = ++this.jobs;
    this.began = performance.now();
    this.job = { id, picture: p, look, left: who.length, ms: this.hands.map(() => 0), only };
    for (const i of who) { this.hands[i]!.dirty = false; this.say(i, { kind: "draw", job: id, look, part: p.parts[i]!, patient: p.still }); }
  }
  /** Close-ups of what is on screen: of the ground where there is light, and of the lamps where there isn't. */
  private worthHaving(v: View, r: number, near: boolean, still: boolean, sun: Coord): Uint8Array {
    const out = new Uint8Array((ALL - CLOSE) / 2);
    if (!near || r <= (1.1 * 5400) / (2 * Math.PI)) return out;
    // On the move any will do: only those that were fetched before are used.
    if (!still) return out.fill(3);
    const s = pointOf(sun), seen = squaresIn(v.cam, v.size, v.cx, v.cy).map((i) => { const p = pointOf(middleOf(i)); return { i, up: p[0] * s[0] + p[1] * s[1] + p[2] * s[2] }; });
    for (const { i } of seen.filter((x) => x.up > -0.2).slice(0, this.room)) out[i]! |= 1;
    for (const { i } of seen.filter((x) => x.up < 0.15).slice(0, this.room)) out[i]! |= 2;
    return out;
  }

  draw(size: Size, dpr: number, cx: number, cy: number, cam: Camera, secs: number, moving: boolean): Camera {
    if (this.gone) return cam;
    this.want = { size, dpr, cx, cy, cam, secs, moving };
    this.pump(); this.told = this.settled;
    const p = this.picture;
    if (!p) return cam;
    this.show(p, size, dpr, cx, cy);
    return sameCam(p.view.cam, cam) ? cam : p.view.cam;
  }
  private show(p: Picture, size: Size, dpr: number, cx: number, cy: number): void {
    const { canvas, g } = this, v = p.view, fits = v.size.w === size.w && v.size.h === size.h && v.dpr === dpr, w = fits ? p.w : Math.round(size.w * dpr), h = fits ? p.h : Math.round(size.h * dpr);
    if (!this.fresh && fits && v.cx === cx && v.cy === cy && canvas.width === w && canvas.height === h) return;
    // The canvas takes the picture's own number of points and the page stretches it, which costs this side nothing.
    if (canvas.width !== w || canvas.height !== h) { canvas.width = w; canvas.height = h; } else g.clearRect(0, 0, w, h);
    // After a change of size the last picture stands in, its globe in the new place, until the next one comes.
    const k = fits ? 1 : dpr / (v.dpr * p.scale), at = fits ? p.scale * dpr : dpr, dx = at * cx - v.cx * v.dpr * p.scale * k, dy = at * cy - v.cy * v.dpr * p.scale * k;
    p.parts.forEach((b, i) => { const image = p.bands[i]; if (image && b.w && b.h) g.drawImage(image, b.x * k + dx, b.y * k + dy, b.w * k, b.h * k); });
    this.fresh = false;
  }
  end(): void {
    this.gone = true; clearTimeout(this.soon);
    for (const h of this.hands) h.worker.terminate();
    for (const b of this.picture?.bands ?? []) b?.close();
    for (const b of this.job?.picture.bands ?? []) b?.close();
    this.picture = this.job = this.want = null; this.files.clear();
  }
}
