// The same two pictures as stage.ts and above.ts, worked out without a graphics chip: the plane in its studio with a
// polished floor, and the plane from above in the sun of its window side card. Pure, so it can run in a worker.
import { castShade, drawModel, room, type Finish, type Shade, type SoftLight, type SoftMesh, type SoftRoom, type V3 } from "../../soft/model";
import { sight, stand, type Sight } from "../../soft/sight";
import { LONG, LOOKS, rad, softBoxes, standOff, UP, type SunFrom } from "./look";

/** Where everything stands at one moment. `come` is 0 while the plane is still on its way in, and 1 once it is there. `w` and `h` are the picture's own points. */
export interface Shot { yaw: number; lift: number; come: number; w: number; h: number; finish: Finish }
export type Which = { kind: "stage" } | { kind: "above"; sun: SunFrom };

const linear = (hex: number): V3 => [16, 8, 0].map((s) => { const c = ((hex >> s) & 255) / 255; return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4; }) as V3, bytes = (hex: number): V3 => [(hex >> 16) & 255, (hex >> 8) & 255, hex & 255], times = (c: V3, k: number): V3 => [c[0] * k, c[1] * k, c[2] * k];
const rooms = new Map<string, SoftRoom>();
/** What the plane mirrors: from its middle, the first soft box in that direction or the studio's own wall. */
export function studioRoom(name: "dark" | "light"): SoftRoom {
  let r = rooms.get(name); if (r) return r;
  const wall = linear(LOOKS[name].studio), boxes = softBoxes(name);
  r = room((x, y, z, out) => {
    let near = Infinity; out[0] = wall[0]; out[1] = wall[1]; out[2] = wall[2]; const ix = 1 / (x || 1e-9), iy = 1 / (y || 1e-9), iz = 1 / (z || 1e-9);
    for (const [bx, by, bz, w, h, d, red, green, blue] of boxes) {
      const x0 = (bx - w / 2) * ix, x1 = (bx + w / 2) * ix, y0 = (by - h / 2) * iy, y1 = (by + h / 2) * iy, z0 = (bz - d / 2) * iz, z1 = (bz + d / 2) * iz, from = Math.max(Math.min(x0, x1), Math.min(y0, y1), Math.min(z0, z1)), to = Math.min(Math.max(x0, x1), Math.max(y0, y1), Math.max(z0, z1));
      if (from > 0 && from <= to && from < near) { near = from; out[0] = red; out[1] = green; out[2] = blue; }
    }
  }, true);
  rooms.set(name, r); return r;
}

/** One plane that can be drawn again and again. */
export class Studio {
  private size: number; private low: number; private mesh: SoftMesh;
  constructor(mesh: SoftMesh, private look: "dark" | "light", tail: V3, private which: Which) {
    let from = Infinity, to = -Infinity, low = Infinity; for (let i = 0; i < mesh.positions.length; i += 3) { from = Math.min(from, mesh.positions[i]!); to = Math.max(to, mesh.positions[i]!); low = Math.min(low, mesh.positions[i + 1]!); }
    this.size = LONG / (to - from); this.low = low * this.size;
    this.mesh = { ...mesh, groups: mesh.groups.map((g) => (g.name === "livery" ? { ...g, colour: tail } : g)) };
  }
  draw(s: Shot): Uint8ClampedArray { return this.which.kind === "above" ? this.above(s, this.which.sun) : this.stage(s); }

  private stage({ yaw, lift, come, w, h, finish }: Shot): Uint8ClampedArray {
    const look = LOOKS[this.look], floor = this.low - 0.55, at = (yaw - (1 - come) * 120) * rad, far = standOff(w / h, come), ground = bytes(look.ground);
    const eye = sight([0, Math.sin(lift * rad) * far + floor * 0.4, Math.cos(lift * rad) * far], [0, floor * 0.42, 0], 26, w / h, 0.5, 90), body = stand(at, 0, this.size), sun: V3 = [3.5, 12, 4.5];
    const light: SoftLight = { sun, sunColour: times(linear(0xfff3e2), look.sun), sky: [0, 0, 0], ground: [0, 0, 0], room: studioRoom(this.look), exposure: 1, tone: "film", fog: { near: 20, far: 46, colour: ground } };
    // The mirrored plane under the floor shows through it only a little, so it is never drawn more finely than it has to be.
    const out = new Uint8ClampedArray(w * h * 4); drawModel(this.mesh, stand(at, 0, this.size, -1, floor * 2), eye.camera, eye.eye, light, w, h, undefined, finish === 8 ? 4 : 2, out);
    for (let i = 0; i < out.length; i += 4) { const a = (out[i + 3]! / 255) * (1 - look.floor); out[i] = ground[0] + (out[i]! - ground[0]) * a; out[i + 1] = ground[1] + (out[i + 1]! - ground[1]) * a; out[i + 2] = ground[2] + (out[i + 2]! - ground[2]) * a; out[i + 3] = 255; }
    const shade = castShade(this.mesh, body, sun, 0.11, finish === 2 ? 320 : 640);
    onFloor(out, w, h, eye, shade, floor + 0.01, this.look === "dark" ? [0, 0, 0] : [7, 21, 48], look.shadow);
    return drawModel(this.mesh, body, eye.camera, eye.eye, { ...light, shade }, w, h, undefined, finish, out);
  }

  private above({ come, w, h, finish }: Shot, from: SunFrom): Uint8ClampedArray {
    const dark = this.look === "dark", aspect = w / h, far = Math.max(5.1, 5.6 / aspect) / Math.tan(11 * rad), eye = sight([0, Math.sin(UP) * far, Math.cos(UP) * far], [0, -0.2, 0.1], 22, aspect, 1, 80), most = Math.max(from.left, from.right), lamp = linear(0xffc687);
    /** The sun on one side: it rises from under the wing to where it stands. */
    const sun = (side: -1 | 0 | 1): V3 => { const high = (8 + 26 * come) * rad; return [side * Math.cos(high) * 16, Math.sin(high) * 16 + (side ? 0 : 8), side ? -2.5 : -6]; };
    const main = most ? (from.left >= from.right ? -1 : 1) : 0, less = Math.min(from.left, from.right) / (most || 1), body = stand(-90 * rad, ((from.left - from.right) / (most || 1)) * 9 * come * rad, this.size), sky = dark ? 0.35 : 0.8;
    const shade = castShade(this.mesh, body, sun(main), 0.11, finish === 2 ? 320 : 640), out = new Uint8ClampedArray(w * h * 4);
    onFloor(out, w, h, eye, shade, this.low - 1.1, dark ? [0, 0, 0] : [7, 21, 48], dark ? 0.6 : 0.26);
    return drawModel(this.mesh, body, eye.camera, eye.eye, {
      sun: sun(main), sunColour: times(lamp, main ? 6 : 4.2), second: main && less > 0 ? { sun: sun(main < 0 ? 1 : -1), sunColour: times(lamp, 6 * less) } : undefined, shade,
      sky: times(linear(0xdbe8ff), sky), ground: times(linear(0x8a93a3), sky), room: studioRoom(this.look), roomPower: dark ? 0.3 : 0.5, exposure: 1, tone: "film",
    }, w, h, undefined, finish, out);
  }
}

/** The plane's shadow on a flat floor at height `y`, with soft edges. Over what is there, or on an empty picture. */
function onFloor(out: Uint8ClampedArray, w: number, h: number, s: Sight, shade: Shade, y: number, colour: V3, strength: number): void {
  const n = shade.size, t = shade.to, r = Math.max(1, Math.round(shade.soft * 0.6)); let m = new Float32Array(n * n), b = new Float32Array(n * n); for (let i = 0; i < m.length; i++) m[i] = shade.deep[i]! < 1e8 ? 1 : 0;
  // Blurred along, then across, twice: as good as round.
  for (let pass = 0; pass < 4; pass++) { const one = pass & 1 ? n : 1, line = pass & 1 ? 1 : n; for (let j = 0; j < n; j++) { let sum = 0; const o = j * line; for (let i = -r; i < n; i++) { const add = i + r, off = i - r - 1; if (add < n) sum += m[o + add * one]!; if (off >= 0) sum -= m[o + off * one]!; if (i >= 0) b[o + i * one] = sum / (2 * r + 1); } } const k = m; m = b; b = k; }
  const { eye, right: R, up: U, ahead: F } = s;
  for (let j = 0; j < h; j++) {
    // The camera stands level, so a line of the picture is a line on the floor.
    const ny = 1 - ((j + 0.5) / h) * 2, dy = F[1] + U[1] * ny; if (dy >= -1e-4) continue;
    const far = (y - eye[1]) / dy, x0 = eye[0] + (F[0] + U[0] * ny - R[0]) * far, z0 = eye[2] + (F[2] + U[2] * ny - R[2]) * far, px = (2 * R[0] * far) / w, pz = (2 * R[2] * far) / w, ux = t[0]! * px + t[2]! * pz, vx = t[4]! * px + t[6]! * pz; let u = t[0]! * x0 + t[1]! * y + t[2]! * z0 + t[3]! + ux * 0.5 - 0.5, v = t[4]! * x0 + t[5]! * y + t[6]! * z0 + t[7]! + vx * 0.5 - 0.5;
    for (let i = 0, o = j * w * 4; i < w; i++, o += 4, u += ux, v += vx) {
      if (u < 0 || v < 0 || u >= n - 1 || v >= n - 1) continue;
      const a = u | 0, c = v | 0, f = u - a, g = v - c, p = c * n + a, k = ((m[p]! * (1 - f) + m[p + 1]! * f) * (1 - g) + (m[p + n]! * (1 - f) + m[p + n + 1]! * f) * g) * strength; if (k < 0.002) continue;
      if (out[o + 3]) { out[o] = out[o]! + (colour[0] - out[o]!) * k; out[o + 1] = out[o + 1]! + (colour[1] - out[o + 1]!) * k; out[o + 2] = out[o + 2]! + (colour[2] - out[o + 2]!) * k; }
      else { out[o] = colour[0]; out[o + 1] = colour[1]; out[o + 2] = colour[2]; out[o + 3] = k * 255; }
    }
  }
}
