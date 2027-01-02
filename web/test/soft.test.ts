import { describe, expect, it } from "vitest";
import { standOff } from "../src/flights/plane/look";
import { Studio } from "../src/flights/plane/studio";
import { Ball } from "../src/friends/scene/ball";
import { ball, readGlb } from "../src/soft/glb";
import { castShade, drawModel, type SoftGroup, type SoftLight, type SoftMesh, type V3 } from "../src/soft/model";
import { sight, stand } from "../src/soft/sight";

const SAME = new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]);
const paint = (colour: V3, start: number, more: Partial<SoftGroup> = {}): SoftGroup => ({ name: "paint", start, count: 6, colour, roughness: 1, metalness: 0, opacity: 1, coat: 0, coatRoughness: 0, texture: null, ...more });
/** Upright squares that face the eye, each `half` wide to either side, one behind the other. */
function squares(...list: { z: number; half: number; group: SoftGroup }[]): SoftMesh {
  const p: number[] = [], ix: number[] = []; list.forEach(({ z, half }, i) => { p.push(-half, -half, z, half, -half, z, half, half, z, -half, half, z); const o = i * 4; ix.push(o, o + 1, o + 2, o, o + 2, o + 3); });
  const positions = new Float32Array(p), n = p.length / 3; return { positions, normals: Float32Array.from({ length: n * 3 }, (_, i) => (i % 3 === 2 ? 1 : 0)), uvs: new Float32Array(n * 2), indices: new Uint32Array(ix), groups: list.map((s) => s.group), ...ball(positions) };
}
const light: SoftLight = { sun: [0, 0, 1], sunColour: [3, 3, 3], sky: [0, 0, 0], ground: [0, 0, 0], exposure: 1 };
const eye = sight([0, 0, 10], [0, 0, 0], 30, 1, 1, 50), at = (px: Uint8ClampedArray, w: number, x: number, y: number) => [...px.slice((y * w + x) * 4, (y * w + x) * 4 + 4)];

describe("the plane drawer", () => {
  it("draws what is in front, whatever the order, and leaves the rest empty", () => {
    const red = { z: 1, half: 0.5, group: paint([1, 0, 0], 0) }, blue = { z: 0, half: 1.5, group: paint([0, 0, 1], 6) };
    for (const mesh of [squares(red, blue), squares({ ...blue, group: paint([0, 0, 1], 0) }, { ...red, group: paint([1, 0, 0], 6) })]) {
      const px = drawModel(mesh, SAME, eye.camera, eye.eye, light, 64, 64), mid = at(px, 64, 32, 32), side = at(px, 64, 32, 48);
      expect(mid[0]).toBeGreaterThan(200); expect(mid[2]).toBeLessThan(90); expect(mid[3]).toBe(255); expect(side[2]).toBeGreaterThan(200); expect(at(px, 64, 1, 1)).toEqual([0, 0, 0, 0]);
    }
  });
  it("leaves no gaps between triangles, and its edges come out soft", () => {
    // A bumpy sheet, a little turned: inside it every point is full.
    const n = 24, p: number[] = [], ix: number[] = []; for (let j = 0; j <= n; j++) for (let i = 0; i <= n; i++) p.push((i / n) * 4 - 2, (j / n) * 4 - 2, Math.sin(i * 1.7 + j) * 0.1); for (let j = 0; j < n; j++) for (let i = 0; i < n; i++) { const o = j * (n + 1) + i; ix.push(o, o + 1, o + n + 2, o, o + n + 2, o + n + 1); }
    const positions = new Float32Array(p), mesh: SoftMesh = { positions, normals: Float32Array.from({ length: p.length }, (_, i) => (i % 3 === 2 ? 1 : 0)), uvs: new Float32Array((p.length / 3) * 2), indices: new Uint32Array(ix), groups: [{ ...paint([1, 1, 1], 0), count: ix.length }], ...ball(positions) };
    for (const finish of [2, 4, 8] as const) {
      const px = drawModel(mesh, stand(0.2, 0.3, 1), eye.camera, eye.eye, light, 100, 100, undefined, finish); let part = 0; for (let y = 35; y < 65; y++) for (let x = 35; x < 65; x++) expect(px[(y * 100 + x) * 4 + 3]).toBe(255);
      for (let i = 3; i < px.length; i += 4) if (px[i]! > 0 && px[i]! < 255) part++; expect(part).toBeGreaterThan(40);
    }
  });
  it("lights the side that faces the sun, also of a plane stood on its head", () => {
    const wall = squares({ z: 0, half: 1, group: paint([0.5, 0.5, 0.5], 0) }), lit = drawModel(wall, SAME, eye.camera, eye.eye, light, 32, 32), dark = drawModel(wall, SAME, eye.camera, eye.eye, { ...light, sun: [0, 0, -1] }, 32, 32), over = drawModel(wall, stand(0, 0, 1, -1), eye.camera, eye.eye, light, 32, 32);
    expect(at(lit, 32, 16, 16)[0]).toBeGreaterThan(150); expect(at(dark, 32, 16, 16)[0]).toBeLessThan(5); expect(Math.abs(at(over, 32, 16, 16)[0]! - at(lit, 32, 16, 16)[0]!)).toBeLessThan(3);
  });
  it("paints the airline's parts, and only those, in its colour", () => {
    const px = drawModel(squares({ z: 0, half: 0.6, group: paint([0, 0, 1], 0, { name: "livery" }) }, { z: -1, half: 1.6, group: paint([0, 0, 1], 6) }), SAME, eye.camera, eye.eye, light, 64, 64, { livery: [0, 1, 0] });
    expect(at(px, 64, 32, 32)[1]).toBeGreaterThan(200); expect(at(px, 64, 32, 44)[2]).toBeGreaterThan(200);
  });
  it("throws a shadow on what lies behind", () => {
    const mesh = squares({ z: 1, half: 0.4, group: paint([1, 1, 1], 0) }, { z: -1, half: 2, group: paint([1, 1, 1], 6) }), sun: V3 = [1, 0, 1], shade = castShade(mesh, SAME, sun, 0.05), open = { ...light, sun }, a = drawModel(mesh, SAME, eye.camera, eye.eye, open, 100, 100), b = drawModel(mesh, SAME, eye.camera, eye.eye, { ...open, shade }, 100, 100);
    // Two behind it, the light from the right puts the shadow two to the left.
    const x = Math.round(50 + (-2 / 11 / Math.tan(Math.PI / 12)) * 50); expect(at(a, 100, x, 50)[0]).toBeGreaterThan(150); expect(at(b, 100, x, 50)[0]).toBeLessThan(20); expect(at(b, 100, 100 - x, 50)[0]).toBe(at(a, 100, 100 - x, 50)[0]);
  });
  it("skips what is behind the eye", () => expect(drawModel(squares({ z: 20, half: 1, group: paint([1, 1, 1], 0) }), SAME, eye.camera, eye.eye, light, 16, 16).some((x) => x > 0)).toBe(false));
});

describe("a plane file", () => {
  it("is read with its places moved to where the file says, and its paint", () => {
    const at_ = new Float32Array([0, 0, 0, 1, 0, 0, 0, 1, 0]), n = new Float32Array([0, 0, 1, 0, 0, 1, 0, 0, 1]), ix = new Uint16Array([0, 1, 2, 0]), body = new Uint8Array(80); body.set(new Uint8Array(at_.buffer), 0); body.set(new Uint8Array(n.buffer), 36); body.set(new Uint8Array(ix.buffer), 72);
    const text = new TextEncoder().encode(JSON.stringify({
      scenes: [{ nodes: [1] }], nodes: [{ mesh: 0 }, { children: [0], translation: [-3, 0, 2] }], meshes: [{ primitives: [{ attributes: { POSITION: 0, NORMAL: 1 }, indices: 2, material: 0 }] }], materials: [{ name: "metal", pbrMetallicRoughness: { baseColorFactor: [0.5, 0.6, 0.7, 1], roughnessFactor: 0.2 }, extensions: { KHR_materials_clearcoat: { clearcoatFactor: 0.6 } } }],
      accessors: [{ bufferView: 0, componentType: 5126, count: 3, type: "VEC3" }, { bufferView: 0, byteOffset: 36, componentType: 5126, count: 3, type: "VEC3" }, { bufferView: 1, componentType: 5123, count: 3, type: "SCALAR" }], bufferViews: [{ byteLength: 72 }, { byteOffset: 72, byteLength: 6 }],
    })), long = Math.ceil(text.length / 4) * 4, file = new Uint8Array(28 + long + 80).fill(32), v = new DataView(file.buffer); v.setUint32(0, 0x46546c67, true); v.setUint32(12, long, true); file.set(text, 20); file.set(body, 28 + long);
    const m = readGlb(file.buffer); expect([...m.positions]).toEqual([-3, 0, 2, -2, 0, 2, -3, 1, 2]); expect([...m.normals.slice(0, 3)]).toEqual([0, 0, 1]); expect([...m.indices]).toEqual([0, 1, 2]);
    expect(m.groups[0]).toMatchObject({ name: "metal", start: 0, count: 3, metalness: 1, roughness: 0.2, coat: 0.6, image: null }); expect(() => readGlb(new ArrayBuffer(32))).toThrow();
  });
});

describe("the studio without a graphics chip", () => {
  const box = squares({ z: 0, half: 1, group: paint([1, 1, 1], 0, { name: "livery" }) }), shot = { yaw: 0, lift: 13, come: 1, w: 120, h: 60, finish: 2 } as const;
  it("fills the whole picture with the plane, its mirror image and its shadow on the floor", () => {
    const px = new Studio(box, "dark", [1, 0, 0], { kind: "stage" }).draw(shot); for (let i = 3; i < px.length; i += 4) expect(px[i]).toBe(255);
    expect(at(px, 120, 2, 2)).toEqual([0x0d, 0x16, 0x26, 255]); let red = 0; for (let i = 0; i < px.length; i += 4) if (px[i]! > 60) red++; expect(red).toBeGreaterThan(100);
  });
  it("leaves the card's own colour to be seen round the plane from above", () => {
    const px = new Studio(box, "light", [1, 0, 0], { kind: "above", sun: { left: 1, right: 0 } }).draw(shot); expect(at(px, 120, 1, 1)[3]).toBe(0); expect(px.some((x, i) => i % 4 === 3 && x === 255)).toBe(true);
  });
  it("steps back on a narrow card", () => { expect(standOff(3, 1)).toBe(12.5); expect(standOff(1.2, 1)).toBeGreaterThan(20); expect(standOff(3, 0)).toBe(17.5); });
});

describe("the comparison's globe without a graphics chip", () => {
  const plane = squares({ z: 0, half: 1, group: paint([1, 1, 1], 0) }), grey = { width: 2, height: 1, data: new Uint8ClampedArray([90, 110, 120, 255, 90, 110, 120, 255]) }, ball_ = new Ball(plane, grey, null, 1_800_000_000, 0.34), m = { t: 1.9, grown: 1, spin: 0, w: 160, h: 84, share: 1, fine: false };
  const bright = (px: Uint8ClampedArray) => { let n = 0; for (let i = 3; i < px.length; i += 4) if (px[i]!) n++; return n; };
  it("shows a solid Earth in the middle and nothing in the corners", () => { const px = ball_.draw(m); expect(at(px, 160, 80, 42)[3]).toBe(255); expect(at(px, 160, 1, 1)[3]).toBe(0); expect(at(px, 160, 158, 82)[3]).toBe(0); });
  it("adds the contrails as they grow", () => {
    const bare = bright(ball_.draw(m)); ball_.fly([{ long: 9, sink: 0.2, count: 3000 }, { long: 6, sink: 0.2, count: 2000 }]);
    const some = bright(ball_.draw({ ...m, grown: 0.3 })), all = bright(ball_.draw(m)); expect(some).toBeGreaterThan(bare); expect(all).toBeGreaterThan(some);
  });
});
