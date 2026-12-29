// A flight's link: the page anyone with it can open, at /s/<id>#<key> on the server (backend/src/share.ts), the same page
// the phone app shares. The details are sealed here with a key that is only in the link. The picture and its title are
// not, because a chat's own server fetches a link's preview and never sees the key. Neither carries a seat, a booking
// code, notes or a friend's name.
import { landing, phase } from "../../core/clock";
import { best, code, delayMinutes, hasDeparted, type Flight, type FlightEndpoint, type Secs } from "../../core/models";
import { flights, isSample } from "../../store/flights";
import { readJSON, writeJSON } from "../../store/store";
import { toBase64, toBase64URL } from "../../sync/identity";

const KEPT = "contrail.links", GRACE = 6 * 3600, AHEAD = 30 * 86400;
/** `token` is what lets this device change the page or take it down. `ends` is when it goes by itself. */
interface Kept { id: string; key: string; token: string; ends: Secs; /** The server has answered that it is up. */ up?: boolean }
type All = Record<string, Kept>;
const all = (): All => readJSON<All>(KEPT, {});
const keep = (flight: string, k: Kept | null): void => { const next = all(); if (k) next[flight] = k; else delete next[flight]; writeJSON(KEPT, next); };
const address = (k: Kept) => `${location.origin}/s/${k.id}#${k.key}`;

/** The link this device already made for a flight, while it still opens. */
export function linkOf(flight: string, t: Secs): string | null { const k = all()[flight]; return k?.up && k.ends > t ? address(k) : null; }
/** Why a flight can't have one: the server keeps pages from 30 days before landing to 6 hours after. */
export function linkTooEarlyOrLate(f: Flight, t: Secs): "early" | "late" | null { const at = best(f.arrival); return at + GRACE <= t ? "late" : at > t + AHEAD ? "early" : null; }

/** What the page shows, as backend/src/sharePage.ts reads it. */
export function pageDetails(f: Flight, t: Secs): Record<string, unknown> {
  const p = phase(f, t), ms = (s: Secs | undefined) => (s === undefined ? undefined : Math.round(s * 1000));
  const end = (e: FlightEndpoint) => ({ code: code(e.airport), city: e.airport.city, tz: e.airport.tz, sched: ms(e.scheduled), est: ms(e.revised), act: ms(e.actual), terminal: e.terminal, gate: e.gate, delay: Math.round(delayMinutes(e)), lat: e.airport.lat, lon: e.airport.lon });
  return {
    v: 1, saved: true, number: f.number, airline: isSample(f) ? `Sample flight, ${f.airlineName}` : f.airlineName, airlineCode: f.airlineIATA, status: p,
    dep: end(f.departure), arr: { ...end(f.arrival), belt: f.arrival.baggageBelt }, updated: ms(t),
    ...(hasDeparted(p) ? { ldg: ms(landing(f)) } : {}), ...(f.divertedTo ? { div: code(f.divertedTo) } : {}),
  };
}
export async function sealPage(text: string, id: string, key: Uint8Array<ArrayBuffer>, nonce: Uint8Array<ArrayBuffer> = crypto.getRandomValues(new Uint8Array(12))): Promise<string> {
  const enc = new TextEncoder(), k = await crypto.subtle.importKey("raw", key, "AES-GCM", false, ["encrypt"]);
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv: nonce, additionalData: enc.encode(`contrail-share-v1:${id}`) }, k, enc.encode(text)));
  const out = new Uint8Array(12 + ct.length); out.set(nonce); out.set(ct, 12);
  return toBase64(out);
}
const random = (n: number) => crypto.getRandomValues(new Uint8Array(n));
const fromURL = (s: string) => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));
const send = (k: Kept, method: string, path = "", body?: BodyInit, headers: Record<string, string> = {}) =>
  fetch(`/v1/share/${k.id}${path}`, { method, body: body ?? null, headers: { authorization: `Bearer ${k.token}`, ...headers }, signal: AbortSignal.timeout(20_000) });

/** Puts the flight as it stands now on its page, making the page the first time, and answers its link. */
export async function putLink(f: Flight, t: Secs, title: string, picture: Blob | null): Promise<string> {
  const had = all()[f.id], arrival = Math.round(best(f.arrival));
  const k: Kept = { ...(had && had.ends > t ? had : { id: toBase64URL(random(16)), key: toBase64URL(random(32)), token: Array.from(random(32), (b) => b.toString(16).padStart(2, "0")).join("") }), ends: arrival + GRACE };
  const blob = await sealPage(JSON.stringify(pageDetails(f, t)), k.id, fromURL(k.key));
  // Kept before it is sent, so that a page made by a request whose answer was lost can still be taken down.
  keep(f.id, k);
  let r: Response;
  try { r = await send(k, "PUT", "", JSON.stringify({ blob, arrival }), { "content-type": "application/json" }); } catch (e) { if (!had?.up) void stopLink(f.id).catch(() => undefined); throw e; }
  if (!r.ok) { if (!had?.up) keep(f.id, null); throw new Error(`share ${r.status}`); }
  keep(f.id, { ...k, up: true });
  // The link works without its picture, so a picture that fails doesn't hold it up.
  if (picture) await send(k, "PUT", "/card", picture, { "content-type": "image/jpeg", "x-card-title": encodeURIComponent(title.slice(0, 90)) }).catch(() => undefined);
  return address(k);
}
/** Takes the page down. Throws when the server didn't answer, and the link then still counts as on. */
export async function stopLink(flight: string): Promise<void> {
  const k = all()[flight]; if (!k) return;
  const r = await send(k, "DELETE");
  if (!r.ok && r.status !== 404) throw new Error(`share ${r.status}`);
  keep(flight, null);
}
/** When the app starts: forgets links that have ended, and takes down those whose flight has been removed. */
export async function tidyLinks(t: Secs): Promise<void> {
  const s = flights.get(); if (!s.ready) return;
  const here = new Set([...s.own, ...s.samples].map((f) => f.id));
  for (const [flight, k] of Object.entries(all())) { if (k.ends <= t) keep(flight, null); else if (!k.up || !here.has(flight)) await stopLink(flight).catch(() => undefined); }
}
