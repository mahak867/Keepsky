import { describe, expect, it } from "vitest";
import { readReport, type RawReport } from "../src/core/weather";
const T = 1_800_000_000;
const raw = (code: string | null, cover: string[] = [], more: Partial<RawReport> = {}): RawReport => ({ icao: "VOMM", at: T - 600, code, cover, windFrom: 50, windKt: 10, tempC: 26, ...more });
describe("airport weather reports", () => {
  it("says what falls in plain words", () => {
    const say = (c: string) => readReport(raw(c), T)!.words;
    expect(["-RA BR", "RA", "+SHRA", "-DZ", "+TSRA", "-SN", "FG", "HZ"].map(say)).toEqual(["Light rain", "Rain", "Heavy rain", "Drizzle", "Thunderstorm", "Light snow", "Fog", "Clear"]);
  });
  it("leaves out weather that is only nearby or over", () => { expect(readReport(raw("VCTS"), T)!.kind).toBe("clear"); expect(readReport(raw("RERA", ["BKN"]), T)!.kind).toBe("cloud"); });
  it("falls harder when it rains harder, and never without cloud", () => {
    const [a, b, c] = ["-RA", "RA", "+RA"].map((x) => readReport(raw(x), T)!); expect(a!.falling).toBeLessThan(b!.falling); expect(b!.falling).toBeLessThan(c!.falling); expect(a!.cloud).toBeGreaterThan(0.8);
  });
  it("won't pass an old report off as now", () => { expect(readReport(raw("RA", [], { at: T - 4 * 3600 }), T)).toBeNull(); });
  it("gives the wind in km/h", () => { expect(readReport(raw(null), T)!.wind).toEqual({ from: 50, kmh: 19 }); });
});
