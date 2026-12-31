// What an airport's own weather report (METAR) says, in plain words and in numbers a picture can use. No network here.
import type { Secs } from "./models";

export type WeatherKind = "clear" | "cloud" | "rain" | "storm" | "snow" | "fog";
export interface Report {
  icao: string; at: Secs; kind: WeatherKind;
  /** "Light rain", "Thunderstorm"; for a place, as in "Light rain in Chennai". */
  words: string;
  /** How hard it falls and how much of the sky is cloud, 0 to 1. */
  falling: number; cloud: number;
  wind: { from: number; kmh: number }; tempC: number | null;
}
/** The parts of a report the server passes on (worker/live.ts). */
export interface RawReport { icao: string; at: number; code: string | null; cover: string[]; windFrom: number | null; windKt: number | null; tempC: number | null }

const COVER: Record<string, number> = { FEW: 0.25, SCT: 0.45, BKN: 0.75, OVC: 0.95, OVX: 1 };
/** Reports come every half hour or hour; one much older says nothing about now. */
export const TOO_OLD = 3 * 3600;

export function readReport(r: RawReport, now: Secs): Report | null {
  if (now - r.at > TOO_OLD || r.at - now > 1800) return null;
  // Groups for the area around ("VC") and for earlier weather ("RE") are not what falls on the airport now.
  const groups = (r.code ?? "").toUpperCase().split(/\s+/).filter((g) => g && !/^(VC|RE)/.test(g));
  const has = (x: string) => groups.find((g) => g.includes(x)), hard = (g: string) => (g.startsWith("+") ? 1 : g.startsWith("-") ? 0.35 : 0.65);
  const cloud = Math.max(0, ...r.cover.map((c) => COVER[c] ?? 0));
  const base = { icao: r.icao, at: r.at, wind: { from: r.windFrom ?? 0, kmh: Math.round((r.windKt ?? 0) * 1.852) }, tempC: r.tempC };
  const say = (g: string, what: string) => (g.startsWith("+") ? `Heavy ${what}` : g.startsWith("-") ? `Light ${what}` : what[0]!.toUpperCase() + what.slice(1));
  const storm = has("TS"), snow = has("SN") ?? has("SG") ?? has("PL"), rain = has("RA") ?? has("GR") ?? has("GS"), drizzle = has("DZ"), fog = has("FG");
  if (storm) return { ...base, kind: "storm", words: "Thunderstorm", falling: rain || snow ? Math.max(0.7, hard(storm)) : 0.3, cloud: Math.max(cloud, 0.95) };
  if (snow) return { ...base, kind: "snow", words: say(snow, "snow"), falling: hard(snow), cloud: Math.max(cloud, 0.9) };
  if (rain) return { ...base, kind: "rain", words: say(rain, "rain"), falling: hard(rain), cloud: Math.max(cloud, 0.85) };
  if (drizzle) return { ...base, kind: "rain", words: "Drizzle", falling: 0.2, cloud: Math.max(cloud, 0.85) };
  if (fog) return { ...base, kind: "fog", words: "Fog", falling: 0, cloud: Math.max(cloud, 0.6) };
  return { ...base, kind: cloud > 0.6 ? "cloud" : "clear", words: cloud > 0.9 ? "Overcast" : cloud > 0.6 ? "Mostly cloudy" : cloud > 0.1 ? "Some clouds" : "Clear", falling: 0, cloud };
}
export const isWet = (r: Report): boolean => r.kind === "rain" || r.kind === "storm" || r.kind === "snow" || r.kind === "fog";
