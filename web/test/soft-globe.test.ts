// The satellite globe drawn without WebGL: every place where the routes expect it, day and night where the sun says, and
// the work shared out with no row missing or drawn twice.
import { describe, expect, it } from "vitest";
import { pointOf, turnOf } from "../src/map/earth";
import { onGlobe, type Camera } from "../src/map/logic";
import { bandsOf, rowsOf, sharpnessFor, slowly } from "../src/map/softEarth";
import { ALL, angleOf, CLOSE, drawGlobe, groundFrom, lampsOf, LIGHTS, shrink, SMALLER, WHOLE, type Atlas, type Look } from "../src/map/softGlobe";

/** A grey Earth, or one with a red square of land round a place. */
function earth(spot?: { lat: number; lon: number }): Atlas {
  const rgba = new Uint8ClampedArray(WHOLE * (WHOLE / 2) * 4).fill(128);
  for (let i = 3; i < rgba.length; i += 4) rgba[i] = 255;
  if (spot) { const x = Math.round(((spot.lon + 180) / 360) * WHOLE), y = Math.round(((90 - spot.lat) / 180) * (WHOLE / 2)); for (let j = -14; j < 14; j++) for (let i = -14; i < 14; i++) { const at = ((y + j) * WHOLE + ((x + i + WHOLE) % WHOLE)) * 4; rgba[at] = 255; rgba[at + 1] = rgba[at + 2] = 0; } }
  const none = <T>(n: number) => new Array<T | null>(n).fill(null);
  return { whole: groundFrom(rgba, WHOLE, WHOLE / 2, SMALLER.whole), lamps: null, sharp: none(32), close: none(512), bright: none(512) };
}
const SIZE = { w: 400, h: 300 };
const look = (cam: Camera, sun: { lat: number; lon: number }, more: Partial<Look> = {}): Look => ({ w: SIZE.w, h: SIZE.h, pw: SIZE.w, ph: SIZE.h, x: 200, y: 150, r: cam.k, turn: turnOf(cam), sun: pointOf(sun), star: { x: 0, y: 0, shows: 0 }, near: false, lit: false, moving: false, worth: new Uint8Array(512), ...more });
function draw(l: Look, atlas: Atlas) {
  const out = new Int32Array(l.w * l.h), need = new Uint8Array(ALL);
  drawGlobe(l, atlas, { x: 0, y: 0, w: l.w, h: l.h }, 0, l.h, out, need);
  return { need, at: (x: number, y: number) => { const c = out[Math.floor(y) * l.w + Math.floor(x)]!; return { r: c & 255, g: (c >> 8) & 255, b: (c >> 16) & 255, a: c >>> 24 }; } };
}

describe("the globe without WebGL", () => {
  it("knows its angles well enough for the closest zoom", () => {
    let worst = 0;
    for (let i = 0; i < 2000; i++) { const a = (i / 1000 - 1) * Math.PI; worst = Math.max(worst, Math.abs(angleOf(Math.sin(a) * 0.7, Math.cos(a) * 0.7) - Math.atan2(Math.sin(a) * 0.7, Math.cos(a) * 0.7))); }
    expect(worst).toBeLessThan(2.5e-5);
    expect(angleOf(0, 0)).toBe(0);
  });
  it("puts a place where the routes over it are drawn, also beside a pole and on the date line", () => {
    const pairs: [Camera, { lat: number; lon: number }][] = [[{ lat: 20, lon: 78, k: 130 }, { lat: 13, lon: 60 }], [{ lat: -10, lon: 179, k: 130 }, { lat: 5, lon: -179.9 }], [{ lat: 80, lon: 10, k: 130 }, { lat: 78, lon: -40 }], [{ lat: 51, lon: 0, k: 900 }, { lat: 48, lon: 5 }]];
    for (const [cam, spot] of pairs) {
      const p = onGlobe(spot, cam), seen = draw(look(cam, cam), earth(spot)).at(200 + p.x * cam.k, 150 - p.y * cam.k);
      expect(seen.r).toBeGreaterThan(seen.g * 2);
    }
  });
  it("is light under the sun, dark on the other side, and clear beyond the air", () => {
    const cam = { lat: 0, lon: 0, k: 120 }, day = draw(look(cam, cam), earth()), night = draw(look(cam, { lat: 0, lon: 180 }), earth());
    expect(day.at(200, 150).r).toBeGreaterThan(130); expect(night.at(200, 150).r).toBeLessThan(20);
    expect(day.at(200, 150).a).toBe(255); expect(day.at(5, 5).a).toBe(0); expect(day.at(200 + 124, 150).a).toBeGreaterThan(0);
  });
  it("shows lamps only in the dark", () => {
    const l = lampsOf(LIGHTS, LIGHTS / 2, SMALLER.whole); l.px.fill(200, 0, LIGHTS * (LIGHTS / 2)); shrink(l, LIGHTS, LIGHTS / 2, true);
    const atlas = { ...earth(), lamps: l }, cam = { lat: 0, lon: 0, k: 120 }, bare = draw(look(cam, { lat: 0, lon: 180 }), atlas).at(200, 150), lit = draw(look(cam, { lat: 0, lon: 180 }, { lit: true }), atlas).at(200, 150);
    expect(lit.r).toBeGreaterThan(bare.r + 150); expect(lit.r).toBeGreaterThan(lit.b);
    expect(draw(look(cam, cam, { lit: true }), atlas).at(200, 150)).toEqual(draw(look(cam, cam), atlas).at(200, 150));
  });
  it("asks for the sharper squares on show, and for no others", () => {
    const cam = { lat: 20, lon: 78, k: 2400 }, all = new Uint8Array(512).fill(1), { need } = draw(look(cam, cam, { near: true, worth: all }), earth()), squares = [...need.keys()].filter((i) => need[i]);
    // India: 78 east, 20 north.
    expect(squares).toContain(CLOSE + 6 * 32 + 22); expect(squares.length).toBeLessThan(12);
    expect([...draw(look(cam, cam), earth()).need].some(Boolean)).toBe(false);
  });
});

describe("sharing the work", () => {
  it("gives every row with something in it to exactly one worker", () => {
    for (const [r, star] of [[120, false], [900, false], [120, true]] as const) for (const shares of [[1, 1], [1, 1.7, 0.6, 1]]) {
      const rows = rowsOf(400, 300, 200, 150, r, star), bands = bandsOf(rows, 400, 200, r, star, shares);
      const drawn = new Array<number>(300).fill(0);
      for (const b of bands) for (let y = b.y; y < b.y + b.h; y++) drawn[y]!++;
      rows.forEach((n, y) => expect(drawn[y]).toBe(n ? 1 : 0));
      expect(bands.every((b) => b.x >= 0 && b.x + b.w <= 400)).toBe(true);
    }
  });
  it("draws fewer points where the device is slow, and all of them where it isn't", () => {
    expect(sharpnessFor(5, 0.5)).toBe(1); expect(sharpnessFor(60, 1)).toBe(0.65); expect(sharpnessFor(5_000, 1)).toBe(0.3);
    // Just enough time isn't a reason to go back up.
    expect(sharpnessFor(60, 0.5)).toBe(0.5);
  });
  it("takes more time over a globe that only turns by itself, also across the date line", () => {
    const cam = { lat: 16, lon: -179.98, k: 400 };
    expect(slowly(cam, { ...cam, lon: 179.97 })).toBe(true); expect(slowly(cam, { ...cam, lon: 170 })).toBe(false); expect(slowly(cam, { ...cam, k: 500 })).toBe(false);
    expect(sharpnessFor(60, 1, 60)).toBe(1);
  });
});
