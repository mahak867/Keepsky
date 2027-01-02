// The same sky scene for browsers that draw no 3D: workers work out the land, sea and clouds (paint.ts) and the planes
// (soft/model.ts), and here they are put together on a plain 2D canvas with the trails, lights and rain. A rough picture
// comes first and while something moves, then the sharp one, and nothing is worked out again until something changes.
import { Color, Matrix4, Quaternion, Vector3, Vector4, PerspectiveCamera } from "three";
import type { SoftLight, V3 } from "../../soft/model";
import { cutOut, lampsOut } from "./anywhere";
import { Drizzle } from "./drizzle";
import { lightFor, type Light } from "./light";
import type { Air, Eye } from "./paint";
import { pictures, pose } from "./pictures";
import { DEG, HALF, INNER } from "./reach";
import type { Shape } from "./sight";
import type { Answer, Ask, Given, PlaneJob } from "./soft.worker";
import { fovOf, Stand, type Craft, type Pack, type Seen, type Shot } from "./stand";

type Paper = [HTMLCanvasElement, CanvasRenderingContext2D];
const paper = (w = 1, h = 1): Paper => { const c = document.createElement("canvas"); c.width = Math.max(1, w); c.height = Math.max(1, h); const g = c.getContext("2d"); if (!g) throw new Error("canvas"); return [c, g]; };
/** The most points worth working out for the land; the planes are always as sharp as the screen. */
const MOST = 1_500_000, /** And for the whole picture, which has to be put together many times a second. */ WHOLE = 3_200_000;
/** A picture of a plane, kept until it is seen from another side. Places are in the page's pixels from the plane's middle. */
interface Cut { pic: HTMLCanvasElement; x: number; y: number; w: number; h: number; /** How big the plane was. */ px: number; way: Quaternion; spot: { x: number; y: number }; light: string; hidden: boolean[]; fine: number; /** Part of it was past the edge of the screen and is missing. */ edge: boolean; shade: { pic: HTMLCanvasElement; x: number; y: number; w: number; h: number } | null }
interface Flying { spec: Craft; model: string | null; of: Shape | null; length: number; cut: Cut | null }
/** Where everything is in one picture. */
interface Placed { f: Flying; px: number; k: number; away: number; at: { x: number; y: number }; place: Matrix4; way: Quaternion; behind: boolean; under: { x: number; y: number } | null }
interface Land { job: number; key: string; w: number; h: number; to: Paper; quick: boolean; next: number; left: number; rows: number; eye: Eye; began: number; working: number; fade: number }

/** Every point's ray, from a three.js camera. */
export function eyeOf(c: PerspectiveCamera, w: number, h: number): Eye {
  const p = c.projectionMatrix.elements, m = c.matrixWorld.elements, way = (a: number, b: number, z: number) => [0, 1, 2].map((i) => m[i]! * a + m[4 + i]! * b + m[8 + i]! * z) as V3;
  return { eye: [m[12]!, m[13]!, m[14]!], first: way((-1 + 1 / w + p[8]!) / p[0]!, (1 - 1 / h + p[9]!) / p[5]!, -1), right: way(2 / w / p[0]!, 0, 0), down: way(0, -2 / h / p[5]!, 0), fine: 2 / h / p[5]! };
}
/** How rough a moving picture has to be to come about 30 times a second, from how long the last one took. */
export const pace = (scale: number, ms: number): number => Math.max(0.16, Math.min(0.6, scale * Math.sqrt(Math.max(0.5, Math.min(1.7, 26 / Math.max(4, ms))))));
/** The light on the planes, as the lamps of the 3D scene add up. */
export function planeLight(l: Light, sun: V3, up: number, rain: number, wet: boolean): SoftLight {
  const dusk = 1 - Math.min(1, l.power / 0.7), dark = Math.max(0, Math.min(1, (3 - up) / 8)), c = (x: Color, k: number): V3 => [x.r * k, x.g * k, x.b * k], of = (x: V3) => new Color().setRGB(...x);
  const sky = of(l.zenith).lerp(of(l.horizon), 0.6).lerp(new Color(0xb9c9ea), dark * 0.85), ground = new Color(0x3b3a30).lerp(new Color(0x8a6a48), dark * 0.7), skyK = l.fill * 0.9 + dusk * 0.55 + dark * 1.2, air = 0.9 + 0.5 * l.fill + dusk * 0.9, add = (v: V3): V3 => [v[0] + 0.05, v[1] + 0.05, v[2] + 0.05], glow = Math.min(l.power, 1.6) * (1 - rain) * air;
  return { sun, sunColour: c(of(l.sun).lerp(new Color(0xbfd2ff), dusk), l.power + dusk * 0.9 + dark * 1.3), sky: add(c(sky, skyK)), ground: add(c(ground, skyK)), air: { zenith: c(of(l.zenith), air), horizon: c(of(l.horizon), air), glow: c(of(l.sun), glow) }, exposure: 1.02, tone: wet ? "plain" : "neutral" };
}
/** How bright a plane's light is at a moment: left and right wing tip, tail and the red one on its back. `flash`: how white. */
export function lampAt(which: number, time: number, x: number): { bright: number; flash: number; big: number } {
  const step = (a: number, b: number, v: number) => { const t = Math.max(0, Math.min(1, (v - a) / (b - a))); return t * t * (3 - 2 * t); }, s = time * 0.8 + x * 0.013, t = s - Math.floor(s), flash = step(0, 0.015, t) * step(0.09, 0.03, t), beacon = Math.max(0, Math.sin(time * 3.4)) ** 6;
  return which < 2 ? { bright: 0.8 + flash * 1.6, flash, big: 1 + flash * 0.7 } : which === 2 ? { bright: 0.8, flash: 0, big: 1 } : { bright: 0.15 + beacon, flash: 0, big: 1 };
}
/** A trail without its last `by` kilometres, which the plane itself covers; null where nothing is left of it. */
export function backTo(pts: V3[], by: number): V3[] | null {
  let left = by; for (let i = pts.length - 1; i > 0; i--) { const a = pts[i]!, b = pts[i - 1]!, l = Math.hypot(a[0] - b[0], a[1] - b[1], a[2] - b[2]); if (l > left) { const t = left / l; return [...pts.slice(0, i), [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t]]; } left -= l; }
  return null;
}
const LAMPS: V3[] = [[1, 0.1, 0.07], [0.1, 1, 0.35], [1, 1, 1], [1, 0.12, 0.08]];
/** A light's glow, drawn once for each colour. */
function glow(c: V3): HTMLCanvasElement {
  const n = 96, [el, g] = paper(n, n), d = g.createImageData(n, n);
  for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) { const r = (Math.hypot(x + 0.5 - n / 2, y + 0.5 - n / 2) / n) * 2, t = Math.max(0, Math.min(1, (0.2 - r) / 0.14)), core = t * t * (3 - 2 * t), all = core + Math.max(0, 1 - r) ** 2.6 * 0.55, o = (y * n + x) * 4; for (let i = 0; i < 3; i++) d.data[o + i] = (c[i]! + (1 - c[i]!) * core * 0.6) * 255; d.data[o + 3] = Math.min(1, all) * 255; }
  g.putImageData(d, 0, 0); return el;
}

export class SoftWorld extends Stand {
  private g: CanvasRenderingContext2D; private hands: Worker[] = []; private idle: Worker[] = []; private crafts = new Map<string, Flying>(); private frame = 0; private later: ReturnType<typeof setTimeout> | undefined; private ended = false; private dpr = 1; private ratio = 0;
  private shot: Shot = { sun: { bearing: 180, up: 45 }, rain: 0, cloud: 0.3, wind: { from: 240, kmh: 18 } }; private light: Light = lightFor(45); private sunAt = new Vector3(0, 1, 0); private dark = 0; private shine = 0; private airKey = ""; private drift: [number, number] = [0, 0];
  private job: Land | null = null; private jobs = 0; private shown: Land | null = null; private before: Land | null = null; private spare: Paper[] = []; private scale = 0.25; private version = 0; private hand = 0; private last = 0; private time = 0;
  private still = paper(); private stale = true; private fresh = true; private placed: Placed[] = []; private glows = LAMPS.map(glow); private white = glow([1, 1, 1]); private rain: Drizzle; private loads = new Map<string, Promise<Shape | null>>(); private had = new Set<Given>(); private lit = false; private told = false; private cutting = false;
  /** Which way is down on the glass. */ get lean() { return this.rain.lean; } set lean(to) { this.rain.lean = to; }
  constructor(private canvas: HTMLCanvasElement, private pack: Pack, protected override calm: boolean, private ready: () => void, private trouble: () => void = () => {}) {
    super(); const g = canvas.getContext("2d", { alpha: false }); if (!g) throw new Error("canvas"); this.g = g; this.rain = new Drizzle(1, 1, 1);
    // The last one draws the planes, so that a new picture of the land never waits for them.
    const many = Math.max(1, Math.min(4, (navigator.hardwareConcurrency || 4) - 1)) + 1, { far, near, high, world, top, shift } = pack;
    for (let i = 0; i < many; i++) {
      const w = new Worker(new URL("./soft.worker.ts", import.meta.url), { type: "module" }); this.hands.push(w); w.onerror = () => { if (!this.ended) { this.end(); this.trouble(); } };
      w.onmessage = (e: MessageEvent<Answer>) => this.hear(w, e.data, i === many - 1); this.tell(w, { do: "start", land: { top, shift: shift ?? [0, 0], soft: Boolean(world), inner: INNER } });
    }
    this.idle = this.hands.slice(0, -1);
    const wanted: Given[] = world ? ["far"] : far && near && high ? ["far", "near", "high"] : [], check = () => { if (!this.told && wanted.every((x) => this.had.has(x))) { this.told = true; this.ready(); } }; this.check = check;
    if (world) void cutOut(world, HALF).then((c) => this.give("far", c), () => this.miss("far")); else if (far && near && high) for (const [what, url] of [["far", far], ["near", near], ["high", high]] as const) void fetch(url).then((r) => { if (!r.ok) throw new Error(what); return r.blob(); }).then((b) => { this.files.set(what, b); for (const w of this.hands.slice(0, -1)) this.tell(w, { do: "give", what, file: b }); }).catch(() => this.miss(what)); else this.ready();
    document.addEventListener("visibilitychange", this.back);
  }
  private check = () => {}; private files = new Map<Given, Blob>(); private gave = new Map<Given, number>();
  private back = () => { if (!document.hidden) this.ask(); };
  private tell(w: Worker, a: Ask, with_: Transferable[] = []): void { w.postMessage(a, with_); }
  /** A picture that the page has already drawn. */
  private give(what: Given, c: HTMLCanvasElement): void { if (this.ended) return; const n = c.width, d = c.getContext("2d")!.getImageData(0, 0, n, n).data; for (const w of this.hands.slice(0, -1)) this.tell(w, { do: "give", what, bytes: new Uint8ClampedArray(d), n }); }
  /** One that didn't come: the rest is shown without it. */
  private miss(what: Given): void { if (this.ended) return; this.had.add(what); this.check(); }
  private hear(w: Worker, a: Answer, planes: boolean): void {
    if (this.ended) return;
    if ("got" in a) { const n = (this.gave.get(a.got) ?? 0) + 1; this.gave.set(a.got, n); if (n === this.hands.length - 1) { this.had.add(a.got); this.version++; this.check(); this.ask(); } return; }
    // A worker of an older browser that can't open pictures itself gets them from the page.
    if ("lacks" in a) { const f = this.files.get(a.lacks); if (!f) return this.miss(a.lacks); void createImageBitmap(f).then((p) => { const [, g] = paper(p.width, p.width); g.drawImage(p, 0, 0); this.tell(w, { do: "give", what: a.lacks, bytes: g.getImageData(0, 0, p.width, p.width).data as Uint8ClampedArray<ArrayBuffer>, n: p.width }); p.close(); }).catch(() => this.miss(a.lacks)); return; }
    if ("model" in a) { this.loaded.get(a.model)?.(a); return; } if ("noModel" in a) { this.loaded.get(a.noModel)?.(null); this.loads.delete(a.noModel); return; }
    if (planes || "plane" in a) { if ("plane" in a) this.cut(a); return; }
    this.idle.push(w); const j = this.job; if (!j || j.job !== a.job) { this.work(); return; }
    j.to[1].putImageData(new ImageData(a.bytes, j.w, a.to - a.from), 0, a.from); j.left -= a.to - a.from; if (j.left <= 0) { j.working = performance.now() - j.began; cancelAnimationFrame(this.frame); this.now(); } else this.work();
  }
  /** Hands the next strips of the picture to whoever is free. */
  private work(): void { const j = this.job; while (j && j.next < j.h && this.idle.length) { const from = j.next, to = Math.min(j.h, from + j.rows); j.next = to; this.tell(this.idle.pop()!, { do: "band", job: j.job, eye: j.eye, air: this.air(), w: j.w, from, to, quick: j.quick }); } }
  private air(): Air { const { light: l, shot: s, sunAt: a } = this; return { zenith: l.zenith, horizon: l.horizon, sun: l.sun, at: [a.x, a.y, a.z], power: l.power, rain: s.rain, fog: s.kind === "fog" ? 1 : 0, fill: l.fill, ground: l.ground, cover: Math.max(s.cloud * 0.52, s.rain * 0.66), night: this.dark * (1 - 0.35 * s.rain) * (s.kind === "fog" ? 0.2 : 1), drift: this.drift, time: this.time, wet: this.wet, facing: this.facing }; }
  private facing = 0; private get wet(): boolean { return this.shot.rain > 0.02; }

  resize(w: number, h: number): void {
    if (!w || !h) return; if (w === this.size.x && h === this.size.y && this.ratio === window.devicePixelRatio) { this.ask(); return; } this.ratio = window.devicePixelRatio; this.size.set(w, h); if (!this.shown) this.aim.set(0, w < h ? 3 : 5, 0); this.dpr = Math.min(2, window.devicePixelRatio || 1, Math.sqrt(WHOLE / (w * h))); const W = Math.round(w * this.dpr), H = Math.round(h * this.dpr); this.camera.aspect = w / h; this.camera.fov = fovOf(w, h); this.rain.resize(w, h, this.dpr);
    // The old picture stays, stretched, until the new one is there.
    if (this.canvas.width !== W || this.canvas.height !== H) { this.canvas.width = W; this.canvas.height = H; this.still = paper(W, H); for (const f of this.crafts.values()) f.cut = null; } this.stale = true; this.job = null; this.look(0); this.compose(); this.show(0); this.ask(true);
  }
  set(shot: Shot): void {
    const a = shot.sun.bearing * DEG, e = Math.max(shot.sun.up, 1.5) * DEG, fog = shot.kind === "fog" ? 1 : 0; this.shot = shot; this.light = lightFor(shot.sun.up, Math.max(shot.rain, fog * 0.45)); this.sunAt.set(Math.sin(a) * Math.cos(e), Math.sin(e), -Math.cos(a) * Math.cos(e)); this.facing = this.view.heading;
    this.dark = Math.max(0, Math.min(1, (3 - shot.sun.up) / 8)); this.shine = Math.max(0, Math.min(1, (8 - shot.sun.up) / 9)); this.airKey = `${shot.sun.up.toFixed(2)}|${shot.sun.bearing.toFixed(1)}|${shot.kind}|${shot.rain}|${shot.cloud}`; this.stale = true;
    const { lat, lon } = this.pack.world ?? this.pack;
    if (this.dark > 0 && !this.lit && lat !== undefined && lon !== undefined) { this.lit = true; void lampsOut({ lat, lon }, HALF).then((c) => this.give("lamps", c), () => { this.lit = false; }); }
    this.ask();
  }
  fly(list: Craft[]): void {
    const seen = new Set(list.map((c) => c.id)); for (const id of this.crafts.keys()) if (!seen.has(id)) this.crafts.delete(id);
    for (const c of list) {
      let f = this.crafts.get(c.id); if (!f) this.crafts.set(c.id, (f = { spec: c, model: null, of: null, length: 60, cut: null })); const mine = f; mine.spec = c;
      if (c.model && f.model !== c.model) { const id = c.model; mine.model = id; mine.of = null; void this.shape(id).then((m) => { if (!m || mine.model !== id || this.ended) return; mine.of = m; mine.length = m.length; mine.cut = null; this.stale = true; this.ask(); }); }
    }
    this.stale = true; this.ask();
  }
  /** Has the planes' worker load a model, once, and say how large it is. */
  private shape(id: string): Promise<Shape | null> { let p = this.loads.get(id); if (!p) { p = new Promise((r) => this.loaded.set(id, r)); this.loads.set(id, p); this.tell(this.hands[this.hands.length - 1]!, { do: "load", model: id }); } return p; }
  private loaded = new Map<string, (s: Shape | null) => void>();
  protected override specOf(id: string): Craft | undefined { return this.crafts.get(id)?.spec; }
  /** Asks for a new picture. `hand` is for what the person does, which can't wait. */
  ask(hand = false): void { if (this.ended) return; if (hand) this.hand = performance.now(); clearTimeout(this.later); this.later = undefined; this.frame ||= requestAnimationFrame(this.now); }
  private due = 0;
  /** Another picture in a while, or sooner where one is already due. */
  private soon(ms: number): void { const t = performance.now() + ms; if (this.later !== undefined) { if (this.due <= t) return; clearTimeout(this.later); } this.due = t; this.later = setTimeout(() => { this.later = undefined; this.ask(); }, ms); }
  wipe(x: number, y: number): void { this.rain.wet?.wipe(x, y); this.ask(true); }

  private now = (): void => {
    this.frame = 0; if (this.ended || document.hidden || this.size.x < 2) return; const t = performance.now();
    // While a rough picture is on its way the camera stays where that one was taken from.
    const j = this.job; if (j && j.left <= 0) { this.job = null; if (j.quick) this.scale = pace(this.scale, j.working); this.before = !this.calm && !j.quick && this.shown ? this.shown : null; if (this.shown && !this.before) this.spare.push(this.shown.to); this.shown = j; j.fade = this.before ? t : 0; this.stale = true; }
    if (this.before && this.shown && t - this.shown.fade > 260) { this.spare.push(this.before.to); this.before = null; this.stale = true; }
    const dt = Math.min(0.1, (t - this.last) / 1000 || 0); this.last = t; if (!this.calm) this.time += dt;
    // Planes that come back while the next land is being worked out go into that picture.
    const busy = this.job?.quick && this.shown; if (!busy) { if (this.stale || this.before) this.compose(); this.show(dt); }
    if (!this.job?.quick) { this.look(dt); this.next(t); }
    if (this.calm) return; if (this.before || (this.moving && !this.job)) this.ask0();
    // Rain needs about 30 pictures a second; slow flakes and blinking lights fewer.
    else if (this.wet) this.soon(this.shot.kind === "snow" ? 34 : 20); else if (this.shine > 0 && this.placed.length) this.soon(36);
  };
  /** The next step of something already under way. */ private ask0(): void { if (!this.ended) this.frame ||= requestAnimationFrame(this.now); }
  private moving = false; private aimed = ""; private settled = 0; private turned = 0;
  /** Decides what the land needs: nothing, a rough picture now, or a sharp one. */
  private next(t: number): void {
    const c = this.camera, aim = [...c.position.toArray().map((x) => Math.round(x * 50)), ...c.quaternion.toArray().map((x) => Math.round(x * 4000)), c.view?.offsetX ?? 0, c.view?.offsetY ?? 0].map(Math.round).join(), moved = aim !== this.aimed; const by = t - this.hand < 400, creeping = this.near > 0.9 && !by && this.shown; this.moving = moved && !this.calm && !creeping; if (moved) { this.aimed = aim; this.settled = t; this.stale = true; }
    const { x: w, y: h } = this.size, W = this.canvas.width, H = this.canvas.height, full = Math.min(1, Math.sqrt(MOST / (W * H))), key = `${aim}|${w}x${h}|${this.airKey}|${this.version}`, shown = this.shown;
    // Following a plane, the land slips by slowly: a picture of it some times a second is enough.
    if (creeping && shown && !(shown.key === key && shown.quick && t - this.settled > 400)) { if (moved && !this.calm) this.soon(45); const wait = this.turned + (this.calm ? 3000 : 120) - t; if (shown.key === key || this.job || wait > 0) { if (shown.key !== key && !this.job) this.soon(wait + 5); return; } this.turned = t; this.begin(key, this.calm ? full : Math.min(full, Math.max(0.45, this.scale * 1.3)), !this.calm, t); return; }
    if (shown?.key === key && !shown.quick) { this.job = null; if (!this.calm && this.air().cover > 0.08) { const k = (this.shot.wind.kmh / 3600) * 1, to = (this.shot.wind.from + 180) * DEG; if (t - shown.began > 20_000) { const s = this.time; this.drift = [-Math.sin(to) * k * s, -Math.cos(to) * k * s]; this.version++; } this.soon(20_500); } return; }
    if (this.job?.key === key) return;
    const same = shown && shown.key.slice(0, aim.length) === aim;
    // Only the light or the weather changed: the old picture stays until the sharp one is there.
    if (same && !shown.quick) { this.begin(key, full, false, t); return; }
    if (shown?.key === key) { if (t - this.settled < 90) { this.soon(100); return; } this.begin(key, full, false, t); return; }
    this.begin(key, Math.min(full, this.scale), true, t);
  }
  private begin(key: string, scale: number, quick: boolean, t: number): void {
    if (this.job) this.spare.push(this.job.to); const w = Math.max(8, Math.round(this.canvas.width * scale)), h = Math.max(8, Math.round(this.canvas.height * scale)), to = this.spare.pop() ?? paper(); if (this.spare.length > 2) this.spare.length = 2; if (to[0].width !== w) to[0].width = w; if (to[0].height !== h) to[0].height = h;
    this.job = { job: ++this.jobs, key, w, h, to, quick, next: 0, left: h, rows: quick ? Math.ceil(h / (this.hands.length * 2)) : Math.max(8, Math.ceil(22_000 / w)), eye: eyeOf(this.camera, w, h), began: t, working: 0, fade: 0 }; this.work();
  }

  /** Puts land, shadows, lines and planes together. */
  private compose(): void {
    const s = this.shown, [el, g] = this.still, d = this.dpr; if (!s) return; this.stale = false; this.fresh = true; g.setTransform(1, 0, 0, 1, 0, 0); g.globalAlpha = 1; g.imageSmoothingEnabled = true;
    if (this.before) { g.drawImage(this.before.to[0], 0, 0, el.width, el.height); g.globalAlpha = Math.min(1, (performance.now() - s.fade) / 240); } g.drawImage(s.to[0], 0, 0, el.width, el.height); g.globalAlpha = 1;
    g.setTransform(d, 0, 0, d, 0, 0); this.placed = this.place(); const day = Math.min(1, this.light.power / 2);
    if (day > 0.05) for (const p of this.placed) { const k = p.f.cut?.shade; if (k && p.under) { const z = p.px / p.f.cut!.px; g.drawImage(k.pic, p.under.x + k.x * z, p.under.y + k.y * z, k.w * z, k.h * z); } }
    for (const p of this.placed) this.line(g, [[p.f.spec.x, 0, -p.f.spec.z], [p.f.spec.x, p.f.spec.y, -p.f.spec.z]], [1, 1], 0.8, p.f.spec.chosen ? 0.85 - 0.4 * this.near : 0.2, "255,255,255");
    for (const p of this.placed) {
      const c = p.f.spec, pts: V3[] = [...c.trail.map(([x, y, z]): V3 => [x, y, -z]), [c.x, c.y, -c.z]], n = pts.length, from = pts[n - 2], near = from && this.camera.position.distanceTo(new Vector3(...from)) < p.away, cut = p.f.cut, trail = () => this.line(g, pts, pts.map((_, i) => (i / (n - 1)) ** 2 * 0.9), c.chosen ? 2.6 : c.y > 7.5 ? 2.2 : 1.3, c.chosen ? 1 : 0.62 + 0.3 * this.dark, c.chosen ? "70,161,255" : "255,255,255");
      // A trail that comes towards you starts at the tail, in front of the plane; any other starts behind it.
if (near) { const gone = backTo(pts, p.f.length * p.k * 0.46); if (gone) { pts.length = 0; pts.push(...gone); } } else trail();
      if (cut && !p.behind) { const z = p.px / cut.px; g.drawImage(cut.pic, p.at.x + cut.x * z, p.at.y + cut.y * z, cut.w * z, cut.h * z); } if (near) trail();
    }
    this.onDraw?.(this.seen); this.portraits();
  }
  private seen: Seen[] = [];
  /** What moves over the finished picture: lights, and rain or snow. */
  private show(dt: number): void {
    const g = this.g, d = this.dpr, s = this.shown; if (!s) return; g.setTransform(1, 0, 0, 1, 0, 0); g.globalAlpha = 1; g.drawImage(this.still[0], 0, 0);
    if (this.shine > 0) {
      g.setTransform(d, 0, 0, d, 0, 0); g.globalCompositeOperation = "lighter"; const v = new Vector3();
      for (const p of this.placed) p.f.of?.lamps.forEach((l, i) => {
        if (p.behind || !p.f.cut || p.f.cut.hidden[i]) return; v.set(...l).applyMatrix4(p.place).project(this.camera); if (v.z > 1) return;
        const a = lampAt(i, this.calm ? 0 : this.time, l[0]), size = Math.max(12, Math.min(64, p.px * 0.24)) * a.big, x = (v.x * 0.5 + 0.5) * this.size.x - size / 2, y = (0.5 - v.y * 0.5) * this.size.y - size / 2;
        for (const [pic, k] of [[this.glows[i]!, 1 - a.flash], [this.white, a.flash]] as const) for (let b = a.bright * this.shine * k; b > 0.01; b -= 1) { g.globalAlpha = Math.min(1, b); g.drawImage(pic, x, y, size, size); }
      });
      g.globalCompositeOperation = "source-over"; g.globalAlpha = 1;
    }
    if (this.wet) { const code = (c: number) => (c <= 0.0031308 ? c * 12.92 : 1.055 * c ** (1 / 2.4) - 0.055); this.rain.draw(g, this.still[0], this.fresh, this.calm ? 0 : dt, { rain: this.shot.rain, snow: this.shot.kind === "snow", tint: this.light.horizon.map((x) => code(x * 0.75)) as V3, wind: this.shot.wind.kmh, still: this.calm }); this.fresh = false; }
  }
  /** A line in the air that keeps its width on the screen. */
  private line(g: CanvasRenderingContext2D, pts: V3[], shade: number[], width: number, strength: number, colour: string): void {
    const m = new Matrix4().multiplyMatrices(this.camera.projectionMatrix, this.camera.matrixWorldInverse), on: { x: number; y: number; a: number }[] = []; let was: { v: Vector4; a: number } | null = null; const { x: w, y: h } = this.size, put = (v: Vector4, a: number) => on.push({ x: (v.x / v.w * 0.5 + 0.5) * w, y: (0.5 - v.y / v.w * 0.5) * h, a });
    pts.forEach((p, i) => {
      const v = new Vector4(...p, 1).applyMatrix4(m), a = shade[i]!, near = 0.5;
      // What is behind the eye is cut off where it passes it.
      if (was && (was.v.w < near) !== (v.w < near)) { const t = (near - was.v.w) / (v.w - was.v.w); put(was.v.clone().lerp(v, t), was.a + (a - was.a) * t); } if (v.w >= near) put(v, a); was = { v, a };
    });
    const a = on[0], b = on[on.length - 1]; if (!a || !b || on.length < 2) return; const dx = b.x - a.x, dy = b.y - a.y, l = dx * dx + dy * dy; if (l < 1 || ![a.x, a.y, b.x, b.y].every((v) => Math.abs(v) < 1e5)) return;
    const f = g.createLinearGradient(a.x, a.y, b.x, b.y); let last = 0; for (const p of on) { last = Math.max(last, Math.min(1, ((p.x - a.x) * dx + (p.y - a.y) * dy) / l)); f.addColorStop(last, `rgba(${colour},${p.a * strength})`); }
    g.beginPath(); on.forEach((p, i) => (i ? g.lineTo(p.x, p.y) : g.moveTo(p.x, p.y))); g.strokeStyle = f; g.lineJoin = "round"; g.lineWidth = Math.max(width * 0.74, 0.74 / this.dpr); g.globalAlpha = 0.9; g.stroke(); g.globalAlpha = 1;
  }
  /** Works out where each plane is, the furthest first, and asks for new pictures of those now seen from another side. */
  private place(): Placed[] {
    const cam = this.camera, turn = new Quaternion(), out: Placed[] = []; this.seen = [];
    for (const [id, f] of this.crafts) {
      const c = f.spec, at = new Vector3(c.x, c.y, -c.z), away = at.distanceTo(cam.position), { px, k } = this.sizeOf(c, f.length, away), r = this.turnOf(c), s = this.seenAt(id, at, px), own = new Quaternion().setFromAxisAngle(new Vector3(0, 1, 0), r.y).multiply(turn.setFromAxisAngle(new Vector3(0, 0, 1), r.z));
      // How it is turned towards the eye, wherever on the screen it is.
      const face = new Matrix4().lookAt(cam.position, at, cam.up), way = new Quaternion().setFromRotationMatrix(face).invert().multiply(own), u = this.shadeAt(c, this.sunAt); this.seen.push(s);
      out.push({ f, px, k, away, at: s, place: new Matrix4().compose(at, own, new Vector3(k, k, k)), way, behind: s.behind, under: this.spot(u.x, -u.z) });
    }
    out.sort((a, b) => b.away - a.away); this.cutOutPlanes(out); return out;
  }
  private cutOutPlanes(all: Placed[]): void {
    if (this.cutting || !this.shown) return; const moving = this.moving || performance.now() - this.hand < 200, list: PlaneJob[] = [], W = this.canvas.width, H = this.canvas.height, d = this.dpr, air = this.air(), cam = this.camera, day = Math.min(1, this.light.power / 2), light = planeLight(this.light, air.at, this.shot.sun.up, this.shot.rain, this.wet), key = this.airKey;
    for (const p of all) {
      const { f } = p, c = f.cut; if (!f.of || p.behind) continue; const fine = moving ? 2 : f.spec.chosen && this.near > 0.5 ? 8 : 4;
      if (c && c.light === key && c.fine >= fine && c.way.angleTo(p.way) < (moving ? 0.02 : 0.004) && Math.abs(c.px / p.px - 1) < (moving ? 0.06 : 0.01) && Math.hypot(c.spot.x - p.at.x, c.spot.y - p.at.y) < (moving ? 30 : air.cover > 0.08 ? 6 : c.edge ? 12 : 200)) continue;
      // The part of the screen it is in, a little larger than the plane, and past the edge of the screen while it moves.
      const r = (p.px / f.length) * f.of.reach * 0.58 + 4, more = (moving ? Math.min(240, r * 0.6) : 14) * d, x0 = Math.floor(Math.max(-more, (p.at.x - r) * d)), x1 = Math.ceil(Math.min(W + more, (p.at.x + r) * d)), y0 = Math.floor(Math.max(-more, (p.at.y - r) * d)), y1 = Math.ceil(Math.min(H + more, (p.at.y + r) * d)), out = x1 - x0 < 2 || y1 - y0 < 2, w = out ? 1 : x1 - x0, h = out ? 1 : y1 - y0;
      const m = new Matrix4().set(W / w, 0, 0, (W - 2 * x0) / w - 1, 0, H / h, 0, 1 - (H - 2 * y0) / h, 0, 0, 1, 0, 0, 0, 0, 1).multiply(cam.projectionMatrix).multiply(cam.matrixWorldInverse), u = this.shadeAt(f.spec, this.sunAt), across = p.k * 88, turn = this.turnOf(f.spec).y; let shade: PlaneJob["shade"] = null;
      if (day > 0.05 && p.under) {
        // Only as much of the ground as the plane's outline covers, with its soft edge. Where part of that is behind the eye, all of the screen.
        const soft = Math.min(4, 1 + f.spec.y * 0.28), e = Math.min(0.5, (f.of.reach * 0.6) / 88 + (3 * 2 ** soft) / 256) * across, at = [-e, e].flatMap((a) => [-e, e].map((b) => this.spot(u.x + a * Math.cos(turn) + b * Math.sin(turn), -(u.z - a * Math.sin(turn) + b * Math.cos(turn)), 0.05))), whole = at.some((q) => !q), X = at.map((q) => (q?.x ?? 0) * d), Y = at.map((q) => (q?.y ?? 0) * d);
        const a0 = whole ? 0 : Math.max(0, Math.min(...X)), a1 = whole ? W : Math.min(W, Math.max(...X)), b0 = whole ? 0 : Math.max(0, Math.min(...Y)), b1 = whole ? H : Math.min(H, Math.max(...Y)), coarse = Math.max(1, Math.sqrt(((a1 - a0) * (b1 - b0)) / 20_000));
        if (a1 > a0 + 1 && b1 > b0 + 1) shade = { box: { x: Math.floor(a0 / coarse), y: Math.floor(b0 / coarse), w: Math.ceil((a1 - a0) / coarse) + 1, h: Math.ceil((b1 - b0) / coarse) + 1 }, coarse, x: u.x, z: u.z, turn, across, soft, dark: 0.46 * day };
      }
      if (out && !shade) { f.cut = null; continue; }
      list.push({ id: f.spec.id, model: f.model!, place: new Float32Array(p.place.elements), camera: new Float32Array(m.elements), eye: cam.position.toArray(), light, livery: new Color(f.spec.accent).toArray() as V3, box: { x: x0, y: y0, w, h }, finish: fine, away: air.cover > 0.08 && (f.spec.y < 3.6 || cam.position.y < 3.6) ? p.away : 0, lamps: f.of.lamps, shade });
      this.waiting.set(f.spec.id, { at: p.at, px: p.px, way: p.way, light: key, fine, under: p.under, box: { x: x0, y: y0, w, h }, shade, dpr: d });
    }
    if (!list.length) return; this.cutting = true; this.tell(this.hands[this.hands.length - 1]!, { do: "planes", eye: eyeOf(cam, W, H), air, list });
  }
  /** What was asked of the planes' worker and is still to come. */
  private waiting = new Map<string, { at: { x: number; y: number }; px: number; way: Quaternion; light: string; fine: number; under: { x: number; y: number } | null; box: PlaneJob["box"]; shade: PlaneJob["shade"]; dpr: number }>(); private wanted = new Map<string, { el: HTMLCanvasElement; key: string }>();
  private cut(a: Extract<Answer, { plane: string }>): void {
    if (a.last) this.cutting = false; const small = this.wanted.get(a.plane), p = this.waiting.get(a.plane), f = this.crafts.get(a.plane), draw = (bytes: Uint8ClampedArray<ArrayBuffer>, w: number, h: number) => { const [el, g] = paper(w, h); g.putImageData(new ImageData(bytes, w, h), 0, 0); return el; };
    if (small) { this.wanted.delete(a.plane); const g = small.el.getContext("2d"); if (g) { small.el.width = a.w; small.el.height = a.h; g.putImageData(new ImageData(a.bytes, a.w, a.h), 0, 0); small.el.dataset["ready"] = ""; } }
    else if (p && f) {
      this.waiting.delete(a.plane); const d = p.dpr, b = p.box, s = p.shade, k = s ? s.coarse / d : 1;
      f.cut = { pic: draw(a.bytes, b.w, b.h), x: b.x / d - p.at.x, y: b.y / d - p.at.y, w: b.w / d, h: b.h / d, px: p.px, way: p.way, spot: p.at, light: p.light, fine: p.fine, edge: b.x <= 0 || b.y <= 0 || b.x + b.w >= this.canvas.width || b.y + b.h >= this.canvas.height, hidden: a.hidden, shade: s && a.shade && p.under ? { pic: draw(a.shade, s.box.w, s.box.h), x: s.box.x * k - p.under.x, y: s.box.y * k - p.under.y, w: s.box.w * k, h: s.box.h * k } : null }; this.stale = true;
    }
    if (a.last) this.ask0();
  }
  /** The small pictures in the list, each plane turned the way you would see it from here. */
  private portraits(): void {
    if (this.cutting || this.moving) return; const list: PlaneJob[] = [], dpr = Math.min(2, window.devicePixelRatio || 1), w = Math.round(150 * dpr), h = Math.round(88 * dpr), l = planeLight(this.light, [0, 1, 0], this.shot.sun.up, this.shot.rain, false), air = this.air(), own = 0.55 / (0.9 + 0.5 * this.light.fill + (1 - Math.min(1, this.light.power / 0.7)) * 0.9), dim = (v: V3): V3 => [v[0] * own, v[1] * own, v[2] * own];
    for (const [id, p] of pictures) {
      const f = this.crafts.get(id); if (!f?.of || !f.model || !p.el.isConnected) continue; const c = f.spec, { key, turn, over } = pose(f.model, c.accent, c.x, c.y, c.z, c.track); if (key === p.done) continue; p.done = key;
      // The nose is at -x: turned so that 0 flies away from you and 90 to the right.
      const e = Math.max(-2, Math.min(38, over)) * DEG, far = f.of.reach * 2.72, cam = this.lens; cam.position.set(0, -Math.sin(e) * far, Math.cos(e) * far); cam.lookAt(0, 0, 0); cam.updateMatrixWorld(); const sun = new Color(0xfff1e0), sky = new Color(0x8a93a6), name = `picture ${id}`;
      list.push({ id: name, model: f.model, place: new Float32Array(new Matrix4().makeRotationY(-Math.PI / 2 - turn * DEG).elements), camera: new Float32Array(new Matrix4().multiplyMatrices(cam.projectionMatrix, cam.matrixWorldInverse).elements), eye: cam.position.toArray(), livery: new Color(c.accent).toArray() as V3, box: { x: 0, y: 0, w, h }, finish: 8, away: 0, lamps: [], shade: null,
        light: { sun: [-0.7, 0.9, 0.8], sunColour: [sun.r * 2.6, sun.g * 2.6, sun.b * 2.6], sky: [1.5, 1.5, 1.5], ground: [sky.r * 1.5, sky.g * 1.5, sky.b * 1.5], air: { zenith: dim(l.air!.zenith), horizon: dim(l.air!.horizon) }, exposure: 1.02, tone: "neutral" } });
      this.wanted.set(name, { el: p.el, key });
    }
    if (list.length) { this.cutting = true; this.tell(this.hands[this.hands.length - 1]!, { do: "planes", eye: eyeOf(this.camera, this.canvas.width, this.canvas.height), air, list }); }
  }
  private lens = new PerspectiveCamera(14, 300 / 176, 1, 9000);
  end(): void { if (this.ended) return; this.ended = true; cancelAnimationFrame(this.frame); clearTimeout(this.later); document.removeEventListener("visibilitychange", this.back); for (const w of this.hands) w.terminate(); this.hands = []; this.idle = []; this.job = this.shown = this.before = null; this.spare = []; }
}
