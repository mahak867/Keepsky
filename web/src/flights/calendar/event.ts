// A flight as a calendar event: a file any calendar opens, or Google Calendar's own "new event" page already filled in.
// The title, place, times and reminder are the phone app's (Keepsky/Services/CalendarEvents.swift). Pure, tested in
// test/calendar.test.ts. The times are written in UTC, which every calendar turns into the reader's own, so a flight
// between two time zones or past midnight keeps its real length. A seat, booking code and notes are never in it.
import { phase } from "../../core/clock";
import * as fmt from "../../core/format";
import { best, code, isFinished, type AirportRef, type Flight, type FlightEndpoint, type Secs } from "../../core/models";
import { NAME } from "../../early/brand";
import { isSample } from "../../store/flights";
import { readJSON, writeJSON } from "../../store/store";

/** When to leave, in minutes before the flight: the phone app's typical drive and its time at the airport, longer for a flight abroad. */
const leave = (f: Flight): number => 45 + (f.departure.airport.country === f.arrival.airport.country ? 90 : 150);
export interface CalendarEvent { uid: string; title: string; start: Secs; end: Secs; tz: string; place: string; lat: number; lon: number; notes: string; remind: number }

/** "Terminal 5" for "5", "T5" or "Terminal 5". */
export function terminal(raw?: string): string | undefined {
  const t = (raw ?? "").trim(), bare = t.replace(/^term(inal|\.)?\s*/i, "").replace(/^T(?=\d)/i, "") || t;
  return bare ? `Terminal ${bare}` : undefined;
}
export const place = (a: AirportRef, t?: string): string => [a.name || code(a), terminal(t)].filter(Boolean).join(", ");
const at = (e: FlightEndpoint) => `${fmt.time(best(e), e.airport.tz)}, ${fmt.day(best(e), e.airport.tz)} (${fmt.zone(best(e), e.airport.tz, e.airport.city)})`;

/** Only while the flight is still to land: after that there is nothing left to be on time for. */
export const canAdd = (f: Flight, t: Secs): boolean => { const p = phase(f, t); return !isFinished(p) && p !== "landed"; };
export function calendarEvent(f: Flight, t: Secs): CalendarEvent {
  const d = f.departure, a = f.arrival, start = Math.round(best(d)), sample = isSample(f);
  return {
    uid: `${f.id.toLowerCase()}@keepsky`, title: `${sample ? "Sample: " : ""}✈︎ ${f.number} ${code(d.airport)} → ${code(a.airport)}`, start, end: Math.max(start, Math.round(best(a))), tz: d.airport.tz,
    place: place(d.airport, d.terminal), lat: d.airport.lat, lon: d.airport.lon, remind: f.friendName ? 0 : leave(f),
    notes: [
      ...(sample ? ["A sample flight. No such flight exists."] : []), `${f.number}, ${f.airlineName}`,
      `Leaves ${d.airport.city} ${at(d)}${d.gate ? `, gate ${d.gate}` : ""}`, `Lands in ${a.airport.city} ${at(a)}${a.terminal ? `, ${terminal(a.terminal)!.toLowerCase()}` : ""}`,
      `Times from ${NAME} on ${fmt.day(t)}, ${fmt.time(t)}. They don't change here if the flight does.`,
    ].join("\n"),
  };
}

const utc = (s: Secs) => new Date(s * 1000).toISOString().replace(/[-:]|\.\d+/g, "");
const escape = (s: string) => s.replace(/[\\;,]/g, "\\$&").replace(/\r?\n/g, "\\n");
/** No line longer than 75 bytes, and no letter cut in two (RFC 5545, 3.1). */
function fold(line: string): string {
  let out = "", size = 0;
  for (const ch of line) { const n = new TextEncoder().encode(ch).length; if (size + n > 75) { out += "\r\n "; size = 1; } out += ch; size += n; }
  return out;
}
export function calendarFile(e: CalendarEvent, t: Secs): string {
  return [
    "BEGIN:VCALENDAR", "VERSION:2.0", `PRODID:-//${NAME}//Web//EN`, "CALSCALE:GREGORIAN", "METHOD:PUBLISH", "BEGIN:VEVENT",
    // The same flight keeps its name and a later copy has a higher number, so a calendar that can replaces the one it has.
    `UID:${e.uid}`, `SEQUENCE:${Math.max(0, Math.floor((t - 1_767_225_600) / 60))}`, `DTSTAMP:${utc(t)}`, `DTSTART:${utc(e.start)}`, `DTEND:${utc(e.end)}`,
    `SUMMARY:${escape(e.title)}`, `LOCATION:${escape(e.place)}`, ...(e.lat || e.lon ? [`GEO:${e.lat.toFixed(5)};${e.lon.toFixed(5)}`] : []), `DESCRIPTION:${escape(e.notes)}`, "TRANSP:OPAQUE",
    "BEGIN:VALARM", "ACTION:DISPLAY", `DESCRIPTION:${escape(e.title)}`, `TRIGGER:${e.remind ? `-PT${e.remind}M` : "PT0M"}`, "END:VALARM", "END:VEVENT", "END:VCALENDAR", "",
  ].map(fold).join("\r\n");
}
export const googleLink = (e: CalendarEvent): string =>
  `https://calendar.google.com/calendar/render?${new URLSearchParams({ action: "TEMPLATE", text: e.title, dates: `${utc(e.start)}/${utc(e.end)}`, ctz: e.tz, location: e.place, details: e.notes })}`;

// Which flights were sent to a calendar from this browser, and with which times, so that the app can say when those are
// no longer right. It can't see the calendar itself, so it never says what is in it.
const KEPT = "contrail.calendar";
type Sent = Record<string, [start: Secs, end: Secs]>;
export function keepSent(e: CalendarEvent, flight: string, t: Secs): void {
  const all = Object.fromEntries(Object.entries(readJSON<Sent>(KEPT, {})).filter(([, [, end]]) => end > t - 7 * 86400));
  writeJSON(KEPT, { ...all, [flight]: [e.start, e.end] });
}
export function forgetSent(flight: string): void { const { [flight]: _, ...rest } = readJSON<Sent>(KEPT, {}); writeJSON(KEPT, rest); }
/** "moved" when the times have changed by 5 minutes or more since, "cancelled" when it won't fly. */
export function outOfDate(f: Flight, t: Secs): "moved" | "cancelled" | null {
  const was = readJSON<Sent>(KEPT, {})[f.id]; if (!was) return null;
  const p = phase(f, t); if (p === "cancelled") return "cancelled";
  return canAdd(f, t) && (Math.abs(best(f.departure) - was[0]) >= 300 || Math.abs(best(f.arrival) - was[1]) >= 300) ? "moved" : null;
}
