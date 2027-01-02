import { beforeEach, describe, expect, it } from "vitest";
import { calendarEvent, calendarFile, canAdd, googleLink, keepSent, outOfDate, place, terminal } from "../src/flights/calendar/event";
import { flight, T } from "./helpers";

const H = 3600, lines = (s: string) => s.replace(/\r\n /g, "").split("\r\n");
describe("a flight as a calendar event", () => {
  const f = { ...flight({ dep: T + 5 * H, from: "DEL", to: "LHR" }), seat: "31K", bookingCode: "QX7PLM", notes: "Bring the ring", friendName: undefined };
  f.departure.terminal = "T3"; f.departure.gate = "14B";
  it("has the phone app's title, place and reminder", () => {
    const e = calendarEvent(f, T);
    expect(e.title).toBe("✈︎ VL 12 DEL → LHR"); expect(e.place).toBe("Indira Gandhi International Airport, Terminal 3"); expect(e.remind).toBe(195);
    expect(calendarEvent(flight({ dep: T + H, from: "DEL", to: "BOM" }), T).remind).toBe(135);
    expect(calendarEvent({ ...f, friendName: "Asha" }, T).remind).toBe(0);
  });
  it("never has a seat, booking code, notes or a friend's name", () => {
    const e = calendarEvent({ ...f, friendName: "Asha" }, T), said = calendarFile(e, T) + decodeURIComponent(googleLink(e));
    for (const x of ["31K", "QX7PLM", "ring", "Asha"]) expect(said).not.toContain(x);
  });
  it("keeps its real length across time zones and midnight", () => {
    // Leaves Tokyo at 23:30 on the 25th and lands in Honolulu at 11:30 the same morning, by the clocks there.
    const dep = Date.UTC(2026, 11, 25, 14, 30) / 1000, g = flight({ dep, from: "HND", to: "HNL" }); g.arrival.scheduled = dep + 7 * H;
    const file = lines(calendarFile(calendarEvent(g, T), T));
    expect(file).toContain("DTSTART:20261225T143000Z"); expect(file).toContain("DTEND:20261225T213000Z");
    const notes = calendarEvent(g, T).notes;
    expect(notes).toMatch(/Leaves Tokyo 11:30\sPM, Fri, Dec 25 \(Tokyo time\)/); expect(notes).toMatch(/Lands in Honolulu 11:30\sAM, Fri, Dec 25 \(HST\)/);
    expect(new URL(googleLink(calendarEvent(g, T))).searchParams.get("ctz")).toBe("Asia/Tokyo");
  });
  it("uses the newest times, and never ends before it starts", () => {
    const g = flight({ dep: T + 5 * H }); g.departure.revised = T + 30 * H;
    const e = calendarEvent(g, T); expect(e.start).toBe(T + 30 * H); expect(e.end).toBe(e.start);
  });
  it("is a file calendars accept", () => {
    const text = calendarFile(calendarEvent(f, T), T), file = lines(text);
    for (const l of text.split("\r\n")) expect(new TextEncoder().encode(l).length).toBeLessThanOrEqual(75);
    expect(text.replace(/\r\n/g, "")).not.toMatch(/[\r\n]/); expect(text.endsWith("END:VCALENDAR\r\n")).toBe(true);
    expect(file).toContain("LOCATION:Indira Gandhi International Airport\\, Terminal 3"); expect(file).toContain("TRIGGER:-PT195M"); expect(file).toContain("DTSTAMP:20261224T060000Z");
    expect(file.find((l) => l.startsWith("DESCRIPTION:VL 12"))).toContain("\\nLeaves Delhi");
    // Added again later, it is the same event with a higher number.
    const later = lines(calendarFile(calendarEvent(f, T + H), T + H)), get = (x: string[], k: string) => x.find((l) => l.startsWith(k))!;
    expect(get(later, "UID:")).toBe(get(file, "UID:")); expect(Number(get(later, "SEQUENCE:").slice(9))).toBeGreaterThan(Number(get(file, "SEQUENCE:").slice(9)));
  });
  it("marks a sample, and reads terminals however they are written", () => {
    const e = calendarEvent(flight({ dep: T + H, source: "demo" }), T); expect(e.title).toMatch(/^Sample: /); expect(e.notes).toMatch(/^A sample flight/);
    expect(["5", "T5", "Terminal 5", "term. 5", "International", "", undefined].map(terminal)).toEqual(["Terminal 5", "Terminal 5", "Terminal 5", "Terminal 5", "Terminal International", undefined, undefined]);
    expect(place(f.departure.airport)).toBe("Indira Gandhi International Airport");
  });
});
describe("when the flight changes afterwards", () => {
  beforeEach(() => localStorage.clear());
  it("says so, but only for a flight that was sent to a calendar", () => {
    const f = flight({ dep: T + 5 * H }); expect(outOfDate(f, T)).toBeNull();
    keepSent(calendarEvent(f, T), f.id, T); expect(outOfDate(f, T)).toBeNull();
    f.departure.revised = f.departure.scheduled + 240; expect(outOfDate(f, T)).toBeNull();
    f.departure.revised = f.departure.scheduled + 1200; expect(outOfDate(f, T)).toBe("moved");
    keepSent(calendarEvent(f, T), f.id, T); expect(outOfDate(f, T)).toBeNull();
    expect(outOfDate({ ...f, phase: "cancelled", phaseIsReported: true }, T)).toBe("cancelled");
  });
  it("can't be added once it has landed or was cancelled", () => {
    const f = flight({ dep: T }); expect(canAdd(f, T - H)).toBe(true); expect(canAdd(f, T + 3 * H)).toBe(true); expect(canAdd(f, T + 12 * H)).toBe(false);
    expect(canAdd({ ...f, phase: "cancelled", phaseIsReported: true }, T - H)).toBe(false);
  });
});
