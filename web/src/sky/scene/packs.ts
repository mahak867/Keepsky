// The places that have satellite land to stand on. Elsewhere the ground takes its colours from the world picture.
import { distanceKm, type Coord } from "../../core/geo";
import type { AirportRef } from "../../core/models";
import type { Report } from "../../core/weather";
import { readJSON } from "../../store/store";
import type { SkyWeather } from "./SkyScene";
import type { Pack } from "./world";
const land = (code: string, lat: number, lon: number, top: number): Coord & Pack => ({ lat, lon, top, far: `/sky/${code}-far.webp`, near: `/sky/${code}-near.webp`, high: `/sky/${code}-high.webp` });
/** Made by tools/sky/land.py; `top` is the highest ground in kilometres. */
export const PACKS: (Coord & Pack)[] = [
  land("MAA", 12.9941, 80.1709, 1.075), land("LHR", 51.4707, -0.4599, 0.315), land("DEL", 28.5556, 77.0952, 0.676), land("BOM", 19.0887, 72.8679, 1.477), land("JFK", 40.6394, -73.7793, 1.532),
  land("BLR", 13.1979, 77.7063, 1.402), land("DXB", 25.2498, 55.371, 2.007), land("HYD", 17.2313, 78.4299, 0.879), land("SFO", 37.6198, -122.3748, 1.254),
  land("DMM", 26.4691, 49.7982, 0.339), land("RUH", 24.9576, 46.6988, 1.148), land("JED", 21.6802, 39.1574, 2.578),
];
/** The sharp land near a place, moved so that the place is in the middle. Null further than 20 km from any of them. */
export function landNear(at: Coord): Pack | null {
  const p = PACKS.find((x) => distanceKm(x, at) < 20);
  if (!p) return null;
  const km = 111.2, east = (at.lon - p.lon) * km * Math.cos((p.lat * Math.PI) / 180), north = (at.lat - p.lat) * km;
  return Math.hypot(east, north) < 1.5 ? p : { ...p, shift: [east, north] };
}
/** Everywhere else: the colours of the land and sea there, cut from the world picture. Soft, but a real place under a real sky. */
export const groundAt = (at: Coord): Pack => landNear(at) ?? { top: 0, world: { lat: at.lat, lon: at.lon } };
/** The sky for an airport's own report. Without one, a fair day that claims nothing: the page then says no weather. */
export function skyWeather(r: Report | undefined, soft = false): SkyWeather {
  // For pictures on a developer's machine only.
  const rain = import.meta.env.DEV ? readJSON<number>("contrail.sky.rain", 0) : 0;
  if (rain) return { kind: "rain", rain, cloud: 0.95, wind: { from: 230, kmh: 34 } };
  // Over the soft ground more of the usual scattered clouds give the eye something to hold.
  if (!r) return { kind: "clear", rain: 0, cloud: soft ? 0.78 : 0.5, wind: { from: 230, kmh: 16 } };
  return { kind: r.kind === "snow" || r.kind === "fog" ? r.kind : r.falling ? "rain" : "clear", rain: r.falling, cloud: r.cloud, wind: r.wind };
}
/** The nearest airport that could report, close enough for its weather to be yours. */
export function reporterFor(at: Coord, all: AirportRef[]): AirportRef | undefined {
  let best: AirportRef | undefined, near = 45;
  for (const a of all) { if (a.icao.length !== 4 || Math.abs(a.lat - at.lat) > 0.6) continue; const d = distanceKm(a, at); if (d < near) { near = d; best = a; } }
  return best;
}
