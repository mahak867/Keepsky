// Takes a loaded three.js model apart into plain arrays for the drawer in model.ts, which needs no graphics chip.
import { Mesh, Matrix4, Vector3, type MeshPhysicalMaterial, type Object3D } from "three";
import type { SoftGroup, SoftMesh, SoftTexture } from "./model";

/** From a loaded model, once. Places are in the root's own space: give its matrixWorld as `model` when drawing. */
export async function softMesh(root: Object3D): Promise<SoftMesh> {
  root.updateMatrixWorld(true);
  const home = new Matrix4().copy(root.matrixWorld).invert(), parts: { mesh: Mesh; mat: MeshPhysicalMaterial }[] = []; let points = 0, corners = 0;
  root.traverse((x) => { if (x instanceof Mesh && !Array.isArray(x.material)) { parts.push({ mesh: x, mat: x.material as MeshPhysicalMaterial }); points += x.geometry.getAttribute("position").count; corners += x.geometry.index?.count ?? x.geometry.getAttribute("position").count; } });
  const positions = new Float32Array(points * 3), normals = new Float32Array(points * 3), uvs = new Float32Array(points * 2), indices = new Uint32Array(corners), groups: SoftGroup[] = [], v = new Vector3(), m = new Matrix4(), textures = new Map<unknown, Promise<SoftTexture | null>>(); let at = 0, start = 0;
  for (const { mesh, mat } of parts) {
    const g = mesh.geometry, p = g.getAttribute("position"), n = g.getAttribute("normal"), u = g.getAttribute("uv"), ix = g.index, count = ix?.count ?? p.count; m.multiplyMatrices(home, mesh.matrixWorld);
    for (let i = 0; i < p.count; i++) { v.fromBufferAttribute(p, i).applyMatrix4(m).toArray(positions, (at + i) * 3); v.fromBufferAttribute(n, i).transformDirection(m).toArray(normals, (at + i) * 3); if (u) { uvs[(at + i) * 2] = u.getX(i); uvs[(at + i) * 2 + 1] = u.getY(i); } }
    for (let i = 0; i < count; i++) indices[start + i] = at + (ix ? ix.getX(i) : i);
    const map = mat.map?.image as CanvasImageSource & { width: number; height: number } | undefined; if (map && !textures.has(map)) textures.set(map, pixels(map).catch(() => null));
    groups.push({ name: mat.name, start, count, colour: [mat.color.r, mat.color.g, mat.color.b], roughness: mat.roughness, metalness: mat.metalness, opacity: mat.transparent ? mat.opacity : 1, coat: mat.clearcoat ?? 0, coatRoughness: mat.clearcoatRoughness ?? 0, texture: (map && (await textures.get(map))) || null });
    at += p.count; start += count;
  }
  return { positions, normals, uvs, indices, groups, ...ball(positions) };
}
/** The ball that holds every point. */
export function ball(p: Float32Array): { centre: [number, number, number]; radius: number } {
  const low = [1e9, 1e9, 1e9], high = [-1e9, -1e9, -1e9]; for (let i = 0; i < p.length; i++) { const k = i % 3; low[k] = Math.min(low[k]!, p[i]!); high[k] = Math.max(high[k]!, p[i]!); }
  const centre: [number, number, number] = [(low[0]! + high[0]!) / 2, (low[1]! + high[1]!) / 2, (low[2]! + high[2]!) / 2]; let most = 0;
  for (let i = 0; i < p.length; i += 3) most = Math.max(most, Math.hypot(p[i]! - centre[0], p[i + 1]! - centre[1], p[i + 2]! - centre[2]));
  return { centre, radius: most };
}
/** Half of 2048 is plenty for a plane up to a thousand points long, and a quarter of the work. */
const MOST = 1024;
/** A picture's own bytes, for a page or a worker. */
export async function pixels(image: CanvasImageSource & { width: number; height: number }): Promise<SoftTexture> {
  const k = Math.min(1, MOST / Math.max(image.width, image.height)), width = Math.max(1, Math.round(image.width * k)), height = Math.max(1, Math.round(image.height * k));
  // Made smaller off the page's own thread where the browser can.
  const small = k < 1 ? await createImageBitmap(image, { resizeWidth: width, resizeHeight: height, resizeQuality: "high" }).catch(() => image) : image;
  const c = typeof OffscreenCanvas === "undefined" ? Object.assign(document.createElement("canvas"), { width, height }) : new OffscreenCanvas(width, height), g = c.getContext("2d", { willReadFrequently: true }) as OffscreenCanvasRenderingContext2D | CanvasRenderingContext2D | null; if (!g) throw new Error("canvas");
  g.drawImage(small, 0, 0, width, height); return { width, height, data: g.getImageData(0, 0, width, height).data };
}
