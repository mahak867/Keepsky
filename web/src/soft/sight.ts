// A camera for the drawer in model.ts, in the same terms as three's PerspectiveCamera. Matrices are column-major.
import type { V3 } from "./model";

export interface Sight { eye: V3; /** World to clip space. */ camera: Float32Array; /** The way to the right, up and ahead, each as far as the picture reaches at a distance of one. */ right: V3; up: V3; ahead: V3 }
const unit = (a: V3): V3 => { const l = Math.hypot(...a) || 1; return [a[0] / l, a[1] / l, a[2] / l]; }, cross = (a: V3, b: V3): V3 => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]], dot = (a: V3, b: V3) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
/** `fov`: from the top of the picture to the bottom, in degrees. */
export function sight(eye: V3, at: V3, fov: number, aspect: number, near: number, far: number, top: V3 = [0, 1, 0]): Sight {
  const f = unit([at[0] - eye[0], at[1] - eye[1], at[2] - eye[2]]), r = unit(cross(f, top)), u = cross(r, f), t = Math.tan((fov * Math.PI) / 360), sx = 1 / (t * aspect), sy = 1 / t, a = (far + near) / (near - far), b = (2 * far * near) / (near - far), er = -dot(r, eye), eu = -dot(u, eye), ef = dot(f, eye);
  return {
    eye, right: [r[0] * t * aspect, r[1] * t * aspect, r[2] * t * aspect], up: [u[0] * t, u[1] * t, u[2] * t], ahead: f,
    camera: new Float32Array([r[0] * sx, u[0] * sy, -f[0] * a, f[0], r[1] * sx, u[1] * sy, -f[1] * a, f[1], r[2] * sx, u[2] * sy, -f[2] * a, f[2], er * sx, eu * sy, ef * a + b, -ef]),
  };
}
/** Turned about the upright axis, then leaned about the line ahead (z), made `size` times as large (and upside down where `size` for y is below zero), `y` above the ground. */
export function stand(yaw: number, lean: number, size: number, flip: 1 | -1 = 1, y = 0): Float32Array {
  const c = Math.cos(yaw) * size, s = Math.sin(yaw) * size, a = Math.cos(lean), b = Math.sin(lean);
  return new Float32Array([a * c, flip * b * c, -s, 0, -b * size, flip * a * size, 0, 0, a * s, flip * b * s, c, 0, 0, y, 0, 1]);
}
