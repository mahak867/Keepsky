// Loading the small 3D planes. tools/planes/build.py makes the files.
import { Box3, Mesh, MeshStandardMaterial, type Object3D } from "three";
import { GLTFLoader } from "three/addons/loaders/GLTFLoader.js";

/** Metres from nose to tail, as the files have it. */
export interface Model { root: Object3D; length: number; /** The wider of its length and its wings. */ reach: number }
const loading = new Map<string, Promise<Model>>();
export function loadModel(id: string): Promise<Model> {
  let p = loading.get(id);
  if (!p) {
    p = new GLTFLoader().loadAsync(`/planes/${id}.glb`).then((g) => { const b = new Box3().setFromObject(g.scene); return { root: g.scene, length: b.max.x - b.min.x, reach: Math.max(b.max.x - b.min.x, b.max.z - b.min.z) }; });
    p.catch(() => loading.delete(id));
    loading.set(id, p);
  }
  return p;
}
/** A copy with its own tail and engine colour. */
export function paintedCopy(m: Model, accent: number): Object3D {
  const o = m.root.clone(true);
  o.traverse((x) => {
    if (!(x instanceof Mesh)) return;
    const mat = x.material as MeshStandardMaterial;
    if (mat.name === "livery") { const own = mat.clone(); own.color.setHex(accent); x.material = own; }
  });
  return o;
}
