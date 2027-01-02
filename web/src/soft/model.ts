// Draws a plane without a graphics chip: a triangle drawer with a depth buffer that works out paint, metal and light the
// way three.js does (GGX highlights, a clear coat, the surroundings mirrored), so that both pictures match. Only plain
// arrays go in and come out and three.js is not needed, so it runs in a worker.
export type V3 = [number, number, number];
/** Colours as sRGB bytes, four to a pixel; sides are powers of two and the picture repeats. */
export interface SoftTexture { width: number; height: number; data: Uint8ClampedArray }
/** A run of `indices` with one paint. `colour` is linear, and multiplies the texture. `coat` is a layer of clear varnish. */
export interface SoftGroup { /** The name of the material. */ name: string; start: number; count: number; colour: V3; roughness: number; metalness: number; opacity: number; coat: number; coatRoughness: number; texture: SoftTexture | null }
/** Everything in it can be sent to a worker as it is. `centre` and `radius`: the ball that holds it all. */
export interface SoftMesh { positions: Float32Array; normals: Float32Array; uvs: Float32Array; indices: Uint32Array; groups: SoftGroup[]; centre: V3; radius: number }
/** What a mirror sees all round, ready for a surface of any roughness: see `room`. */
export interface SoftRoom { levels: Level[] }
interface Level { rough: number; size: number; data: Float32Array }
/** Strengths are three's own: a light's colour times its intensity. */
export interface SoftLight {
  /** Towards the sun, in the model's own space after `model` is applied (world space). */ sun: V3; sunColour: V3;
  /** A hemisphere light: from above and from below, linear. */ sky: V3; ground: V3;
  /** What a mirror sees in a direction, linear colour, as the sky's own shader has it. `glow` is the light round the sun. It lights the paint too, as scene.environment does. */
  air?: { zenith: V3; horizon: V3; glow?: V3 } | undefined;
  /** A room of its own in place of `air`, and how strong it is. */ room?: SoftRoom | undefined; roomPower?: number | undefined;
  exposure: number;
  /** A weaker second sun, without a shadow. */ second?: { sun: V3; sunColour: V3 } | undefined;
  /** The plane's own shadow on itself, from `castShade`. */ shade?: Shade | undefined;
  /** "neutral" as in the sky and on the map, "film" (ACES) as in the studio, "plain" for light left as it is, as the sky has it behind wet glass. */ tone?: "neutral" | "film" | "plain" | undefined;
  /** Mixed into the finished colour between these distances. `colour` is 0 to 255. */ fog?: { near: number; far: number; colour: V3 } | undefined;
}
/** How many points of each pixel are looked at: 4 is as good as the 3D chip's own edges, 8 for a still picture, 2 while it moves. */
export type Finish = 2 | 4 | 8;

const clamp = (x: number) => (x < 0 ? 0 : x > 1 ? 1 : x), unit = (a: V3): V3 => { const l = Math.hypot(...a) || 1; return [a[0] / l, a[1] / l, a[2] / l]; };
/** sRGB byte to linear, and linear (0 to 4095) to sRGB 0 to 255. */
const LINEAR = Float32Array.from({ length: 256 }, (_, i) => { const c = i / 255; return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4; });
const CODED = Float32Array.from({ length: 4097 }, (_, i) => { const c = i / 4096; return 255 * (c <= 0.0031308 ? c * 12.92 : 1.055 * c ** (1 / 2.4) - 0.055); });

// How much of the light a surface throws back at each roughness and angle: three's own table, worked out once.
// It is kept with many steps of roughness, so that only the angle has to be worked out between two of them.
const DFG = 16, STEPS = 48, WIDE = DFG * 2 + 2; let dfg: Float32Array | null = null;
const bits = (i: number) => { let b = i; b = ((b << 16) | (b >>> 16)) >>> 0; b = (((b & 0x55555555) << 1) | ((b & 0xaaaaaaaa) >>> 1)) >>> 0; b = (((b & 0x33333333) << 2) | ((b & 0xcccccccc) >>> 2)) >>> 0; b = (((b & 0x0f0f0f0f) << 4) | ((b & 0xf0f0f0f0) >>> 4)) >>> 0; return ((((b & 0x00ff00ff) << 8) | ((b & 0xff00ff00) >>> 8)) >>> 0) / 2 ** 32; };
function table(): Float32Array {
  const t = new Float32Array(DFG * DFG * 2), n = 128;
  for (let j = 0; j < DFG; j++) for (let i = 0; i < DFG; i++) {
    const a = ((i + 0.5) / DFG) ** 2, nv = (j + 0.5) / DFG, vx = Math.sqrt(1 - nv * nv); let A = 0, B = 0;
    for (let s = 0; s < n; s++) {
      const f = 2 * Math.PI * (s + 0.5) / n, e = bits(s), c = Math.sqrt((1 - e) / (1 + (a * a - 1) * e)), hx = Math.sqrt(1 - c * c) * Math.cos(f), vh = vx * hx + nv * c, nl = 2 * vh * c - nv;
      if (nl <= 0 || vh <= 0) continue;
      const a2 = a * a, g = 2 * nl * nv / (nl * Math.sqrt(a2 + (1 - a2) * nv * nv) + nv * Math.sqrt(a2 + (1 - a2) * nl * nl)), w = g * vh / (c * nv), k = (1 - vh) ** 5;
      A += (1 - k) * w; B += k * w;
    }
    t[(j * DFG + i) * 2] = A / n; t[(j * DFG + i) * 2 + 1] = B / n;
  }
  const fine = new Float32Array(STEPS * WIDE);
  for (let i = 0; i < STEPS; i++) { const a = Math.max(0, Math.min(DFG - 1, (i / (STEPS - 1)) * DFG - 0.5)), x = Math.min(DFG - 2, a | 0), f = a - x; for (let j = 0; j <= DFG; j++) for (let k = 0; k < 2; k++) { const o = (Math.min(j, DFG - 1) * DFG + x) * 2 + k; fine[i * WIDE + j * 2 + k] = t[o]! * (1 - f) + t[o + 2]! * f; } }
  return fine;
}

// A whole round of directions folded into a square, with up in the middle. Points lie on the very edge, where two sides
// of the square are the same direction, so there is no seam.
function unfold(i: number, j: number, size: number, out: V3): void {
  const a = (i / (size - 1)) * 2 - 1, b = (j / (size - 1)) * 2 - 1; let x = a, z = b; const y = 1 - Math.abs(a) - Math.abs(b);
  if (y < 0) { x = (1 - Math.abs(b)) * (a < 0 ? -1 : 1); z = (1 - Math.abs(a)) * (b < 0 ? -1 : 1); }
  const l = Math.hypot(x, y, z); out[0] = x / l; out[1] = y / l; out[2] = z / l;
}
/** Adds `k` times what lies that way at a level of a room. */
function look(data: Float32Array, size: number, x: number, y: number, z: number, k: number, out: Float64Array): void {
  const l = 1 / (Math.abs(x) + Math.abs(y) + Math.abs(z)); let a = x * l, b = z * l;
  if (y < 0) { const c = a; a = (1 - Math.abs(b)) * (a < 0 ? -1 : 1); b = (1 - Math.abs(c)) * (b < 0 ? -1 : 1); }
  const s = (size - 1) / 2, p = (a + 1) * s, q = (b + 1) * s; let i = p | 0, j = q | 0; if (i > size - 2) i = size - 2; if (j > size - 2) j = size - 2;
  const f = p - i, g = q - j, o = (j * size + i) * 3, w = o + size * 3, a0 = (1 - f) * (1 - g) * k, a1 = f * (1 - g) * k, b0 = (1 - f) * g * k, b1 = f * g * k;
  out[0]! += data[o]! * a0 + data[o + 3]! * a1 + data[w]! * b0 + data[w + 3]! * b1;
  out[1]! += data[o + 1]! * a0 + data[o + 4]! * a1 + data[w + 1]! * b0 + data[w + 4]! * b1;
  out[2]! += data[o + 2]! * a0 + data[o + 5]! * a1 + data[w + 2]! * b0 + data[w + 5]! * b1;
}
const ROUGH = [0.05, 0.14, 0.25, 0.38, 0.55, 0.75, 1] as const;
/** Gets a room ready: what shines from every direction, and the same ever more blurred for rougher surfaces. `fine` is for
 *  rooms with sharp edges in them. */
export function room(from: (x: number, y: number, z: number, out: V3) => void, fine: boolean): SoftRoom {
  const sizes = fine ? [129, 65, 33, 33, 17, 17, 17] : [33, 33, 33, 17, 17, 9, 9], d: V3 = [0, 0, 0], c: V3 = [0, 0, 0], sum = new Float64Array(3), levels: SoftRoom["levels"] = [];
  ROUGH.forEach((rough, n) => {
    const size = sizes[n]!, data = new Float32Array(size * size * 3), a2 = rough ** 4, sharp = levels[0], count = fine ? [0, 48, 96, 160, 220, 256, 256][n]! : 64;
    // Looks towards where such a surface mostly mirrors from, for a surface seen straight on.
    const ways: number[] = []; for (let s = 0; s < count; s++) { const f = 2 * Math.PI * bits(s), e = (s + 0.5) / count, h = Math.sqrt((1 - e) / (1 + (a2 - 1) * e)), t = Math.sqrt(1 - h * h), up = 2 * h * h - 1; if (up > 0) ways.push(2 * h * t * Math.cos(f), up, 2 * h * t * Math.sin(f)); }
    for (let j = 0; j < size; j++) for (let i = 0; i < size; i++) {
      unfold(i, j, size, d); const o = (j * size + i) * 3;
      if (!sharp) {
        // The sharpest one is the room itself, a little softened.
        sum.fill(0); const e = fine ? 0.02 : 0, m = fine ? 9 : 1;
        for (let s = 0; s < m; s++) { const l = 1 / Math.hypot(d[0], d[1], d[2]); from((d[0] + ((s % 3) - 1) * e) * l, (d[1] + (s % 2 ? e : -e) * (m > 1 ? 1 : 0)) * l, (d[2] + (((s / 3) | 0) - 1) * e) * l, c); sum[0]! += c[0]; sum[1]! += c[1]; sum[2]! += c[2]; }
        for (let k = 0; k < 3; k++) data[o + k] = sum[k]! / m; continue;
      }
      const [nx, ny, nz] = d, flat = Math.abs(ny) > 0.9, tl = 1 / Math.hypot(flat ? 0 : nz, flat ? nz : 0, flat ? ny : nx), tx = flat ? 0 : nz * tl, ty = flat ? nz * tl : 0, tz = (flat ? -ny : -nx) * tl, bx = ny * tz - nz * ty, by = nz * tx - nx * tz, bz = nx * ty - ny * tx;
      sum.fill(0); let all = 0;
      for (let s = 0; s < ways.length; s += 3) { const p = ways[s]!, up = ways[s + 1]!, q = ways[s + 2]!; look(sharp.data, sharp.size, tx * p + nx * up + bx * q, ty * p + ny * up + by * q, tz * p + nz * up + bz * q, up, sum); all += up; }
      for (let k = 0; k < 3; k++) data[o + k] = sum[k]! / all;
    }
    levels.push({ rough, size, data });
  });
  return { levels };
}
/** All the light that comes from everywhere at once, the room or the sky with the hemisphere light in it: what paint gathers, and what each step of roughness mirrors. */
interface Around { key: string; room: SoftRoom | null; steps: Level[]; paint: Level }
const known: Around[] = []; const NOTHING: Level = { rough: 0, size: 3, data: new Float32Array(27) };
/** Kept for as long as the light stays the same. */
function surroundings(light: SoftLight): Around {
  const a = light.room ? undefined : light.air, g = a?.glow ?? [0, 0, 0], sun = unit(light.sun), power = light.room ? light.roomPower ?? 1 : 1, key = [...light.sky, ...light.ground, power, ...(a ? [...a.zenith, ...a.horizon, ...g, ...(a.glow ? sun : [])] : [])].map((x) => x.toFixed(3)).join(), old = known.find((k) => k.key === key && (light.room ? k.room === light.room : true));
  if (old) return old;
  const all = light.room ?? (a ? room((x, y, z, out) => { const t = 1 - (1 - Math.max(y, 0)) ** 7, s = Math.max(0, x * sun[0] + y * sun[1] + z * sun[2]), b = s ** 6 * 0.1 + s ** 48 * 0.22; for (let k = 0 as 0 | 1 | 2; k < 3; k++) out[k] = a.horizon[k]! + (a.zenith[k]! - a.horizon[k]!) * t + g[k]! * b; }, false) : null);
  const made: Around = { key, room: light.room ?? null, steps: [], paint: NOTHING }, l = all?.levels ?? [{ ...NOTHING, size: 17, data: new Float32Array(17 * 17 * 3) }], flat = (up: number) => up * 0.5 + 0.5;
  /** One step of roughness, with the hemisphere light's two colours and the soft line between them. */
  const level = (rough: number, how: (up: number) => number): Level => {
    let i = 0; while (i < l.length - 2 && rough > l[i + 1]!.rough) i++;
    const a = l[i]!, b = l[i + 1] ?? a, f = a === b ? 0 : clamp((rough - a.rough) / (b.rough - a.rough)), size = a.size, data = new Float32Array(size * size * 3), d: V3 = [0, 0, 0], c = new Float64Array(3);
    for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) { const o = (y * size + x) * 3; unfold(x, y, size, d); c.fill(0); look(a.data, size, d[0], d[1], d[2], (1 - f) * power, c); if (f) look(b.data, b.size, d[0], d[1], d[2], f * power, c); const h = how(d[1]); for (let k = 0; k < 3; k++) data[o + k] = c[k]! + (light.ground[k]! + (light.sky[k]! - light.ground[k]!) * h) / Math.PI; }
    return { rough, size, data };
  };
  made.paint = level(1, flat);
  for (let i = 1; i < STEPS; i++) { const rough = i / (STEPS - 1), t = (2 * rough * rough) / (1 + rough * rough); made.steps[i] = level(rough, (up) => up / (2 * Math.sqrt(up * up + t * t * (1 - up * up) + 1e-9)) + 0.5); }
  known.unshift(made); known.length = Math.min(known.length, 4); return made;
}

// Smaller copies of each texture, made the first time it is drawn.
export interface Mips { w: number[]; h: number[]; at: number[]; data: Uint8ClampedArray; last: number }
const mips = new WeakMap<SoftTexture, Mips>();
export function mipsOf(t: SoftTexture): Mips {
  let m = mips.get(t); if (m) return m;
  const w = [t.width], h = [t.height], at = [0]; let all = t.width * t.height * 4;
  while (w[w.length - 1]! > 1 || h[h.length - 1]! > 1) { const a = Math.max(1, w[w.length - 1]! >> 1), b = Math.max(1, h[h.length - 1]! >> 1); at.push(all); w.push(a); h.push(b); all += a * b * 4; }
  const d = new Uint8ClampedArray(all); d.set(t.data.length === t.width * t.height * 4 ? t.data : t.data.subarray(0, t.width * t.height * 4));
  for (let l = 1; l < w.length; l++) {
    const pw = w[l - 1]!, ph = h[l - 1]!, from = at[l - 1]!, sx = pw > 1 ? 4 : 0, sy = ph > 1 ? pw * 4 : 0; let o = at[l]!;
    for (let y = 0; y < h[l]!; y++) for (let x = 0; x < w[l]!; x++, o += 4) { const p = from + (y * 2 * (ph > 1 ? 1 : 0) * pw + x * (pw > 1 ? 2 : 0)) * 4; for (let k = 0; k < 3; k++) d[o + k] = CODED[((LINEAR[d[p + k]!]! + LINEAR[d[p + sx + k]!]! + LINEAR[d[p + sy + k]!]! + LINEAR[d[p + sx + sy + k]!]!) * 1024) | 0]!; d[o + 3] = 255; }
  }
  mips.set(t, (m = { w, h, at, data: d, last: w.length - 1 })); return m;
}

/** Where the points of a pixel lie across it, one on each of its lines: no two are under each other, so that nearly level
 *  and nearly upright edges both come out smooth. */
const POINTS: Record<1 | Finish, readonly number[]> = { 1: [0.5], 2: [0.25, 0.75], 4: [0.375, 0.875, 0.125, 0.625], 8: [0.5625, 0.3125, 0.8125, 0.1875, 0.9375, 0.0625, 0.6875, 0.4375] };
/** Fills triangles into a depth buffer. x counts pixels and y counts lines (`k` to a pixel); less deep wins. */
function fill(X: Float32Array, Y: Float32Array, Z: Float32Array, ix: Uint32Array, w: number, lines: number, k: 1 | Finish, deep: Float32Array, which: Int32Array | null): void {
  const off = POINTS[k], n = ix.length / 3;
  for (let t = 0; t < n; t++) {
    let a = ix[t * 3]!, b = ix[t * 3 + 1]!, c = ix[t * 3 + 2]!, s: number;
    // From the top corner down; the same edge is always walked the same way, so neighbours leave no gaps.
    if (Y[a]! > Y[b]!) { s = a; a = b; b = s; } if (Y[b]! > Y[c]!) { s = b; b = c; c = s; } if (Y[a]! > Y[b]!) { s = a; a = b; b = s; }
    const ya = Y[a]!, yb = Y[b]!, yc = Y[c]!; if (!(yc > ya) || yc < 0.5 || ya > lines) continue;
    const xa = X[a]!, xb = X[b]!, xc = X[c]!, za = Z[a]!, zb = Z[b]!, zc = Z[c]!;
    if ((xa < 0 && xb < 0 && xc < 0) || (xa > w && xb > w && xc > w)) continue;
    const area = (xb - xa) * (yc - ya) - (xc - xa) * (yb - ya); if (area === 0 || !(za + zb + zc < 1e9)) continue;
    const zx = ((zb - za) * (yc - ya) - (zc - za) * (yb - ya)) / area, zy = ((zc - za) * (xb - xa) - (zb - za) * (xc - xa)) / area, long = (xc - xa) / (yc - ya), one = yb > ya ? (xb - xa) / (yb - ya) : 0, two = yc > yb ? (xc - xb) / (yc - yb) : 0;
    let y = Math.ceil(ya - 0.5); if (y < 0) y = 0; const end = Math.min(lines - 1, Math.ceil(yc - 0.5) - 1);
    for (; y <= end; y++) {
      const at = y + 0.5, o = off[y % k]!, p = xa + (at - ya) * long, q = at < yb ? xa + (at - ya) * one : xb + (at - yb) * two;
      let l = Math.ceil((p < q ? p : q) - o), r = Math.ceil((p < q ? q : p) - o); if (l < 0) l = 0; if (r > w) r = w; if (l >= r) continue;
      let z = za + (l + o - xa) * zx + (at - ya) * zy, i = y * w + l; const last = y * w + r;
      if (which) { for (; i < last; i++, z += zx) if (z < deep[i]!) { deep[i] = z; which[i] = t; } } else for (; i < last; i++, z += zx) if (z < deep[i]!) deep[i] = z;
    }
  }
}

/** The plane as the sun sees it: how far down each ray the first thing is. `to` takes a point of the world to its place there. */
export interface Shade { size: number; deep: Float32Array; /** Three rows of four: across, along and down the ray, in squares of it. */ to: Float32Array; /** Squares to a unit of the world. */ scale: number; /** How soft its edge is, in squares. */ soft: number }
/** `soft`: how soft its edge is, in units of the world. */
export function castShade(mesh: SoftMesh, model: Float32Array, sun: V3, soft: number, size = 512): Shade {
  const [x, y, z] = unit(sun), al = Math.hypot(z, x) || 1, ax = z / al, az = -x / al, bx = y * az, by = z * ax - x * az, bz = -y * ax;
  const c = mesh.centre, m = model, cx = m[0]! * c[0] + m[4]! * c[1] + m[8]! * c[2] + m[12]!, cy = m[1]! * c[0] + m[5]! * c[1] + m[9]! * c[2] + m[13]!, cz = m[2]! * c[0] + m[6]! * c[1] + m[10]! * c[2] + m[14]!;
  const r = mesh.radius * Math.cbrt(Math.abs(turnOf(m))) * 1.02 + soft, k = size / (2 * r), to = new Float32Array([ax * k, 0, az * k, size / 2 - (ax * cx + az * cz) * k, bx * k, by * k, bz * k, size / 2 - (bx * cx + by * cy + bz * cz) * k, -x * k, -y * k, -z * k, (x * cx + y * cy + z * cz) * k]);
  const n = mesh.positions.length / 3, X = new Float32Array(n), Y = new Float32Array(n), Z = new Float32Array(n), p = mesh.positions;
  const w = new Float32Array(12); for (let i = 0; i < 3; i++) for (let j = 0; j < 4; j++) w[i * 4 + j] = to[i * 4]! * m[j * 4]! + to[i * 4 + 1]! * m[j * 4 + 1]! + to[i * 4 + 2]! * m[j * 4 + 2]! + (j === 3 ? to[i * 4 + 3]! : 0);
  for (let i = 0, o = 0; i < n; i++, o += 3) { const a = p[o]!, b = p[o + 1]!, d = p[o + 2]!; X[i] = w[0]! * a + w[1]! * b + w[2]! * d + w[3]!; Y[i] = w[4]! * a + w[5]! * b + w[6]! * d + w[7]!; Z[i] = w[8]! * a + w[9]! * b + w[10]! * d + w[11]!; }
  const deep = new Float32Array(size * size).fill(1e9); fill(X, Y, Z, mesh.indices, size, size, 1, deep, null);
  return { size, deep, to, scale: k, soft: soft * k };
}
/** How a matrix swells things, and below zero when it mirrors them. */
const turnOf = (m: Float32Array) => m[0]! * (m[5]! * m[10]! - m[6]! * m[9]!) - m[4]! * (m[1]! * m[10]! - m[2]! * m[9]!) + m[8]! * (m[1]! * m[6]! - m[2]! * m[5]!);
const RING = Float32Array.from({ length: 24 }, (_, i) => { const n = i >> 1, a = n * 2.399963, r = Math.sqrt((n + 0.5) / 12); return i & 1 ? Math.sin(a) * r : Math.cos(a) * r; });
/** The share of the sun that reaches a point, which was pushed off its own surface a little. */
function lit(s: Shade, x: number, y: number, z: number): number {
  const t = s.to, u = t[0]! * x + t[1]! * y + t[2]! * z + t[3]!, v = t[4]! * x + t[5]! * y + t[6]! * z + t[7]!, d = t[8]! * x + t[9]! * y + t[10]! * z + t[11]!, n = s.size; let sum = 0;
  for (let i = 0; i < 24; i += 2) { const p = (u + RING[i]! * s.soft) | 0, q = (v + RING[i + 1]! * s.soft) | 0; if (p < 0 || q < 0 || p >= n || q >= n || s.deep[q * n + p]! >= d) sum++; }
  return sum / 12;
}

// Room to work in, kept between pictures.
let deep = new Float32Array(0), which = new Int32Array(0), planes = new Float32Array(0), made = new Int32Array(0), sx = new Float32Array(0), sy = new Float32Array(0), sz = new Float32Array(0), sw = new Float32Array(0), world = new Float32Array(0), turned = new Float32Array(0), groupOf = new Uint8Array(0), groupsFor: SoftMesh | null = null, stamp = 0;
const ROW = 38;

/** `model` and `camera` are column-major 4x4 matrices: model to world, and world to clip space. Draws into a w by h picture
 *  with straight alpha. `into` is a picture to draw over, in place of a new empty one. */
export function drawModel(mesh: SoftMesh, model: Float32Array, camera: Float32Array, eye: V3, light: SoftLight, w: number, h: number, paint?: { livery?: V3 | undefined }, finish: Finish = 4, into?: Uint8ClampedArray): Uint8ClampedArray {
  const out = into ?? new Uint8ClampedArray(w * h * 4), P = mesh.positions, N = mesh.normals, U = mesh.uvs, ix = mesh.indices, n = P.length / 3, tris = ix.length / 3, K = finish, off = POINTS[K], m = model, c = camera;
  if (sx.length < n) { sx = new Float32Array(n); sy = new Float32Array(n); sz = new Float32Array(n); sw = new Float32Array(n); world = new Float32Array(n * 3); turned = new Float32Array(n * 3); }
  if (planes.length < tris * ROW) { planes = new Float32Array(tris * ROW); made = new Int32Array(tris); stamp = 0; }
  if (groupsFor !== mesh) { groupsFor = mesh; groupOf = new Uint8Array(tris); mesh.groups.forEach((g, i) => groupOf.fill(i, g.start / 3, (g.start + g.count) / 3)); }
  stamp++;
  // Normals turn with the inverse, so that a mirrored or stretched plane is still lit from the right side.
  const det = turnOf(m), flip = det < 0 ? -1 : 1, q = flip / Math.cbrt(Math.abs(det)) ** 2, n0 = (m[5]! * m[10]! - m[6]! * m[9]!) * q, n1 = (m[6]! * m[8]! - m[4]! * m[10]!) * q, n2 = (m[4]! * m[9]! - m[5]! * m[8]!) * q, n3 = (m[2]! * m[9]! - m[1]! * m[10]!) * q, n4 = (m[0]! * m[10]! - m[2]! * m[8]!) * q, n5 = (m[1]! * m[8]! - m[0]! * m[9]!) * q, n6 = (m[1]! * m[6]! - m[2]! * m[5]!) * q, n7 = (m[2]! * m[4]! - m[0]! * m[6]!) * q, n8 = (m[0]! * m[5]! - m[1]! * m[4]!) * q;
  let x0 = w, x1 = 0, y0 = h, y1 = 0;
  for (let i = 0, o = 0; i < n; i++, o += 3) {
    const a = P[o]!, b = P[o + 1]!, d = P[o + 2]!, x = m[0]! * a + m[4]! * b + m[8]! * d + m[12]!, y = m[1]! * a + m[5]! * b + m[9]! * d + m[13]!, z = m[2]! * a + m[6]! * b + m[10]! * d + m[14]!, v = c[3]! * x + c[7]! * y + c[11]! * z + c[15]!;
    world[o] = x; world[o + 1] = y; world[o + 2] = z; const e = N[o]!, f = N[o + 1]!, g = N[o + 2]!; turned[o] = n0 * e + n3 * f + n6 * g; turned[o + 1] = n1 * e + n4 * f + n7 * g; turned[o + 2] = n2 * e + n5 * f + n8 * g;
    // Anything behind the eye, or right at it, is left out with its triangles.
    if (v < 1e-4) { sz[i] = 1e10; sx[i] = sy[i] = 0; sw[i] = 1; continue; }
    const u = 1 / v, X = ((c[0]! * x + c[4]! * y + c[8]! * z + c[12]!) * u * 0.5 + 0.5) * w, Y = (0.5 - (c[1]! * x + c[5]! * y + c[9]! * z + c[13]!) * u * 0.5) * h;
    sx[i] = X; sy[i] = Y * K; sz[i] = (c[2]! * x + c[6]! * y + c[10]! * z + c[14]!) * u; sw[i] = u; if (X < x0) x0 = X; if (X > x1) x1 = X; if (Y < y0) y0 = Y; if (Y > y1) y1 = Y;
  }
  // Only the part of the picture that the plane is in.
  const left = Math.max(0, Math.floor(x0)), top = Math.max(0, Math.floor(y0)), W = Math.min(w, Math.ceil(x1)) - left, H = Math.min(h, Math.ceil(y1)) - top; if (W <= 0 || H <= 0) return out;
  for (let i = 0; i < n; i++) { sx[i]! -= left; sy[i]! -= top * K; }
  const cells = W * H * K; if (deep.length < cells) { deep = new Float32Array(cells); which = new Int32Array(cells); } deep.fill(1e9, 0, cells); which.fill(-1, 0, cells);
  fill(sx, sy, sz, ix, W, H * K, K, deep, which);

  // The paints with their textures, and the light, unpacked once.
  const groups = mesh.groups.map((g) => ({ ...g, c: g.name === "livery" && paint?.livery ? paint.livery : g.colour, mips: g.texture ? mipsOf(g.texture) : null })), sun = unit(light.sun), sun2 = light.second ? unit(light.second.sun) : null, sunC = light.sunColour, sunC2 = light.second?.sunColour, around = surroundings(light), gather = around.paint, film = light.tone === "film", asIs = light.tone === "plain", fog = light.fog, shade = light.shade, push = shade ? 1.6 / shade.scale : 0;
  const d = (dfg ??= table()), got = new Float64Array(3), base = new Float64Array(3), hot = new Float64Array(3), G = new Int32Array(8), S = new Float64Array(8 * 11), ids = new Int32Array(8);

  for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
    const line = y * K * W + x; let some = 0, count = 0;
    for (let k = 0, o = line; k < K; k++, o += W) { const t = which[o]!; ids[k] = t; if (t >= 0) some++; }
    if (!some) continue;
    // Every triangle seen in this pixel once, and pieces of the same smooth surface put together.
    for (let k = 0; k < K; k++) {
      const t = ids[k]!; if (t < 0) continue;
      let many = 1, px = off[k]!, py = k + 0.5; for (let j = k + 1; j < K; j++) if (ids[j] === t) { ids[j] = -1; many++; px += off[j]!; py += j + 0.5; }
      const r = t * ROW, gi = groupOf[t]!, g = groups[gi]!; if (made[t] !== stamp) { made[t] = stamp; setUp(t, r, K, g.mips); }
      const X = x + px / many - planes[r]!, Y = y * K + py / many - planes[r + 1]!, v = 1 / (planes[r + 2]! + planes[r + 3]! * X + planes[r + 4]! * Y);
      let a = (planes[r + 5]! + planes[r + 6]! * X + planes[r + 7]! * Y) * v, b = (planes[r + 8]! + planes[r + 9]! * X + planes[r + 10]! * Y) * v, e = (planes[r + 11]! + planes[r + 12]! * X + planes[r + 13]! * Y) * v; const l = planes[r + 29]! * flip / (Math.sqrt(a * a + b * b + e * e) || 1); a *= l; b *= l; e *= l;
      let cr = g.c[0], cg = g.c[1], cb = g.c[2];
      if (g.mips) { got[0] = got[1] = got[2] = 0; const u = (planes[r + 23]! + planes[r + 24]! * X + planes[r + 25]! * Y) * v, z = (planes[r + 26]! + planes[r + 27]! * X + planes[r + 28]! * Y) * v, lod = planes[r + 30]!, i = lod | 0, f = lod - i; if (f < 0.97) pick(g.mips, i, u, z, 1 - f, got); if (f > 0.03) pick(g.mips, i + 1, u, z, f, got); cr *= got[0]; cg *= got[1]; cb *= got[2]; }
      let j = 0; while (j < count && !(G[j] === gi && (S[j * 11]! * a + S[j * 11 + 1]! * b + S[j * 11 + 2]! * e) > 0.94 * S[j * 11 + 10]!)) j++;
      const s = j * 11; if (j === count) { count++; G[j] = gi; S.fill(0, s, s + 11); }
      S[s]! += a * many; S[s + 1]! += b * many; S[s + 2]! += e * many; S[s + 3]! += (planes[r + 14]! + planes[r + 15]! * X + planes[r + 16]! * Y) * v * many; S[s + 4]! += (planes[r + 17]! + planes[r + 18]! * X + planes[r + 19]! * Y) * v * many; S[s + 5]! += (planes[r + 20]! + planes[r + 21]! * X + planes[r + 22]! * Y) * v * many; S[s + 6]! += cr * many; S[s + 7]! += cg * many; S[s + 8]! += cb * many; S[s + 9]! += planes[r + 31]! * many; S[s + 10]! += many;
    }
    let R_ = 0, G_ = 0, B_ = 0, A_ = 0;
    for (let j = 0; j < count; j++) {
      const s = j * 11, many = S[s + 10]!, g = groups[G[j]!]!, k = 1 / many; let nx = S[s]!, ny = S[s + 1]!, nz = S[s + 2]!; const nl_ = 1 / (Math.sqrt(nx * nx + ny * ny + nz * nz) || 1); nx *= nl_; ny *= nl_; nz *= nl_;
      const wx = S[s + 3]! * k, wy = S[s + 4]! * k, wz = S[s + 5]! * k, cr = S[s + 6]! * k, cg = S[s + 7]! * k, cb = S[s + 8]! * k, bend = S[s + 9]! * k; let vx = eye[0] - wx, vy = eye[1] - wy, vz = eye[2] - wz; const far = Math.sqrt(vx * vx + vy * vy + vz * vz); vx /= far; vy /= far; vz /= far;
      const dot = nx * vx + ny * vy + nz * vz, nv = clamp(dot), metal = g.metalness, rough = Math.min(1, Math.max(g.roughness, 0.045) + bend), coat = g.coat, varnish = Math.min(1, Math.max(g.coatRoughness, 0.045) + bend);
      const at = (rough * (STEPS - 1) + 0.5) | 0, at2 = (varnish * (STEPS - 1) + 0.5) | 0, turn = Math.max(0, nv * DFG - 0.5), tj = turn | 0, tf = turn - tj, t1 = at * WIDE + tj * 2, t2 = at2 * WIDE + tj * 2;
      // What the surface throws back in all: `bias` is the part without its own colour. Grey for paint (0.04), its own colour for metal.
      const A = d[t1]! + (d[t1 + 2]! - d[t1]!) * tf, bias = d[t1 + 1]! + (d[t1 + 3]! - d[t1 + 1]!) * tf, all = A + bias, lost = 1 - all, plain = 0.04 * A + bias, more = (plain * 0.0857143 * lost) / (1 - lost * 0.0857143), keep = (1 - plain - more) * (1 - metal);
      const met = (f: number) => { const ss = f * A + bias, avg = f + (1 - f) * 0.047619; return ss + (ss * avg * lost) / (1 - lost * avg); };
      base[0] = base[1] = base[2] = 0; hot[0] = hot[1] = hot[2] = 0; got[0] = got[1] = got[2] = 0;
      const rx = 2 * dot * nx - vx, ry = 2 * dot * ny - vy, rz = 2 * dot * nz - vz, r4 = rough * rough * rough * rough, l = around.steps[at]!; look(gather.data, gather.size, nx, ny, nz, 1, base); look(l.data, l.size, rx + (nx - rx) * r4, ry + (ny - ry) * r4, rz + (nz - rz) * r4, 1, got);
      if (coat) { const v = around.steps[at2]!; look(v.data, v.size, rx, ry, rz, (d[t2]! + (d[t2 + 2]! - d[t2]!) * tf) * 0.04 + d[t2 + 1]! + (d[t2 + 3]! - d[t2 + 1]!) * tf, hot); }
      let lr = base[0]! * cr * keep + got[0]! * (metal ? (plain + more) * (1 - metal) + met(cr) * metal : plain + more), lg = base[1]! * cg * keep + got[1]! * (metal ? (plain + more) * (1 - metal) + met(cg) * metal : plain + more), lb = base[2]! * cb * keep + got[2]! * (metal ? (plain + more) * (1 - metal) + met(cb) * metal : plain + more);
      for (let i = 0; i < (sun2 ? 2 : 1); i++) {
        const to = i ? sun2! : sun, sc = i ? sunC2! : sunC, nl = nx * to[0] + ny * to[1] + nz * to[2]; if (nl <= 0 || sc[0] + sc[1] + sc[2] <= 0) continue;
        const open = i || !shade ? nl : nl * lit(shade, wx + nx * push, wy + ny * push, wz + nz * push); if (!open) continue;
        const hx = to[0] + vx, hy = to[1] + vy, hz = to[2] + vz, hl = 1 / (Math.sqrt(hx * hx + hy * hy + hz * hz) || 1), nh = clamp((nx * hx + ny * hy + nz * hz) * hl), vh = clamp((vx * hx + vy * hy + vz * hz) * hl), x1 = 1 - vh, fr = x1 * x1 * x1 * x1 * x1, grey = (0.04 + 0.96 * fr), q = rough * rough, a2 = q * q, e = nh * nh * (a2 - 1) + 1, shine = a2 / (2 * Math.PI * e * e * Math.max(1e-6, nl * Math.sqrt(a2 + (1 - a2) * nv * nv) + nv * Math.sqrt(a2 + (1 - a2) * nl * nl))), under = ((1 - metal) * (1 - grey)) / Math.PI, more_ = 1 / all - 1;
        const fr_ = 0.04 * (1 - metal) + cr * metal, fg = 0.04 * (1 - metal) + cg * metal, fb = 0.04 * (1 - metal) + cb * metal;
        lr += sc[0] * open * (cr * under + shine * (fr_ + (1 - fr_) * fr) * (1 + fr_ * more_)); lg += sc[1] * open * (cg * under + shine * (fg + (1 - fg) * fr) * (1 + fg * more_)); lb += sc[2] * open * (cb * under + shine * (fb + (1 - fb) * fr) * (1 + fb * more_));
        if (coat) { const q = varnish * varnish, a2 = q * q, e = nh * nh * (a2 - 1) + 1, t = (open * grey * a2) / (2 * Math.PI * e * e * Math.max(1e-6, nl * Math.sqrt(a2 + (1 - a2) * nv * nv) + nv * Math.sqrt(a2 + (1 - a2) * nl * nl))); hot[0]! += sc[0] * t; hot[1]! += sc[1] * t; hot[2]! += sc[2] * t; }
      }
      if (coat) { const x1 = 1 - nv, t = 1 - coat * (0.04 + 0.96 * x1 * x1 * x1 * x1 * x1); lr = lr * t + hot[0]! * coat; lg = lg * t + hot[1]! * coat; lb = lb * t + hot[2]! * coat; }
      // From light to a picture: the same curves as three's.
      if (film) {
        const e = light.exposure / 0.6; lr *= e; lg *= e; lb *= e;
        let a = 0.59719 * lr + 0.35458 * lg + 0.04823 * lb, b = 0.076 * lr + 0.90834 * lg + 0.01566 * lb, f = 0.0284 * lr + 0.13383 * lg + 0.83777 * lb;
        a = (a * (a + 0.0245786) - 0.000090537) / (a * (0.983729 * a + 0.432951) + 0.238081); b = (b * (b + 0.0245786) - 0.000090537) / (b * (0.983729 * b + 0.432951) + 0.238081); f = (f * (f + 0.0245786) - 0.000090537) / (f * (0.983729 * f + 0.432951) + 0.238081);
        lr = 1.60475 * a - 0.53108 * b - 0.07367 * f; lg = -0.10208 * a + 1.10813 * b - 0.00605 * f; lb = -0.00327 * a - 0.07276 * b + 1.07602 * f;
      } else if (!asIs) {
        lr *= light.exposure; lg *= light.exposure; lb *= light.exposure; const least = Math.min(lr, lg, lb), o = least < 0.08 ? least - 6.25 * least * least : 0.04; lr -= o; lg -= o; lb -= o; const peak = Math.max(lr, lg, lb);
        if (peak >= 0.76) { const np = 1 - 0.0576 / (peak - 0.52), t = np / peak, f = 1 / (0.15 * (peak - np) + 1); lr = lr * t * f + np * (1 - f); lg = lg * t * f + np * (1 - f); lb = lb * t * f + np * (1 - f); }
      }
      if (asIs) { lr = clamp(lr) * 255; lg = clamp(lg) * 255; lb = clamp(lb) * 255; } else { lr = CODED[(clamp(lr) * 4096 + 0.5) | 0]!; lg = CODED[(clamp(lg) * 4096 + 0.5) | 0]!; lb = CODED[(clamp(lb) * 4096 + 0.5) | 0]!; }
      if (fog) { const t = clamp((far - fog.near) / (fog.far - fog.near)), f = t * t * (3 - 2 * t); lr += (fog.colour[0] - lr) * f; lg += (fog.colour[1] - lg) * f; lb += (fog.colour[2] - lb) * f; }
      const o = many * g.opacity; R_ += lr * o; G_ += lg * o; B_ += lb * o; A_ += o;
    }
    const o = ((y + top) * w + x + left) * 4, a = A_ / K, was = out[o + 3]! / 255;
    if (was === 0) { out[o] = R_ / A_; out[o + 1] = G_ / A_; out[o + 2] = B_ / A_; out[o + 3] = a * 255; }
    else { const t = a + was * (1 - a), u = (was * (1 - a)) / t; out[o] = (R_ / K) / t + out[o]! * u; out[o + 1] = (G_ / K) / t + out[o + 1]! * u; out[o + 2] = (B_ / K) / t + out[o + 2]! * u; out[o + 3] = t * 255; }
  }
  return out;

  /** How everything runs across one triangle: 1/w, the normal, the place in the world and on the texture, each as a start and two slopes. */
  function setUp(t: number, r: number, k: number, tex: Mips | null): void {
    const a = ix[t * 3]!, b = ix[t * 3 + 1]!, e = ix[t * 3 + 2]!, xa = sx[a]!, ya = sy[a]!, x1 = sx[b]! - xa, y1 = sy[b]! - ya, x2 = sx[e]! - xa, y2 = sy[e]! - ya, area = x1 * y2 - x2 * y1, i = 1 / area, wa = sw[a]!, wb = sw[b]!, we = sw[e]!, p = planes;
    p[r] = xa; p[r + 1] = ya;
    const slope = (v0: number, v1: number, v2: number, c1: number, c2: number) => ((v1 - v0) * c1 - (v2 - v0) * c2) * i;
    const put = (o: number, va: number, vb: number, ve: number) => { const f = vb - va, g = ve - va; p[r + o] = va; p[r + o + 1] = (f * y2 - g * y1) * i; p[r + o + 2] = (g * x1 - f * x2) * i; };
    put(2, wa, wb, we); for (let j = 0; j < 3; j++) { put(5 + j * 3, turned[a * 3 + j]! * wa, turned[b * 3 + j]! * wb, turned[e * 3 + j]! * we); put(14 + j * 3, world[a * 3 + j]! * wa, world[b * 3 + j]! * wb, world[e * 3 + j]! * we); }
    // Lines count downwards here, so a front side turns the other way.
    p[r + 29] = area < 0 ? 1 : -1;
    // Where the surface bends a lot within a pixel its highlight is spread, as three does it.
    let bend = 0; for (let j = 0; j < 3; j++) bend = Math.max(bend, Math.abs(slope(turned[a * 3 + j]!, turned[b * 3 + j]!, turned[e * 3 + j]!, y2, y1)), Math.abs(slope(turned[a * 3 + j]!, turned[b * 3 + j]!, turned[e * 3 + j]!, -x2, -x1)) * k); p[r + 31] = Math.min(1, bend);
    if (!tex) return;
    const ua = U[a * 2]!, va = U[a * 2 + 1]!, ub = U[b * 2]!, vb = U[b * 2 + 1]!, ue = U[e * 2]!, ve = U[e * 2 + 1]!; put(23, ua * wa, ub * wb, ue * we); put(26, va * wa, vb * wb, ve * we);
    const tw = tex.w[0]!, th = tex.h[0]!, across = Math.hypot(slope(ua, ub, ue, y2, y1) * tw, slope(va, vb, ve, y2, y1) * th), down = Math.hypot(slope(ua, ub, ue, -x2, -x1) * tw, slope(va, vb, ve, -x2, -x1) * th) * k, lod = Math.log2(Math.max(across, down, 1e-6));
    p[r + 30] = Math.min(tex.last - 0.001, Math.max(0, lod));
  }
}
/** Adds `k` times the texture's colour there, in linear light. */
function pick(t: Mips, l: number, u: number, v: number, k: number, out: Float64Array): void {
  const w = t.w[l]!, h = t.h[l]!, d = t.data, x = u * w - 0.5, y = v * h - 0.5, i = Math.floor(x), j = Math.floor(y), f = x - i, g = y - j, a = i & (w - 1), b = (i + 1) & (w - 1), p = (j & (h - 1)) * w, q = ((j + 1) & (h - 1)) * w, o = t.at[l]!;
  const o0 = o + (p + a) * 4, o1 = o + (p + b) * 4, o2 = o + (q + a) * 4, o3 = o + (q + b) * 4, k0 = (1 - f) * (1 - g) * k, k1 = f * (1 - g) * k, k2 = (1 - f) * g * k, k3 = f * g * k;
  out[0]! += LINEAR[d[o0]!]! * k0 + LINEAR[d[o1]!]! * k1 + LINEAR[d[o2]!]! * k2 + LINEAR[d[o3]!]! * k3;
  out[1]! += LINEAR[d[o0 + 1]!]! * k0 + LINEAR[d[o1 + 1]!]! * k1 + LINEAR[d[o2 + 1]!]! * k2 + LINEAR[d[o3 + 1]!]! * k3;
  out[2]! += LINEAR[d[o0 + 2]!]! * k0 + LINEAR[d[o1 + 2]!]! * k1 + LINEAR[d[o2 + 2]!]! * k2 + LINEAR[d[o3 + 2]!]! * k3;
}
