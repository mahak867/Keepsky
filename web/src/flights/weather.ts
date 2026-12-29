// Which airport's weather the flight map shows: where the plane stands until it leaves, then where it is going.
import { phase } from "../core/clock";
import { best, hasDeparted, isFinished, type Flight, type Secs } from "../core/models";
import { isWet, type Report } from "../core/weather";
import type { MapWeather } from "../map/RouteMap";

/** The airport to ask about now, or none when its weather now wouldn't matter to this flight. */
export function weatherAirport(f: Flight, t: Secs): Flight["departure"]["airport"] | undefined {
  const p = phase(f, t);
  if (p === "arrived" || p === "landed") return t - best(f.arrival) < 3600 ? f.arrival.airport : undefined;
  if (isFinished(p)) return undefined;
  if (hasDeparted(p)) return f.arrival.airport;
  return best(f.departure) - t < 12 * 3600 ? f.departure.airport : undefined;
}
/** Rain, snow or fog there now. Fair weather needs no picture. */
export function mapWeather(f: Flight, t: Secs, reports: Map<string, Report>, sample: boolean): MapWeather | undefined {
  const a = weatherAirport(f, t), made = sample && hasDeparted(phase(f, t)) && a;
  // A sample flight never borrows the real weather: both would look real.
  if (made) return { falling: { kind: "rain", amount: 0.65 }, words: `Rain in ${a.city}`, note: "", sample: true };
  const r = a && !sample ? reports.get(a.icao) : undefined;
  if (!a || !r || !isWet(r)) return undefined;
  const old = Math.max(1, Math.round((t - r.at) / 60));
  return { falling: { kind: r.kind === "snow" ? "snow" : r.kind === "fog" ? "fog" : "rain", amount: r.falling }, words: `${r.words} in ${a.city}`, note: `Reported ${old < 60 ? `${old} min` : `${Math.floor(old / 60)} h ${old % 60} min`} ago`, sample: false };
}
