import { describe, expect, it } from "vitest";
import { cardFacts } from "../src/flights/share/facts";
import { EARTH, pictureView } from "../src/flights/share/draw";
import { seenFrom, trailPoints } from "../src/map/trails";
import { linkTooEarlyOrLate, pageDetails, sealPage } from "../src/flights/share/link";
import { flight } from "./helpers";

const T = Date.UTC(2026, 11, 28, 5) / 1000, H = 3600;
describe("a shared flight's picture", () => {
  const private_ = { seat: "31K", bookingCode: "QX7PLM", notes: "Bring the ring", friendName: "Asha", aircraft: { model: "Boeing 787-9", typeCode: "B789", registration: "N734CT" } };
  it("never carries a seat, booking code, notes, a friend's name or the registration", () => {
    const said = JSON.stringify(cardFacts({ ...flight({ dep: T + 5 * H }), ...private_ }, T));
    for (const x of ["31K", "QX7PLM", "ring", "Asha", "N734CT"]) expect(said).not.toContain(x);
    expect(said).toContain("Boeing 787-9");
  });
  it("says where to leave from before it goes, and where to meet it after", () => {
    const f = flight({ dep: T }); f.departure.terminal = "3"; f.departure.gate = "B2"; f.arrival.terminal = "4"; f.arrival.baggageBelt = "7";
    expect(cardFacts(f, T - 3 * H).more).toEqual([["Leaves from", "Terminal 3, Gate B2"]]);
    const flying = cardFacts(f, T + 3 * H);
    expect(flying.more).toEqual([["Arrives at", "Terminal 4"], ["Bags", "Belt 7"]]);
    expect(flying.along).toBeGreaterThan(0.2); expect(flying.along).toBeLessThan(0.8); expect(flying.light).toBe(T + 3 * H);
  });
  it("shows the first time beside a new one, and says when it is cancelled", () => {
    const f = flight({ dep: T + 5 * H }); f.departure.revised = f.departure.scheduled + H;
    const late = cardFacts(f, T);
    expect(late.from.was).toBeTruthy(); expect(late.to.was).toBeUndefined(); expect(late.status).toEqual({ text: expect.stringMatching(/late/), tone: "warn" });
    const off = cardFacts({ ...f, phase: "cancelled", phaseIsReported: true }, T);
    expect(off.cancelled).toBe(true); expect(off.words).toMatch(/Cancelled\.$/); expect(off.more).toEqual([]);
  });
  it("marks a sample as one", () => { const s = cardFacts(flight({ dep: T, source: "demo" }), T); expect(s.sample).toBe(true); expect(s.words).toMatch(/^Sample flight/); });
  it("keeps the whole line of any flight between the words above and below", () => {
    for (const [from, to] of [["LHR", "JFK"], ["LHR", "HNL"], ["JFK", "HND"], ["DEL", "BOM"], ["HND", "HNL"]] as const) {
      const v = pictureView(cardFacts(flight({ dep: T, from, to }), T)), pts = trailPoints(cardFacts(flight({ dep: T, from, to }), T).from.at, cardFacts(flight({ dep: T, from, to }), T).to.at, 40).map(seenFrom(v.cam)).filter((p) => p[2] > 0);
      for (const p of pts) { const x = v.cx + p[0] * v.cam.k, y = v.cy - p[1] * v.cam.k; expect(y).toBeGreaterThan(170); expect(y).toBeLessThan(700); expect(x).toBeGreaterThan(20); expect(x).toBeLessThan(EARTH.w - 20); }
    }
  });
});

describe("a flight's link", () => {
  const f = { ...flight({ dep: T + 5 * H }), seat: "31K", bookingCode: "QX7PLM", notes: "Bring the ring", friendName: "Asha", aircraft: { model: "Boeing 787-9", typeCode: "B789", registration: "N734CT" } };
  it("carries what the page shows, and nothing private", () => {
    const d = pageDetails(f, T), said = JSON.stringify(d);
    for (const x of ["31K", "QX7PLM", "ring", "Asha", "N734CT", f.id]) expect(said).not.toContain(x);
    expect(d).toMatchObject({ v: 1, saved: true, number: f.number, updated: T * 1000, dep: { sched: f.departure.scheduled * 1000, tz: f.departure.airport.tz } });
    expect(d).not.toHaveProperty("ldg");
    // Room to spare under the server's limit for a sealed page.
    expect(said.length).toBeLessThan(4000);
  });
  it("is sealed as the phone app seals it", async () => {
    // The vector in backend/test/share.test.ts and KeepskyTests/LiveShareTests.swift.
    const bytes = (n: number, from: number) => Uint8Array.from({ length: n }, (_, i) => from + i);
    expect(await sealPage('{"v":1,"number":"UA 841"}', "AAECAwQFBgcICQoLDA0ODw", bytes(32, 0), bytes(12, 0xa0))).toBe("oKGio6SlpqeoqaqrnToKD3/6Lp0MEOqxYgji5FL5GDCqg3NO4dJW+qWY2f5ImuAB/hGjmX0=");
  });
  it("is offered only while the server would keep it", () => {
    expect(linkTooEarlyOrLate(f, T)).toBeNull(); expect(linkTooEarlyOrLate(f, T - 40 * 86400)).toBe("early");
    const at = f.arrival.revised ?? f.arrival.scheduled; expect(linkTooEarlyOrLate(f, at + 5 * H)).toBeNull(); expect(linkTooEarlyOrLate(f, at + 6 * H)).toBe("late");
  });
});
