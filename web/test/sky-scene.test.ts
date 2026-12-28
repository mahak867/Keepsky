import { describe, expect, it } from "vitest";
import { placeNames } from "../src/sky/scene/labels";
import { lightFor } from "../src/sky/scene/light";
import { landNear } from "../src/sky/scene/packs";
import { modelFor } from "../src/sky/scene/models";
import { Wet } from "../src/sky/scene/wet";

describe("light", () => {
  it("has no sun at night, more by day, and less in rain", () => {
    expect(lightFor(-20).power).toBe(0);
    expect(lightFor(60).power).toBeGreaterThan(lightFor(7).power);
    expect(lightFor(40, 1).power).toBeLessThan(lightFor(40).power * 0.2);
  });
  it("is warm low down and stays a number at any height", () => {
    const low = lightFor(3).sun; expect(low[0]).toBeGreaterThan(low[2] * 2);
    for (let up = -90; up <= 90; up += 5) for (const v of Object.values(lightFor(up, 0.5)).flat()) expect(Number.isFinite(v)).toBe(true);
  });
});
describe("names beside planes", () => {
  const spot = (id: string, x: number, y: number) => ({ id, x, y, r: 20, w: 60, h: 30 });
  it("never puts two names on each other, and leaves one out when there is no room", () => {
    const area = { w: 390, h: 500 }, list = Array.from({ length: 14 }, (_, i) => spot(`p${i}`, 180 + (i % 4) * 18, 200 + i * 6)), at = [...placeNames(list, area).values()];
    expect(at.length).toBeGreaterThan(0); expect(at.length).toBeLessThan(14);
    for (const a of at) for (const b of at) if (a !== b) expect(Math.abs(a.x - b.x) >= 60 || Math.abs(a.y - b.y) >= 30).toBe(true);
  });
  it("keeps the side a name had", () => { expect(placeNames([spot("a", 200, 200)], { w: 400, h: 400 }, [], new Map([["a", 1]])).get("a")!.y).toBeLessThan(200); });
});
describe("rain on the glass", () => {
  const seeded = () => { let s = 5; return () => (s = (s * 48271) % 2147483647) / 2147483647; };
  it("runs down when the phone is upright and sideways when it is tilted", () => {
    const run = (lean: { x: number; y: number }) => { const w = new Wet(400, 600, 32, 48, seeded()); w.drops.push({ x: 200, y: 200, r: 8, vx: 0, vy: 0, left: 0, seed: 0 , gap: 4, dries: false }); const d = w.drops[0]!; for (let i = 0; i < 20; i++) w.step(0.03, 0, lean); return { x: d.x - 200, y: d.y - 200 }; };
    const down = run({ x: 0, y: 1 }), side = run({ x: 1, y: 0 });
    expect(down.y).toBeGreaterThan(5); expect(side.x).toBeGreaterThan(5); expect(Math.abs(side.y)).toBeLessThan(1);
  });
  it("a finger clears it, and it never fills up without end", () => {
    const w = new Wet(400, 600, 32, 48, seeded()); w.soak(1); const near = () => w.drops.filter((d) => Math.hypot(d.x - 200, d.y - 300) < 20).length;
    w.wipe(200, 300, 40); expect(near()).toBe(0);
    for (let i = 0; i < 400; i++) w.step(0.05, 1, { x: 0, y: 1 }); expect(w.drops.length).toBeLessThanOrEqual(230);
  });
});
it("shows a model only for its own type, and land only where there is some", () => {
  expect(modelFor("B789")).toBe("B789"); expect(modelFor("C172")).toBe("C172"); expect(modelFor("A388")).toBeNull(); expect(modelFor("AT75")).toBe("AT76"); expect(modelFor(null)).toBeNull();
  expect(landNear({ lat: 12.9941, lon: 80.1709 })).not.toBeNull(); expect(landNear({ lat: 52.31, lon: 4.76 })).toBeNull();
});
it("has ground under every place: its own land close by, moved to where you are, and the world picture's colours elsewhere", async () => {
  const { groundAt } = await import("../src/sky/scene/packs"), { windowOn } = await import("../src/sky/scene/anywhere");
  expect(groundAt({ lat: 13.05, lon: 80.27 }).shift!.map(Math.round)).toEqual([11, 6]);
  expect(groundAt({ lat: 48.85, lon: 2.35 }).world).toEqual({ lat: 48.85, lon: 2.35 });
  const w = windowOn({ lat: 0, lon: 0 }, 110); expect(w.x + w.w / 2).toBeCloseTo(2700); expect(w.y + w.h / 2).toBeCloseTo(1350); expect(w.w).toBeCloseTo(w.h);
  // Round the poles it stays inside the picture's width.
  expect(windowOn({ lat: 89.9, lon: 0 }, 110).w).toBeLessThanOrEqual(5400);
});
