// The satellite globe worked out point by point, for browsers that refuse WebGL. The same pictures, sphere, sunlight and
// lamps as the shader in earth.ts, step for step, so that the two are hard to tell apart: change one and the other needs
// it too. Nothing here knows about the page. What each step depends on is looked up in tables, since it runs for a
// million points a picture.

/** A close-up square as in earth.ts: 675 points and two more on each side. The eight sharp pieces are cut the same way. */
export const SIDE = 675, EDGE = 2, FULL = SIDE + 2 * EDGE;
export const SHARP_ACROSS = 8, SHARP_DOWN = 4, CLOSE_ACROSS = 32, CLOSE_DOWN = 16;
/** Squares go by number: 0 to 31 those of the sharp pieces, then 512 close-ups by day and 512 of lamps. */
export const CLOSE = 32, BRIGHT = CLOSE + CLOSE_ACROSS * CLOSE_DOWN, ALL = BRIGHT + CLOSE_ACROSS * CLOSE_DOWN;
/** One picture of the day side with its smaller sizes, each half of the last, one after the other. */
export interface Ground { px: Int32Array; at: number[] }
/** One of the lamps, a number a point. `lit`: which squares of 16 points have a lamp in or beside them. */
export interface Lamps { px: Uint8Array; at: number[]; lit: Uint8Array; across: number }
export interface Atlas { whole: Ground; lamps: Lamps | null; sharp: (Ground | null)[]; close: (Ground | null)[]; bright: (Lamps | null)[] }
export const WHOLE = 2048, LIGHTS = 4096;

export interface Look {
  /** The whole picture in points of the screen, and how many of ours go into it. */
  w: number; h: number; pw: number; ph: number;
  /** The globe's middle, from the top left, and its radius, in points of the screen. */
  x: number; y: number; r: number;
  turn: ArrayLike<number>; sun: readonly [number, number, number]; star: { x: number; y: number; shows: number };
  near: boolean; lit: boolean; /** Drawn while it moves: the sharp pieces in a size that doesn't flicker. */ moving: boolean;
  /** Close-ups worth having: bit 1 by day, bit 2 by night. */
  worth: Uint8Array;
}
/** A piece of the picture, in our points. */
export interface Part { x: number; y: number; w: number; h: number }

const ease = (a: number, b: number, v: number) => { const t = Math.min(1, Math.max(0, (v - a) / (b - a))); return t * t * (3 - 2 * t); };
const mix = (a: number, b: number, t: number) => a + (b - a) * t;
const TWO_PI = Math.PI * 2, HALF_PI = Math.PI / 2;
/** How far beyond the edge the air can be seen, in radii. */
export const AIR = 0.15;

// --- What only the sun's height decides, from -1 to 1 -----------------------------------------------------------
const UPS = 4096, toUp = UPS / 2;
const gainR = new Float32Array(UPS + 1), gainG = new Float32Array(UPS + 1), gainB = new Float32Array(UPS + 1), darkR = new Float32Array(UPS + 1), darkG = new Float32Array(UPS + 1), darkB = new Float32Array(UPS + 1);
const airR = new Float32Array(UPS + 1), airG = new Float32Array(UPS + 1), airB = new Float32Array(UPS + 1), airLit = new Float32Array(UPS + 1), halo = new Float32Array(UPS + 1), lampOn = new Float32Array(UPS + 1), glintOn = new Float32Array(UPS + 1);
for (let i = 0; i <= UPS; i++) {
  const up = i / toUp - 1, low = (up - 0.04) / 0.075, warm = Math.exp(-low * low), day = 0.6 + 0.5 * Math.max(up, 0) ** 0.7, s = ease(-0.07, 0.2, up), a = ease(-0.08, 0.2, up);
  gainR[i] = mix(0.075, day * (1 + 0.12 * warm), s); gainG[i] = mix(0.1, day * (1 - 0.03 * warm), s); gainB[i] = mix(0.17, day * (1 - 0.16 * warm), s);
  darkR[i] = 0.004 * 255 * (1 - s); darkG[i] = 0.008 * 255 * (1 - s); darkB[i] = 0.02 * 255 * (1 - s);
  airR[i] = 255 * mix(0.98, 0.42, a); airG[i] = 255 * mix(0.58, 0.68, a); airB[i] = 255 * mix(0.36, 1, a);
  airLit[i] = ease(-0.22, 0.22, up); halo[i] = 0.05 + 0.55 * ease(-0.22, 0.25, up); lampOn[i] = 1 - ease(-0.12, -0.01, up); glintOn[i] = ease(-0.02, 0.25, up);
}
/** The sun on the sea, by how squarely it is thrown back: from `DULL` to 1. Below that there is nothing to see. */
const DULL = 0.68, GLINTS = 1024, toGlint = GLINTS / (1 - DULL), glint = new Float32Array(GLINTS + 1);
for (let i = 0; i <= GLINTS; i++) { const s = DULL + i / toGlint; glint[i] = 255 * (0.34 * s ** 90 + 0.13 * s ** 14); }
const FADES = 1024, toFade = FADES / AIR, fade = new Float32Array(FADES + 1);
for (let i = 0; i <= FADES; i++) fade[i] = Math.exp((-42 * i) / toFade);
/** Lamps lifted by 16 strengths, from none to the shader's most. */
const LIFTS = 16, lift = new Float32Array((LIFTS + 1) * 1025);
for (let n = 0; n <= LIFTS; n++) for (let i = 0; i <= 1024; i++) lift[n * 1025 + i] = (i / 1024) ** mix(1, 0.72, n / LIFTS);
/** The smooth curve through four points, for 256 places between the middle two. */
const curve = new Float32Array(257 * 4);
for (let i = 0; i <= 256; i++) { const f = i / 256; curve[i * 4] = (1 - f) ** 3 / 6; curve[i * 4 + 1] = (4 - 6 * f * f + 3 * f ** 3) / 6; curve[i * 4 + 3] = f ** 3 / 6; curve[i * 4 + 2] = 1 - curve[i * 4]! - curve[i * 4 + 1]! - curve[i * 4 + 3]!; }

/** The angle of (x, y) as Math.atan2 gives it, within 0.00002: a tenth of a point at the closest zoom, in a fraction of the time. */
export function angleOf(y: number, x: number): number {
  const ax = x < 0 ? -x : x, ay = y < 0 ? -y : y, q = ax > ay ? ay / ax : ax === 0 && ay === 0 ? 0 : ax / ay, s = q * q;
  let a = ((((0.0208351 * s - 0.085133) * s + 0.180141) * s - 0.3302995) * s + 0.999866) * q;
  if (ay >= ax) a = HALF_PI - a;
  if (x < 0) a = Math.PI - a;
  return y < 0 ? -a : a;
}

// --- Getting the pictures ready ---------------------------------------------------------------------------------
/** Room for a picture and `sizes` smaller ones, and where each begins. */
function shelves(w: number, h: number, sizes: number): { at: number[]; all: number } {
  const at: number[] = []; let all = 0;
  for (let i = 0; i <= sizes; i++) { at.push(all); all += Math.max(1, w >> i) * Math.max(1, h >> i); }
  return { at, all };
}
/** How many smaller sizes the whole Earth and a square come in. */
export const SMALLER = { whole: 10, square: 2 };
/** From four numbers a point (red first), as a canvas gives them. */
export function groundFrom(rgba: Uint8ClampedArray, w: number, h: number, sizes: number): Ground {
  const { at, all } = shelves(w, h, sizes), px = new Int32Array(all);
  px.set(new Int32Array(rgba.buffer, rgba.byteOffset, w * h));
  for (let n = 1; n <= sizes; n++) {
    const from = at[n - 1]!, to = at[n]!, W = w >> (n - 1), nw = Math.max(1, w >> n), nh = Math.max(1, h >> n);
    // Each half size is the mean of four points, two colours at a time.
    for (let y = 0; y < nh; y++) for (let x = 0; x < nw; x++) {
      const i = from + y * 2 * W + x * 2, a = px[i]!, b = px[i + 1]!, c = px[i + W]!, d = px[i + W + 1]!;
      const rb = (a & 0xff00ff) + (b & 0xff00ff) + (c & 0xff00ff) + (d & 0xff00ff) + 0x20002, g = ((a >>> 8) & 255) + ((b >>> 8) & 255) + ((c >>> 8) & 255) + ((d >>> 8) & 255) + 2;
      px[to + y * nw + x] = ((rb >>> 2) & 0xff00ff) | ((g >>> 2) << 8);
    }
  }
  return { px, at };
}
/** Room for lamps; `px` is filled by the caller for the full size, then `shrink` makes the rest. */
export function lampsOf(w: number, h: number, sizes: number): Lamps { const { at, all } = shelves(w, h, sizes), across = (w + 15) >> 4; return { px: new Uint8Array(all), at, lit: new Uint8Array(across * ((h + 15) >> 4)), across }; }
export function shrink(l: Lamps, w: number, h: number, round: boolean): Lamps {
  const px = l.px;
  for (let n = 1; n < l.at.length; n++) {
    const from = l.at[n - 1]!, to = l.at[n]!, W = w >> (n - 1), nw = Math.max(1, w >> n), nh = Math.max(1, h >> n);
    for (let y = 0; y < nh; y++) for (let x = 0; x < nw; x++) { const i = from + y * 2 * W + x * 2; px[to + y * nw + x] = (px[i]! + px[i + 1]! + px[i + W]! + px[i + W + 1]! + 2) >> 2; }
  }
  const down = l.lit.length / l.across;
  // A lamp also lights the squares it is within two points of, because the curve reaches that far.
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) if (px[y * w + x]! > 1) for (let j = Math.max(0, (y - 2) >> 4); j <= Math.min(down - 1, (y + 2) >> 4); j++) for (let i = (x - 2) >> 4; i <= (x + 2) >> 4; i++) { if (round || (i >= 0 && i < l.across)) l.lit[j * l.across + ((i + l.across) % l.across)] = 1; }
  return l;
}

// --- Drawing ----------------------------------------------------------------------------------------------------
/** What only the slant of the ground decides (`z`: 1 in the middle of the globe, 0 at its edge), for one size of globe. */
const SLANTS = 2048;
function slants(r: number, scale: number, near: boolean, lit: boolean, moving: boolean) {
  const t = { low: new Uint8Array(SLANTS + 1), part: new Float32Array(SLANTS + 1), sharp: new Float32Array(SLANTS + 1), sharpLow: new Uint8Array(SLANTS + 1), sharpPart: new Float32Array(SLANTS + 1), worth: new Float32Array(SLANTS + 1), closeLow: new Uint8Array(SLANTS + 1), closePart: new Float32Array(SLANTS + 1), closeUp: new Uint8Array(SLANTS + 1), lampLow: new Uint8Array(SLANTS + 1), lampPart: new Float32Array(SLANTS + 1), lampNear: new Float32Array(SLANTS + 1), brightLow: new Uint8Array(SLANTS + 1), brightPart: new Float32Array(SLANTS + 1), lift: new Uint8Array(SLANTS + 1), lamp: new Float32Array(SLANTS + 1), air: new Float32Array(SLANTS + 1), rim: new Float32Array(SLANTS + 1), /** Whether a close-up is worth it anywhere. */ close: false };
  const level = (low: Uint8Array, part: Float32Array, i: number, v: number, most: number) => { const c = Math.min(most, Math.max(0, v)), f = Math.min(most - 1, Math.floor(c)); low[i] = f;
    // On the move mostly one size is read and not two, which is half the work.
    part[i] = moving ? ease(0.3, 0.7, c - f) : c - f; };
  for (let i = 0; i <= SLANTS; i++) {
    const z = i / SLANTS, rim = 1 - z, exact = Math.log2(WHOLE / (TWO_PI * r * scale * Math.max(z, 0.12))), fine = exact + Math.log2(21_600 / 2048), own = exact + 1;
    level(t.low, t.part, i, exact, SMALLER.whole);
    t.sharp[i] = near ? ease(0.12, 0.3, z) : 0;
    // The shader always reads these at full size. Fewer points than the screen has would make them flicker as they pass.
    level(t.sharpLow, t.sharpPart, i, moving ? exact + Math.log2(5400 / 2048) - 1 : 0, SMALLER.square);
    t.worth[i] = 1 - ease(1.6, 2.4, fine); level(t.closeLow, t.closePart, i, fine, SMALLER.square); t.closeUp[i] = fine < 0 ? 1 : 0;
    level(t.lampLow, t.lampPart, i, own - 0.7, SMALLER.whole); t.lampNear[i] = ease(0, 1, -own);
    level(t.brightLow, t.brightPart, i, fine - 0.3, SMALLER.square); t.lift[i] = Math.round(LIFTS * Math.min(1, Math.max(0, fine * 0.5)));
    t.lamp[i] = lit ? ease(0.05, 0.3, z) : 0; t.air[i] = rim ** 3.2 * 0.62; t.rim[i] = 255 * rim ** 4;
  }
  t.close = t.worth[SLANTS]! > 0;
  return t;
}
let kept: { key: string; t: ReturnType<typeof slants> } | null = null;
const rays = new Float32Array(1025);
for (let i = 0; i <= 1024; i++) { const a = (i / 1024 - 0.5) * TWO_PI; rays[i] = 0.72 + 0.28 * Math.cos(a * 6 + 1) * Math.cos(a * 4 - 0.6); }

// --- One row ----------------------------------------------------------------------------------------------------
// Each step goes along a whole row before the next one starts, and passes on its results in these. Small loops over
// plain numbers are what a browser runs fastest: point by point through all the steps takes three times as long.
let long = 0;
/** Where on the Earth each point is (0 to 1 from the date line eastwards, and from the north pole down), its slant, the
 *  sun's height there and how squarely it throws the sun back, as places in the tables. */
let east: Float32Array, south: Float32Array, slant: Uint16Array, height: Uint16Array, thrown: Uint16Array;
/** What the pictures add up to, each colour 65536 times 0 to 255; how much of the point is still to be filled, of 256. */
let red: Int32Array, green: Int32Array, blue: Int32Array, left: Int32Array;
/** The light of the lamps, 0 to 255, and the finished row: red, green, blue, and how much of each point is Earth. */
let lampRow: Float32Array, line: Float32Array;
function rowFor(w: number): void {
  if (w <= long) return;
  long = w; east = new Float32Array(w); south = new Float32Array(w); slant = new Uint16Array(w); height = new Uint16Array(w); thrown = new Uint16Array(w);
  red = new Int32Array(w); green = new Int32Array(w); blue = new Int32Array(w); left = new Int32Array(w); lampRow = new Float32Array(w); line = new Float32Array(w * 4);
}
type Slants = ReturnType<typeof slants>;
/** How the viewer stands to the Earth and the sun. */
interface Stand { m: ArrayLike<number>; /** The sun as the viewer has it: x right, y up, z towards them. */ hx: number; hy: number; hz: number; /** The slope of sea that throws it back at them. */ gx: number; gy: number; gz: number }

/** Finds each point's place. `x0` is the first one's, `dx` the step to the next, in radii. Every fourth point is worked
 *  out and the three between lie on the line from one to the next, which is out by less than a tenth of the pictures'
 *  points. Not near the edge of the globe, a pole or the date line, where the lines bend or jump. */
function find(s: Stand, x0: number, dx: number, py: number, from: number, to: number): void {
  const { hx, hy, hz, gx, gy, gz, m } = s, m0 = m[0]!, m1 = m[1]!, m2 = m[2]!, a = m[3]! * py, b = m[4]! * py, c = m[5]! * py, m6 = m[6]!, m7 = m[7]!, m8 = m[8]!, rest = 1 - py * py, sunY = py * hy, backY = py * gy, E = east, S = south, L = slant, H = height, T = thrown;
  let exact = 0, wasZ = 0, wasUp = 0, wasBack = 0, wasSteep = true;
  for (let i = from, step = 1; i < to; i += step) {
    const px = x0 + i * dx, zz = rest - px * px, z = zz > 0 ? Math.sqrt(zz) : 0, nx = m0 * px + a + m6 * z, ny = m1 * px + b + m7 * z, nz = m2 * px + c + m8 * z;
    const u = angleOf(nx, nz) * (1 / TWO_PI) + 0.5, v = 0.5 - angleOf(ny, Math.sqrt(nx * nx + nz * nz)) * (1 / Math.PI), up = px * hx + sunY + z * hz, back = px * gx + backY + z * gz, steep = z < 0.35 || ny > 0.94 || ny < -0.94;
    E[i] = u; S[i] = v; L[i] = z * SLANTS + 0.5; H[i] = up >= 1 ? UPS : up <= -1 ? 0 : (up + 1) * toUp + 0.5; T[i] = back <= DULL ? 0 : back >= 1 ? GLINTS : (back - DULL) * toGlint + 0.5;
    if (step === 4) {
      const u0 = E[i - 4]!, v0 = S[i - 4]!, du = (u - u0) * 0.25, dv = (v - v0) * 0.25, dz = (z - wasZ) * 0.25, dUp = (up - wasUp) * 0.25, dBack = (back - wasBack) * 0.25;
      if (steep || wasSteep || du > 0.1 || du < -0.1) { i -= 4; step = 1; wasSteep = true; exact = 4; continue; }
      for (let n = 1; n < 4; n++) {
        const o = i - 4 + n, q = (wasUp + dUp * n + 1) * toUp + 0.5, t = wasBack + dBack * n;
        E[o] = u0 + du * n; S[o] = v0 + dv * n; L[o] = (wasZ + dz * n) * SLANTS + 0.5; H[o] = q < 0 ? 0 : q > UPS ? UPS : q; T[o] = t <= DULL ? 0 : t >= 1 ? GLINTS : (t - DULL) * toGlint + 0.5;
      }
    }
    wasZ = z; wasUp = up; wasBack = back; wasSteep = steep;
    if (exact > 0) exact--;
    step = !steep && !exact && i + 4 < to ? 4 : 1;
  }
}
/** Adds the blend of four points to point `i`. Red and blue are worked out in one number, each in its own half. */
function add(i: number, a: number, b: number, c: number, d: number, wx: number, wy: number, much: number): void {
  const w11 = (wx * wy) >> 8, w10 = wx - w11, w01 = wy - w11, w00 = 256 - wx - w01;
  const rb = (Math.imul(a & 0xff00ff, w00) + Math.imul(b & 0xff00ff, w10) + Math.imul(c & 0xff00ff, w01) + Math.imul(d & 0xff00ff, w11)) | 0;
  red[i]! += Math.imul(rb & 0xffff, much); blue[i]! += Math.imul(rb >>> 16, much);
  green[i]! += Math.imul((Math.imul((a >>> 8) & 255, w00) + Math.imul((b >>> 8) & 255, w10) + Math.imul((c >>> 8) & 255, w01) + Math.imul((d >>> 8) & 255, w11)) | 0, much);
}
/** Fills what is left of each point from the picture of the whole Earth, which goes on round the date line. */
function fromWhole(g: Ground, t: Slants, from: number, to: number): void {
  const px = g.px, E = east, S = south;
  for (let i = from; i < to; i++) {
    const much = left[i]!;
    if (!much) continue;
    const s = slant[i]!, low = t.low[s]!, part = (t.part[s]! * much + 0.5) | 0;
    for (let n = 0; n < 2; n++) {
      const share = n ? part : much - part;
      if (!share) continue;
      const level = low + n, w = WHOLE >> level, h = w >> 1, x = E[i]! * w + (w - 0.5), y = S[i]! * h + 0.5, fx = x | 0, fy = y | 0, x0 = fx & (w - 1), x1 = (fx + 1) & (w - 1), top = g.at[level]!, r0 = top + (fy > 0 ? fy - 1 : 0) * w, r1 = top + (fy < h ? fy : h - 1) * w;
      add(i, px[r0 + x0]!, px[r0 + x1]!, px[r1 + x0]!, px[r1 + x1]!, ((x - fx) * 256) | 0, ((y - fy) * 256) | 0, share);
    }
  }
}
/** Fills points from squares, `across` of them round the Earth, as far as `worth` says for their slant. Squares that
 *  aren't here are noted in `need` from `at`, where `want` has one of `bit`. 679 points don't halve evenly, so a place
 *  in a smaller size is counted in points of the full one, or the ground would drift. */
function fromSquares(all: (Ground | null)[], across: number, worth: Float32Array, lows: Uint8Array, parts: Float32Array, need: Uint8Array, at: number, want: Uint8Array | null, from: number, to: number): void {
  const down = across >> 1, E = east, S = south;
  for (let i = from; i < to; i++) {
    const s = slant[i]!, much = (worth[s]! * left[i]! + 0.5) | 0;
    if (!much) continue;
    const a = E[i]! * across, b = S[i]! * down, ca = a >= across ? across - 1 : a | 0, cb = b >= down ? down - 1 : b | 0, square = cb * across + ca, g = all[square];
    if (!g) { if (!want || want[square]! & 1) need[at + square] = 1; continue; }
    left[i]! -= much;
    const low = lows[s]!, part = (parts[s]! * much + 0.5) | 0, px = g.px, u = (a - ca) * SIDE + EDGE, v = (b - cb) * SIDE + EDGE;
    for (let n = 0; n < 2; n++) {
      const share = n ? part : much - part;
      if (!share) continue;
      const level = low + n, w = FULL >> level, k = 1 / (1 << level), x = u * k - 0.5, y = v * k - 0.5, x0 = x < 0 ? 0 : x >= w - 1 ? w - 2 : x | 0, y0 = y < 0 ? 0 : y >= w - 1 ? w - 2 : y | 0, o = g.at[level]! + y0 * w + x0, wx = ((x - x0) * 256) | 0, wy = ((y - y0) * 256) | 0;
      add(i, px[o]!, px[o + 1]!, px[o + w]!, px[o + w + 1]!, wx < 0 ? 0 : wx > 256 ? 256 : wx, wy < 0 ? 0 : wy > 256 ? 256 : wy, share);
    }
  }
}
/** A lamp, 0 to 255, read straight between four points at (x, y). `mask` is a round picture's width less one, or 0 for a square's. */
function lampAt(px: Uint8Array, top: number, w: number, h: number, mask: number, x: number, y: number): number {
  const fx = (x + 1) | 0, fy = (y + 1) | 0, x0 = mask ? (fx - 1) & mask : fx > 0 ? (fx < w ? fx - 1 : w - 1) : 0, x1 = mask ? fx & mask : fx < w ? fx : w - 1, r0 = top + (fy > 0 ? (fy < h ? fy - 1 : h - 1) : 0) * w, r1 = top + (fy < h ? fy : h - 1) * w;
  const a = px[r0 + x0]!, c = px[r1 + x0]!, tx = x + 1 - fx, one = a + (px[r0 + x1]! - a) * tx;
  return one + (c + (px[r1 + x1]! - c) * tx - one) * (y + 1 - fy);
}
/** The same at full size, smooth between the points: close in, the straight way shows as small diamonds round every
 *  town. Most of the Earth is dark, and costs nothing. */
function lampNear(l: Lamps, w: number, h: number, mask: number, x: number, y: number): number {
  const fx = Math.floor(x), fy = Math.floor(y), cx = mask ? fx & mask : fx < 0 ? 0 : fx, cy = fy < 0 ? 0 : fy;
  if (!l.lit[(cy >> 4) * l.across + (cx >> 4)]) return 0;
  const a = (((x - fx) * 256) | 0) * 4, b = (((y - fy) * 256) | 0) * 4, px = l.px, x0 = mask ? (cx - 1) & mask : cx > 0 ? cx - 1 : 0, x2 = mask ? (cx + 1) & mask : cx + 1 < w ? cx + 1 : w - 1, x3 = mask ? (cx + 2) & mask : cx + 2 < w ? cx + 2 : w - 1;
  const a0 = curve[a]!, a1 = curve[a + 1]!, a2 = curve[a + 2]!, a3 = curve[a + 3]!;
  let out = 0;
  for (let n = 0; n < 4; n++) { const at = cy - 1 + n, r = (at < 0 ? 0 : at < h ? at : h - 1) * w; out += curve[b + n]! * (a0 * px[r + x0]! + a1 * px[r + cx]! + a2 * px[r + x2]! + a3 * px[r + x3]!); }
  return out;
}
/** The lamps of each point where it is dark enough for them, before dusk dims them. */
function light(l: Lamps, all: (Lamps | null)[], t: Slants, need: Uint8Array, want: Uint8Array, from: number, to: number): void {
  const E = east, S = south, out = lampRow;
  for (let i = from; i < to; i++) {
    const s = slant[i]!;
    out[i] = 0;
    if (!(lampOn[height[i]!]! > 0 && t.lamp[s]! > 0)) continue;
    const u = E[i]!, v = S[i]!, w = t.worth[s]!, near = t.lampNear[s]!;
    let above: Lamps | null = null, x = 0, y = 0, lamp = 0;
    if (w > 0) {
      const a = u * CLOSE_ACROSS, b = v * CLOSE_DOWN, ca = a >= CLOSE_ACROSS ? CLOSE_ACROSS - 1 : a | 0, cb = b >= CLOSE_DOWN ? CLOSE_DOWN - 1 : b | 0, square = cb * CLOSE_ACROSS + ca;
      above = all[square]!; x = (a - ca) * SIDE + EDGE; y = (b - cb) * SIDE + EDGE;
      if (!above && want[square]! & 2) need[BRIGHT + square] = 1;
    }
    if (!above || w < 1) {
      if (near < 1) {
        const low = t.lampLow[s]!, f = t.lampPart[s]!, W = LIGHTS >> low, n = W >> 1;
        lamp = lampAt(l.px, l.at[low]!, W, n, W - 1, u * W - 0.5, v * n - 0.5);
        if (f > 0) lamp += (lampAt(l.px, l.at[low + 1]!, n, n >> 1, n - 1, u * n - 0.5, v * (n >> 1) - 0.5) - lamp) * f;
      }
      if (near > 0) { const town = lampNear(l, LIGHTS, LIGHTS >> 1, LIGHTS - 1, u * LIGHTS - 0.5, v * (LIGHTS >> 1) - 0.5); lamp += (town * (0.6 + (0.55 / 255) * town) - lamp) * near; }
    }
    if (above) {
      let town = 0;
      if (t.closeUp[s]) town = lampNear(above, FULL, FULL, 0, x - 0.5, y - 0.5);
      else if (above.lit[((y | 0) >> 4) * above.across + ((x | 0) >> 4)]) {
        const low = t.brightLow[s]!, f = t.brightPart[s]!, k = 1 / (1 << low), W = FULL >> low, n = FULL >> (low + 1);
        town = lampAt(above.px, above.at[low]!, W, W, 0, x * k - 0.5, y * k - 0.5);
        if (f > 0) town += (lampAt(above.px, above.at[low + 1]!, n, n, 0, x * k * 0.5 - 0.5, y * k * 0.5 - 0.5) - town) * f;
        // Seen from further off, small towns run together: lifted, so that they don't go out.
        if (t.lift[s]) town = 255 * lift[t.lift[s]! * 1025 + ((town * (1024 / 255) + 0.5) | 0)]!;
      }
      lamp += (town - lamp) * w;
    }
    out[i] = lamp;
  }
}
/** Sunlight, dusk, lamps, the glint on the sea and the air in front of it all. */
function shade(t: Slants, lamps: boolean, from: number, to: number): void {
  for (let i = from, n = from * 4; i < to; i++, n += 4) {
    const s = slant[i]!, h = height[i]!, r0 = red[i]! * (1 / 65536), g0 = green[i]! * (1 / 65536), b0 = blue[i]! * (1 / 65536), shine = thrown[i]!;
    let R = r0 * gainR[h]! + darkR[h]!, G = g0 * gainG[h]! + darkG[h]!, B = b0 * gainB[h]! + darkB[h]!;
    if (lamps && lampRow[i]! > 0) {
      let lamp = lampRow[i]! * (1.35 / 255); lamp = (lamp > 1.1 ? 1.1 : lamp) * lampOn[h]! * t.lamp[s]!;
      const hot = lamp * lamp * lamp; R += 255 * lamp; G += 255 * (0.72 * lamp + 0.18 * hot); B += 255 * (0.4 * lamp + 0.32 * hot);
    }
    if (shine && glintOn[h]! > 0) {
      const much = ease(5.1, 12.75, b0 - r0) * (1 - ease(51, 76.5, r0)) * glintOn[h]! * glint[shine]!;
      R += much; G += 0.93 * much; B += 0.8 * much;
    }
    const air = t.air[s]! * airLit[h]!, rim = t.rim[s]!;
    line[n] = R + (airR[h]! - R) * air + 0.04 * rim; line[n + 1] = G + (airG[h]! - G) * air + 0.072 * rim; line[n + 2] = B + (airB[h]! - B) * air + 0.136 * rim; line[n + 3] = 1;
  }
}

/** Draws rows `from` to `to` of a part into `out` (four numbers a point, red first) and notes in `need` the
 *  squares that would have made it sharper. */
export function drawGlobe(look: Look, atlas: Atlas, part: Part, from: number, to: number, out: Int32Array, need: Uint8Array): void {
  const { turn: m, sun, star, r } = look, W = part.w, sx = look.pw / look.w, sy = look.ph / look.h, scale = Math.sqrt((look.w * look.h) / (look.pw * look.ph)), lit = look.lit && atlas.lamps !== null;
  if (!W) return;
  const key = [r, scale, look.near, lit, look.moving].join();
  if (kept?.key !== key) kept = { key, t: slants(r, scale, look.near, lit, look.moving) };
  rowFor(W);
  const t = kept.t, edge = 1.5 / (r * scale), dx = sx / r, x0 = ((part.x + 0.5) * sx - look.x) / r, seen = (i: number) => m[i]! * sun[0] + m[i + 1]! * sun[1] + m[i + 2]! * sun[2], hx = seen(0), hy = seen(3), hz = seen(6), hl = Math.hypot(hx, hy, hz + 1.0001), stand: Stand = { m, hx, hy, hz, gx: hx / hl, gy: hy / hl, gz: (hz + 1.0001) / hl };
  /** The first point of a row that is at most `far` from the middle, and the one after the last. */
  const first = (far: number, py: number) => (far > Math.abs(py) ? Math.min(W, Math.max(0, Math.ceil((-Math.sqrt(far * far - py * py) - x0) / dx))) : 0), last = (far: number, py: number) => (far > Math.abs(py) ? Math.min(W, Math.max(0, Math.floor((Math.sqrt(far * far - py * py) - x0) / dx) + 1)) : 0);
  for (let row = from; row < to; row++) {
    const py = (look.y - (part.y + row + 0.5) * sy) / r, a = first(1 + edge, py), b = last(1 + edge, py);
    line.fill(0, 0, W * 4);
    if (b > a) {
      find(stand, x0, dx, py, a, b);
      red.fill(0, a, b); green.fill(0, a, b); blue.fill(0, a, b); left.fill(256, a, b);
      // The sharpest picture there is for each point, eased into the next one where it is hardly worth it.
      if (t.close) fromSquares(atlas.close, CLOSE_ACROSS, t.worth, t.closeLow, t.closePart, need, CLOSE, look.worth, a, b);
      if (look.near) fromSquares(atlas.sharp, SHARP_ACROSS, t.sharp, t.sharpLow, t.sharpPart, need, 0, null, a, b);
      fromWhole(atlas.whole, t, a, b);
      if (lit) light(atlas.lamps!, atlas.bright, t, need, look.worth, a, b);
      shade(t, lit, a, b);
    }
    // The Earth's edge, and a thin line of air round it, bright where the sun reaches it. Inside there is none.
    const o = first(1 + AIR, py), p = last(1 + AIR, py), c = first(1 - edge, py), d = last(1 - edge, py);
    for (let i = o, n = o * 4; i < p; i++, n += 4) {
      if (i === c && d > c) { i = d; n = i * 4; if (i >= p) break; }
      const px = x0 + i * dx, far = Math.sqrt(px * px + py * py), inside = 1 - ease(1 - edge, 1 + edge, far), up = Math.min(1, Math.max(-1, (px * hx + py * hy) / far)), h = ((up + 1) * toUp + 0.5) | 0, f = halo[h]! * (far > 1 ? fade[Math.min(FADES, ((far - 1) * toFade + 0.5) | 0)]! : 1) * (1 - inside);
      line[n] = line[n]! * inside + airR[h]! * f; line[n + 1] = line[n + 1]! * inside + airG[h]! * f; line[n + 2] = line[n + 2]! * inside + airB[h]! * f; line[n + 3] = inside;
    }
    if (star.shows > 0) sunOver(star, x0, dx, py, W);
    pack(out, row * W, W);
  }
}
/** The sun itself, once it is past the edge of the Earth. */
function sunOver(star: Look["star"], x0: number, dx: number, py: number, w: number): void {
  const dy = py - star.y;
  for (let i = 0, n = 0; i < w; i++, n += 4) {
    const x = x0 + i * dx - star.x, far = Math.max(1e-4, Math.sqrt(x * x + dy * dy)), ray = rays[((angleOf(dy, x) / TWO_PI + 0.5) * 1024 + 0.5) | 0]!;
    const glow = 255 * (Math.min(1, 0.00095 / (far * far)) + (0.4 * Math.exp(-far * 5) + 0.14 * Math.exp(-far * 1.6)) * ray) * star.shows * (1 - 0.65 * line[n + 3]!);
    line[n]! += glow; line[n + 1]! += 0.94 * glow; line[n + 2]! += 0.82 * glow;
  }
}
/** The finished row as the canvas wants it. */
function pack(out: Int32Array, at: number, w: number): void {
  for (let i = 0, n = 0; i < w; i++, n += 4) {
    let R = line[n]!, G = line[n + 1]!, B = line[n + 2]!, A = line[n + 3]! * 255;
    if (R > 255) R = 255; if (G > 255) G = 255; if (B > 255) B = 255;
    if (A < 255) {
      // As see-through as it is dark, and the page's own space shows behind. A canvas wants the colours undimmed.
      A = Math.max(A, R, G, B);
      if (A < 0.5) { out[at + i] = 0; continue; }
      const k = 255 / A; R *= k; G *= k; B *= k;
    }
    out[at + i] = (((A + 0.5) | 0) << 24) | (((B + 0.5) | 0) << 16) | (((G + 0.5) | 0) << 8) | ((R + 0.5) | 0);
  }
}
