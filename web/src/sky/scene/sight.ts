// Where a plane's lights are, and which of them are behind its own body. No three.js and no page: it runs in a worker.
import type { SoftMesh, V3 } from "../../soft/model";
/** For each point of the model, whether something of the model is between it and the eye. `place` takes the model into the world. */
export function hidden(mesh: SoftMesh, place: Float32Array, eye: V3, points: V3[]): boolean[] {
  // The eye is brought into the model's space instead, so its points stay as they are.
  const m = place, kk = m[0]! ** 2 + m[1]! ** 2 + m[2]! ** 2 || 1, v = [eye[0] - m[12]!, eye[1] - m[13]!, eye[2] - m[14]!] as const, e = [0, 4, 8].map((o) => (m[o]! * v[0] + m[o + 1]! * v[1] + m[o + 2]! * v[2]) / kk) as V3, { positions: p, indices: ix } = mesh, out = points.map(() => false);
  // A light sits on the skin, so what is closer than this to it doesn't count.
  const skin = mesh.radius * 0.02;
  points.forEach(([x, y, z], n) => {
    let dx = e[0] - x, dy = e[1] - y, dz = e[2] - z; const l = 1 / (Math.hypot(dx, dy, dz) || 1); dx *= l; dy *= l; dz *= l;
    for (let t = 0; t < ix.length; t += 3) {
      const a = ix[t]! * 3, b = ix[t + 1]! * 3, c = ix[t + 2]! * 3, ax = p[a]!, ay = p[a + 1]!, az = p[a + 2]!, ux = p[b]! - ax, uy = p[b + 1]! - ay, uz = p[b + 2]! - az, wx = p[c]! - ax, wy = p[c + 1]! - ay, wz = p[c + 2]! - az;
      const qx = dy * wz - dz * wy, qy = dz * wx - dx * wz, qz = dx * wy - dy * wx, det = ux * qx + uy * qy + uz * qz; if (det > -1e-9 && det < 1e-9) continue;
      const i = 1 / det, sx = x - ax, sy = y - ay, sz = z - az, f = (sx * qx + sy * qy + sz * qz) * i; if (f < 0 || f > 1) continue;
      const rx = sy * uz - sz * uy, ry = sz * ux - sx * uz, rz = sx * uy - sy * ux, g = (dx * rx + dy * ry + dz * rz) * i; if (g < 0 || f + g > 1) continue;
      if ((wx * rx + wy * ry + wz * rz) * i > skin) { out[n] = true; return; }
    }
  });
  return out;
}
/** What the scene has to know of a model: metres from nose to tail, the wider of that and its wings, and its lights as in planes.ts: left and right wing tip, tail, and the top of its back. */
export interface Shape { length: number; reach: number; lamps: V3[] }
export function shapeFrom(mesh: SoftMesh, rotors: boolean): Shape {
  const p = mesh.positions, low = [1e9, 1e9, 1e9], high = [-1e9, -1e9, -1e9]; for (let i = 0; i < p.length; i++) { const k = i % 3, v = p[i]!; if (v < low[k]!) low[k] = v; if (v > high[k]!) high[k] = v; }
  const mid = (low[0]! + high[0]!) / 2, length = high[0]! - low[0]!; let left: V3 = [0, 0, 0], right: V3 = [0, 0, 0], tail: V3 = [-1e9, 0, 0], top: V3 = [0, -1e9, 0];
  for (let i = 0; i < p.length; i += 3) { const v: V3 = [p[i]!, p[i + 1]!, p[i + 2]!]; if (v[2] > left[2]) left = v; if (v[2] < right[2]) right = v; if (v[0] > tail[0]) tail = v; if (v[1] > top[1] && Math.abs(v[0] - mid) < length * 0.08 && Math.abs(v[2]) < 1.5) top = v; }
  // A helicopter's widest points are its blades, and its lights sit on the body.
  if (rotors) { const y = low[1]! + (high[1]! - low[1]!) * 0.4; left = [mid, y, 1]; right = [mid, y, -1]; }
  return { length, reach: Math.max(length, high[2]! - low[2]!), lamps: [left, right, tail, top] };
}
