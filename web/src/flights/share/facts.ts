// What a shared flight's picture says. Pure, tested in test/share.test.ts. It is for sending to someone, so it never
// carries a seat, a booking code, notes, a friend's name or the plane's registration.
import { airProgress, landing, phase, takeoff } from "../../core/clock";
import * as fmt from "../../core/format";
import { best, code, delayMinutes, hasDeparted, PHASE_LABEL, type AirportRef, type Flight, type FlightEndpoint, type Secs } from "../../core/models";
import { isSample } from "../../store/flights";

export interface CardEnd { at: AirportRef; code: string; city: string; time: string; day: string; /** The first time, when it moved. */ was?: string }
export interface CardFacts {
  number: string; airline: string; sample: boolean; from: CardEnd; to: CardEnd; type?: string;
  status: { text: string; tone: "good" | "warn" | "bad" }; cancelled: boolean;
  took: string; more: [label: string, value: string][];
  /** 0 to 1 along the way. */
  along: number;
  /** The moment whose sunlight the Earth is drawn in. */
  light: Secs;
  words: string;
}
function end(e: FlightEndpoint): CardEnd {
  const time = fmt.time(best(e), e.airport.tz), was = Math.abs(delayMinutes(e)) >= 5 ? fmt.time(e.scheduled, e.airport.tz) : undefined;
  return { at: e.airport, code: code(e.airport), city: e.airport.city, time, day: fmt.day(best(e), e.airport.tz), ...(was && was !== time ? { was } : {}) };
}
export function cardFacts(f: Flight, t: Secs): CardFacts {
  const p = phase(f, t), d = f.departure, a = f.arrival, gone = hasDeparted(p), late = delayMinutes(gone ? a : d), from = end(d), to = end(a);
  const waiting = p === "scheduled" || p === "checkIn" || p === "unknown", bad = p === "cancelled" || p === "diverted";
  const text = p === "arrived" ? (late >= 5 ? `Arrived ${fmt.delay(late)}` : "Arrived on time") : waiting ? (late >= 5 ? fmt.delay(late) : "On time") : PHASE_LABEL[p];
  const more: CardFacts["more"] = [];
  if (!bad) {
    // Before the door closes it is where to leave from that helps, and after that where to meet.
    const side = gone ? a : d, say = gone ? "Arrives at" : "Leaves from", where = [side.terminal && `Terminal ${side.terminal}`, side.gate && `Gate ${side.gate}`].filter(Boolean).join(", ");
    if (where) more.push([say, where]);
    if (gone && a.baggageBelt) more.push(["Bags", `Belt ${a.baggageBelt}`]);
  }
  if (f.aircraft?.model) more.push(["Plane", f.aircraft.model]);
  const took = fmt.duration(best(a) - best(d)), sample = isSample(f);
  return {
    number: f.number, airline: f.airlineName, sample, from, to, ...(f.aircraft?.typeCode ? { type: f.aircraft.typeCode } : {}), status: { text, tone: bad ? "bad" : late >= 15 ? "warn" : "good" }, cancelled: p === "cancelled", took, more: more.slice(0, 3),
    along: airProgress(f, t), light: p === "arrived" || p === "landed" ? landing(f) : gone ? t : takeoff(f),
    words: `${sample ? "Sample flight. " : ""}${f.number}, ${f.airlineName}. ${from.city} to ${to.city}. ${p === "cancelled" ? "Cancelled." : `${text}. Leaves ${from.time}, ${from.day}. Arrives ${to.time}, ${to.day}.`}`,
  };
}
