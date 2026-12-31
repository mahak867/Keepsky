import { describe, expect, it } from "vitest";
import { Pace } from "../src/sky/scene/pace";

const begin = (...ms: number[]) => { const p = new Pace(); return { p, said: ms.map((m) => p.first(m)).filter(Boolean) }; };
const run = (p: Pace, ms: number, n: number) => Array.from({ length: n }, () => p.took(ms)).filter(Boolean);
describe("how fast the 3D sky draws", () => {
  it("draws sharp on a quick device, though its first frame was slow", () => { const { p, said } = begin(700, 4, 5, 4); expect(said).toEqual(["resize"]); expect(p.sharp).toBe(1); expect(run(p, 16, 400)).toEqual([]); });
  it("stays softer where sharp would be too much", () => { expect(begin(300, 15, 16, 15).p.sharp).toBe(0.7); expect(begin(300, 50, 45, 60).p.sharp).toBe(0.5); });
  it("gives up after four frames on a device that crawls", () => expect(begin(3000, 900, 700, 800).said).toEqual(["stop"]));
  it("softens the picture later if it can't keep up, and gives up if that doesn't help", () => { const { p } = begin(4, 4, 4, 4); expect(run(p, 50, 400)).toEqual(["resize", "resize"]); expect(p.sharp).toBe(0.5); expect(run(p, 200, 40)).toEqual(["stop"]); });
  it("lets long frames, or time away from the page, pass", () => { const { p } = begin(4, 4, 4, 4); for (const ms of [16, 900, 16, 16, 60_000, 700, 16, 16]) expect(p.took(ms)).toBeNull(); expect(run(p, 16, 80)).toEqual([]); });
});
