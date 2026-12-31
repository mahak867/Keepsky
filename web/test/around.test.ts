import { Vector3 } from "three";
import { describe, expect, it } from "vitest";
import { IN, lengths, MOST_TURNS, OUT, placeAt, sinkFor } from "../src/friends/scene/path";

const TAU = Math.PI * 2;
describe("the two planes round the Earth", () => {
  it("gives each a contrail as long as their distance, and keeps the shares when it has to shorten them", () => {
    expect(lengths([1, 2])).toEqual([TAU, 2 * TAU]);
    const [a, b] = lengths([30, 60]);
    expect(b).toBeCloseTo(MOST_TURNS * TAU); expect(b / a).toBeCloseTo(2);
    expect(lengths([0, 0])[0]).toBeGreaterThan(0);
  });
  it("never sinks a contrail into the Earth", () => { for (const n of [0.1, 1, 3, MOST_TURNS]) expect(OUT - sinkFor(n * TAU) * n).toBeGreaterThanOrEqual(IN - 0.001); });
  it("flies forward, clear of the Earth, and never lets the two touch", () => {
    const a = new Vector3(), b = new Vector3(), c = new Vector3(), turned = (v: Vector3) => Math.atan2(-v.z, v.x);
    for (let t = 0; t < 120; t += 0.05) {
      placeAt(0, t, a); placeAt(1, t, b); placeAt(0, t + 0.02, c);
      expect(a.length()).toBeGreaterThan(1.4); expect(a.distanceTo(b)).toBeGreaterThan(0.2);
      expect(((turned(c) - turned(a) + 3 * Math.PI) % TAU) - Math.PI).toBeGreaterThan(0);
    }
  });
});
