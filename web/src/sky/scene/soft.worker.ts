// Works out the sky scene's land and planes away from the page, so that the page stays quick. Several of these run at
// once for the land, and one more for the planes.
import { drawModel, type SoftLight, type SoftMesh, type V3 } from "../../soft/model";
import { loadGlb } from "../../soft/glb";
import { hidden, shapeFrom, type Shape } from "./sight";
import { Painter, type Air, type Eye, type Ground, type Patch } from "./paint";

export type Given = "far" | "near" | "high" | "lamps";
export interface PlaneJob {
  id: string; model: string; /** Model to world, and world to the small picture. */ place: Float32Array; camera: Float32Array; eye: V3; light: SoftLight; livery: V3; /** The picture in points of the whole screen. */ box: Patch; finish: 2 | 4 | 8;
  /** Kilometres off, where clouds may lie in front; 0 where they can't. */ away: number; /** Which lights to look for. */ lamps: [number, number, number][];
  shade: { box: Patch; /** Points of the screen to one of its own. */ coarse: number; x: number; z: number; turn: number; across: number; soft: number; dark: number } | null;
}
export type Ask =
  | { do: "start"; land: Ground }
  | { do: "give"; what: Given; file?: Blob; bytes?: Uint8ClampedArray<ArrayBuffer>; n?: number }
  | { do: "band"; job: number; eye: Eye; air: Air; w: number; from: number; to: number; quick: boolean }
  | { do: "load"; model: string }
  | { do: "planes"; eye: Eye; air: Air; list: PlaneJob[] };
export type Answer =
  | { got: Given } | { lacks: Given } | ({ model: string } & Shape) | { noModel: string }
  | { job: number; from: number; to: number; bytes: Uint8ClampedArray<ArrayBuffer> }
  | { plane: string; last: boolean; w: number; h: number; bytes: Uint8ClampedArray<ArrayBuffer>; hidden: boolean[]; shade: Uint8ClampedArray<ArrayBuffer> | null };

const post = (a: Answer, with_: Transferable[] = []) => (self as unknown as Worker).postMessage(a, with_);
let painter: Painter | null = null; const meshes = new Map<string, { mesh: SoftMesh; shape: Uint8Array | null }>();
/** The plane from straight above, for its shadow: 88 metres across. */
function shapeOf(m: { mesh: SoftMesh; shape: Uint8Array | null }): Uint8Array {
  if (m.shape) return m.shape; const k = 1 / 44, none: V3 = [0, 0, 0], one = new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]), down = new Float32Array([k, 0, 0, 0, 0, 0, -0.005, 0, 0, -k, 0, 0, 0, 0, 0, 1]);
  const p = drawModel(m.mesh, one, down, [0, 1000, 0], { sun: [0, 1, 0], sunColour: none, sky: none, ground: none, exposure: 1 }, 256, 256, undefined, 4); m.shape = new Uint8Array(65536); for (let i = 0; i < 65536; i++) m.shape[i] = p[i * 4 + 3]!; return m.shape;
}
/** Lays a see-through picture over another one, only where that one already is. */
function over(a: Uint8ClampedArray, b: Uint8ClampedArray): void { for (let i = 0; i < a.length; i += 4) { const k = b[i + 3]! / 255; if (k && a[i + 3]) for (let c = 0; c < 3; c++) a[i + c] = a[i + c]! + (b[i + c]! - a[i + c]!) * k; } }

self.onmessage = async ({ data: m }: MessageEvent<Ask>) => {
  if (m.do === "start") painter = new Painter(m.land);
  else if (m.do === "give") {
    try {
      let bytes = m.bytes, n = m.n ?? 0;
      if (m.file) { const p = await createImageBitmap(m.file); n = p.width; const g = new OffscreenCanvas(n, n).getContext("2d", { willReadFrequently: true })!; g.drawImage(p, 0, 0); p.close(); bytes = g.getImageData(0, 0, n, n).data as Uint8ClampedArray<ArrayBuffer>; }
      painter!.give(m.what, bytes!, n); post({ got: m.what });
    } catch { post({ lacks: m.what }); }
  } else if (m.do === "band") { const bytes = new Uint8ClampedArray(m.w * (m.to - m.from) * 4); painter!.band(m.eye, m.air, m.w, m.from, m.to, bytes, m.quick); post({ job: m.job, from: m.from, to: m.to, bytes }, [bytes.buffer]); }
  else if (m.do === "load") { try { const mesh = await loadGlb(`/planes/${m.model}.glb`); meshes.set(m.model, { mesh, shape: null }); post({ model: m.model, ...shapeFrom(mesh, m.model === "EC35") }); } catch { post({ noModel: m.model }); } }
  else m.list.forEach((p, i) => {
    const has = meshes.get(p.model)!, { box } = p, bytes = drawModel(has.mesh, p.place, p.camera, p.eye, p.light, box.w, box.h, { livery: p.livery }, p.finish) as Uint8ClampedArray<ArrayBuffer>;
    if (p.away) { const veil = painter!.veil(m.eye, m.air, box, p.away); if (veil) over(bytes, veil); }
    const s = p.shade, k = s?.coarse ?? 1, e = m.eye, shade = s && painter!.shade({ ...e, right: e.right.map((x) => x * k) as V3, down: e.down.map((x) => x * k) as V3, fine: e.fine * k }, m.air, s.box, { ...s, shape: shapeOf(has) });
    post({ plane: p.id, last: i === m.list.length - 1, w: box.w, h: box.h, bytes, hidden: hidden(has.mesh, p.place, p.eye, p.lamps), shade: shade || null }, shade ? [bytes.buffer, shade.buffer] : [bytes.buffer]);
  });
};
