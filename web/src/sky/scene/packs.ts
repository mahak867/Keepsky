// The places that have satellite land to stand on. Elsewhere the round chart stays.
import { distanceKm, type Coord } from "../../core/geo";
import type { AirportRef } from "../../core/models";
import type { Report } from "../../core/weather";
import { readJSON } from "../../store/store";
import type { SkyWeather } from "./SkyScene";
import type { Pack } from "./world";
const PACKS: (Coord & Pack)[] = [{ lat: 12.9941, lon: 80.1709, far: "/sky/MAA-far.webp", near: "/sky/MAA-near.webp", high: "/sky/MAA-high.webp", top: 1.075 }];
/** Land is centred on its airport, so it only fits a place close by. */
export const landNear = (at: Coord): Pack | null => PACKS.find((p) => distanceKm(p, at) < 1.5) ?? null;
/** The sky for an airport's own report. Without one, a fair day that claims nothing: the page then says no weather. */
export function skyWeather(r: Report | undefined): SkyWeather {
  // For pictures on a developer's machine only.
  const rain = import.meta.env.DEV ? readJSON<number>("contrail.sky.rain", 0) : 0;
  if (rain) return { kind: "rain", rain, cloud: 0.95, wind: { from: 230, kmh: 34 } };
  if (!r) return { kind: "clear", rain: 0, cloud: 0.45, wind: { from: 230, kmh: 16 } };
  return { kind: r.kind === "snow" || r.kind === "fog" ? r.kind : r.falling ? "rain" : "clear", rain: r.falling, cloud: r.cloud, wind: r.wind };
}
/** The nearest airport that could report, close enough for its weather to be yours. */
export function reporterFor(at: Coord, all: AirportRef[]): AirportRef | undefined {
  let best: AirportRef | undefined, near = 45;
  for (const a of all) { if (a.icao.length !== 4 || Math.abs(a.lat - at.lat) > 0.6) continue; const d = distanceKm(a, at); if (d < near) { near = d; best = a; } }
  return best;
}
