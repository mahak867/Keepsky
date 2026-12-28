import { describe, expect, it } from "vitest";
import { subsolarPoint } from "../src/core/geo";
import { whenSunOver } from "../src/map/still";
import { liftOf, seenFrom, shadowOf, trailPoints, type Point } from "../src/map/trails";
import { cardView } from "../src/passport/draw";
import type { FlownRoute } from "../src/passport/stats";

const MAA = { lat: 12.99, lon: 80.17 }, LHR = { lat: 51.47, lon: -0.45 }, CMB = { lat: 7.18, lon: 79.88 };
const long = (p: Point) => Math.hypot(...p);
describe("raised trails", () => {
  it("leave the ground, stand highest in the middle and come back to it", () => {
    const p = trailPoints(MAA, LHR, 40);
    expect(long(p[0]!)).toBeCloseTo(1); expect(long(p[40]!)).toBeCloseTo(1);
    expect(long(p[20]!)).toBeCloseTo(1 + liftOf(MAA, LHR)); expect(Math.max(...p.map(long))).toBe(long(p[20]!));
  });
  it("rise with the length of the flight, up to a limit", () => {
    expect(liftOf(MAA, CMB)).toBeLessThan(liftOf(MAA, LHR));
    expect(liftOf({ lat: 0, lon: 0 }, { lat: 0, lon: 180 })).toBe(0.24);
  });
  it("are turned the way the globe is", () => {
    const [x, y, z] = seenFrom({ ...MAA, k: 1 })(trailPoints(MAA, LHR)[0]!);
    expect(x).toBeCloseTo(0); expect(y).toBeCloseTo(0); expect(z).toBeCloseTo(1);
  });
  it("throw a shadow on the ground, away from the sun, and none at night", () => {
    const s = Math.SQRT1_2, g = shadowOf([0, 0, 1.2], [-s, 0, s])!;
    expect(long(g)).toBeCloseTo(1); expect(g[0]).toBeGreaterThan(0);
    expect(shadowOf([0, 0, 1.2], [0, 0, -1])).toBeNull();
  });
});
describe("the card's view", () => {
  const route = (from: object, to: object) => ({ id: "a", from, to, count: 1 }) as unknown as FlownRoute;
  it("puts the sun where it is asked for", () => { for (const lon of [-170, -20, 95]) expect(Math.abs(subsolarPoint(whenSunOver(lon)).lon - lon)).toBeLessThan(0.5); });
  it("is always the same for the same flights, and never too close", () => {
    const v = cardView([route(MAA, CMB)]);
    expect(v).toEqual(cardView([route(MAA, CMB)])); expect(v.cam.k).toBe(1000); expect(v.cam.lat).toBeLessThan(10);
  });
  it("keeps every airport it can show in front of the Earth and above the words", () => {
    const SFO = { lat: 37.62, lon: -122.38 }, SIN = { lat: 1.36, lon: 103.99 }, SYD = { lat: -33.95, lon: 151.18 }, MEL = { lat: -37.67, lon: 144.84 }, DEL = { lat: 28.56, lon: 77.1 };
    for (const list of [[route(LHR, SFO), route(LHR, MAA)], [route(LHR, SYD)], [route(LHR, MEL)], [route(DEL, LHR), route(DEL, SYD)], [route(LHR, MAA), route(MAA, SIN), route(SIN, SYD)]]) {
      const v = cardView(list), turn = seenFrom(v.cam);
      for (const a of list.flatMap((x) => [x.from, x.to])) { const p = turn(trailPoints(a, a, 1)[0]!); if (p[2] > 0.02) expect(v.cy - p[1] * v.cam.k).toBeLessThan(870); }
    }
    const v = cardView([route(LHR, MAA), route(MAA, SIN), route(SIN, SYD)]);
    expect(seenFrom(v.cam)(trailPoints(LHR, LHR, 1)[0]!)[2]).toBeGreaterThan(0.02);
  });
});
