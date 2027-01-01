import { env, SELF } from "cloudflare:test";
import { beforeEach, describe, expect, it } from "vitest";
import type { Env } from "../src/env";
import { LOOKUP_LIMITS, answer, billingMonth, book, cleanupLookups, flightAsk, freshFor, handleLookup, parseAsk, untilRenewal } from "../src/lookup";

const NOW = Date.UTC(2027, 1, 3, 6) / 1000; // 3 February 2027, 06:00 UTC
const H = 3600, DAY = 86400;
const on = (more: Partial<Env> & Record<string, string> = {}): Env => ({ ...(env as Env), AERODATABOX_KEY: "owner-key", ...more });
const iso = (t: number) => new Date(t * 1000).toISOString().slice(0, 16).replace("T", " ") + "Z";
/** Made-up answers: no test here reaches AeroDataBox. */
const flight = (gate: string, dep = NOW + H, arr = NOW + 4 * H) =>
  JSON.stringify([{ number: "XX 12", status: "Expected", departure: { scheduledTime: { utc: iso(dep) }, gate }, arrival: { scheduledTime: { utc: iso(arr) } } }]);
const source = (bodies: (string | number)[]) => {
  const calls: { url: string; headers: Headers }[] = [];
  const fetcher = async (url: string, init: RequestInit) => {
    calls.push({ url, headers: new Headers(init.headers) });
    const b = bodies[Math.min(calls.length, bodies.length) - 1];
    return typeof b === "number" ? new Response(null, { status: b }) : new Response(b);
  };
  return { calls, fetcher };
};
const ask = flightAsk("XX12", "2027-02-03"), me = { id: "a".repeat(64), ip: "192.0.2.1" };
const spent = (who = "all") => env.DB.prepare("SELECT SUM(units) AS n FROM lookup_units WHERE who = ?1 AND period NOT LIKE 'day:%'").bind(who).first<number>("n");
const call = (path: string, e: Env, fetcher = source([flight("A1")]).fetcher, id = me.id) =>
  handleLookup(new Request(`https://x.test/v1/lookup/${path}`), e, new URL(`https://x.test/v1/lookup/${path}`), id, NOW, fetcher);

beforeEach(async () => {
  await env.DB.batch(["lookup_answers", "lookup_units"].map((t) => env.DB.prepare(`DELETE FROM ${t}`)));
});

describe("flight lookups", () => {
  it("ask the source once and share the answer, with the time it was fetched", async () => {
    const s = source([flight("A1"), flight("A2")]);
    const first = await call("flights/xx0012/2027-02-03", on(), s.fetcher);
    expect(await first.json()).toMatchObject({ source: "AeroDataBox", fetchedAt: NOW, freshUntil: NOW + 900, data: [{ number: "XX 12", departure: { gate: "A1" } }] });
    expect(s.calls[0].url).toBe("https://aerodatabox.p.rapidapi.com/flights/number/XX12/2027-02-03?withAircraftImage=false&withLocation=true&dateLocalRole=Departure");
    expect(s.calls[0].headers.get("x-rapidapi-key")).toBe("owner-key");
    // Someone else, a little later: the same answer, its real age, and nothing spent.
    const other = await answer(on(), ask, NOW + 600, { id: "b".repeat(64), ip: "192.0.2.2" }, s.fetcher);
    expect([s.calls.length, other.fetchedAt, other.asked, await spent()]).toEqual([1, NOW, false, 2]);
    // Once it is old the source is asked again.
    const later = await answer(on(), ask, NOW + 900, me, s.fetcher);
    expect([s.calls.length, later.fetchedAt, await spent()]).toEqual([2, NOW + 900, 4]);
  });

  it("keep that a flight isn't known, and say so", async () => {
    const s = source([204]);
    await expect(call("flights/XX12/2027-02-03", on(), s.fetcher)).rejects.toMatchObject({ status: 404, code: "not_found" });
    await expect(call("flights/XX12/2027-02-03", on(), s.fetcher)).rejects.toMatchObject({ status: 404 });
    expect(s.calls.length).toBe(1);
  });

  it("never pass the month's cap, also when many ask at once", async () => {
    const e = on({ LOOKUP_UNITS_PER_MONTH: "7" }), s = source([flight("A1")]);
    const all = await Promise.allSettled(Array.from({ length: 12 }, (_, i) => answer(e, flightAsk(`XX${i + 1}`, "2027-02-03"), NOW, { id: String(i), ip: `192.0.2.${i}` }, s.fetcher)));
    expect([s.calls.length, all.filter((r) => r.status === "fulfilled").length, await spent()]).toEqual([3, 3, 6]);
    for (const r of all) if (r.status === "rejected") expect(r.reason).toMatchObject({ status: 403, code: "lookup_month_limit", retryAfter: untilRenewal(NOW) });
    // A flight someone already has keeps its last answer and its age: nothing newer is claimed.
    const old = await answer(e, flightAsk("XX1", "2027-02-03"), NOW + 2 * H, me, s.fetcher);
    expect([old.fetchedAt, s.calls.length]).toEqual([NOW, 3]);
    // The next billing month starts from nothing.
    const next = NOW + untilRenewal(NOW);
    expect((await answer(e, flightAsk("XX1", "2027-02-03"), next, me, s.fetcher)).fetchedAt).toBe(next);
  });

  it("hold one person and one network to their share", async () => {
    const s = source([flight("A1")]), e = on({ LOOKUP_UNITS_PER_KEY_DAY: "4", LOOKUP_UNITS_PER_IP_DAY: "6" });
    await answer(e, flightAsk("XX1", "2027-02-03"), NOW, me, s.fetcher);
    await answer(e, flightAsk("XX2", "2027-02-03"), NOW, me, s.fetcher);
    await expect(answer(e, flightAsk("XX3", "2027-02-03"), NOW, me, s.fetcher)).rejects.toMatchObject({ status: 403, code: "lookup_person_limit" });
    // A new key from the same address gets the address's rest only.
    await answer(e, flightAsk("XX3", "2027-02-03"), NOW, { ...me, id: "c" }, s.fetcher);
    await expect(answer(e, flightAsk("XX4", "2027-02-03"), NOW, { ...me, id: "d" }, s.fetcher)).rejects.toMatchObject({ code: "lookup_person_limit" });
    expect([s.calls.length, await spent()]).toEqual([3, 6]);
  });

  it("stop boards and past flights before flights people follow", async () => {
    const e = on({ LOOKUP_UNITS_PER_MONTH: "10" }), s = source(['{"departures":[],"arrivals":[]}']);
    await book(env.DB, billingMonth(NOW), "all", 6, 10);
    await expect(call("board/DEL/2027-02-03T10", e, s.fetcher)).rejects.toMatchObject({ code: "lookup_month_limit" });
    expect((await call("flights/XX12/2027-02-03", e)).status).toBe(200);
    expect(s.calls.length).toBe(0);
  });

  it("one request at a time asks the source for the same flight", async () => {
    let open!: () => void;
    const gate = new Promise<void>((r) => (open = r));
    let n = 0;
    const slow = async () => { n++; await gate; return new Response(flight("A1")); };
    const both = [answer(on(), ask, NOW, me, slow), answer(on(), ask, NOW, me, slow)];
    await new Promise((r) => setTimeout(r, 100));
    open();
    expect((await Promise.all(both)).map((a) => a.fetchedAt)).toEqual([NOW, NOW]);
    expect([n, await spent()]).toEqual([1, 2]);
  });

  it("when the source fails, give the older answer or say it is busy", async () => {
    await expect(answer(on(), ask, NOW, me, source([500]).fetcher)).rejects.toMatchObject({ status: 503, code: "lookup_busy" });
    await answer(on(), ask, NOW + 60, me, source([flight("A1")]).fetcher);
    expect((await answer(on(), ask, NOW + H, me, source([429]).fetcher)).fetchedAt).toBe(NOW + 60);
    expect((await answer(on(), ask, NOW + H + 60, me, source(["<html>"]).fetcher)).fetchedAt).toBe(NOW + 60);
  });

  it("are off without the key, and only for a device key", async () => {
    await expect(call("flights/XX12/2027-02-03", env as Env)).rejects.toMatchObject({ status: 501, code: "lookup_off" });
    await expect(call("flights/XX12/2027-02-03", on({ LOOKUP_UNITS_PER_MONTH: "0" }))).rejects.toMatchObject({ status: 501 });
    expect((await SELF.fetch("https://x.test/v1/lookup/flights/XX12/2027-02-03")).status).toBe(401);
    const off = await SELF.fetch("https://x.test/v1/lookup/flights/XX12/2027-02-03", { headers: { authorization: `Bearer ${"a".repeat(64)}` } });
    expect([off.status, await off.json()]).toEqual([501, { error: "lookup_off" }]);
  });

  it("use the other shop when the plan was bought there", async () => {
    const s = source([flight("A1")]);
    await answer(on({ LOOKUP_SHOP: "apimarket" }), ask, NOW, me, s.fetcher);
    expect(s.calls[0].url).toMatch(/^https:\/\/prod\.api\.market\/api\/v1\/aedbx\/aerodatabox\/flights\/number\/XX12\//);
    expect(s.calls[0].headers.get("x-rapidapi-key")).toBeNull();
  });
});

describe("questions", () => {
  it("are only these five", () => {
    const p = (s: string) => parseAsk(s.split("/"), NOW);
    expect(p("flights/ba-117/2027-02-03")?.path).toBe("flights/number/BA117/2027-02-03");
    expect(p("history/BA117/2027-01-27/2027-02-02")).toMatchObject({ kind: "history", path: "flights/number/BA117/2027-01-27/2027-02-02" });
    expect(p("plane/vt-abc/2027-02-03")?.path).toBe("flights/reg/VT-ABC/2027-02-03");
    expect(p("aircraft/VT-ABC")?.path).toBe("aircrafts/reg/VT-ABC");
    expect(p("board/DEL/2027-02-03T18")?.path).toBe("flights/airports/iata/DEL/2027-02-03T18:00/2027-02-04T05:59");
    for (const bad of ["flights/BA117", "flights/BA117/2027-02-30", "flights/BA117/2031-02-03", "flights/../2027-02-03", "history/BA117/2027-01-01/2027-02-02", "history/BA117/2027-02-02/2027-02-01",
      "board/DELH/2027-02-03T18", "board/DEL/2027-02-03T18:30", "aircraft/A?B", "airports/DEL", "flights/BA117/2027-02-03/x", ""]) expect(p(bad), bad).toBeNull();
  });
});

describe("time", () => {
  it("asks often only around departure and landing", () => {
    const dep = NOW + 30 * DAY, arr = dep + 3 * H;
    expect([freshFor(dep, arr, NOW), freshFor(dep, arr, dep - 5 * DAY), freshFor(dep, arr, dep - 2 * DAY)]).toEqual([3 * DAY, 2 * DAY, DAY / 2]);
    expect([freshFor(dep, arr, dep - H), freshFor(dep, arr, dep + H), freshFor(dep, arr, arr)]).toEqual([900, 1800, 900]);
    expect(freshFor(dep, arr, arr + 3 * H)).toBe(7 * DAY);
    // Never sleeps past the next, faster stretch.
    expect(freshFor(dep, arr, dep - 6 * H - 300)).toBe(360);
  });

  it("one followed flight, looked at all the time for three days, costs at most 60 calls", () => {
    const dep = NOW + 3 * DAY, arr = dep + 3 * H;
    let calls = 0;
    for (let t = NOW; t <= arr + 2 * H; t += freshFor(dep, arr, t)) calls++;
    expect(calls).toBeLessThanOrEqual(60);
    expect(calls * 2).toBeLessThan(LOOKUP_LIMITS.keyDay);
  });

  it("counts the month from the day the plan renews", () => {
    const t = (s: string) => Date.parse(s) / 1000;
    expect(billingMonth(t("2027-02-03T00:00:00Z"))).toBe("2027-02-01");
    expect(billingMonth(t("2027-02-03T00:00:00Z"), 15)).toBe("2027-01-15");
    expect(billingMonth(t("2027-01-03T00:00:00Z"), 15)).toBe("2026-12-15");
    expect(untilRenewal(t("2027-02-14T00:00:00Z"), 15)).toBe(DAY);
  });

  it("nothing is kept past seven days", async () => {
    await answer(on(), ask, NOW, me, source([flight("A1", NOW - 9 * H, NOW - 6 * H)]).fetcher);
    await cleanupLookups(env as Env, NOW + 7 * DAY - 60);
    expect(await env.DB.prepare("SELECT COUNT(*) AS n FROM lookup_answers").first("n")).toBe(1);
    await cleanupLookups(env as Env, NOW + 7 * DAY);
    expect(await env.DB.prepare("SELECT COUNT(*) AS n FROM lookup_answers").first("n")).toBe(0);
    expect((await env.DB.prepare("SELECT period FROM lookup_units").all<{ period: string }>()).results.every((r) => r.period === "2027-02-01")).toBe(true);
    await cleanupLookups(env as Env, NOW + 40 * DAY);
    expect(await env.DB.prepare("SELECT COUNT(*) AS n FROM lookup_units").first("n")).toBe(0);
  });
});
