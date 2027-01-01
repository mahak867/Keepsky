// Flight lookups for every app, with the owner's one AeroDataBox key (AERODATABOX_KEY). Off until that secret is set.
//
// The key's monthly plan is shared by everyone, so three things keep it whole:
//   1. Answers are kept and shared: a flight that many people follow is asked for once, and again only when something
//      could have changed (freshFor). AeroDataBox allows keeping answers for 7 days; nothing here lives longer.
//   2. Each device key and network address has a limit (LOOKUP_LIMITS).
//   3. The month has a cap that can't be passed: units are booked in one statement before the source is asked, and a
//      booking that would go over it isn't made. Boards and past flights stop earlier, so that followed flights go on.
// When nothing can be asked, an older answer is given with its real age, or an error says why. Nothing is made up.

import type { Env } from "./env";
import { HttpError, clientIP } from "./http";
import { parseFlightNumber } from "./importParser";
import { utcDay } from "./schedule";

const H = 3600, DAY = 86400;
type Fetcher = (url: string, init: RequestInit) => Promise<Response>;

/** What an AeroDataBox call costs, in its "API units" (doc.aerodatabox.com, January 2027: tier 1 is 1, tier 2 is 2, tier 3 is 6). */
const UNITS = { flights: 2, plane: 2, aircraft: 1, board: 2, history: 6 } as const;
export type LookupKind = keyof typeof UNITS;

export const LOOKUP_LIMITS = {
  /** Everyone together, per billing month. A little under the cheapest plan's 5,000. */
  month: 4_800,
  /** Share of the month after which boards and past flights aren't asked for any more, in percent. */
  browsePercent: 70,
  /** One device key, per billing month and per day. */
  keyMonth: 600,
  keyDay: 200,
  /** One network address per day: keys are free to make, addresses aren't. */
  ipDay: 400,
};
const SETTINGS: Record<keyof typeof LOOKUP_LIMITS, string> = {
  month: "LOOKUP_UNITS_PER_MONTH", browsePercent: "LOOKUP_BROWSE_PERCENT", keyMonth: "LOOKUP_UNITS_PER_KEY_MONTH", keyDay: "LOOKUP_UNITS_PER_KEY_DAY", ipDay: "LOOKUP_UNITS_PER_IP_DAY",
};
export function lookupLimits(env: object): typeof LOOKUP_LIMITS {
  const vars = env as Record<string, unknown>, out = { ...LOOKUP_LIMITS };
  for (const k of Object.keys(SETTINGS) as (keyof typeof LOOKUP_LIMITS)[]) {
    const raw = vars[SETTINGS[k]];
    if (typeof raw === "string" && /^\d{1,7}$/.test(raw.trim())) out[k] = Number(raw.trim());
  }
  return out;
}

export const lookupsOn = (env: Env): boolean => Boolean(env.AERODATABOX_KEY) && lookupLimits(env).month > 0;

/** The shop the plan was bought in: RapidAPI, or API.Market (LOOKUP_SHOP = "apimarket"). The answers are the same. */
function shop(env: Env, key: string): { base: string; headers: Record<string, string> } {
  if (env.LOOKUP_SHOP === "apimarket") return { base: "https://prod.api.market/api/v1/aedbx/aerodatabox", headers: { "x-api-market-key": key } };
  const host = "aerodatabox.p.rapidapi.com";
  return { base: `https://${host}`, headers: { "X-RapidAPI-Key": key, "X-RapidAPI-Host": host } };
}

// MARK: Time

/** First day of the billing month `now` falls in. LOOKUP_RESET_DAY is the day of the month the plan renews (1 to 28). */
export function billingMonth(now: number, resetDay = 1): string {
  const d = new Date(now * 1000), day = Math.min(28, Math.max(1, Math.floor(resetDay) || 1));
  const month = d.getUTCDate() >= day ? d.getUTCMonth() : d.getUTCMonth() - 1;
  return new Date(Date.UTC(d.getUTCFullYear(), month, day)).toISOString().slice(0, 10);
}
/** Seconds until the next billing month starts. */
export function untilRenewal(now: number, resetDay = 1): number {
  const start = new Date(`${billingMonth(now, resetDay)}T00:00:00Z`);
  return Date.UTC(start.getUTCFullYear(), start.getUTCMonth() + 1, start.getUTCDate()) / 1000 - now;
}

const seconds = (t: unknown): number | null => {
  const raw = typeof t === "string" ? t : typeof t === "object" && t !== null ? (t as { utc?: unknown }).utc : null;
  const ms = typeof raw === "string" ? Date.parse(raw.trim().replace(" ", "T")) : NaN;
  return Number.isFinite(ms) ? ms / 1000 : null;
};

/**
 * How long a flight's answer stands before the source is asked again. Slow while nothing changes, every 15 minutes
 * around departure and landing, half an hour in between, and never again once the flight is over.
 */
export function freshFor(dep: number, arr: number, now: number): number {
  const toDep = dep - now;
  if (toDep > 14 * DAY) return 3 * DAY;
  if (toDep > 3 * DAY) return 2 * DAY;
  if (toDep > DAY) return 12 * H;
  if (toDep > 6 * H) return Math.min(3 * H, toDep - 6 * H + 60);
  if (toDep > 2 * H) return Math.min(H, toDep - 2 * H + 60);
  if (now > arr + 2 * H) return 7 * DAY;
  if (now > dep + H / 2 && now < arr - H) return Math.min(H / 2, arr - H - now + 60);
  return 15 * 60;
}
/** The soonest any leg in the answer may change. */
export function freshForAnswer(json: unknown, now: number): number {
  const times = (Array.isArray(json) ? json : [json]).flatMap((leg): number[] => {
    const side = (k: string) => (leg as Record<string, Record<string, unknown>> | null)?.[k];
    const best = (k: string) => seconds(side(k)?.revisedTime) ?? seconds(side(k)?.scheduledTime);
    const dep = best("departure"), arr = best("arrival");
    return dep === null ? [] : [freshFor(dep, Math.max(arr ?? 0, dep + H), now)];
  });
  return times.length ? Math.min(...times) : 15 * 60;
}

// MARK: Units

/** Books units if the total stays within `max`; one statement, so no two requests can pass the cap together. */
export async function book(db: D1Database, period: string, who: string, units: number, max: number): Promise<boolean> {
  const row = await db
    .prepare(
      `INSERT INTO lookup_units (period, who, units) SELECT ?1, ?2, ?3 WHERE ?3 <= ?4
  ON CONFLICT (period, who) DO UPDATE SET units = lookup_units.units + excluded.units WHERE lookup_units.units + excluded.units <= ?4
  RETURNING units`,
    )
    .bind(period, who, units, max)
    .first<{ units: number }>();
  return row !== null;
}

/** Who asks. Nobody, when the server checks watched flights by itself (src/poller.ts has its own daily budget). */
export interface Asker { id: string; ip: string }

async function pay(env: Env, now: number, kind: LookupKind, asker: Asker | null): Promise<HttpError | null> {
  const lim = lookupLimits(env), units = UNITS[kind], resetDay = Number(env.LOOKUP_RESET_DAY ?? "1");
  const month = billingMonth(now, resetDay), day = `day:${utcDay(now)}`;
  const own: [string, string, number][] = asker ? [[month, `key:${asker.id}`, lim.keyMonth], [day, `key:${asker.id}`, lim.keyDay], [day, `ip:${asker.ip}`, lim.ipDay]] : [];
  if (own.length) {
    const rows = await env.DB.prepare("SELECT period, who, units FROM lookup_units WHERE (period = ?1 AND who = ?2) OR (period = ?3 AND who IN (?2, ?4))")
      .bind(month, own[0][1], day, own[2][1])
      .all<{ period: string; who: string; units: number }>();
    for (const [period, who, max] of own) {
      const used = rows.results.find((r) => r.period === period && r.who === who)?.units ?? 0;
      if (used + units > max) return new HttpError(403, "lookup_person_limit", period === month ? untilRenewal(now, resetDay) : DAY - (now % DAY));
    }
  }
  const browsing = kind === "board" || kind === "history";
  if (!(await book(env.DB, month, "all", units, browsing ? Math.floor((lim.month * lim.browsePercent) / 100) : lim.month))) return new HttpError(403, "lookup_month_limit", untilRenewal(now, resetDay));
  if (own.length) {
    await env.DB.batch(own.map(([period, who]) =>
      env.DB.prepare("INSERT INTO lookup_units (period, who, units) VALUES (?1, ?2, ?3) ON CONFLICT (period, who) DO UPDATE SET units = units + excluded.units").bind(period, who, units)));
  }
  return null;
}

// MARK: Asking

export interface Ask { kind: LookupKind; path: string; query: string }
export interface Answer {
  /** The source's JSON, or null when it knows no such flight, plane or airport. */
  body: string | null;
  fetchedAt: number;
  freshUntil: number;
  /** True when the source was asked for this one just now. */
  asked: boolean;
}

/** A D1 row holds 2 MB at most; a bigger answer is passed on without being kept. */
const MAX_KEPT = 1_500_000;
const CLAIM = 25;
const pause = (ms: number) => new Promise((r) => setTimeout(r, ms));

/**
 * The newest answer to `ask`, from the table while it is fresh, else from the source. Throws lookup_month_limit,
 * lookup_person_limit or lookup_busy only when there is no older answer to give.
 */
export async function answer(env: Env, ask: Ask, now: number, asker: Asker | null, fetcher: Fetcher = fetch, mayAsk?: () => Promise<boolean>): Promise<Answer> {
  const key = env.AERODATABOX_KEY;
  if (!key) throw new HttpError(501, "lookup_off");
  type Row = { body: string | null; fetched_at: number; fresh_until: number };
  const read = () => env.DB.prepare("SELECT body, fetched_at, fresh_until FROM lookup_answers WHERE ask = ?1 AND drop_at > ?2").bind(ask.path, now).first<Row>();
  const give = (r: Row, asked = false): Answer => ({ body: r.body, fetchedAt: r.fetched_at, freshUntil: r.fresh_until, asked });
  const kept = await read();
  if (kept && kept.fetched_at > 0 && kept.fresh_until > now) return give(kept);
  const older = kept && kept.fetched_at > 0 ? kept : null;

  // One request at a time asks the source; the others give the older answer or wait for the new one.
  const mine = await env.DB.prepare(
    "INSERT INTO lookup_answers (ask, drop_at, claim_until) VALUES (?1, ?2, ?3) ON CONFLICT (ask) DO UPDATE SET claim_until = excluded.claim_until WHERE lookup_answers.claim_until <= ?4 RETURNING ask",
  ).bind(ask.path, now + H, now + CLAIM, now).first();
  if (!mine) {
    if (older) return give(older);
    for (let i = 0; i < 4; i++) {
      await pause(700);
      const r = await read();
      if (r && r.fetched_at > 0) return give(r);
    }
    throw new HttpError(503, "lookup_busy");
  }
  const release = () => env.DB.prepare("UPDATE lookup_answers SET claim_until = 0 WHERE ask = ?1").bind(ask.path).run();
  const orOlder = async (e: HttpError): Promise<Answer> => {
    await release();
    if (older) return give(older);
    throw e;
  };
  if (mayAsk && !(await mayAsk())) return orOlder(new HttpError(403, "lookup_month_limit"));
  const refused = await pay(env, now, ask.kind, asker);
  if (refused) return orOlder(refused);

  const s = shop(env, key);
  const res = await fetcher(`${s.base}/${ask.path}${ask.query}`, { headers: s.headers, signal: AbortSignal.timeout(15_000) }).catch(() => null);
  const known = res?.ok && res.status !== 204;
  if (!res || (!known && res.status !== 204 && res.status !== 404)) {
    await res?.body?.cancel();
    return orOlder(new HttpError(503, "lookup_busy"));
  }
  let body: string | null = null, fresh = 6 * H;
  if (known) {
    body = (await res.text()).trim();
    if (!/^[[{]/.test(body)) return orOlder(new HttpError(503, "lookup_busy"));
    if (ask.kind === "flights") {
      try {
        fresh = freshForAnswer(JSON.parse(body), now);
      } catch {
        return orOlder(new HttpError(503, "lookup_busy"));
      }
    } else fresh = { plane: H, aircraft: 7 * DAY, board: 20 * 60, history: 12 * H }[ask.kind];
  }
  const row: Row = { body, fetched_at: now, fresh_until: now + Math.min(fresh, 7 * DAY) };
  if ((body?.length ?? 0) <= MAX_KEPT) {
    // A board is out of date in hours, so it doesn't stay for days.
    const keep = ask.kind === "board" ? 3 * H : 7 * DAY;
    await env.DB.prepare("UPDATE lookup_answers SET body = ?2, fetched_at = ?3, fresh_until = ?4, drop_at = ?5, claim_until = 0 WHERE ask = ?1").bind(ask.path, row.body, row.fetched_at, row.fresh_until, now + keep).run();
  } else await release();
  return give(row, true);
}

/** Deletes answers past their time and counters of days and months that are over. */
export async function cleanupLookups(env: Env, now: number): Promise<boolean> {
  try {
    await env.DB.batch([
      env.DB.prepare("DELETE FROM lookup_answers WHERE drop_at <= ?1").bind(now),
      env.DB.prepare("DELETE FROM lookup_units WHERE period LIKE 'day:%' AND period < ?1").bind(`day:${utcDay(now - DAY)}`),
      env.DB.prepare("DELETE FROM lookup_units WHERE period NOT LIKE 'day:%' AND period < ?1").bind(billingMonth(now, Number(env.LOOKUP_RESET_DAY ?? "1"))),
    ]);
    return true;
  } catch (e) {
    console.warn("lookup clean-up skipped:", e instanceof Error ? e.message : String(e));
    return false;
  }
}

// MARK: Questions

const NO_IMAGE = "?withAircraftImage=false&withLocation=true";
export const flightAsk = (number: string, day: string): Ask => ({ kind: "flights", path: `flights/number/${number}/${day}`, query: `${NO_IMAGE}&dateLocalRole=Departure` });

const isDay = (s: string, now: number): boolean => {
  const t = /^\d{4}-\d{2}-\d{2}$/.test(s) ? Date.parse(`${s}T00:00:00Z`) : NaN;
  return Number.isFinite(t) && new Date(t).toISOString().startsWith(s) && Math.abs(t / 1000 - now) < 370 * DAY;
};
const isReg = (s: string): boolean => /^[A-Z0-9][A-Z0-9-]{1,9}$/.test(s);

/** Turns "/v1/lookup/…" into a question, or null when it isn't one. Only these five, so the key can't be used for anything else. */
export function parseAsk(parts: string[], now: number): Ask | null {
  const [what, a = "", b = "", c = ""] = parts.map((p) => p.toUpperCase());
  const n = parseFlightNumber(a), number = n ? `${n.airline}${n.number}` : null;
  switch (what) {
    case "FLIGHTS":
      return number && parts.length === 3 && isDay(b, now) ? flightAsk(number, b) : null;
    case "HISTORY": {
      const days = (Date.parse(c) - Date.parse(b)) / 86400_000;
      return number && parts.length === 4 && isDay(b, now) && isDay(c, now) && days >= 0 && days <= 6 ? { kind: "history", path: `flights/number/${number}/${b}/${c}`, query: `?withAircraftImage=false&withLocation=false&dateLocalRole=Departure` } : null;
    }
    case "PLANE":
      return parts.length === 3 && isReg(a) && isDay(b, now) ? { kind: "plane", path: `flights/reg/${a}/${b}`, query: NO_IMAGE } : null;
    case "AIRCRAFT":
      return parts.length === 2 && isReg(a) ? { kind: "aircraft", path: `aircrafts/reg/${a}`, query: "?withImage=false" } : null;
    case "BOARD": {
      // From a whole local hour, 12 hours on: the same for everyone who looks at that airport in that hour.
      const m = /^(\d{4}-\d{2}-\d{2})T([01]\d|2[0-3])$/.exec(b);
      if (!m || parts.length !== 3 || !/^[A-Z]{3}$/.test(a) || !isDay(m[1], now)) return null;
      const end = new Date(Date.parse(`${m[1]}T${m[2]}:00:00Z`) + 12 * H * 1000 - 60_000).toISOString().slice(0, 16);
      return { kind: "board", path: `flights/airports/iata/${a}/${m[1]}T${m[2]}:00/${end}`, query: "?withLeg=false&direction=Both&withCancelled=true&withCodeshared=false&withCargo=false&withPrivate=false&withLocation=false" };
    }
    default:
      return null;
  }
}

/** GET /v1/lookup/flights/BA117/2027-02-03 and the like. The source's JSON comes as it is, with the time it was fetched. */
export async function handleLookup(req: Request, env: Env, url: URL, id: string, now: number, fetcher: Fetcher = fetch): Promise<Response> {
  if (req.method !== "GET") throw new HttpError(405, "method_not_allowed");
  if (!lookupsOn(env)) throw new HttpError(501, "lookup_off");
  const parts = url.pathname.slice("/v1/lookup/".length).split("/").map((p) => { try { return decodeURIComponent(p); } catch { return ""; } });
  const ask = parseAsk(parts, now);
  if (!ask) throw new HttpError(400, "bad_lookup");
  const a = await answer(env, ask, now, { id, ip: clientIP(req) }, fetcher);
  if (a.body === null) throw new HttpError(404, "not_found");
  return new Response(`{"source":"AeroDataBox","fetchedAt":${a.fetchedAt},"freshUntil":${a.freshUntil},"data":${a.body}}`, {
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", "x-content-type-options": "nosniff", "referrer-policy": "no-referrer" },
  });
}
