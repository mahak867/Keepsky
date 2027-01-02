// The comparison worked out without a graphics chip: the satellite Earth in the sunlight of this moment, the two planes
// and their contrails, the same pictures as Globe.ts, earth.ts and particles.ts make. Pure, so it can run in a worker.
import { subsolarPoint } from "../../core/geo";
import { drawModel, mipsOf, room, type Mips, type SoftLight, type SoftMesh, type SoftRoom, type SoftTexture, type V3 } from "../../soft/model";
import { sight, type Sight } from "../../soft/sight";
import { BLUE, DRIFT, FROM, LACQUER, LEAN, LON, PINK, placeAt, ROLL, SPEED, standOff, TIP } from "./path";

/** One picture: the time, how far the contrails have grown (0 to 1), how far it was turned by hand in degrees, its size in points, and the share of the crystals. `fine` for a picture that stays. */
export interface Moment { t: number; grown: number; spin: number; w: number; h: number; share: number; fine: boolean }
export interface Trail { long: number; sink: number; count: number }
const rad = Math.PI / 180, TAU = Math.PI * 2, clamp = (x: number) => (x < 0 ? 0 : x > 1 ? 1 : x), smooth = (a: number, b: number, x: number) => { const t = clamp((x - a) / (b - a)); return t * t * (3 - 2 * t); };
const unit = (a: V3): V3 => { const l = Math.hypot(...a) || 1; return [a[0] / l, a[1] / l, a[2] / l]; }, cross = (a: V3, b: V3): V3 => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]], dot = (a: V3, b: V3) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
const raw = (hex: number): V3 => [((hex >> 16) & 255) / 255, ((hex >> 8) & 255) / 255, (hex & 255) / 255], linear = (hex: number) => raw(hex).map((c) => (c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4)) as V3, times = (c: V3, k: number): V3 => [c[0] * k, c[1] * k, c[2] * k];

/** What the planes mirror: three's own little room of boxes and lamps, as seen from its middle. */
let lounge: SoftRoom | null = null;
function salon(): SoftRoom {
  const lamp: V3 = [0.418, 12.699, 0.3], walls = [[-0.757, 9.719, 0.717, 31.713, 28.305, 28.591]], lights = [[-16.116, 10.87, 8.208, 0.1, 2.428, 2.739, 50], [-16.109, 14.521, -8.207, 0.1, 2.425, 2.751, 50], [14.904, 8.698, -1.832, 0.15, 4.265, 6.331, 17], [-0.462, 5.39, 14.52, 4.38, 5.441, 0.088, 43], [3.235, 7.986, -12.541, 2.5, 2, 0.1, 20], [0, 16.5, 0, 1, 0.1, 1, 100]], boxes = [[-10.906, -1.491, 1.846, 2.9, 7.905, 4.8], [-5.607, -4.254, -0.758, 3.8, 1.534, 3.4], [6.167, -2.643, 7.803, 4.9, 6.285, 4.9], [-2.017, -3.482, 6.124, 2.4, 4.566, 2.4], [2.291, -4.256, -2.621, 1.8, 1.552, 1.8], [-2.193, -3.869, -5.547, 4.4, 3.487, 4]];
  return (lounge ??= room((x, y, z, out) => {
    let near = Infinity, glow = 0, side: V3 = [0, 1, 0]; const d: V3 = [x || 1e-9, y || 1e-9, z || 1e-9];
    /** Where the ray meets a box, from outside or from within. */
    const meet = (b: number[], within: boolean): boolean => { let from = -Infinity, to = Infinity, axis = 0; for (let k = 0; k < 3; k++) { const p = (b[k]! - b[k + 3]! / 2) / d[k]!, q = (b[k]! + b[k + 3]! / 2) / d[k]!, lo = Math.min(p, q), hi = Math.max(p, q); if (lo > from) { from = lo; if (!within) axis = k; } if (hi < to) { to = hi; if (within) axis = k; } } const at = within ? to : from; if (at <= 0 || from > to || at >= near) return false; near = at; side = [0, 0, 0]; side[axis] = -Math.sign(d[axis]!); return true; };
    for (const b of walls) meet(b, true); for (const b of boxes) meet(b, false); for (const b of lights) if (meet(b, false)) glow = b[6]!;
    if (!glow) { const to: V3 = [lamp[0] - x * near, lamp[1] - y * near, lamp[2] - z * near], far = Math.hypot(...to); glow = ((900 / (far * far)) * clamp(1 - (far / 28) ** 4) ** 2 * Math.max(0, dot(unit(to), side))) / Math.PI; }
    out[0] = out[1] = out[2] = glow;
  }, true));
}
/** The plane all over in one person's colour. */
function painted(m: SoftMesh, tint: number): SoftMesh {
  const c = linear(tint); return { ...m, groups: m.groups.map((g) => { const h = LACQUER[g.name]; return h ? { ...g, colour: c.map((x) => x + (1 - x) * h[0]) as V3, metalness: h[1], roughness: h[2], coat: g.coat ? 0.8 : 0, coatRoughness: 0.12 } : g; }) };
}
/** What stays the same about each crystal, `EACH` numbers to one: its place in the contrail, which engine, where it drifts to across and up, how far, whether it is dust (0) or a soft puff (1), and what its size and its shine hang on. The chances are the same at every visit as in particles.ts. */
const EACH = 9;
function crystals(who: number, count: number): Float32Array {
  const out = new Float32Array(count * EACH); let s = 7 + who; const chance = () => (s = (s * 16807) % 2147483647) / 2147483647;
  for (let i = 0; i < count; i++) { const a = chance(), b = chance(), c = chance(); out.set([(i * 0.6180339887498949) % 1, a < 0.5 ? -0.02 : 0.02, ((a * 7.13) % 1) * 2 - 1, ((b * 5.71) % 1) * 2 - 1, Math.abs(((c * 9.37) % 1) * 2 - 1) * 1.5, smooth(0.68, 0.74, c), 0.0052 + 0.009 * b ** 8, 0.5 * b ** 6, 0.075 * (0.6 + 0.8 * a)], i * EACH); } return out;
}
/** Sines from a table: close enough for a crystal, and many times quicker. */
const TURNS = 4096, PER = TURNS / TAU, SINE = Float32Array.from({ length: TURNS }, (_, i) => Math.sin(i / PER));
// Look-ups by how high the sun stands (from -1 to 1) and by how far from a crystal's middle (squared).
const UPS = 1024, AIR = new Float32Array((UPS + 1) * 3), DAY = new Float32Array(UPS + 1), BRIGHT = new Float32Array((UPS + 1) * 3), EVEN = new Float32Array(UPS + 1), LAMP = new Float32Array(UPS + 1), HALO = new Float32Array(UPS + 1), WET = new Float32Array(UPS + 1);
for (let i = 0; i <= UPS; i++) {
  const up = (i / UPS) * 2 - 1, k = smooth(-0.08, 0.2, up), low = (up - 0.04) / 0.075, warm = Math.exp(-low * low), lit = 0.72 + 0.62 * Math.max(up, 0) ** 0.7; DAY[i] = smooth(-0.07, 0.2, up); EVEN[i] = smooth(-0.22, 0.22, up); LAMP[i] = 1 - smooth(-0.12, -0.01, up); HALO[i] = 0.12 + 0.88 * smooth(-0.3, 0.3, up); WET[i] = smooth(-0.02, 0.25, up);
  [[0.98, 0.42, 0.12], [0.58, 0.68, -0.03], [0.36, 1, -0.16]].forEach(([dusk, sky, tone], c) => { AIR[i * 3 + c] = dusk! + (sky! - dusk!) * k; BRIGHT[i * 3 + c] = lit * (1 + tone! * warm); });
}
const DUST = Float32Array.from({ length: 257 }, (_, i) => 1 - smooth(0.35, 1, Math.sqrt(i / 256))), PUFF = Float32Array.from({ length: 257 }, (_, i) => Math.exp((-i / 256) * 3.4) * (1 - smooth(0.7, 1, Math.sqrt(i / 256))));

/** Everything about the Earth that stays the same while it turns, for each point of the picture that it covers. */
interface Disc { w: number; h: number; eye: Sight; far: number; at: Uint32Array; cover: Float32Array; n: Float32Array; lon: Float32Array; row: Float32Array; level: Uint8Array; edge: Float32Array; halo: Uint32Array; haloN: Float32Array; haloK: Float32Array; /** Where the Earth covers the point, and where it does so for a dozen points around. */ full: Uint8Array; inside: Uint8Array }
function disc(w: number, h: number, wide: number): Disc {
  const tall = Math.tan(11 * rad), far = standOff(w / h, tall), eye = sight([0, Math.sin(LEAN) * far, Math.cos(LEAN) * far], [0, 0, 0], 22, w / h, 1, 60, [Math.sin(TIP), Math.cos(TIP), 0]), { eye: o, ahead: F, right: R, up: U } = eye;
  const at: number[] = [], cover: number[] = [], n: number[] = [], lon: number[] = [], row: number[] = [], level: number[] = [], edge: number[] = [], halo: number[] = [], haloN: number[] = [], haloK: number[] = [], full = new Uint8Array(w * h), OUTER = 1.045;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const nx = ((x + 0.5) / w) * 2 - 1, ny = 1 - ((y + 0.5) / h) * 2, d = unit([F[0] + R[0] * nx + U[0] * ny, F[1] + R[1] * nx + U[1] * ny, F[2] + R[2] * nx + U[2] * ny]), b = -dot(o, d), miss = Math.sqrt(Math.max(0, far * far - b * b)), px = (2 * tall * b) / h; if (miss > OUTER + px) continue;
    const i = y * w + x, seen = clamp((1 - miss) / px + 0.5);
    // The thin shell of air, seen from within: brightest right at the edge of the Earth.
    if (seen < 1) { const in_ = Math.min(miss, OUTER * 0.99999), t = b + Math.sqrt(OUTER * OUTER - in_ * in_), p = unit([o[0] + d[0] * t, o[1] + d[1] * t, o[2] + d[2] * t]), back = unit([p[0] * OUTER - o[0], p[1] * OUTER - o[1], p[2] * OUTER - o[2]]); halo.push(i); haloN.push(...p); haloK.push(Math.min(1, Math.max(0, dot(p, back)) ** 2.6 * 2.4) * clamp((OUTER - miss) / px + 0.5) * (1 - seen)); }
    if (!seen) continue;
    const t = b - Math.sqrt(Math.max(0, 1 - miss * miss)), g = unit([o[0] + d[0] * t, o[1] + d[1] * t, o[2] + d[2] * t]), v = unit([o[0] - g[0], o[1] - g[1], o[2] - g[2]]), z = Math.max(0.02, dot(g, v)), lat = Math.cos(Math.asin(g[1]));
    at.push(i); cover.push(seen); full[i] = seen > 0.5 ? 1 : 0; n.push(...g); lon.push(Math.atan2(g[0], g[2]) / TAU + 0.5); row.push(0.5 - Math.asin(g[1]) / Math.PI);
    // How much of the picture falls into one point; near the edge the points lie slantwise on it.
    level.push(Math.max(0, Math.min(7, Math.round(Math.log2(((px * wide) / TAU) / Math.sqrt(z) / Math.max(0.3, Math.sqrt(lat))) - 0.15))));
    const rim = 1 - z; edge.push(rim ** 3.2 * 0.62, rim ** 4, smooth(0.05, 0.3, z));
  }
  const inside = new Uint8Array(w * h), q = Math.round(h / 25); for (let y = q; y < h - q; y++) for (let x = q; x < w - q; x++) { const i = y * w + x; inside[i] = full[i]! & full[i - q]! & full[i + q]! & full[i - q * w]! & full[i + q * w]!; }
  return { w, h, eye, far, inside, at: new Uint32Array(at), cover: new Float32Array(cover), n: new Float32Array(n), lon: new Float32Array(lon), row: new Float32Array(row), level: new Uint8Array(level), edge: new Float32Array(edge), halo: new Uint32Array(halo), haloN: new Float32Array(haloN), haloK: new Float32Array(haloK), full };
}
/** A picture of the Earth there, 0 to 1: it goes round without a seam. */
function pick(m: Mips, l: number, u: number, v: number, out: Float32Array): void {
  const w = m.w[l]!, h = m.h[l]!, d = m.data, x = (u - Math.floor(u)) * w - 0.5 + w, y = Math.max(0, Math.min(h - 1.001, v * h - 0.5)), i = x | 0, j = y | 0, f = x - i, g = y - j, a = (i % w) * 4, b = ((i + 1) % w) * 4, p = m.at[l]! + j * w * 4, q = j + 1 < h ? p + w * 4 : p, k0 = ((1 - f) * (1 - g)) / 255, k1 = (f * (1 - g)) / 255, k2 = ((1 - f) * g) / 255, k3 = (f * g) / 255;
  for (let c = 0; c < 3; c++) out[c] = d[p + a + c]! * k0 + d[p + b + c]! * k1 + d[q + a + c]! * k2 + d[q + b + c]! * k3;
}

export class Ball {
  private planes: [SoftMesh, SoftMesh]; private scale: number; private trails: (Trail & { seed: Float32Array })[] = []; private fixed: V3; /** The moving pictures' size and the sharp one's. */ private discs: Disc[] = []; private frame = new Float32Array(0); private which = new Uint8Array(0);
  /** `big`: how long a plane is drawn, in the Earth's radii. */
  constructor(plane: SoftMesh, private whole: SoftTexture, private lamps: SoftTexture | null, secs: number, private big: number) {
    this.planes = [painted(plane, PINK), painted(plane, BLUE)]; let from = Infinity, to = -Infinity; for (let i = 0; i < plane.positions.length; i += 3) { from = Math.min(from, plane.positions[i]!); to = Math.max(to, plane.positions[i]!); }
    this.scale = big / (to - from);
    const s = subsolarPoint(secs), f = s.lat * rad, l = s.lon * rad; this.fixed = [Math.cos(f) * Math.sin(l), Math.sin(f), Math.cos(f) * Math.cos(l)];
  }
  fly(trails: Trail[]): void { this.trails = trails.map((t, who) => ({ ...t, seed: crystals(who, t.count) })); }
  /** Where a plane is and how it lies, as Globe.ts has it: it leans into its turns. */
  private pose(who: 0 | 1, t: number): { at: V3; model: Float32Array } {
    const e = 0.06, spot = (s: number): V3 => { const p: V3 = [0, 0, 0]; placeAt(who, s, { set: (x, y, z) => { p[0] = x; p[1] = y; p[2] = z; } }); return p; }, p = spot(t), a = spot(t + e), b = spot(t - e), f = unit([a[0] - b[0], a[1] - b[1], a[2] - b[2]]), o = unit(p);
    const u = [0, 1, 2].map((k) => ((a[k]! + b[k]! - 2 * p[k]!) / (e * e)) * 1.5 + o[k]! * 0.55 + (k === 1 ? 0.45 : 0)) as V3, r = unit(cross(f, u)), up = cross(r, f), s = this.scale;
    return { at: p, model: new Float32Array([-f[0] * s, -f[1] * s, -f[2] * s, 0, up[0] * s, up[1] * s, up[2] * s, 0, -r[0] * s, -r[1] * s, -r[2] * s, 0, p[0], p[1], p[2], 1]) };
  }
  draw(m: Moment): Uint8ClampedArray {
    const { w, h } = m, n = w * h; let D = this.discs.find((d) => d.w === w && d.h === h); if (!D) { D = disc(w, h, this.whole.width); this.discs = [D, ...this.discs.slice(0, 1)]; }
    const lon = (LON - m.t * DRIFT - m.spin) * rad, c = Math.cos(lon), s = Math.sin(lon), F = this.fixed, sun: V3 = [c * F[0] - s * F[2], F[1], s * F[0] + c * F[2]], t = m.t + FROM, { eye: E } = D, eye = E.eye;
    if (this.frame.length !== n * 4) { this.frame = new Float32Array(n * 4); this.which = new Uint8Array(n); } const out = this.frame, which = this.which; out.fill(0); which.fill(0);
    // The planes, the further one first. The sun that lights them stands a little towards the viewer.
    const light: SoftLight = { sun: [sun[0] * 10, sun[1] * 10 + 4, sun[2] * 10 + 5], sunColour: times(linear(0xfff0d8), 2.3), sky: times(linear(0xbcd6ff), 0.4), ground: times(linear(0x17335c), 0.4), room: salon(), roomPower: 0.55, exposure: 1.02 };
    const poses = ([0, 1] as const).map((who) => { const p = this.pose(who, t), q: V3 = [p.at[0] - eye[0], p.at[1] - eye[1], p.at[2] - eye[2]]; return { who, ...p, away: dot(q, E.ahead) }; }), limb = D.far - 1 / D.far, order = [...poses].sort((a, b) => b.away - a.away);
    const put = (p: (typeof poses)[number]) => { const px = drawModel(this.planes[p.who], p.model, E.camera, eye, light, w, h, undefined, m.fine ? 8 : 2); for (let i = 3, o = 0; o < n; i += 4, o++) { const a = px[i]!; if (!a) continue; const k = a / 255, j = o * 4; for (let c = 0; c < 3; c++) out[j + c] = out[j + c]! * (1 - k) + (px[j + c]! / 255) * k; out[j + 3] = out[j + 3]! * (1 - k) + k; if (k > 0.5) which[o] = p.who + 1; } };
    for (const p of order) if (p.away > limb) put(p);
    this.earth(D, out, which, sun, lon / TAU, poses.map((p) => p.at), eye);
    for (const p of order) if (p.away <= limb) put(p);
    // The air glows round the Earth, behind whatever flies in front.
    for (let i = 0; i < D.halo.length; i++) { const o = D.halo[i]!, x = which[o]!; if (x && poses[x - 1]!.away <= limb) continue; const u = ((D.haloN[i * 3]! * sun[0] + D.haloN[i * 3 + 1]! * sun[1] + D.haloN[i * 3 + 2]! * sun[2] + 1) * (UPS / 2)) | 0, k = D.haloK[i]! * HALO[u]!, j = o * 4; out[j]! += AIR[u * 3]! * k; out[j + 1]! += AIR[u * 3 + 1]! * k; out[j + 2]! += AIR[u * 3 + 2]! * k; out[j + 3]! += k; }
    this.trails.forEach((trail, who) => this.cloud(trail, who, D, out, which, sun, t, m, limb, poses.map((p) => p.away)));
    const px = new Uint8ClampedArray(n * 4);
    // Where more light is given off than is held back (the glow of ice), the point counts as more solid, or it couldn't be kept.
    for (let i = 0; i < px.length; i += 4) { const r = out[i]!, g = out[i + 1]!, b = out[i + 2]!, a = Math.min(1, Math.max(out[i + 3]!, r, g, b)); if (a < 0.002) continue; const k = 255 / a; px[i] = r * k; px[i + 1] = g * k; px[i + 2] = b * k; px[i + 3] = a * 255; }
    return px;
  }
  private earth(D: Disc, out: Float32Array, which: Uint8Array, sun: V3, turn: number, planes: V3[], eye: V3): void {
    const whole = mipsOf(this.whole), lamps = this.lamps ? mipsOf(this.lamps) : null, more = this.lamps ? Math.max(0, Math.round(Math.log2(this.lamps.width / this.whole.width) - 0.5)) : 0, c = new Float32Array(3), night = new Float32Array(3), N = D.n, size = this.big;
    // Only a plane whose line to the sun meets the Earth throws a shadow on it.
    const shades = planes.filter((p) => { const a = dot(p, sun); return a > 0 && Math.hypot(p[0] - a * sun[0], p[1] - a * sun[1], p[2] - a * sun[2]) < 1 + size; }), half = unit([sun[0] + eye[0] / D.far, sun[1] + eye[1] / D.far, sun[2] + eye[2] / D.far]);
    for (let i = 0; i < D.at.length; i++) {
      const x = N[i * 3]!, y = N[i * 3 + 1]!, z = N[i * 3 + 2]!, up = x * sun[0] + y * sun[1] + z * sun[2], u = ((up + 1) * (UPS / 2)) | 0, where = D.lon[i]! + turn, l = Math.min(whole.last, D.level[i]!); pick(whole, l, where, D.row[i]!, c);
      const R = c[0]!, G = c[1]!, B = c[2]!, day = DAY[u]!, near = 1 - day; let shade = 1;
      if (up > 0) for (const p of shades) { const a = x - p[0], b = y - p[1], d = z - p[2], e = a * sun[0] + b * sun[1] + d * sun[2]; if (e < 0) { const f = Math.sqrt((a - e * sun[0]) ** 2 + (b - e * sun[1]) ** 2 + (d - e * sun[2]) ** 2); if (f < size * 0.62) shade = Math.min(shade, 1 - (1 - smooth(size * 0.1, size * 0.62, f)) * 0.62 * smooth(0, 0.2, up)); } }
      let r = R * BRIGHT[u * 3]! * shade * day + (R * 0.1 + 0.004) * near, g = G * BRIGHT[u * 3 + 1]! * shade * day + (G * 0.135 + 0.008) * near, b = B * BRIGHT[u * 3 + 2]! * shade * day + (B * 0.22 + 0.02) * near;
      if (lamps && LAMP[u]! > 0) { pick(lamps, Math.min(lamps.last, l + more), where, D.row[i]!, night); const k = Math.min(1.1, night[0]! * 1.5) * LAMP[u]! * D.edge[i * 3 + 2]!, q = k * k * k; r += k; g += k * 0.72 + q * 0.18; b += k * 0.4 + q * 0.32; }
      const close = x * half[0] + y * half[1] + z * half[2];
      if (close > 0.95 && B - R > 0.02) { const a = eye[0] - x, b2 = eye[1] - y, d = eye[2] - z, e = 1 / Math.sqrt(a * a + b2 * b2 + d * d), hx = sun[0] + a * e, hy = sun[1] + b2 * e, hz = sun[2] + d * e, shine = (x * hx + y * hy + z * hz) / Math.sqrt(hx * hx + hy * hy + hz * hz), k = smooth(0.02, 0.05, B - R) * (1 - smooth(0.2, 0.3, R)) * WET[u]! * 0.16 * Math.max(0, shine) ** 260; r += k; g += 0.86 * k; b += 0.62 * k; }
      const f = D.edge[i * 3]! * EVEN[u]!, e = D.edge[i * 3 + 1]!; r += (AIR[u * 3]! - r) * f + 0.04 * e; g += (AIR[u * 3 + 1]! - g) * f + 0.072 * e; b += (AIR[u * 3 + 2]! - b) * f + 0.136 * e;
      const o = D.at[i]! * 4, k = D.cover[i]!; out[o] = Math.min(1, r) * k + out[o]! * (1 - k); out[o + 1] = Math.min(1, g) * k + out[o + 1]! * (1 - k); out[o + 2] = Math.min(1, b) * k + out[o + 2]! * (1 - k); out[o + 3] = k + out[o + 3]! * (1 - k); if (k > 0.5) which[D.at[i]!] = 0;
    }
  }
  /** One contrail: each crystal is let go behind the engines, stays, spreads and swirls, and sinks a little. See particles.ts. */
  private cloud(T: Trail & { seed: Float32Array }, who: number, D: Disc, out: Float32Array, which: Uint8Array, sun: V3, now: number, m: Moment, limb: number, planes: number[]): void {
    const { w, h } = m, { eye, ahead: A, right: R, up: U } = D.eye, tall = Math.hypot(...U), across = Math.hypot(...R), rx = R[0] / (across * across), ry = R[1] / (across * across), rz = R[2] / (across * across), ux = U[0] / (tall * tall), uy = U[1] / (tall * tall), uz = U[2] / (tall * tall), px = h / (2 * tall), seed = T.seed, tint = raw(who ? BLUE : PINK), life = T.long / SPEED, wide = Math.max(0.012, T.sink * 0.24), count = Math.round(T.count * m.share), { full, inside } = D, d1 = planes[0]!, d2 = planes[1]!;
    // With fewer crystals each one counts for more, so that the contrail stays as full.
    const more = m.share < 1 ? 1 / Math.sqrt(m.share) : 1, large = Math.min(1.35, m.share < 1 ? m.share ** -0.2 : 1), M = TURNS - 1, Q = TURNS / 4, phase = who * Math.PI;
    for (let i = 0, e = 0; i < count; i++, e += EACH) {
      let age = seed[e]! + now / life; age = (age - Math.floor(age)) * life; const back = age * SPEED, share = back / T.long; if (share > m.grown || back < 0.022) continue;
      const then = now - age, turn = ROLL * then + phase, sway = 0.14 + 0.08 * SINE[(0.31 * then * PER) & M]!, st = (turn * PER) | 0, ct = SINE[(st + Q) & M]!, angle = ((SPEED * then + sway * SINE[st & M]!) * PER) | 0, r = 1.66 + 0.075 * SINE[((turn + 0.9) * PER + Q) & M]! - (T.sink * back) / TAU, ax = SINE[(angle + Q) & M]!, az = -SINE[angle & M]!; let x = r * ax, y = 0.14 * ct, z = r * az;
      const puff = seed[e + 5]!, k0 = Math.min(0.007 + 0.021 * Math.sqrt(back), wide), qx = x * 11, qy = y * 11 + age * 0.5, qz = z * 11, k = k0 * 0.55, j = seed[e + 4]! * k0, side = seed[e + 2]! * j + (back < 1.6 ? seed[e + 1]! * Math.exp(-back * 5) : 0);
      x += ax * side + SINE[((qy + 1.7 * SINE[(qz * PER) & M]!) * PER) & M]! * k; y += seed[e + 3]! * j + SINE[((qz + 1.7 * SINE[(qx * PER) & M]!) * PER) & M]! * k; z += az * side + SINE[((qx + 1.7 * SINE[(qy * PER) & M]!) * PER) & M]! * k;
      const vx = x - eye[0], vy = y - eye[1], vz = z - eye[2], away = vx * A[0] + vy * A[1] + vz * A[2], X = ((vx * rx + vy * ry + vz * rz) / away + 1) * 0.5 * w, Y = (1 - (vx * ux + vy * uy + vz * uz) / away) * 0.5 * h;
      const behind = away > limb; if (X < 0 || Y < 0 || X >= w || Y >= h || (behind && inside[((Y | 0) * w + X) | 0])) continue;
      const young = back < 1 ? back : 1, size = Math.max(1, Math.min(120, ((px * (puff < 1 ? 1 : large)) / away) * (seed[e + 6]! * (1 - puff) + (0.035 + seed[e + 8]! * Math.min(1, back * 0.5)) * puff))), fresh = back < 0.5 ? 1 - smooth(0, 0.5, back) : 0;
      let a = (back < 0.05 ? smooth(0.02, 0.05, back) : 1) * (share > 0.94 ? 1 - smooth(0.94, 1, share) : 1) * ((0.8 - 0.3 * share) * (1 - puff) + (0.17 - 0.085 * young) * puff) * Math.max(0.3, Math.min(1.35, 1 + (sway * ROLL * ct) / SPEED)) * more; if (a < 0.004) continue;
      const f = 1 / Math.sqrt(x * x + y * y + z * z), sunny = 0.62 + 0.46 * smooth(-0.35, 0.45, (x * sun[0] + y * sun[1] + z * sun[2]) * f), pale = Math.min(1, 0.06 + 0.62 * fresh + seed[e + 7]! * (1 - puff) + 0.1 * puff), cr = (tint[0] + (1 - tint[0]) * pale) * sunny, cg = (tint[1] + (1 - tint[1]) * pale) * sunny, cb = (tint[2] + (1 - tint[2]) * pale) * sunny;
      // A crystal smaller than a point of the picture is spread over the points round it, so that it doesn't flicker.
      const half = Math.max(size / 2, 0.9); if (size < 1.8) a *= (size / 1.8) ** 2; const x0 = Math.max(0, Math.ceil(X - half - 0.5)), x1 = Math.min(w - 1, Math.floor(X + half - 0.5)), y0 = Math.max(0, Math.ceil(Y - half - 0.5)), y1 = Math.min(h - 1, Math.floor(Y + half - 0.5)), q = 256 / (half * half), shape = puff > 0.5 ? PUFF : DUST;
      for (let py = y0; py <= y1; py++) {
        const dy = py + 0.5 - Y, yy = dy * dy * q; let o = py * w + x0;
        for (let p = x0; p <= x1; p++, o++) {
          const dx = p + 0.5 - X, d = (dx * dx * q + yy) | 0; if (d >= 256 || (behind && full[o])) continue; const on = which[o]!; if (on && away > (on === 1 ? d1 : d2)) continue;
          const v = a * shape[d]!; if (v < 0.004) continue; const keep = 1 - v * 0.55, t = o * 4;
          out[t] = out[t]! * keep + cr * v; out[t + 1] = out[t + 1]! * keep + cg * v; out[t + 2] = out[t + 2]! * keep + cb * v; out[t + 3] = out[t + 3]! * keep + v * 0.55;
        }
      }
    }
  }
}
