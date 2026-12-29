// Loading the small 3D planes. tools/planes/build.py makes the files.
import { Box3, Mesh, MeshStandardMaterial, Vector3, type Object3D } from "three";
import { GLTFLoader } from "three/addons/loaders/GLTFLoader.js";

/** Metres from nose to tail, as the files have it. */
export interface Model { root: Object3D; length: number; /** The wider of its length and its wings. */ reach: number; /** Where its lights are: left and right wing tip, tail, and the top of its back. */ lamps: [number, number, number][] }
const ROTORS = new Set(["EC35"]);
const loading = new Map<string, Promise<Model>>();
export function loadModel(id: string): Promise<Model> {
  let p = loading.get(id);
  if (!p) {
    p = new GLTFLoader().loadAsync(`/planes/${id}.glb`).then((g) => { const b = new Box3().setFromObject(g.scene); return { root: g.scene, length: b.max.x - b.min.x, reach: Math.max(b.max.x - b.min.x, b.max.z - b.min.z), lamps: lampsOf(g.scene, id) }; });
    p.catch(() => loading.delete(id));
    loading.set(id, p);
  }
  return p;
}
/** Found on the model itself: the points furthest out to each side, the tail's end and the highest point near the middle. */
function lampsOf(root: Object3D, id: string): [number, number, number][] {
  const v = new Vector3(), left = new Vector3(), right = new Vector3(), tail = new Vector3(-1e9, 0, 0), top = new Vector3(0, -1e9, 0), b = new Box3().setFromObject(root), mid = (b.min.x + b.max.x) / 2, rotors = ROTORS.has(id);
  root.updateMatrixWorld(true);
  root.traverse((x) => {
    if (!(x instanceof Mesh)) return;
    const at = x.geometry.getAttribute("position");
    for (let i = 0; i < at.count; i++) {
      v.fromBufferAttribute(at, i).applyMatrix4(x.matrixWorld);
      if (v.z > left.z) left.copy(v); if (v.z < right.z) right.copy(v); if (v.x > tail.x) tail.copy(v);
      if (v.y > top.y && Math.abs(v.x - mid) < (b.max.x - b.min.x) * 0.08 && Math.abs(v.z) < 1.5) top.copy(v);
    }
  });
  // A helicopter's widest points are its blades, and its lights sit on the body.
  if (rotors) { left.set(mid, b.min.y + (b.max.y - b.min.y) * 0.4, 1); right.copy(left).setZ(-1); }
  return [left, right, tail, top].map((p) => [p.x, p.y, p.z]);
}
/** A copy with its own tail and engine colour. */
export function paintedCopy(m: Model, accent: number): Object3D {
  const o = m.root.clone(true);
  o.traverse((x) => {
    if (!(x instanceof Mesh)) return;
    const mat = x.material as MeshStandardMaterial;
    if (mat.name === "livery") { const own = mat.clone(); own.color.setHex(accent); x.material = own; }
    // Its windows light up on their own.
    if (mat.name === "dark") { const own = mat.clone(); own.emissive.setHex(0xffd7a1); own.emissiveIntensity = 0; x.material = own; }
  });
  return o;
}
