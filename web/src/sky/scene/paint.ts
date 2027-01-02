// The air, the land, the sea and the clouds worked out point by point on the processor, for browsers that draw no 3D.
// The same sums as the shaders in glsl.ts, so both pictures match. Plain arrays only: it runs in a worker.
import { softNoise } from "./noise";
import { CLOUDS, HALF, INNER } from "./reach";
import type { RGB } from "./light";

/** The light and the weather, as the shaders get them. Directions are in the scene: x east, y up, z south. */
export interface Air {
  zenith: RGB; horizon: RGB; sun: RGB; /** Towards the sun. */ at: RGB; power: number; rain: number; fog: number; fill: number; ground: number; cover: number; night: number;
  /** How far the clouds have drifted, and how long the waves have run. */ drift: [number, number]; time: number;
  /** Behind wet glass the picture is left in linear light, as the 3D one is. */ wet: boolean; /** Which way the rain's curtains face, in degrees. */ facing: number;
}
/** Every point's ray: from `eye` along `first` + x `right` + y `down`, counted in points of the picture. `fine` is the angle one point covers. */
export interface Eye { eye: RGB; first: RGB; right: RGB; down: RGB; fine: number }
export interface Ground { top: number; shift: [number, number]; /** Only the soft colours of the world picture. */ soft: boolean; inner: number }

const clamp = (x: number) => (x < 0 ? 0 : x > 1 ? 1 : x), smooth = (a: number, b: number, x: number) => { const t = clamp((x - a) / (b - a)); return t * t * (3 - 2 * t); };
/** sRGB byte to linear; linear (0 to 16383) to a share of full brightness on the screen; ten-bit sRGB to linear. */
const LINEAR = Float32Array.from({ length: 256 }, (_, i) => { const c = i / 255; return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4; });
const code = (c: number) => (c <= 0.0031308 ? c * 12.92 : 1.055 * c ** (1 / 2.4) - 0.055);
const CODED = Float32Array.from({ length: 16385 }, (_, i) => code(i / 16384)), BYTE = Uint8Array.from({ length: 4097 }, (_, i) => Math.round(code(i / 4096) * 255));
const WIDE = Float32Array.from({ length: 1025 }, (_, i) => { const c = Math.min(1, i / 1020); return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4; });
/** The colour on the screen, 0 to 1, of linear light. Khronos' neutral tone mapping, as three.js has it. */
export function tone(c: Float64Array): void {
  let r = c[0]! * 1.02, g = c[1]! * 1.02, b = c[2]! * 1.02; const x = Math.min(r, g, b), off = x < 0.08 ? x - 6.25 * x * x : 0.04; r -= off; g -= off; b -= off; const peak = Math.max(r, g, b);
  if (peak >= 0.76) { const top = 1 - 0.0576 / (peak + 0.24 - 0.76), k = top / peak, f = 1 - 1 / (0.15 * (peak - top) + 1); r = r * k * (1 - f) + top * f; g = g * k * (1 - f) + top * f; b = b * k * (1 - f) + top * f; }
  c[0] = CODED[r <= 0 ? 0 : r >= 1 ? 16384 : (r * 16384 + 0.5) | 0]!; c[1] = CODED[g <= 0 ? 0 : g >= 1 ? 16384 : (g * 16384 + 0.5) | 0]!; c[2] = CODED[b <= 0 ? 0 : b >= 1 ? 16384 : (b * 16384 + 0.5) | 0]!;
}

/** A square picture with smaller and smaller copies of itself; each point is four bytes in one number. */
export interface Tiles { n: number; levels: Int32Array[] }
export function tiles(bytes: Uint8ClampedArray<ArrayBuffer>, n: number): Tiles {
  const levels = [new Int32Array(bytes.buffer, bytes.byteOffset, n * n)];
  for (let w = n; w > 1; w >>= 1) {
    const from = levels[levels.length - 1]!, h = w >> 1, to = new Int32Array(h * h);
    for (let y = 0; y < h; y++) for (let x = 0; x < h; x++) {
      const o = y * 2 * w + x * 2, a = from[o]!, b = from[o + 1]!, c = from[o + w]!, d = from[o + w + 1]!;
      to[y * h + x] = BYTE[((LINEAR[a & 255]! + LINEAR[b & 255]! + LINEAR[c & 255]! + LINEAR[d & 255]!) * 1024) | 0]! | (BYTE[((LINEAR[(a >> 8) & 255]! + LINEAR[(b >> 8) & 255]! + LINEAR[(c >> 8) & 255]! + LINEAR[(d >> 8) & 255]!) * 1024) | 0]! << 8) | (BYTE[((LINEAR[(a >> 16) & 255]! + LINEAR[(b >> 16) & 255]! + LINEAR[(c >> 16) & 255]! + LINEAR[(d >> 16) & 255]!) * 1024) | 0]! << 16);
    }
    levels.push(to);
  }
  return { n, levels };
}
/** The level whose points are about as large as `foot` points of the sharpest one. */
const levelFor = (foot: number): number => (foot < 1.42 ? 0 : 31 - Math.clz32((foot * 181) | 0) - 7);
const got = new Int32Array(3);
/** Adds a picture's colour at a place, between its four nearest points, 0 to 65280 in each channel. */
function pick(t: Int32Array, n: number, x: number, y: number): void {
  if (x < 0) x = 0; else if (x > n - 1.01) x = n > 1 ? n - 1.01 : 0; if (y < 0) y = 0; else if (y > n - 1.01) y = n > 1 ? n - 1.01 : 0;
  const i = x | 0, j = y | 0, f = ((x - i) * 256) | 0, g = ((y - j) * 256) | 0, o = j * n + i, k = n > 1 ? 1 : 0, a = t[o]!, b = t[o + k]!, c = t[o + k * n]!, d = t[o + k * n + k]!, w3 = (f * g) >> 8, w1 = f - w3, w2 = g - w3, w0 = 256 - f - g + w3;
  const rb = (Math.imul(a & 0xff00ff, w0) + Math.imul(b & 0xff00ff, w1) + Math.imul(c & 0xff00ff, w2) + Math.imul(d & 0xff00ff, w3)) | 0;
  got[0]! += rb & 0xffff; got[2]! += rb >>> 16; got[1]! += ((a >> 8) & 255) * w0 + ((b >> 8) & 255) * w1 + ((c >> 8) & 255) * w2 + ((d >> 8) & 255) * w3;
}

/** Each channel of the noise by itself, with its smaller copies: nine of them from 256 points across down to one. */
const NOISE: Uint8Array[] = [];
function noiseLevels(): void {
  if (NOISE.length) return; const all = softNoise(256);
  for (let c = 0; c < 3; c++) {
    let a = new Uint8Array(65536); for (let i = 0; i < 65536; i++) a[i] = all[i * 4 + c]!; NOISE.push(a);
    for (let w = 256; w > 1; w >>= 1) { const h = w >> 1, b = new Uint8Array(h * h); for (let y = 0; y < h; y++) for (let x = 0; x < h; x++) { const o = y * 2 * w + x * 2; b[y * h + x] = (a[o]! + a[o + 1]! + a[o + w]! + a[o + w + 1]! + 2) >> 2; } NOISE.push(b); a = b; }
  }
}
/** The repeating noise at a place, one channel, 0 to 1. `foot`: how many of its points one point of the picture covers. */
function noise(c: number, u: number, v: number, foot: number): number {
  let l = levelFor(foot); if (l > 8) l = 8; const n = 256 >> l, m = n - 1, d = NOISE[c * 9 + l]!, x = u * n + 131071.5, y = v * n + 131071.5, i = x | 0, j = y | 0, f = x - i, g = y - j;
  const a = (j & m) * n, b = ((j + 1) & m) * n, p = i & m, q = (i + 1) & m, e = d[a + p]!, h = d[b + p]!, s = e + (d[a + q]! - e) * f, t = h + (d[b + q]! - h) * f;
  return (s + (t - s) * g) * 0.00392156862745098;
}
const lumps = (x: number, y: number, foot: number) => noise(0, x, y, foot) * 0.55 + noise(1, x * 2.13 + 0.17, y * 2.13 + 0.17, foot * 2.13) * 0.28 + noise(2, x * 4.7 + 0.41, y * 4.7 + 0.41, foot * 4.7) * 0.17;
/** How thick the cloud is over a place. `foot`: kilometres to a point of the picture. */
const cloudAt = (x: number, y: number, foot: number) => lumps(x * 0.019, y * 0.019, foot * 4.864) + (noise(0, x * 0.16, y * 0.16, foot * 40.96) - 0.5) * 0.12 + (noise(1, x * 0.47, y * 0.47, foot * 120.32) - 0.5) * 0.05;

/** The sheets a cloud is made of, from `BASE` up, kilometres. */
const SHEETS = 11, BASE = 1.5, THICK = 1.9;
/** A rough plan of the clouds, to pass over clear sky quickly: squares of a kilometre and a half with the thickest cloud near each. */
const PLAN = 120, SQUARE = 1.5;
const veil = new Float64Array(4), sheet = new Float64Array(3);
/** A part of the picture, in its points. */
export interface Patch { x: number; y: number; w: number; h: number }
const fract = (x: number) => x - Math.floor(x);

/** The rain's curtains, in the same places as the 3D ones. */
interface Curtain { x: number; z: number; c: number; s: number; wide: number }
export function curtains(facing: number): Curtain[] {
  let s = 11; const r = () => (s = (s * 48271) % 2147483647) / 2147483647;
  return Array.from({ length: 90 }, () => { const a = r() * Math.PI * 2, d = Math.sqrt(r()) * CLOUDS * 0.7, turn = (facing * -Math.PI) / 180 + (r() - 0.5) * 1.2; return { x: Math.cos(a) * d, z: Math.sin(a) * d, c: Math.cos(turn), s: Math.sin(turn), wide: 9 + r() * 13 }; });
}

/** The part of the picture a curtain can be in: left, right, top and bottom. */
function curtainBox({ eye, first: F, right: R, down: D }: Eye, k: Curtain): [number, number, number, number] {
  const b: [number, number, number, number] = [1e9, -1e9, 1e9, -1e9], n = [R[1] * D[2] - R[2] * D[1], R[2] * D[0] - R[0] * D[2], R[0] * D[1] - R[1] * D[0]] as const, f = F[0] * n[0] + F[1] * n[1] + F[2] * n[2], rr = R[0] ** 2 + R[1] ** 2 + R[2] ** 2, dd = D[0] ** 2 + D[1] ** 2 + D[2] ** 2;
  for (const side of [-0.5, 0.5]) for (const y of [-0.15, 1.95]) {
    const v = [k.x + k.c * k.wide * side - eye[0], y - eye[1], k.z - k.s * k.wide * side - eye[2]] as const, s = (v[0] * n[0] + v[1] * n[1] + v[2] * n[2]) / f; if (s <= 0.5) return [-1e9, 1e9, -1e9, 1e9];
    const p = [v[0] / s - F[0], v[1] / s - F[1], v[2] / s - F[2]] as const, X = (p[0] * R[0] + p[1] * R[1] + p[2] * R[2]) / rr, Y = (p[0] * D[0] + p[1] * D[1] + p[2] * D[2]) / dd; b[0] = Math.min(b[0], X); b[1] = Math.max(b[1], X); b[2] = Math.min(b[2], Y); b[3] = Math.max(b[3], Y);
  }
  return b;
}
const blurred = new WeakMap<Uint8Array, Map<number, { m: Float32Array; n: number }>>();
/** A plane's outline, 256 across, made softer the higher it flies: smaller by `soft` halvings, and each point mixed with its neighbours. */
function softened(shape: Uint8Array, soft: number): { m: Float32Array; n: number } {
  const l = Math.max(1, Math.min(4, Math.round(soft))); let all = blurred.get(shape); if (!all) blurred.set(shape, (all = new Map())); const old = all.get(l); if (old) return old;
  const n = 256 >> l, k = 1 << l, a = new Float32Array(n * n), m = new Float32Array(n * n);
  for (let y = 0; y < 256; y++) for (let x = 0; x < 256; x++) a[(y >> l) * n + (x >> l)]! += shape[y * 256 + x]! / (255 * k * k);
  for (let y = 1; y < n - 1; y++) for (let x = 1; x < n - 1; x++) { let s = 0; for (let j = -1; j < 2; j++) for (let i = -1; i < 2; i++) s += a[(y + j) * n + x + i]!; m[y * n + x] = s / 9; }
  const made = { m, n }; all.set(l, made); return made;
}

export class Painter {
  private far: Tiles = { n: 1, levels: [new Int32Array([60 | (66 << 8) | (62 << 16)])] }; private close: Tiles | null = null; private lamps: Uint8Array | null = null;
  /** Heights, 0 to 1, in a square of 256; and those of the land's corners, as the 3D one has them. */ private high = new Float32Array(65536); private relief = new Float32Array(201 * 201); private most = 0; private slope = new Float32Array(65536); private slopeFor = "";
  private plan = new Float32Array(PLAN * PLAN); private raw = new Float32Array(PLAN * PLAN * 16); private planFor = ""; private hung: Curtain[] = []; private hungFor = NaN;
  private mist = { cover: 0, wx: 0, wy: 0, px: 0, py: 0, toX: 0, toY: 0, rainy: 0, wet: false, horizon: [0, 0, 0] as number[], dim: [0, 0, 0], bright: [0, 0, 0], veils: new Float32Array(513) };
  constructor(private land: Ground) { noiseLevels(); }
  /** Pictures, north up. `high` and `lamps` are 256 across. */
  give(what: "far" | "near" | "high" | "lamps", bytes: Uint8ClampedArray<ArrayBuffer>, n: number): void {
    if (what === "far") this.far = tiles(bytes, n); else if (what === "near") this.close = tiles(bytes, n); else if (what === "lamps") { this.lamps = new Uint8Array(65536); for (let i = 0; i < 65536; i++) this.lamps[i] = bytes[i * 4]!; }
    else {
      for (let i = 0; i < 65536; i++) this.high[i] = bytes[i * 4]! / 255; this.slopeFor = ""; this.most = 0; const [sx, sy] = this.land.shift;
      for (let j = 0; j < 201; j++) for (let i = 0; i < 201; i++) { const h = this.at(this.high, ((i - 100) * 1.1 + sx) / (2 * HALF) + 0.5, 0.5 - ((100 - j) * 1.1 + sy) / (2 * HALF)) * this.land.top; this.relief[j * 201 + i] = h; if (h > this.most) this.most = h; }
    }
  }
  private at(grid: Float32Array, u: number, v: number): number {
    let x = u * 256 - 0.5, y = v * 256 - 0.5; x = x < 0 ? 0 : x > 254.99 ? 254.99 : x; y = y < 0 ? 0 : y > 254.99 ? 254.99 : y; const i = x | 0, j = y | 0, f = x - i, g = y - j, o = j * 256 + i, a = grid[o]!, b = grid[o + 256]!, s = a + (grid[o + 1]! - a) * f;
    return s + (b + (grid[o + 257]! - b) * f - s) * g;
  }
  private height(x: number, z: number): number {
    const p = x / 1.1 + 100, q = z / 1.1 + 100; if (!(p >= 0 && q >= 0 && p < 200 && q < 200)) return 0; const i = p | 0, j = q | 0, f = p - i, g = q - j, o = j * 201 + i, r = this.relief, a = r[o]!, b = r[o + 201]!, s = a + (r[o + 1]! - a) * f;
    return s + (b + (r[o + 202]! - b) * f - s) * g;
  }
  /** About how thick the cloud is, from the plan. */
  private rough(x: number, y: number): number { const n = PLAN * 4, i = Math.max(0, Math.min(n - 2, x * (4 / SQUARE) - 0.5)), j = Math.max(0, Math.min(n - 2, y * (4 / SQUARE) - 0.5)), p = i | 0, q = j | 0, f = i - p, g = j - q, o = q * n + p, r = this.raw; return (r[o]! * (1 - f) + r[o + 1]! * f) * (1 - g) + (r[o + n]! * (1 - f) + r[o + n + 1]! * f) * g; }
  /** How far along a ray the ground is, or 0 for none. */
  private reach(ex: number, ey: number, ez: number, dx: number, dy: number, dz: number, quick: boolean): number {
    const most = this.most, flat = Math.sqrt(dx * dx + dz * dz), end = dy < -1e-5 ? -ey / dy : 0; if (most < 0.02) return end;
    if (quick && dy < -0.15) { const t = (this.height(ex + end * dx, ez + end * dz) - ey) / dy; return (this.height(ex + t * dx, ez + t * dz) - ey) / dy; }
    // Hills stand up from the land, so a ray is followed through the air between the highest of them and the sea.
    let t = ey > most ? (dy < -1e-5 ? (most - ey) / dy : 1e9) : 0; const last = Math.min(end || 1e9, 260 / (flat || 1)); if (t >= last) return end; let over = ey + t * dy - this.height(ex + t * dx, ez + t * dz);
    for (let n = 0; n < 260 && t < last; n++) {
      const u = Math.min(last, t + Math.max(0.5, t * 0.012) / (flat + 0.05)), now = ey + u * dy - this.height(ex + u * dx, ez + u * dz); if (now > 0) { if (ey + u * dy > most && dy >= 0) return 0; t = u; over = now; continue; }
      let a = t, b = u, fa = over, fb = now; for (let k = 0; k < 2; k++) { const m = a + ((b - a) * fa) / (fa - fb || 1), f = ey + m * dy - this.height(ex + m * dx, ez + m * dz); if (f > 0) { a = m; fa = f; } else { b = m; fb = f; } } return a + ((b - a) * fa) / (fa - fb || 1);
    }
    return end;
  }
  /** Works out what stays the same for a whole picture. */
  private ready(air: Air): void {
    const s = air.at, key = s.join(); if (key !== this.slopeFor) {
      this.slopeFor = key; const h = this.high, k = this.land.top * 2.4, up = (2 / 256) * 2 * HALF, low = Math.max(s[1], 0.2);
      for (let j = 0; j < 256; j++) for (let i = 0; i < 256; i++) { const o = j * 256 + i, x = -(h[i < 255 ? o + 1 : o]! - h[i ? o - 1 : o]!) * k, z = (h[j ? o - 256 : o]! - h[j < 255 ? o + 256 : o]!) * k; this.slope[o] = Math.max(0.55, Math.min(1.35, (x * s[0] + up * s[1] + z * s[2]) / Math.sqrt(x * x + up * up + z * z) / low)); }
    }
    const cx = Math.round(air.drift[0] / 4) * 4, cy = Math.round(air.drift[1] / 4) * 4, plan = `${cx}|${cy}`; if (air.cover > 0.08 && plan !== this.planFor) {
      this.planFor = plan; const n = PLAN * 4, raw = this.raw, tall = new Float32Array(PLAN * PLAN), half = (PLAN * SQUARE) / 2, step = SQUARE / 4;
      for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) raw[y * n + x] = cloudAt(cx - half + (x + 0.5) * step, cy - half + (y + 0.5) * step, 0.15);
      for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) { const o = (y >> 2) * PLAN + (x >> 2); tall[o] = Math.max(tall[o]!, raw[y * n + x]!); }
      for (let y = 0; y < PLAN; y++) for (let x = 0; x < PLAN; x++) { let m = 0; for (let b = Math.max(0, y - 1); b < Math.min(PLAN, y + 2); b++) for (let a = Math.max(0, x - 1); a < Math.min(PLAN, x + 2); a++) m = Math.max(m, tall[b * PLAN + a]!); this.plan[y * PLAN + x] = m + 0.015; }
    }
    const { zenith: Z, horizon: H, sun: C, fill, power } = air, l = Math.hypot(s[0], s[2]) || 1, lk = 0.34 + 0.2 * power;
    if (!this.mist.veils[512]) for (let i = 0; i < 513; i++) this.mist.veils[i] = 1 - Math.exp(-(((i * 0.78125) / 205) ** 2.4));
    Object.assign(this.mist, { cover: air.cover, wx: air.drift[0], wy: air.drift[1], px: cx - (PLAN * SQUARE) / 2, py: cy - (PLAN * SQUARE) / 2, toX: (s[0] / l) * 0.9, toY: (-s[2] / l) * 0.9, rainy: air.rain * 0.85, wet: air.wet, horizon: H, dim: [0, 1, 2].map((i) => (Z[i]! + (H[i]! - Z[i]!) * 0.55) * 0.62 * fill), bright: [0, 1, 2].map((i) => C[i]! * lk + H[i]! * 0.25) });
    if (air.rain > 0.05 && this.hungFor !== air.facing) { this.hungFor = air.facing; this.hung = curtains(air.facing); }
  }
  /** Draws lines `from` to `to` of a picture `w` points across into `out`. `quick`: for a moving picture, with less care. */
  band(eye: Eye, air: Air, w: number, from: number, to: number, out: Uint8ClampedArray, quick = false): void {
    this.ready(air);
    const [ex, ey, ez] = eye.eye, { first: F, right: R, down: D, fine } = eye, { zenith: Z, horizon: H, sun: S, at: A, rain, power, fill, cover, night, time, wet } = air, [sx, sy, sz] = A, [hx, hy, hz] = H, [cx, cy, cz] = S, [wx, wy] = air.drift, { shift, soft, inner } = this.land, near = this.close, far = this.far, lamps = night > 0 ? this.lamps : null, c = new Float64Array(3), most = quick ? 2 : 4, dry = 1 - rain;
    const glow = Math.min(power, 1.6) * dry, low = 1 - smooth(0.06, 0.36, sy), day = smooth(0.3, 1.4, power), grey = cx * 0.3 + cy * 0.55 + cz * 0.15, sunK = Math.min(power, 3.2) * 0.3 * air.ground * (1 - 0.2 * rain), ambK = fill * (0.42 + 0.5 * low * day) * air.ground * (1 - 0.2 * rain), blue = 0.85 * low * (0.6 + 0.4 * day), mix = (a: number, b: number, t: number) => a + (b - a) * t;
    const d0 = mix(cx, grey, 0.72 * low) * sunK, d1 = mix(cy, grey, 0.72 * low) * sunK, d2 = mix(cz, grey, 0.72 * low) * sunK, a0 = mix(mix(1, hx, 0.35), Z[0] * 2.2 + 0.3, blue) * ambK, a1 = mix(mix(1, hy, 0.35), Z[1] * 2.2 + 0.3, blue) * ambK, a2 = mix(mix(1, hz, 0.35), Z[2] * 2.2 + 0.3, blue) * ambK;
    const thick = 1 + rain * 2.6 + air.fog * 26, hazes = new Float32Array(513); for (let i = 0; i < 513; i++) hazes[i] = 1 - Math.exp(-(((i * 0.78125) / 205) ** 2.4) * thick);
    const clouds = cover > 0.08, shX = (sx / Math.max(sy, 0.25)) * 1.9 + wx, shY = (-sz / Math.max(sy, 0.25)) * 1.9 + wy, shade = 0.5 * (1 - rain * 0.6) * Math.min(1, power);
    const hung = rain > 0.05 ? this.hung.map((k) => ({ k, box: curtainBox(eye, k) })).filter((c) => c.box[3] >= from && c.box[2] <= to) : [], tall = near ? near.n / (2 * inner) : 0, wide = far.n / (2 * HALF), edge0 = inner * 0.72, edge1 = inner * 0.98;
    let o = 0;
    for (let y = from; y < to; y++) for (let x = 0; x < w; x++, o += 4) {
      let dx = F[0] + R[0] * x + D[0] * y, dy = F[1] + R[1] * x + D[1] * y, dz = F[2] + R[2] * x + D[2] * y; const dl = 1 / Math.sqrt(dx * dx + dy * dy + dz * dz); dx *= dl; dy *= dl; dz *= dl;
      const t = this.reach(ex, ey, ez, dx, dy, dz, quick), px = ex + dx * t, pz = ez + dz * t; let end = t;
      // What the air is along the ground that way: the colour that far land and clouds fade into.
      const flat = Math.sqrt(dx * dx + dz * dz) || 1; let s = (dx * sx + dz * sz) / flat; if (s < 0) s = 0; let p = s * s * s; p *= p; let q = p * p; q *= q; q *= q; const g = (p * 0.1 + q * 0.22) * glow, fr = hx + cx * g, fg = hy + cy * g, fb = hz + cz * g; let r0: number, r1: number, r2: number, open = 1;
      if (t <= 0 || px > HALF || px < -HALF || pz > HALF || pz < -HALF) end = 1e9;
      // The clouds first: what they hide needs no working out.
      if (clouds) { this.sheets(ex, ey, ez, dx, dy, dz, end, fine, fr, fg, fb, quick); open = veil[3]!; if (open < 0.03) { const k = 255 / (1 - open); out[o] = veil[0]! * k; out[o + 1] = veil[1]! * k; out[o + 2] = veil[2]! * k; out[o + 3] = 255; continue; } }
      if (t <= 0 || px > HALF || px < -HALF || pz > HALF || pz < -HALF) {
        const up = dy > 0 ? dy : 0, v = 1 - up, v2 = v * v, high = 1 - v2 * v2 * v2 * v, sd = dx * sx + dy * sy + dz * sz; let e = sd > 0 ? sd : 0; e = e * e * e; e *= e; let f = e * e; f *= f; f *= f; const k = (e * 0.1 + f * 0.22) * glow + (sd > 0.99985 ? smooth(0.99985, 0.99997, sd) * 30 * dry : 0);
        r0 = hx + (Z[0] - hx) * high + cx * k; r1 = hy + (Z[1] - hy) * high + cy * k; r2 = hz + (Z[2] - hz) * high + cz * k;
      } else {
        const qx = px, qy = -pz, gx = qx + shift[0], gy = qy + shift[1], away = t, minor = away * fine, slant = Math.min(12, -1 / dy), major = minor * slant, d = Math.sqrt(px * px + pz * pz), e = Math.max(Math.abs(gx), Math.abs(gy)), sharp = near ? 1 - smooth(edge0, edge1, e) : 0;
        // Land seen from the side is long and thin in the picture, so its colours are taken from several places along the way.
        const taps = slant < 1.35 ? 1 : Math.min(most, Math.ceil(slant * 0.8)), run = (major / taps) * (1 / flat), ux = dx * run, uy = -dz * run, foot = Math.max(minor, major / taps); r0 = r1 = r2 = 0;
        if (sharp < 1) {
          const l = Math.min(far.levels.length - 1, levelFor(foot * wide)), n = far.n >> l, k = n / (2 * HALF), T = far.levels[l]!, X = (gx + HALF) * k - 0.5, Y = (HALF - gy) * k - 0.5; got[0] = got[1] = got[2] = 0;
          for (let i = 0; i < taps; i++) { const m = i - (taps - 1) / 2; pick(T, n, X + ux * m * k, Y - uy * m * k); } const j = (1 - sharp) , v = 1 / (taps * 64); r0 = WIDE[(got[0]! * v) | 0]! * j; r1 = WIDE[(got[1]! * v) | 0]! * j; r2 = WIDE[(got[2]! * v) | 0]! * j;
        }
        if (sharp > 0) {
          const l = Math.min(near!.levels.length - 1, levelFor(foot * tall)), n = near!.n >> l, k = n / (2 * inner), T = near!.levels[l]!, X = (gx + inner) * k - 0.5, Y = (inner - gy) * k - 0.5; got[0] = got[1] = got[2] = 0;
          for (let i = 0; i < taps; i++) { const m = i - (taps - 1) / 2; pick(T, n, X + ux * m * k, Y - uy * m * k); } const v = 1 / (taps * 64); r0 += WIDE[(got[0]! * v) | 0]! * sharp; r1 += WIDE[(got[1]! * v) | 0]! * sharp; r2 += WIDE[(got[2]! * v) | 0]! * sharp;
        }
        if (soft) { const k = (0.55 + 0.9 * (lumps(gx * 0.031, gy * 0.031, major * 7.94) * 0.6 + lumps(gx * 0.17 + 3, gy * 0.17 + 3, major * 43.5) * 0.4) - 1) * (1 - smooth(0, 0.03, r2 - r0)) + 1; r0 *= k; r1 *= k; r2 *= k; }
        const b0 = r0, b1 = r1, b2 = r2, bare = (r0 + r1 + r2) * 0.33, u = gx / (2 * HALF) + 0.5, v = 0.5 - gy / (2 * HALF), slope = this.at(this.slope, u, v), lit = slope + (slope * slope - slope) * low;
        const water = r2 - r0 > 0.004 && r0 < 0.09 && this.at(this.high, u, v) <= 0.004 ? smooth(0.004, 0.02, r2 - r0) * (1 - smooth(0.03, 0.09, r0)) : 0;
        r0 *= d0 * lit + a0; r1 *= d1 * lit + a1; r2 *= d2 * lit + a2;
        if (water > 0 || rain > 0) {
          // Small waves, that break the sun up on the sea. Far off they are finer than a point.
          const calmer = 0.22 / (1 + (away / 70) ** 3), fa = major * 53.8, fb_ = major * 212.5, m1 = qx * 0.21 + time * 0.004, n1 = qy * 0.21 + time * 0.0025, m2 = qx * 0.83 - time * 0.006, n2 = qy * 0.83 + time * 0.004;
          const pool = rain > 0 && !quick ? smooth(0.52, 0.7, lumps(qx * 0.11, qy * 0.11, major * 28.2)) * rain * (1 - water) : 0; let wX = 0, wZ = 0; if (water > 0 || pool > 0) { wX = (noise(0, m1, n1, fa) + noise(1, m2, n2, fb_) - 1) * calmer; wZ = (noise(1, m1, n1, fa) + noise(2, m2, n2, fb_) - 1) * calmer; } const wl = 1 / Math.sqrt(wX * wX + 1 + wZ * wZ); wX *= wl; wZ *= wl;
          const dot = dx * wX + dy * wl + dz * wZ, bx = dx - 2 * dot * wX, by = dy - 2 * dot * wl, bz = dz - 2 * dot * wZ; let bend = 1 - (dot < 0 ? -dot : 0); bend *= bend; bend *= bend;
          const up = by > 0 ? by : 0, v1 = 1 - up, v2 = v1 * v1, high = 1 - v2 * v2 * v2 * v1, sd = bx * sx + by * sy + bz * sz; const shine = sd > 0 ? sd : 0, s2 = shine * shine, s4 = s2 * s2, s8 = s4 * s4, s16 = s8 * s8, s32 = s16 * s16, k = (s4 * s2 * 0.1 + s32 * s16 * 0.22) * glow, m0 = hx + (Z[0] - hx) * high + cx * k, m3 = hy + (Z[1] - hy) * high + cy * k, m4 = hz + (Z[2] - hz) * high + cz * k;
          if (water > 0) { const e2 = water * 0.85, f = 0.1 + 0.7 * bend, sun = water * (s32 * s32 * s32 * s32 * s32 * 1.5 + s16 * s4 * s2 * 0.16) * Math.min(power, 2); r0 += (r0 * -0.45 + m0 * f) * e2 + cx * sun; r1 += (r1 * -0.45 + m3 * f) * e2 + cy * sun; r2 += (r2 * -0.45 + m4 * f) * e2 + cz * sun; }
          if (rain > 0) { const f = pool * (0.12 + 0.5 * bend) + rain * 0.06; r0 += (m0 * 0.5 - r0) * f; r1 += (m3 * 0.5 - r1) * f; r2 += (m4 * 0.5 - r2) * f; }
        }
        if (night > 0) {
          const town = lamps ? this.lamp(lamps, u, v) : 0, many = town * town;
          if (many > 0.0004) {
            const near_ = away / 60, fine_ = 1 / (1 + near_ * near_), streets = Math.max(0.12, Math.min(1.5, (bare - 0.06) * 7)); let points = 0;
            for (let i = 0; i < 3; i++) {
              const often = i === 0 ? 2.3 : i === 1 ? 4.7 : 11, fade = i < 2 ? 1 : 1 - smooth(14, 40, away); if (fade <= 0) break;
              // A light is never finer than a point of the picture, and then weaker, so that a rough picture is as bright as a sharp one.
              const own = Math.max(0.035, Math.min(0.32, away * 0.0013 * often)), size = Math.min(0.36, Math.max(own, minor * often * 0.8)), turn = TURNS[i]!, X = (turn[0] * qx - turn[1] * qy) * often, Y = (turn[1] * qx + turn[0] * qy) * often, I = Math.floor(X), J = Math.floor(Y);
              const A0 = I + i * 91, A1 = J + i * 91; let e0 = fract(A0 * 0.1031), e1 = fract(A1 * 0.103), e2 = fract(A0 * 0.0973), e3 = fract(A1 * 0.1099); const dd = e0 * (e3 + 33.33) + e1 * (e2 + 33.33) + e2 * (e0 + 33.33) + e3 * (e1 + 33.33); e0 += dd; e1 += dd; e2 += dd; e3 += dd;
              const r = fract((e0 + e1) * e2), h = fract((e0 + e2) * e1), b = fract((e1 + e2) * e3), a = fract((e2 + e3) * e0);
              if (b > many * (0.18 + 0.27 * streets)) continue;
              const X1 = X - I - 0.5 - (r - 0.5) * (1 - 2 * size), Y1 = Y - J - 0.5 - (h - 0.5) * (1 - 2 * size), len = Math.sqrt(X1 * X1 + Y1 * Y1); if (len < size) points += smooth(size, size * 0.15, len) * (0.35 + 2.4 * a * a * a) * fade * ((own * own) / (size * size));
            }
            const k = night * (0.35 + 1.1 * smooth(0.3, 0.75, lumps(qx * 0.21, qy * 0.21, major * 53.8))) * (many * 0.032 * (0.6 + streets * streets) + many * points * (0.4 + 3 * fine_)); r0 += k; r1 += (0.5 + 0.18 * many) * k; r2 += (0.18 + 0.18 * many) * k;
          }
          r0 += b0 * 0.04 * night; r1 += b1 * 0.07 * night; r2 += b2 * 0.14 * night;
        }
        if (cover > 0 && shade > 0.004) { const k = 1 - shade * smooth(1 - cover, 1.16 - cover, quick ? this.rough(qx + shX - this.mist.px, qy + shY - this.mist.py) : lumps((qx + shX) * 0.019, (qy + shY) * 0.019, major * 4.864)); r0 *= k; r1 *= k; r2 *= k; }
        const ai = away * 1.28, i = ai >= 511 ? 511 : ai | 0, h = hazes[i]! + (hazes[i + 1]! - hazes[i]!) * Math.min(1, ai - i), rim = smooth(HALF * 0.78, HALF * 0.99, d), haze = h > rim ? h : rim; r0 += (fr - r0) * haze; r1 += (fg - r1) * haze; r2 += (fb - r2) * haze;
      }
      // Rain seen from outside: grey curtains under the cloud.
      for (let i = 0; i < hung.length; i++) {
        const { k, box: b } = hung[i]!; if (x < b[0] || x > b[1] || y < b[2] || y > b[3]) continue; const along = dx * k.s + dz * k.c; if (along > -1e-4 && along < 1e-4) continue; const at = ((k.x - ex) * k.s + (k.z - ez) * k.c) / along; if (at < 0.5 || at > end) continue;
        const Y = ey + dy * at; if (Y > 1.95 || Y < -0.15) continue; const X = ex + dx * at, Zz = ez + dz * at, ux = ((X - k.x) * k.c - (Zz - k.z) * k.s) / k.wide + 0.5; if (ux <= 0 || ux >= 1) continue;
        const uy = (Y + 0.15) / 2.1, foot = ((at * fine) / k.wide) * 256, st = noise(0, ux * 1.3 + X * 0.013 + uy * 0.12, uy * 0.05 + time * 0.05, foot * 1.3) * 0.6 + noise(1, ux * 4.1 + uy * 0.3, uy * 0.09 + time * 0.11, foot * 4.1) * 0.4;
        const a = smooth(0.38, 0.78, st) * smooth(0, 0.3, ux) * smooth(1, 0.7, ux) * smooth(1, 0.82, uy) * smooth(-0.05, 0.35, uy) * rain * 0.62 * (1 - smooth(CLOUDS * 0.5, CLOUDS * 0.85, Math.sqrt(X * X + Zz * Zz))); r0 += (hx * 0.95 - r0) * a; r1 += (hy * 0.95 - r1) * a; r2 += (hz * 0.95 - r2) * a;
      }
      c[0] = r0; c[1] = r1; c[2] = r2; if (!wet) tone(c);
      if (open < 1) { c[0] = veil[0]! + c[0]! * open; c[1] = veil[1]! + c[1]! * open; c[2] = veil[2]! + c[2]! * open; }
      out[o] = c[0]! * 255; out[o + 1] = c[1]! * 255; out[o + 2] = c[2]! * 255; out[o + 3] = 255;
    }
  }
  /** What the clouds along a ray, as far as `end`, lay over the picture, in `veil`: their colour, and how much still shines through. */
  private sheets(ex: number, ey: number, ez: number, dx: number, dy: number, dz: number, end: number, fine: number, fr: number, fg: number, fb: number, quick = false): void {
    const k = this.mist; veil[0] = veil[1] = veil[2] = 0; veil[3] = 1; if (dy < 1e-4 && dy > -1e-4) return;
    // Most rays meet no cloud at all: a look at the plan along the way says so.
    const t0 = (BASE - ey) / dy, t1 = (BASE + THICK - ey) / dy, flat = Math.sqrt(dx * dx + dz * dz), steps = Math.ceil((Math.abs(t1 - t0) * flat) / 2.8);
    if (steps < 8) { let some = false; for (let i = 0; i <= steps && !some; i++) { const t = steps ? t0 + ((t1 - t0) * i) / steps : t0, p = ((ex + dx * t + k.wx - k.px) / SQUARE) | 0, q = ((k.wy - ez - dz * t - k.py) / SQUARE) | 0; some = p < 1 || q < 1 || p > PLAN - 2 || q > PLAN - 2 || this.plan[q * PLAN + p]! > 1.02 - k.cover; } if (!some) return; }
    // From the top one down: what lies over counts first, and once nothing shines through the rest is left out.
    for (let i = SHEETS - 1; i >= 0; i--) {
      const up = i / (SHEETS - 1), at = (BASE + up * THICK - ey) / dy; if (at < 0.5 || at > end) continue; const X = ex + dx * at, Z = ez + dz * at; if (X > CLOUDS || X < -CLOUDS || Z > CLOUDS || Z < -CLOUDS) continue;
      const cut = 1 - k.cover + 0.3 * LIFT[i]! + 0.05 * (1 - up) * (1 - up), x = X + k.wx, y = k.wy - Z, p = ((x - k.px) / SQUARE) | 0, q = ((y - k.py) / SQUARE) | 0; if (p >= 0 && q >= 0 && p < PLAN && q < PLAN && this.plan[q * PLAN + p]! < cut) continue;
      const about = this.rough(x - k.px, y - k.py); if (about < cut - 0.045) continue;
      const foot = Math.min(4, (at * fine) / Math.max(0.05, Math.abs(dy))), l = quick ? about : cloudAt(x, y, foot); if (l <= cut) continue; let a = smooth(cut, cut + 0.055, l); if (a < 0.01) continue;
      a *= (1 - smooth(CLOUDS * 0.55, CLOUDS * 0.95, Math.sqrt(X * X + Z * Z))) * 0.42; if (a < 0.002) continue;
      // Lit where there is less cloud towards the sun.
      const lit = clamp(0.62 + (l - (quick || k.rainy > 0.1 ? this.rough(x + k.toX - k.px, y + k.toY - k.py) : cloudAt(x + k.toX, y + k.toY, foot))) * 3.6 + up * 0.5), g = 0.55 + 0.95 * up, ai = at * 1.28, h = k.veils[ai >= 512 ? 512 : ai | 0]!;
      for (let n = 0; n < 3; n++) { let b = k.dim[n]! + (k.bright[n]! - k.dim[n]!) * lit; b += (k.horizon[n]! * g - b) * k.rainy; sheet[n] = b; }
      sheet[0]! += (fr - sheet[0]!) * h; sheet[1]! += (fg - sheet[1]!) * h; sheet[2]! += (fb - sheet[2]!) * h; if (!k.wet) tone(sheet);
      a *= veil[3]!; veil[0]! += sheet[0]! * a; veil[1]! += sheet[1]! * a; veil[2]! += sheet[2]! * a; veil[3]! -= a; if (veil[3]! < 0.03) return;
    }
  }
  /** A plane's shadow on the ground, seen through the clouds over it: a see-through patch to lay over the picture. `turn` is the plane's own, `across` its square's side in kilometres, `dark` its strength. */
  shade(eye: Eye, air: Air, box: Patch, s: { x: number; z: number; turn: number; across: number; soft: number; dark: number; shape: Uint8Array }): Uint8ClampedArray<ArrayBuffer> {
    this.ready(air); const out = new Uint8ClampedArray(box.w * box.h * 4), { m, n } = softened(s.shape, s.soft), co = Math.cos(s.turn), si = Math.sin(s.turn), [ex, ey, ez] = eye.eye, clouds = air.cover > 0.08; let o = 0;
    for (let y = box.y; y < box.y + box.h; y++) for (let x = box.x; x < box.x + box.w; x++, o += 4) {
      const { first: F, right: R, down: D } = eye; let dx = F[0] + R[0] * x + D[0] * y, dy = F[1] + R[1] * x + D[1] * y, dz = F[2] + R[2] * x + D[2] * y; const dl = 1 / Math.hypot(dx, dy, dz); dx *= dl; dy *= dl; dz *= dl; if (dy > -1e-4) continue;
      const t = (0.05 - ey) / dy, X = ex + dx * t - s.x, Z = ez + dz * t - s.z, u = ((X * co - Z * si) / s.across + 0.5) * n - 0.5, v = ((X * si + Z * co) / s.across + 0.5) * n - 0.5; if (u < 0 || v < 0 || u >= n - 1 || v >= n - 1) continue;
      const i = u | 0, j = v | 0, f = u - i, g = v - j, k = j * n + i; let a = ((m[k]! * (1 - f) + m[k + 1]! * f) * (1 - g) + (m[k + n]! * (1 - f) + m[k + n + 1]! * f) * g) * s.dark; if (a < 0.004) continue;
      if (clouds) { this.sheets(ex, ey, ez, dx, dy, dz, t, eye.fine, 0, 0, 0); a *= veil[3]!; }
      out[o + 1] = 3; out[o + 2] = 8; out[o + 3] = a * 255;
    }
    return out;
  }
  /** The clouds in front of something `away` kilometres off, as a see-through patch; null where there are none. */
  veil(eye: Eye, air: Air, box: Patch, away: number): Uint8ClampedArray<ArrayBuffer> | null {
    this.ready(air); const out = new Uint8ClampedArray(box.w * box.h * 4), { first: F, right: R, down: D, fine } = eye, [ex, ey, ez] = eye.eye, H = air.horizon, S = air.sun, A = air.at, glow = Math.min(air.power, 1.6) * (1 - air.rain); let o = 0, some = false;
    for (let y = box.y; y < box.y + box.h; y++) for (let x = box.x; x < box.x + box.w; x++, o += 4) {
      let dx = F[0] + R[0] * x + D[0] * y, dy = F[1] + R[1] * x + D[1] * y, dz = F[2] + R[2] * x + D[2] * y; const dl = 1 / Math.hypot(dx, dy, dz); dx *= dl; dy *= dl; dz *= dl;
      const p = Math.max(0, (dx * A[0] + dz * A[2]) / (Math.hypot(dx, dz) || 1)) ** 6, g = (p * 0.1 + p ** 8 * 0.22) * glow; this.sheets(ex, ey, ez, dx, dy, dz, away, fine, H[0] + S[0] * g, H[1] + S[1] * g, H[2] + S[2] * g); const a = 1 - veil[3]!; if (a < 0.004) continue;
      some = true; out[o] = (veil[0]! / a) * 255; out[o + 1] = (veil[1]! / a) * 255; out[o + 2] = (veil[2]! / a) * 255; out[o + 3] = a * 255;
    }
    return some ? out : null;
  }
  private lamp(t: Uint8Array, u: number, v: number): number {
    let x = u * 256 - 0.5, y = v * 256 - 0.5; x = x < 0 ? 0 : x > 254.99 ? 254.99 : x; y = y < 0 ? 0 : y > 254.99 ? 254.99 : y; const i = x | 0, j = y | 0, f = x - i, g = y - j, o = j * 256 + i;
    return ((t[o]! * (1 - f) + t[o + 1]! * f) * (1 - g) + (t[o + 256]! * (1 - f) + t[o + 257]! * f) * g) / 255;
  }
}
const TURNS = [0, 1, 2].map((i) => [Math.cos(i * 1.13 + 0.6), Math.sin(i * 1.13 + 0.6)] as const), LIFT = Array.from({ length: SHEETS }, (_, i) => (i / (SHEETS - 1)) ** 1.7);
