import { describe, expect, it } from "vitest";
import { lightFor } from "../src/sky/scene/light";
import { curtains, Painter, tiles, tone, type Air, type Eye } from "../src/sky/scene/paint";
import { hidden, shapeFrom } from "../src/sky/scene/sight";
import { backTo, eyeOf, lampAt, pace, planeLight } from "../src/sky/scene/soft";
import { PerspectiveCamera } from "three";
import type { SoftMesh } from "../src/soft/model";

const LAND = { top: 0.5, shift: [0, 0] as [number, number], soft: false, inner: 26 };
const air = (up: number, more: Partial<Air> = {}): Air => { const l = lightFor(up), e = (Math.max(up, 1.5) * Math.PI) / 180; return { zenith: l.zenith, horizon: l.horizon, sun: l.sun, at: [0, Math.sin(e), Math.cos(e)], power: l.power, rain: 0, fog: 0, fill: l.fill, ground: l.ground, cover: 0, night: up < -5 ? 1 : 0, drift: [0, 0], time: 0, wet: false, facing: 0, ...more }; };
/** From the south and 40 km up, as the scene opens. */
const camera = (w: number, h: number) => { const c = new PerspectiveCamera(34, w / h, 0.5, 900); c.position.set(0, 44, 76); c.lookAt(0, 5, 0); c.updateMatrixWorld(); return c; };
const W = 48, H = 30, draw = (p: Painter, a: Air, eye: Eye = eyeOf(camera(W, H), W, H)) => { const out = new Uint8ClampedArray(W * H * 4); p.band(eye, a, W, 0, H, out); return out; };
const mean = (d: Uint8ClampedArray, c: number, from = 0, to = H) => { let s = 0; for (let i = from * W; i < to * W; i++) s += d[i * 4 + c]!; return s / ((to - from) * W); };
const plain = (n: number, r: number, g: number, b: number) => { const d = new Uint8ClampedArray(n * n * 4); for (let i = 0; i < n * n; i++) d.set([r, g, b, 255], i * 4); return d; };

describe("the sky worked out without 3D", () => {
  it("has the same rays as the camera it is given", () => {
    const w = 200, h = 100, cam = camera(w, h), e = eyeOf(cam, w, h), d = [0, 1, 2].map((i) => e.first[i]! + e.right[i]! * 99.5 + e.down[i]! * 49.5), l = Math.hypot(...d), to = [0, 5 - 44, -76], m = Math.hypot(...to);
    d.forEach((x, i) => expect(x / l).toBeCloseTo(to[i]! / m, 4));
  });
  it("shows land in its own colour, darker by night, and the sky over it", () => {
    const p = new Painter(LAND); p.give("far", plain(64, 120, 90, 60), 64); const day = draw(p, air(45)), night = draw(p, air(-20));
    expect(mean(day, 0, 20)).toBeGreaterThan(mean(day, 2, 20)); expect(mean(day, 2, 0, 2)).toBeGreaterThan(mean(day, 0, 0, 2)); expect(mean(night, 0, 20)).toBeLessThan(mean(day, 0, 20) / 4);
    for (let i = 3; i < day.length; i += 4) expect(day[i]).toBe(255);
  });
  it("joins strips drawn apart without a seam", () => {
    const p = new Painter(LAND), eye = eyeOf(camera(W, H), W, H), a = air(30, { cover: 0.5 }), whole = draw(p, a), two = new Uint8ClampedArray(W * (H - 13) * 4); p.give("far", plain(64, 120, 90, 60), 64); const again = draw(p, a);
    p.band(eye, a, W, 13, H, two); expect(two).toEqual(again.slice(13 * W * 4)); expect(again).not.toEqual(whole);
  });
  it("puts clouds over the land, and town lights only where there is a town at night", () => {
    const p = new Painter(LAND); p.give("far", plain(64, 60, 60, 50), 64); expect(draw(p, air(45, { cover: 0.66 }))).not.toEqual(draw(p, air(45)));
    const dark = mean(draw(p, air(-20)), 0, 15); p.give("lamps", plain(256, 255, 255, 255), 256); expect(mean(draw(p, air(-20)), 0, 15)).toBeGreaterThan(dark + 4); expect(mean(draw(p, air(45)), 0, 15)).toBeGreaterThan(40);
  });
  it("has hills that stand up in front of the land behind them", () => {
    const flat = new Painter(LAND), p = new Painter({ ...LAND, top: 2.5 }), high = plain(256, 0, 0, 0); for (let y = 120; y < 136; y++) for (let x = 0; x < 256; x++) high[(y * 256 + x) * 4] = 255; p.give("high", high, 256);
    const c = camera(W, H); c.position.set(0, 1.5, 40); c.lookAt(0, 1.5, 0); c.updateMatrixWorld(); const eye = eyeOf(c, W, H), row = (d: Uint8ClampedArray) => { let y = 0; while (y < H && d[(y * W + 24) * 4 + 2]! > 150) y++; return y; };
    expect(row(draw(p, air(45), eye))).toBeLessThan(row(draw(flat, air(45), eye)));
  });
  it("keeps a shadow and the clouds over a plane see-through", () => {
    const p = new Painter(LAND), eye = eyeOf(camera(W, H), W, H), box = { x: 0, y: 0, w: W, h: H }, shape = new Uint8Array(65536).fill(255), s = p.shade(eye, air(45), box, { x: 0, z: 0, turn: 0.3, across: 20, soft: 2, dark: 0.46, shape });
    let most = 0; for (let i = 3; i < s.length; i += 4) most = Math.max(most, s[i]!); expect(most).toBeGreaterThan(100); expect(most).toBeLessThanOrEqual(118); expect(s[3]).toBe(0);
    expect(p.veil(eye, air(45), box, 500)).toBeNull(); expect(p.veil(eye, air(45, { cover: 0.66 }), box, 500)).not.toBeNull();
  });
  it("keeps white white and black black, and makes smaller copies of a picture", () => {
    const c = new Float64Array([0, 0, 0]); tone(c); expect([...c]).toEqual([0, 0, 0]); c.fill(40); tone(c); expect(c[0]).toBeGreaterThan(0.98); expect(c[0]).toBeLessThanOrEqual(1);
    const t = tiles(plain(8, 200, 100, 50), 8); expect(t.levels.length).toBe(4); const last = t.levels[3]![0]!; expect(Math.abs((last & 255) - 200)).toBeLessThan(3); expect(Math.abs(((last >> 16) & 255) - 50)).toBeLessThan(3);
    expect(curtains(0)).toHaveLength(90);
  });
});
describe("planes without 3D", () => {
  /** A wall across x = 0, two metres each way. */
  const wall: SoftMesh = { positions: new Float32Array([0, -2, -2, 0, 2, -2, 0, 2, 2, 0, -2, 2]), normals: new Float32Array(12), uvs: new Float32Array(8), indices: new Uint32Array([0, 1, 2, 0, 2, 3]), groups: [], centre: [0, 0, 0], radius: 3 }, one = new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]);
  it("hides a light behind the plane's own body", () => expect(hidden(wall, one, [50, 0, 0], [[-5, 0, 0], [5, 0, 0], [-5, 30, 0]])).toEqual([true, false, false]));
  it("finds wing tips and tail", () => { const s = shapeFrom({ ...wall, positions: new Float32Array([-20, 0, 0, 20, 1, 0, 0, 0, 15, 0, 0, -15, 0, 3, 0]) }, false); expect(s.length).toBe(40); expect(s.reach).toBe(40); expect(s.lamps).toEqual([[0, 0, 15], [0, 0, -15], [20, 1, 0], [0, 3, 0]]); });
  it("ends a trail at the tail", () => { expect(backTo([[0, 0, 0], [3, 0, 0], [4, 0, 0]], 2)).toEqual([[0, 0, 0], [2, 0, 0]]); expect(backTo([[0, 0, 0], [1, 0, 0]], 2)).toBeNull(); });
  it("flashes the wing lights and keeps the tail steady", () => { const b = (w: number) => Array.from({ length: 100 }, (_, i) => lampAt(w, i / 50, 0).bright); expect(Math.max(...b(0))).toBeGreaterThan(1.5); expect(new Set(b(2)).size).toBe(1); expect(Math.min(...b(3))).toBeCloseTo(0.15); });
  it("lights them even at night, and less in rain", () => { const sum = (up: number, rain: number) => { const l = planeLight(lightFor(up, rain), [0, 1, 0], up, rain, rain > 0); return l.sunColour[0] + l.sky[0]; }; expect(sum(-30, 0)).toBeGreaterThan(1); expect(sum(40, 1)).toBeLessThan(sum(40, 0)); });
  it("draws rougher when it is late and sharper when there is time, within limits", () => { expect(pace(0.3, 80)).toBeLessThan(0.3); expect(pace(0.3, 8)).toBeGreaterThan(0.3); let s = 0.3; for (let i = 0; i < 50; i++) s = pace(s, 500); expect(s).toBe(0.16); });
});
