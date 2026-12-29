import { describe, expect, it } from "vitest";
import { Pace } from "../src/sky/scene/pace";

const run = (ms: number, n: number, p = new Pace()): (string | null)[] => Array.from({ length: n }, () => p.took(ms)).filter(Boolean);
describe("how fast the 3D sky draws", () => {
  it("leaves a smooth device alone", () => expect(run(16, 400)).toEqual([]));
  it("softens the picture twice at most, then keeps going", () => { const p = new Pace(); expect(run(50, 400, p)).toEqual(["resize", "resize"]); expect(p.sharp).toBe(0.5); });
  it("gives up at a few frames a second, after a softer picture didn't help", () => { expect(run(500, 5)).toEqual(["stop"]); expect(run(150, 16)).toEqual(["resize", "stop"]); });
  it("sharpens again, once, if only the loading was slow", () => { const p = new Pace(); run(150, 8, p); expect(run(16, 40, p)).toEqual(["resize"]); expect(p.sharp).toBe(1); run(150, 8, p); expect(run(16, 400, p)).toEqual([]); });
  it("lets a long frame, or time away from the page, pass", () => { const p = new Pace(); for (const ms of [16, 900, 16, 16, 60_000, 700, 16, 16, 16, 16, 16]) expect(p.took(ms)).toBeNull(); });
});
