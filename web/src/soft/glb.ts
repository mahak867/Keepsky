// Reads one of our own plane files (public/planes, made by tools/planes/build.py) for the drawer in model.ts. Works in a
// worker, and without three.js, which a browser without a graphics chip then never has to fetch.
import type { SoftGroup, SoftMesh, SoftTexture } from "./model";

interface File_ {
  accessors: { bufferView: number; byteOffset?: number; componentType: number; count: number; type: string }[]; bufferViews: { byteOffset?: number; byteLength: number; byteStride?: number }[];
  nodes: { mesh?: number; children?: number[]; translation?: number[]; rotation?: number[]; scale?: number[]; matrix?: number[] }[]; scene?: number; scenes: { nodes: number[] }[];
  meshes: { primitives: { attributes: Record<string, number>; indices: number; material: number }[] }[]; images?: { bufferView: number; mimeType?: string }[]; textures?: { source?: number; extensions?: { EXT_texture_webp?: { source: number } } }[];
  materials: { name?: string; alphaMode?: string; pbrMetallicRoughness?: { baseColorFactor?: number[]; baseColorTexture?: { index: number }; metallicFactor?: number; roughnessFactor?: number }; extensions?: { KHR_materials_clearcoat?: { clearcoatFactor?: number; clearcoatRoughnessFactor?: number } } }[];
}
/** The numbers in a file, in place of pictures: each texture is the number of its image. */
export interface Plain extends Omit<SoftMesh, "groups"> { groups: (Omit<SoftGroup, "texture"> & { image: number | null })[]; images: Uint8Array[] }

export async function loadGlb(url: string): Promise<SoftMesh> {
  const r = await fetch(url); if (!r.ok) throw new Error(`plane ${r.status}`);
  const { groups, images, ...rest } = readGlb(await r.arrayBuffer());
  // A plane without one of its pictures still has its colours.
  const textures = await Promise.all(images.map((b) => createImageBitmap(new Blob([b as Uint8Array<ArrayBuffer>], { type: "image/webp" })).then((i) => pixels(i)).catch(() => null)));
  return { ...rest, groups: groups.map(({ image, ...g }) => ({ ...g, texture: image === null ? null : textures[image] ?? null })) };
}
export function readGlb(data: ArrayBuffer): Plain {
  const v = new DataView(data); if (v.getUint32(0, true) !== 0x46546c67) throw new Error("not a plane");
  const head = v.getUint32(12, true), f = JSON.parse(new TextDecoder().decode(new Uint8Array(data, 20, head))) as File_, start = 28 + head, view = (n: number) => { const b = f.bufferViews[n]!; return new Uint8Array(data, start + (b.byteOffset ?? 0), b.byteLength); };
  /** One list of numbers, copied out: the file packs them one after the other, or with gaps. */
  const numbers = (n: number, size: number): Float32Array | Uint32Array => {
    const a = f.accessors[n]!, b = f.bufferViews[a.bufferView]!, wide = a.componentType === 5126 || a.componentType === 5125 ? 4 : a.componentType === 5123 ? 2 : 1, step = b.byteStride ?? wide * size, from = start + (b.byteOffset ?? 0) + (a.byteOffset ?? 0), out = a.componentType === 5126 ? new Float32Array(a.count * size) : new Uint32Array(a.count * size);
    for (let i = 0; i < a.count; i++) for (let k = 0; k < size; k++) { const at = from + i * step + k * wide; out[i * size + k] = wide === 2 ? v.getUint16(at, true) : wide === 1 ? v.getUint8(at) : a.componentType === 5126 ? v.getFloat32(at, true) : v.getUint32(at, true); }
    return out;
  };
  const found: { at: number[]; part: File_["meshes"][number]["primitives"][number] }[] = [];
  const walk = (n: number, above: number[]) => { const node = f.nodes[n]!, at = times(above, node.matrix ?? placed(node.translation ?? [0, 0, 0], node.rotation ?? [0, 0, 0, 1], node.scale ?? [1, 1, 1])); if (node.mesh !== undefined) for (const part of f.meshes[node.mesh]!.primitives) found.push({ at, part }); node.children?.forEach((c) => walk(c, at)); };
  f.scenes[f.scene ?? 0]!.nodes.forEach((n) => walk(n, [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]));
  let points = 0, corners = 0; for (const { part } of found) { points += f.accessors[part.attributes["POSITION"]!]!.count; corners += f.accessors[part.indices]!.count; }
  const positions = new Float32Array(points * 3), normals = new Float32Array(points * 3), uvs = new Float32Array(points * 2), indices = new Uint32Array(corners), groups: Plain["groups"] = []; let p = 0, c = 0;
  for (const { at: m, part } of found) {
    const at = numbers(part.attributes["POSITION"]!, 3), n = numbers(part.attributes["NORMAL"]!, 3), ix = numbers(part.indices, 1), uv = part.attributes["TEXCOORD_0"], mat = f.materials[part.material]!, paint = mat.pbrMetallicRoughness ?? {}, coat = mat.extensions?.KHR_materials_clearcoat, colour = paint.baseColorFactor ?? [1, 1, 1, 1], tex = paint.baseColorTexture === undefined ? undefined : f.textures?.[paint.baseColorTexture.index];
    if (uv !== undefined) uvs.set(numbers(uv, 2), p * 2);
    for (let i = 0; i < at.length; i += 3) for (let k = 0; k < 3; k++) { positions[p * 3 + i + k] = m[k]! * at[i]! + m[4 + k]! * at[i + 1]! + m[8 + k]! * at[i + 2]! + m[12 + k]!; normals[p * 3 + i + k] = m[k]! * n[i]! + m[4 + k]! * n[i + 1]! + m[8 + k]! * n[i + 2]!; }
    for (let i = 0; i < ix.length; i++) indices[c + i] = ix[i]! + p;
    groups.push({ name: mat.name ?? "", start: c, count: ix.length, colour: [colour[0]!, colour[1]!, colour[2]!], opacity: mat.alphaMode === "BLEND" ? colour[3] ?? 1 : 1, roughness: paint.roughnessFactor ?? 1, metalness: paint.metallicFactor ?? 1, coat: coat?.clearcoatFactor ?? 0, coatRoughness: coat?.clearcoatRoughnessFactor ?? 0, image: tex ? tex.extensions?.EXT_texture_webp?.source ?? tex.source ?? null : null });
    p += at.length / 3; c += ix.length;
  }
  return { positions, normals, uvs, indices, groups, ...ball(positions), images: (f.images ?? []).map((i) => view(i.bufferView)) };
}
const times = (a: number[], b: number[]) => Array.from({ length: 16 }, (_, i) => { const c = i >> 2, r = i & 3; return a[r]! * b[c * 4]! + a[r + 4]! * b[c * 4 + 1]! + a[r + 8]! * b[c * 4 + 2]! + a[r + 12]! * b[c * 4 + 3]!; });
function placed(t: number[], q: number[], s: number[]): number[] {
  const [x = 0, y = 0, z = 0, w = 1] = q, [a = 1, b = 1, c = 1] = s;
  return [(1 - 2 * (y * y + z * z)) * a, 2 * (x * y + z * w) * a, 2 * (x * z - y * w) * a, 0, 2 * (x * y - z * w) * b, (1 - 2 * (x * x + z * z)) * b, 2 * (y * z + x * w) * b, 0, 2 * (x * z + y * w) * c, 2 * (y * z - x * w) * c, (1 - 2 * (x * x + y * y)) * c, 0, t[0]!, t[1]!, t[2]!, 1];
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
/** A picture's own bytes, for a page or a worker, at most `most` points wide. */
export async function pixels(image: CanvasImageSource & { width: number; height: number }, most = MOST): Promise<SoftTexture> {
  const k = Math.min(1, most / Math.max(image.width, image.height)), width = Math.max(1, Math.round(image.width * k)), height = Math.max(1, Math.round(image.height * k));
  // Made smaller off the page's own thread where the browser can.
  const small = k < 1 ? await createImageBitmap(image, { resizeWidth: width, resizeHeight: height, resizeQuality: "high" }).catch(() => image) : image;
  const c = typeof OffscreenCanvas === "undefined" ? Object.assign(document.createElement("canvas"), { width, height }) : new OffscreenCanvas(width, height), g = c.getContext("2d", { willReadFrequently: true }) as OffscreenCanvasRenderingContext2D | CanvasRenderingContext2D | null; if (!g) throw new Error("canvas");
  g.drawImage(small, 0, 0, width, height); return { width, height, data: g.getImageData(0, 0, width, height).data };
}
