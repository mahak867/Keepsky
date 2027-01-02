import { describe, expect, it } from "vitest";
import { Pace, Rest } from "../src/sky/scene/pace";

const begin = (...ms: number[]) => { const p = new Pace(); return { p, said: ms.map((m) => p.first(m)).filter(Boolean) }; };
const run = (p: Pace, ms: number, n: number) => Array.from({ length: n }, () => p.took(ms)).filter(Boolean);
describe("how fast the 3D sky draws", () => {
  it("draws sharp on a quick device, though its first frame was slow", () => { const { p, said } = begin(700, 4, 5, 4); expect(said).toEqual(["resize"]); expect(p.sharp).toBe(1); expect(run(p, 16, 400)).toEqual([]); });
  it("stays softer where sharp would be too much", () => { expect(begin(300, 15, 16, 15).p.sharp).toBe(0.7); expect(begin(300, 50, 45, 60).p.sharp).toBe(0.5); });
  it("rests between pictures after two frames on a device that crawls", () => expect(begin(3000, 900).said).toEqual(["rest"]));
  it("softens the picture later if it can't keep up, and rests if that doesn't help", () => { const { p } = begin(4, 4, 4, 4); expect(run(p, 50, 400)).toEqual(["resize", "resize"]); expect(p.sharp).toBe(0.5); expect(run(p, 200, 40)).toEqual(["rest"]); });
  it("lets long frames, or time away from the page, pass", () => { const { p } = begin(4, 4, 4, 4); for (const ms of [16, 900, 16, 16, 60_000, 700, 16, 16]) expect(p.took(ms)).toBeNull(); expect(run(p, 16, 80)).toEqual([]); });
});
describe("the 3D sky on a weak laptop", () => {
  const tried = (...ms: number[]) => { const r = new Rest(); return { r, said: ms.map((m) => r.timed(m)).filter(Boolean) }; };
  it("keeps the 3D sky where a picture takes a second, soft and seldom", () => { const { r, said } = tried(4000, 1000); expect(said).toEqual([]); expect(r.sharp).toBe(0.5); for (let i = 0; i < 8; i++) r.done(1000); expect(r.wait(1000, false)).toBe(5500); });
  it("draws sharper where there is time for it", () => { const { r, said } = tried(300, 125); expect(said).toEqual(["resize"]); expect(r.sharp).toBe(1); });
  it("answers a hand sooner than the clock", () => { const { r } = tried(200, 200); for (let i = 0; i < 8; i++) r.done(0); expect(r.wait(0, true)).toBeLessThan(1000); expect(r.wait(0, false)).toBeGreaterThan(4000); expect(r.wait(60_000, false)).toBe(0); });
  it("does not give up over pictures that were still loading", () => { const { r, said } = tried(3717, 3662, 700); expect(said).toEqual([]); expect(r.timing).toBe(false); });
  it("moves again when only the loading was slow, and only where it had moved before", () => {
    const r = new Rest(true); expect([900, 400, 33].map((m) => r.timed(m))).toEqual([null, null, "move"]);
    const slow = new Rest(true); expect([900, 400, 380, 390, 385, 395].map((m) => slow.timed(m)).at(-1)).toBe("resize"); expect(slow.timing).toBe(false);
    expect(tried(33, 33).said).toEqual(["resize"]);
  });
  it("gives the round chart only where one picture takes far too long", () => { expect(tried(9000, 3000, 3200, 2900, 3000, 2800).said).toEqual(["stop"]); expect(tried(13_000, 14_000).said).toEqual(["stop"]); /* asleep once */ expect(tried(13_000, 700, 700).said).toEqual([]); });
});
