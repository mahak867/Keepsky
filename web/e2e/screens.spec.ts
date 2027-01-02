// Pictures of every screen at phone and computer size, light and dark, into web/screens. Sample trips and made-up posts.
import { chromium, expect, test, type Page } from "@playwright/test";
import { answer, feedData } from "./fixtures/feed";
import { saveTrips } from "./fixtures/trips";
import { stubFeed, with3D } from "./stub";
import { friendsAnswer, PRIYA_ID } from "./fixtures/friends";

const only = process.env.SHOTS ? new RegExp(process.env.SHOTS) : /./;
const PLAN = { enabled: true, plan: "free", features: [], state: "none", source: null, period: null, expiresAt: null, renews: false, offlineUntil: null, badge: false, test: true };
type Shot = [name: string, path: string, act?: (p: Page) => Promise<unknown>];
/** On a phone an open flight shows its window; the map is behind this button. */
const toMap = async (p: Page) => { const b = p.getByRole("button", { name: "Show the map" }); if (await b.isVisible()) await b.click(); };
const sunny = async (p: Page) => { await p.locator(".sun").evaluate((e) => e.scrollIntoView({ block: "center" })); await p.locator(".plane-above.ready").waitFor({ timeout: 40_000 }).catch(() => undefined); await p.waitForTimeout(900); };
/** Pictures that need a person's own trips, at a set time. */
const OWN = /^5\d-/;
const satellite = async (p: Page) => { await p.getByRole("radio", { name: "Satellite" }).click(); await p.waitForTimeout(4000); };
/** Amsterdam to Barcelona, as the map frames it, and then closer. */
const europe = (closer: number) => async (p: Page) => { await p.getByRole("link", { name: /HY 702/ }).first().click(); await toMap(p); await satellite(p); for (let i = 0; i < closer; i++) { await p.getByRole("button", { name: "Zoom in" }).click(); await p.waitForTimeout(700); } await p.waitForTimeout(5000); };
/** The eastern United States at night, as in the picture the owner sent. */
const america = async (p: Page) => {
  await p.context().setGeolocation({ latitude: 35.1, longitude: -89, accuracy: 900 }); await me(p);
  await p.getByRole("button", { name: "Hide my location" }).click(); await p.getByRole("button", { name: "Zoom in" }).click(); await p.waitForTimeout(700);
  await p.getByRole("application").focus(); for (const k of ["ArrowRight", "ArrowRight", "ArrowRight", "ArrowDown"]) await p.keyboard.press(k); await p.waitForTimeout(6000);
};
const share = (flight: RegExp) => async (p: Page) => { await p.getByRole("link", { name: flight }).first().click(); await p.getByRole("button", { name: "More for this flight" }).click(); await p.getByRole("menuitem", { name: "Share flight" }).click(); await expect(p.getByRole("button", { name: "Save picture" })).toBeEnabled({ timeout: 40_000 }); await p.waitForTimeout(500); };
/** The server keeps links by the real clock, so these are taken at the real time. */
const linked = async (p: Page): Promise<string> => { await share(/HY 702/)(p); const copy = p.getByRole("button", { name: "Copy link" }); await expect(copy).toBeEnabled({ timeout: 60_000 }); await copy.click(); const box = p.getByRole("textbox", { name: "Link to this flight" }); await box.waitFor({ timeout: 30_000 }); return box.inputValue(); };
/** A chat drawn here from the page's own preview tags and picture, since a real one can't open a test server. */
const chat = async (p: Page) => {
  const link = await linked(p), url = link.split("#")[0]!, html = await (await p.request.get(url)).text(), tag = (n: string) => new RegExp(`property="og:${n}" content="([^"]*)"`).exec(html)![1]!, card = (await (await p.request.get(`${url}/card`)).body()).toString("base64");
  await p.route("http://chat.test/", (r) => r.fulfill({ contentType: "text/html", body: `<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width"><body style="margin:0;min-height:100vh;background:#0d1418;font:16px system-ui;color:#e9edef;display:grid;align-items:center;justify-items:center"><main style="width:min(360px,92vw);background:#1f4d42;border-radius:14px;padding:5px;overflow:hidden"><h1 style="display:none">Chat</h1><div style="background:#163a32;border-radius:11px;overflow:hidden"><img src="data:image/jpeg;base64,${card}" style="display:block;width:100%"><div style="padding:10px 12px"><b style="font-size:15px">${tag("title")}</b><div style="opacity:.75;font-size:13.5px;margin:3px 0">${tag("description")}</div><div style="opacity:.6;font-size:12.5px">keepsky.mahakf.xyz</div></div></div><div style="padding:8px 8px 6px;font-size:14.5px;color:#7ec8f5;overflow-wrap:anywhere">${link.replace(/^http:..[^/]*/, "https://keepsky.mahakf.xyz")}</div></main></body>` }));
  await p.goto("http://chat.test/");
};
const me = async (p: Page) => { await satellite(p); await p.getByRole("button", { name: "Show where I am" }).click(); await p.waitForTimeout(4000); };
/** The time the page thinks it is, where a picture depends on it. */
const TIMES: Record<string, string> = { "30-sun-day": "06:30", "77-sky3": "05:30", "78-sky3-plane": "12:20", "60-sky-day": "14:40", "47-sun-sample": "13:30", "60-sky-sun": "11:20", "60-sky-dusk": "10:00", "60-sky-night": "04:00", "31-sun-night": "16:30", "32-sun-edge": "12:20", "33-sun-rise": "19:50", "34-sun-noon-globe": "06:30", "35-sun-night-flight": "17:30", "36-map-night": "17:30", "60-sharp-night": "04:57", "61-sharp-night-closer": "04:57", "62-sharp-day": "11:30", "63-sharp-day-closer": "11:30", "67-sharp-america": "08:34", "64-share": "04:57", "65-share-night": "04:57", "66-share-cancelled": "04:57" };
const SHOTS: Shot[] = [
  ["50-year-strip", "/passport", async (p) => { await p.locator(".year-strip").evaluate((e) => e.scrollIntoView({ block: "center" })); await p.waitForTimeout(1500); }],
  ["51-year-card", "/passport", async (p) => { await p.getByRole("button", { name: /^Open your/ }).click(); await p.waitForTimeout(2500); }],
  ["52-year-card-light", "/passport", async (p) => { await p.getByRole("button", { name: /^Open your/ }).click(); await p.getByRole("dialog").getByRole("radio", { name: "Light" }).click(); await p.waitForTimeout(2500); }],
  ["53-sun-side", "/", async (p) => { await p.getByRole("link", { name: /VL 330/ }).first().click(); await p.waitForTimeout(1200); await sunny(p); }],
  ["47-sun-sample", "/", async (p) => { await p.getByRole("link", { name: /VL 12/ }).first().click(); await p.waitForTimeout(1200); await sunny(p); }],
  ["48-year-sample", "/passport", async (p) => { await p.getByRole("button", { name: /^Open your/ }).click(); await p.waitForTimeout(2500); }],
  ["44-panel", "/", async (p) => { await p.locator(".fl-row", { hasText: "CB 515" }).click(); await p.waitForTimeout(1600); }],
  ["45-panel-closed", "/", async (p) => { await p.locator(".fl-row", { hasText: "CB 515" }).click(); await p.waitForTimeout(600); await p.keyboard.press("Escape"); await p.waitForTimeout(1600); }],
  ["01-flights", "/"],
  ["01-globe", "/", async (p) => { await p.getByRole("radio", { name: "Globe" }).click(); await p.waitForTimeout(1200); }],
  ["02-flight", "/", async (p) => { await p.getByRole("link", { name: /VL 12/ }).first().click(); await p.waitForTimeout(1600); }],
  ["02-flight-map", "/", async (p) => { await p.getByRole("link", { name: /VL 12/ }).first().click(); await toMap(p); await p.waitForTimeout(1600); }],
  ["02-flight-shade", "/", async (p) => { await p.getByRole("link", { name: /VL 12/ }).first().click(); await p.getByRole("button", { name: /^Window shade/ }).click(); await p.waitForTimeout(900); }],
  ["02-flight-ahead", "/", async (p) => { await p.getByRole("link", { name: /HY 88/ }).first().click(); await p.waitForTimeout(900); }],
  ...(["day", "sun", "dusk", "night"] as const).map((x): Shot => [`60-sky-${x}`, "/", async (p) => { await p.getByRole("link", { name: /VL 12/ }).first().click(); await p.waitForTimeout(1600); }]),
  ["03-pass", "/", async (p) => { await p.getByRole("link", { name: /VL 12/ }).first().click(); await p.getByRole("button", { name: /^Keepsake pass/ }).click(); await p.waitForTimeout(1500); }],
  ["03-pass-stamped", "/", async (p) => { await p.getByRole("link", { name: /CB 907/ }).first().click(); await p.getByRole("button", { name: /^Keepsake pass/ }).click(); await p.waitForTimeout(1500); }],
  ["03-plane", "/", async (p) => { await p.getByRole("link", { name: /VL 12/ }).first().click(); const v = p.getByRole("slider", { name: /in 3D/ }); await v.scrollIntoViewIfNeeded(); await p.locator(".plane-stage.ready").waitFor({ timeout: 40_000 }); await v.evaluate((e) => e.scrollIntoView({ block: "center" })); await p.waitForTimeout(2500); }],
  ["03-boarding", "/", async (p) => { await p.getByRole("link", { name: /HY 431/ }).first().click(); await p.waitForTimeout(1600); }],
  ["04-add", "/?add=1", async (p) => { const d = p.getByRole("dialog"); await d.getByLabel("Flight number").fill("AI 302"); await d.getByRole("combobox", { name: "From" }).fill("del"); }],
  ["05-feed", "/feed"], ["05b-feed-further", "/feed", async (p) => { await p.locator("article").nth(1).scrollIntoViewIfNeeded(); await p.evaluate(() => document.querySelectorAll("article")[2]!.scrollIntoView()); await p.waitForTimeout(1500); }], ["05c-feed-words", "/feed", async (p) => { await p.getByRole("radio", { name: "Everyone" }).click(); await p.waitForTimeout(800); await p.locator("article.words").first().scrollIntoViewIfNeeded(); await p.waitForTimeout(800); }], ["05d-feed-loading", "/feed", async (p) => { await p.route("**/v1/social/feed**", () => undefined); await p.evaluate(() => { localStorage.removeItem("contrail.feed"); sessionStorage.clear(); }); await p.reload(); await p.waitForTimeout(1200); }], ["06-post", "/feed/POST"], ["07-profile", "/people/PROFILE"], ["08-activity", "/activity"],
  ["09-new-post", "/feed?compose=1"],
  ["30-friends", "/friends"], ["31-compare", `/friends/${PRIYA_ID}`, async (p) => { await expect(p.locator(".fr-stage.shown")).toBeAttached({ timeout: 25_000 }); await p.waitForTimeout(1200); }], ["31b-compare-further", `/friends/${PRIYA_ID}`, async (p) => { await p.locator(".fr-rows").scrollIntoViewIfNeeded(); await p.evaluate(() => { scrollBy(0, 480); document.querySelector(".fr-panel")?.scrollBy(0, 480); }); }],
  ["32-connect", "/friends", async (p) => { if (p.viewportSize()!.width < 1000) await p.getByRole("button", { name: "Connect" }).click(); if (p.viewportSize()!.width < 1000) await expect(p.getByRole("dialog")).toBeVisible(); await p.waitForTimeout(1500); }],
  ["33-agree", "/friends", async (p) => { await p.getByRole("button", { name: "Look" }).click(); await expect(p.getByRole("dialog")).toBeVisible(); await p.waitForTimeout(1500); }],
  ["34-friends-none", "/friends", async (p) => { await p.route("**/v1/social/friends", (r) => r.fulfill({ contentType: "application/json", body: JSON.stringify({ ...(friendsAnswer("/v1/social/friends", Date.now()) as object), friends: [], requests: [] }) })); await p.reload(); }],
  ["35-invite", "/f/HR7M2QXK"],
  ["10-sky", "/sky"], ["11-passport", "/passport"], ["12-settings", "/settings"], ["13-connect", "/link"], ["14-premium", "/premium"],
  ["16-early", "/early-access"],
  ["17-early-joined", "/early-access", async (p) => { await p.getByRole("banner").getByRole("button", { name: "Early access" }).click(); await p.getByLabel(/Leave your email/).fill("asha@example.com"); await p.getByRole("button", { name: "I want early access" }).click(); await p.getByLabel(/100 to/).check(); }],
  ["18-early-list", "/early-access-list", async (p) => {
    const people = Array.from({ length: 8 }, (_, i) => ({ email: `person${i + 1}@example.com`, plan: i % 3 ? "free" : "premium", price: ["mid", "low", null, "free"][i % 4], currency: i % 4 < 2 ? (i % 3 ? "INR" : "USD") : null, joinedAt: 1798000000 - i * 5400 }));
    await p.route("**/v1/early/list", (r) => r.fulfill({ contentType: "application/json", body: JSON.stringify({ count: 41, plans: { free: 29, premium: 12 }, answers: [{ price: "mid", currency: "INR", people: 14 }, { price: "mid", currency: "USD", people: 5 }, { price: "low", currency: "INR", people: 9 }, { price: "free", currency: null, people: 7 }, { price: null, currency: null, people: 6 }], people }) }));
    await p.getByLabel("Your list key").fill("x"); await p.getByRole("button", { name: "Open the list" }).click(); await p.getByText("want early access").waitFor();
  }],
  ["20-map", "/", async (p) => { await p.getByRole("radio", { name: "Map" }).click(); await p.waitForTimeout(1500); }],
  ["21-map-flight", "/", async (p) => { await p.getByRole("link", { name: /VL 12/ }).first().click(); await toMap(p); await p.getByRole("radio", { name: "Map" }).click(); await p.waitForTimeout(1800); }],
  ["22-map-close", "/", async (p) => { await p.getByRole("link", { name: /HY 702/ }).first().click(); await toMap(p); await p.getByRole("radio", { name: "Map" }).click(); await p.locator(".rmap-top").focus(); await p.keyboard.press("+"); await p.keyboard.press("+"); await p.waitForTimeout(2200); }],
  ["23-satellite", "/", async (p) => { await p.getByRole("radio", { name: "Satellite" }).click(); await p.waitForTimeout(4000); }],
  ["24-satellite-me", "/", async (p) => { await p.getByRole("radio", { name: "Satellite" }).click(); await p.waitForTimeout(1500); await p.getByRole("button", { name: "Show where I am" }).click(); await p.waitForTimeout(5000); }],
  ["25-satellite-refused", "/", async (p) => { await p.evaluate(() => Object.defineProperty(navigator, "geolocation", { value: { getCurrentPosition: (_: unknown, no: (e: unknown) => void) => no({ code: 1 }) } })); await p.getByRole("radio", { name: "Satellite" }).click(); await p.waitForTimeout(1500); await p.getByRole("button", { name: "Show where I am" }).click(); await p.waitForTimeout(1500); }],
  // The same view a while apart, to show that it turns.
  ["27-turning-a", "/", async (p) => { await p.emulateMedia({ reducedMotion: "no-preference" }); await p.getByRole("radio", { name: "Satellite" }).click(); await p.waitForTimeout(1500); }],
  ["28-turning-b", "/", async (p) => { await p.emulateMedia({ reducedMotion: "no-preference" }); await p.getByRole("radio", { name: "Satellite" }).click(); await p.waitForTimeout(16_000); }],
  ["26-satellite-flight", "/", async (p) => { await p.getByRole("link", { name: /CB 515/ }).first().click(); await toMap(p); await p.getByRole("radio", { name: "Satellite" }).click(); await p.waitForTimeout(5000); }],
  // For the launch video: a flight being added by hand.
  ["40-add-hand", "/?add=1", async (p) => {
    const d = p.getByRole("dialog"), pick = async (label: string, city: string) => { await d.getByRole("combobox", { name: label }).fill(city); await d.getByRole("option", { name: new RegExp(city) }).first().click(); };
    await pick("From", "Bengaluru"); await pick("To", "London"); await d.getByLabel("Leaves", { exact: true }).fill("07:40"); await p.waitForTimeout(300);
  }],
  // Real sunlight at set moments: noon, night and sunset over India, and the sun coming out from behind the Earth.
  ["30-sun-day", "/", me], ["31-sun-night", "/", me], ["32-sun-edge", "/", satellite], ["33-sun-rise", "/", satellite], ["34-sun-noon-globe", "/", satellite],
  ["35-sun-night-flight", "/", async (p) => { await p.getByRole("link", { name: /CB 515/ }).first().click(); await toMap(p); await satellite(p); }],
  ["60-sharp-night", "/", europe(0)], ["61-sharp-night-closer", "/", europe(1)], ["62-sharp-day", "/", europe(0)], ["63-sharp-day-closer", "/", europe(1)],
  ["67-sharp-america", "/", america], ["64-share", "/", share(/HY 702/)], ["65-share-night", "/", share(/VL 12/)], ["66-share-cancelled", "/", share(/CB 515/)],
  ["68-link-box", "/", async (p) => { await linked(p); await p.waitForTimeout(3500); }], ["69-link-page", "/", async (p) => { await p.goto(await linked(p)); await p.waitForTimeout(2500); }], ["70-link-chat", "/", chat],
  ["36-map-night", "/", async (p) => { await p.getByRole("radio", { name: "Map" }).click(); await p.waitForTimeout(1500); }],
  // The black gloss feed. Its sample photos are the app's own window views, so a picture shows real light and not a drawing.
  ["70-gloss-feed", "/feed", real],
  ["71-gloss-further", "/feed", async (p) => { await real(p); await p.evaluate(() => document.querySelectorAll("article")[1]!.scrollIntoView()); await p.waitForTimeout(900); }],
  ["72-gloss-empty", "/feed", async (p) => { await p.route("**/v1/social/posts*", (r) => r.fulfill({ json: { posts: [], next: null } })); await p.route("**/v1/social/trending*", (r) => r.fulfill({ json: { airports: [], aircraft: [], hours: 24, computedAt: null } })); await p.route("**/v1/social/profiles/suggested*", (r) => r.fulfill({ json: { accounts: [] } })); await p.evaluate(() => { for (const k of Object.keys(localStorage)) if (k.includes("feed")) localStorage.removeItem(k); }); await p.reload(); await p.waitForTimeout(2000); }],
  ["73-gloss-new-post", "/feed", async (p) => { await p.getByRole("navigation", { name: "Main" }).getByRole("button", { name: "Post photo" }).click(); await p.getByRole("dialog").waitFor(); await p.locator('input[type="file"]').setInputFiles("src/flights/window/sky-sun.webp"); await p.waitForTimeout(1200); }],
  ["74-gloss-post", "/feed/POST", real],
  ["75-gloss-flights", "/", async (p) => { await p.waitForTimeout(3000); }],
  // The 3D sky, which a machine without a graphics card isn't given: these say they have one, and wait for its slow frames.
  ["77-sky3", "/sky", async (p) => { await p.locator(".sky3[data-ready]").waitFor({ timeout: 100_000 }).catch(() => console.log("SHOT sky3: not ready in time")); await p.waitForTimeout(3000); }],
  ["78-sky3-plane", "/sky", async (p) => { await p.locator(".sky3[data-ready]").waitFor({ timeout: 100_000 }).catch(() => console.log("SHOT sky3: not ready in time")); await p.locator("[data-plane]").first().click(); await p.waitForTimeout(5000); }],
  ["76-gloss-dock", "/feed", async (p) => { await real(p); await p.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "Sky" }).hover(); await p.waitForTimeout(700); }],
  ["15-empty", "/", async (p) => { await p.evaluate(() => localStorage.setItem("contrail.settings", JSON.stringify({ samplesHidden: true }))); await p.reload(); await p.waitForTimeout(600); }],
];
async function real(p: Page) {
  const sky = Object.fromEntries(["sunriseWing", "nightCity", "snowPeaks", "tailAtGate", "coastline", "cloudTops"].map((k, i) => [k, ["dusk", "night", "day", "sun", "sun", "day"][i]!]));
  const d = feedData(Date.now()); for (const x of d.posts) if (x.photo) Object.assign(x.photo, { width: 1040, height: 585 });
  await p.route("**/v1/social/posts?*", (r) => { const u = new URL(r.request().url()); return r.fulfill({ json: answer(d, "GET", u.pathname + u.search, undefined, true)!.body }); });
  await p.route(`**/v1/social/posts/${d.posts[0]!.id}`, (r) => r.fulfill({ json: { post: d.posts[0] } }));
  await p.route(/\/ph\//, (r) => { const k = Object.keys(sky).find((x) => r.request().url().includes(x)); return k ? r.fulfill({ path: `src/flights/window/sky-${sky[k]}.webp` }) : r.fallback(); });
  await p.reload(); await p.waitForTimeout(1800);
}
const SIZES = { phone: { width: 390, height: 844, scale: 2, touch: true }, computer: { width: 1440, height: 900, scale: 1, touch: false }, videophone: { width: 390, height: 844, scale: 3, touch: true }, videoscreen: { width: 1600, height: 900, scale: 2, touch: false } } as const;

for (const [size, s] of Object.entries(SIZES)) for (const scheme of ["light", "dark"] as const) for (const [name, path, act] of SHOTS) {
  const file = `${name}-${size}-${scheme}`;
  // The video sizes are large, so they are only taken when asked for by name.
  if (!only.test(file) || (size.startsWith("video") && !process.env.SHOTS?.includes("video"))) continue;
  test(file, async () => {
    if (name.includes("sky3")) test.setTimeout(200_000);
    // Safari can't draw what is behind glass on a test machine, and the dock is on every page, so these are Chromium's.
    const browser = await chromium.launch();
    const c = await browser.newContext({ baseURL: "http://localhost:8787", storageState: { cookies: [], origins: [] }, viewport: { width: s.width, height: s.height }, deviceScaleFactor: s.scale, hasTouch: s.touch, isMobile: s.touch, colorScheme: scheme, reducedMotion: "reduce", locale: "en-GB", timezoneId: "Asia/Kolkata", serviceWorkers: "block", permissions: ["geolocation"], geolocation: { latitude: 13.05, longitude: 80.2, accuracy: 900 } });
    const p = await c.newPage(), ids = await stubFeed(p, true, name === "14-premium" ? PLAN : undefined);
    p.on("pageerror", (e) => console.log(`SHOT ${file}: ${e.message}`)); p.on("console", (m) => { if (m.type() === "error" || m.type() === "warning") console.log(`SHOT ${file}: ${m.text().slice(0, 300)}`); });
    if (OWN.test(name)) { await p.clock.setFixedTime("2026-12-26T05:00:00Z"); await saveTrips(p); }
    if (name.includes("sky3")) await p.addInitScript(() => {
      const context = HTMLCanvasElement.prototype.getContext, value = WebGL2RenderingContext.prototype.getParameter;
      HTMLCanvasElement.prototype.getContext = function (this: HTMLCanvasElement, kind: string, o?: object) { return context.call(this, kind as "2d", o && { ...o, failIfMajorPerformanceCaveat: false }); } as typeof context;
      WebGL2RenderingContext.prototype.getParameter = function (n) { const v = value.call(this, n); return typeof v === "string" && /swiftshader|llvmpipe/i.test(v) ? "Picture machine" : v; };
    });
    if (TIMES[name]) await p.clock.setFixedTime(`2026-12-25T${TIMES[name]}:00Z`);
    // A picture shows what most people get: 3D and glass. The plain sky page is the one for a device without a graphics card.
    if (name !== "10-sky") await with3D(p);
    await p.addInitScript(() => { if (!localStorage.getItem("contrail.settings")) localStorage.setItem("contrail.settings", JSON.stringify({ feedRules: 1, theme: "system" })); localStorage.setItem("contrail.theme", "system"); });
    await p.goto(path.replace("POST", ids.post).replace("PROFILE", ids.profile));
    await expect(p.locator("main h1").first()).toBeAttached();
    await p.waitForTimeout(1500);
    if (act) await act(p);
    await p.waitForFunction(() => ![...document.querySelectorAll(".rmap[data-wait]")].some((e) => e.checkVisibility()), undefined, { timeout: 20_000 });
    await p.waitForFunction(() => [...document.images].filter((i) => { const b = i.getBoundingClientRect(); return b.width > 1 && b.top < innerHeight && b.bottom > 0; }).every((i) => i.complete && i.naturalWidth > 0));
    await p.waitForTimeout(900);
    // What a person sees; SHOTS_FULL=1 takes the whole page.
    const full = Boolean(process.env.SHOTS_FULL) || /^(1[678]-early|69-link)/.test(name);
    await p.screenshot({ path: `screens/${file}.jpg`, type: "jpeg", quality: 78, fullPage: full });
    await browser.close();
  });
}

// The comparison's globe in motion, picture by picture, to be joined into a clip: SHOTS=36-globe-90 takes 90 of them.
const CLIP = Number(/36-globe-(\d+)/.exec(process.env.SHOTS ?? "")?.[1] ?? 0);
if (CLIP) test("36-globe-clip", async ({ browser }) => {
  test.setTimeout(900_000);
  const c = await browser.newContext({ baseURL: "http://localhost:8787", viewport: { width: 390, height: 844 }, deviceScaleFactor: 2, hasTouch: true, isMobile: true, colorScheme: "dark", locale: "en-GB", timezoneId: "Asia/Kolkata", serviceWorkers: "block" });
  const p = await c.newPage(); p.on("console", (m) => { if (m.type() === "error" || m.type() === "warning") console.log("PAGE", m.text().slice(0, 600)); });
  await with3D(p); await stubFeed(p, true); await p.goto(`/friends/${PRIYA_ID}`);
  const globe = p.locator(".fr-stage.shown"); await expect(globe).toBeAttached({ timeout: 60_000 }); await p.waitForTimeout(1500);
  const card = p.locator(".fr-hero");
  for (let i = 0; i < CLIP; i++) {
    await globe.evaluate((e, t) => { e.dispatchEvent(new CustomEvent("moment", { detail: t })); return new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r))); }, i / 20);
    await card.screenshot({ path: `screens/36-globe-${String(i).padStart(3, "0")}.jpg`, type: "jpeg", quality: 80 });
  }
  await c.close();
});

// The launch page from top to bottom, at the sizes people have. "share" is the picture that shows beside a shared link:
// saved as web/public/early/share.jpg.
const SCENES: [string, number | string][] = [["load", -1], ["open", 0], ["one", 0.2], ["two-a", 0.45], ["two-b", 0.54], ["three", 0.7], ["front", 0.9], ["band", 1], ["claims", ".claims"], ["film", "#film"], ["film-foot", ".film-foot"], ["inside", ".cards"], ["figures", ".figures"], ["views", ".views"], ["everything", "#everything"], ["soon", "#coming-soon"], ["offer", ".offer"], ["fund", "#fund"], ["fund-ask", ".fund-ask"], ["chip", "chip"], ["faq", ".faq"], ["mail", "#your-email"], ["end", ".closing"], ["foot", "bottom"], ["join", "join"], ["error", "error"], ["joined", "joined"], ["premium", "premium"]];
const LAUNCH = { computer: { width: 1440, height: 900, scale: 1, touch: false }, laptop: { width: 1366, height: 641, scale: 1, touch: false }, tablet: { width: 768, height: 1024, scale: 1, touch: true }, phone: { width: 390, height: 844, scale: 1.5, touch: true }, narrow: { width: 360, height: 640, scale: 1.5, touch: true }, still: { width: 1440, height: 900, scale: 1, touch: false }, stillphone: { width: 390, height: 844, scale: 1.5, touch: true }, share: { width: 1200, height: 630, scale: 1, touch: false } };
// The opening at each time of day, as "<size>-<hour>"; every other picture arrives at sunrise.
const HOURS = ["day", "sunset", "night"], AT_HOUR = Object.fromEntries((["computer", "phone", "laptop", "tablet", "still", "stillphone"] as const).flatMap((k) => HOURS.map((h) => [`${k}-${h}`, LAUNCH[k]])));
for (const [size, s] of Object.entries({ ...LAUNCH, ...AT_HOUR })) if (only.test(`30-launch-${size}`)) test(`30-launch-${size}`, async ({ browser }) => {
  test.setTimeout(240_000);
  const c = await browser.newContext({ baseURL: "http://localhost:8787", storageState: { cookies: [], origins: [] }, viewport: { width: s.width, height: s.height }, deviceScaleFactor: s.scale, hasTouch: s.touch, isMobile: s.touch, locale: "en-GB", timezoneId: "Asia/Kolkata", serviceWorkers: "block", reducedMotion: size.startsWith("still") ? "reduce" : "no-preference" }), p = await c.newPage();
  p.on("console", (m) => { if (m.type() !== "log") console.log(`LAUNCH ${size} ${m.type()}: ${m.text()}`); }); p.on("pageerror", (e) => console.log(`LAUNCH ${size} error: ${e.message}`));
  await p.route("**/v1/early", (r) => r.fulfill({ json: { ok: true } }));
<<<<<<< HEAD
  const hour = HOURS.find((h) => size.endsWith(`-${h}`)); await p.addInitScript(() => sessionStorage.setItem("early.phone", "flat")); await p.goto(`/early-access#${hour ?? "sunrise"}`, { waitUntil: "commit" });
=======
  const hour = HOURS.find((h) => size.endsWith(`-${h}`)); await p.addInitScript(() => sessionStorage.setItem("early.phone", "flat")); await p.goto(`/early-access#${hour ?? "sunrise"}`, { waitUntil: "commit" });
>>>>>>> feature/launch-light-lock
  const shot = (n: string, i: number) => p.screenshot({ path: `screens/30-launch-${size}-${String(i).padStart(2, "0")}-${n}.jpg`, type: "jpeg", quality: 76, timeout: 60_000 });
  for (const [i, [n, at]] of SCENES.entries()) {
    if (hour && typeof at !== "number") break;
    if (at === -1) { await p.waitForTimeout(900); if (size !== "share") await shot(n, i); await p.waitForFunction(() => !document.documentElement.classList.contains("loading"), undefined, { timeout: 90_000 }); await p.waitForTimeout(3500); continue; }
    if (size.startsWith("still") && typeof at === "number" && at > 0 && at < 1) continue;
    if (at === "chip") { await p.getByRole("button", { name: "I'd give every month" }).click(); await p.waitForTimeout(900); await shot(n, i); await p.keyboard.press("Escape"); continue; }
    if (at === "join") { await p.getByRole("banner").getByRole("button", { name: "Early access" }).click(); await p.waitForTimeout(900); await shot(n, i); continue; }
    if (at === "error") { await p.getByLabel(/Leave your email/).fill("asha@"); await p.getByRole("button", { name: "I want early access" }).click(); await p.waitForTimeout(400); await shot(n, i); continue; }
    if (at === "joined") { await p.getByLabel(/Leave your email/).fill("asha@example.com"); await p.getByRole("button", { name: "I want early access" }).click(); await p.getByLabel(/100 to/).check(); await p.waitForTimeout(500); await shot(n, i); continue; }
    if (at === "premium") { await p.getByRole("button", { name: "Switch to early Premium" }).click(); await p.getByRole("heading", { name: "early Premium list" }).waitFor(); await p.waitForTimeout(400); await shot(n, i); continue; }
    await p.evaluate((q) => { const d = document.querySelector<HTMLElement>("#dark")!, y = typeof q === "number" ? q * (d.offsetHeight - innerHeight) : q === "bottom" ? document.body.scrollHeight : document.querySelector(q as string)!.getBoundingClientRect().top + scrollY - (q === ".cards" ? innerHeight * 0.1 : q === ".offer" ? innerHeight * 0.55 : q === ".film-foot" ? innerHeight * 0.8 : 0); const w = window as unknown as { launch?: { lenis: { scrollTo(y: number, o: object): void } } }; if (w.launch) w.launch.lenis.scrollTo(y, { immediate: true }); else scrollTo(0, y); }, at);
    await p.waitForTimeout(size === "share" ? 1500 : 2600); await shot(n, i);
    if (size === "share") break;
  }
  console.log(`LAUNCH ${size}: ${await p.evaluate(() => `${document.documentElement.scrollWidth - innerWidth} px too wide, ${document.documentElement.className}`)}`);
});

if (only.test("31-lock-clip")) test("31-lock-clip", async ({ browser }) => {
  test.setTimeout(200_000); const size = { width: 1100, height: 690 };
  const c = await browser.newContext({ baseURL: "http://localhost:8787", storageState: { cookies: [], origins: [] }, viewport: size, recordVideo: { dir: "screens/raw", size }, locale: "en-GB", timezoneId: "Asia/Kolkata", serviceWorkers: "block" }), p = await c.newPage();
  await p.addInitScript(() => sessionStorage.setItem("early.phone", "flat")); await p.goto("/early-access#sunrise"); await p.waitForFunction(() => !document.documentElement.classList.contains("loading"), undefined, { timeout: 90_000 }); await p.waitForTimeout(2500);
  await p.mouse.move(500, 300); const far = await p.evaluate(() => (window as unknown as { launch: { stops(): number[] } }).launch.stops());
  for (let k = 1; k < 4; k++) { const from = await p.evaluate(() => scrollY), by = (far[k]! - from) * (k === far.length - 1 ? 0.99 : k % 2 ? 0.93 : 0.95), n = 26; for (let i = 0; i < n; i++) { await p.mouse.wheel(0, by / n); await p.waitForTimeout(45); } await p.waitForTimeout(2300); console.log(`CLIP stop ${k}: ${Math.round(await p.evaluate(() => scrollY) - far[k]!)} px off`); }
  // How smoothly it draws here, with no graphics card at all.
  const fps = await p.evaluate(async () => { const w = window as unknown as { launch: { lenis: { scrollTo(y: number, o: object): void }; stops(): number[] } }, t: number[] = []; w.launch.lenis.scrollTo(0, { immediate: true }); await new Promise((r) => setTimeout(r, 900)); w.launch.lenis.scrollTo(w.launch.stops()[4]!, { duration: 5 }); const end = performance.now() + 5000; while (performance.now() < end) { const a = performance.now(); await new Promise(requestAnimationFrame); t.push(performance.now() - a); } t.sort((a, b) => a - b); return [t.length / 5, t[Math.floor(t.length / 2)], t[Math.floor(t.length * 0.95)]].map((x) => Math.round(x! * 10) / 10); }); console.log(`CLIP frames a second, middle, 95%: ${fps.join(", ")}`);
  const v = p.video()!; await c.close(); await v.saveAs("screens/31-lock-clip.webm");
});

if (only.test("32-cost")) test("32-cost", async ({ browser }) => {
  test.setTimeout(200_000);
  const c = await browser.newContext({ baseURL: "http://localhost:8787", storageState: { cookies: [], origins: [] }, viewport: { width: 1366, height: 768 }, serviceWorkers: "block", bypassCSP: true }), p = await c.newPage();
  await p.addInitScript(() => sessionStorage.setItem("early.phone", "flat")); await p.goto("/early-access#sunrise"); await p.waitForFunction(() => !document.documentElement.classList.contains("loading"), undefined, { timeout: 90_000 }); await p.waitForTimeout(4500);
  const run = (css: string) => p.evaluate(async (css) => { const st = document.createElement("style"); st.textContent = css; document.head.append(st); const w = window as unknown as { launch: { lenis: { scrollTo(y: number, o: object): void }; stops(): number[] } }, t: number[] = []; w.launch.lenis.scrollTo(0, { immediate: true }); await new Promise((r) => setTimeout(r, 1200)); w.launch.lenis.scrollTo(w.launch.stops()[4]!, { duration: 5 }); const end = performance.now() + 5000; while (performance.now() < end) { const a = performance.now(); await new Promise(requestAnimationFrame); t.push(performance.now() - a); } st.remove(); t.sort((a, b) => a - b); return [t.length / 5, t[Math.floor(t.length / 2)], t[Math.floor(t.length * 0.95)]].map((x) => Math.round(x! * 10) / 10).join(", "); }, css);
  for (const [n, css] of Object.entries({ asis: "", airfixed: ".air{transform:none!important}", noshadow: ".flat-phone{box-shadow:none!important}", nophone: ".flat-phone{display:none!important}", airnone: ".air{display:none!important}", fixedNoShadow: ".air{transform:none!important}.flat-phone{box-shadow:none!important}", again: "" })) console.log(`COST ${n}: ${await run(css)}`);
  await c.close();
});

if (only.test("33-tap")) for (const flat of [true, false]) test(`33-tap-${flat}`, async ({ browser }) => {
  test.setTimeout(100_000); const { devices } = await import("@playwright/test");
  const c = await browser.newContext({ ...devices["Pixel 7"], baseURL: "http://localhost:8787", storageState: { cookies: [], origins: [] }, serviceWorkers: "block", reducedMotion: flat ? "no-preference" : "reduce" }), p = await c.newPage(); const t0 = Date.now(), say = (x: string) => console.log(`TAP ${flat ? "flat" : "still"} ${Date.now() - t0} ms: ${x}`);
  await p.addInitScript(() => sessionStorage.setItem("early.phone", "flat")); await p.goto("/early-access"); await p.waitForFunction(() => !document.documentElement.classList.contains("loading"), undefined, { timeout: 60_000 }); say(`open ${await p.evaluate(() => document.documentElement.className)}`);
  const frames = async (n: string) => say(`${n}: ${await p.evaluate(async () => { const t: number[] = [], end = performance.now() + 4000; while (performance.now() < end) { const a = performance.now(); await new Promise(requestAnimationFrame); t.push(Math.round(performance.now() - a)); } return `${t.length / 4} frames a second, longest ${Math.max(...t)}`; })}`);
  await frames("just opened"); await frames("at rest");
  const link = p.locator("#hero").getByRole("link", { name: "Try it" });
  say(await link.evaluate((e) => { const b = e.getBoundingClientRect(), x = document.elementFromPoint(b.x + b.width / 2, b.y + b.height / 2); return `link ${Math.round(b.x)},${Math.round(b.y)} ${Math.round(b.width)}x${Math.round(b.height)} in ${innerWidth}x${innerHeight}; on top: ${x?.tagName}.${x?.className} #${x?.id}`; }));
  await link.click({ timeout: 20_000 }).then(() => say("clicked"), (e: Error) => say(`no click: ${e.message.slice(0, 900)}`));
  await p.waitForURL(/8787\/$/, { timeout: 15_000 }).then(() => say("there"), () => say(`not there: ${p.url()}`)); await c.close();
});

// The dock, one frame at a time in the same way: each place lifts under the pointer, then the + opens a new post.
if (only.test("41-dock-film")) test("41-dock-film", async () => {
  test.setTimeout(240_000);
  const b = await chromium.launch(), c = await b.newContext({ baseURL: "http://localhost:8787", storageState: { cookies: [], origins: [] }, viewport: { width: 430, height: 760 }, deviceScaleFactor: 2, colorScheme: "dark", locale: "en-GB", timezoneId: "Asia/Kolkata", serviceWorkers: "block" });
  const p = await c.newPage(); await stubFeed(p, true);
  await p.addInitScript(() => localStorage.setItem("contrail.settings", JSON.stringify({ feedRules: 1 })));
  await p.goto("/feed"); await real(p); await p.locator(".feed-photo.shown").first().waitFor();
  await p.evaluate(() => {
    const held = new WeakSet<Animation>(), w = window as unknown as { step: (ms: number) => void };
    setInterval(() => { for (const a of document.getAnimations()) if (!held.has(a) && a.playState !== "finished") { held.add(a); a.pause(); a.currentTime = 0; } }, 1);
    w.step = (ms) => { for (const a of document.getAnimations()) if (held.has(a) && a.playState === "paused") { const end = Number(a.effect?.getComputedTiming().endTime), to = Number(a.currentTime) + ms; if (to >= end) a.finish(); else a.currentTime = to; } };
  });
  let n = 0;
  const film = async (frames: number, scroll = 0) => { for (let i = 0; i < frames; i++) {
    if (scroll) await p.evaluate((y) => scrollBy(0, y), scroll);
    await p.waitForTimeout(25); await p.screenshot({ path: `screens/41-dock-film-${String(n++).padStart(3, "0")}.jpg`, type: "jpeg", quality: 72 });
    await p.evaluate(() => (window as unknown as { step: (ms: number) => void }).step(1000 / 30));
  } };
  const dock = p.getByRole("navigation", { name: "Main" });
  await film(26, 14);
  for (const name of ["Flights", "Post photo", "Sky", "Passport"]) { await dock.getByRole(name === "Post photo" ? "button" : "link", { name }).hover(); await film(9); }
  await dock.getByRole("button", { name: "Post photo" }).hover(); await film(7); await dock.getByRole("button", { name: "Post photo" }).click({ noWaitAfter: true }); await film(18);
  await b.close();
});

// Opening a flight, one frame at a time. The test machines have no graphics card and manage a few frames a second, so
// every animation is held and moved on by a thirtieth of a second between pictures: this shows the motion as designed,
// and says nothing about how smooth it is on a phone.
for (const [size, s] of Object.entries(SIZES)) for (const scheme of ["light", "dark"] as const) if (only.test(`40-open-${size}-${scheme}`)) test(`40-open-${size}-${scheme}`, async ({ browser }) => {
  test.setTimeout(240_000);
  const c = await browser.newContext({ baseURL: "http://localhost:8787", storageState: { cookies: [], origins: [] }, viewport: { width: s.width, height: s.height }, deviceScaleFactor: s.touch ? 2 : 1, hasTouch: s.touch, isMobile: s.touch, colorScheme: scheme, locale: "en-GB", timezoneId: "Asia/Kolkata", serviceWorkers: "block" });
  const p = await c.newPage(); await stubFeed(p, true);
  await p.goto("/"); await expect(p.locator(".fl-hero")).toBeVisible(); await p.locator(".rmap:not([data-wait])").first().waitFor({ timeout: 40_000 }); await p.waitForTimeout(2500);
  await p.evaluate(() => {
    const held = new WeakSet<Animation>(), w = window as unknown as { step: (ms: number) => void };
    const hold = () => { for (const a of document.getAnimations()) if (!held.has(a) && a.playState !== "finished") { held.add(a); a.pause(); a.currentTime = 0; } };
    w.step = (ms) => { for (const a of document.getAnimations()) if (held.has(a) && a.playState === "paused") { const end = Number(a.effect?.getComputedTiming().endTime), to = Number(a.currentTime) + ms; if (to >= end) a.finish(); else a.currentTime = to; } };
    setInterval(hold, 1);
    document.querySelectorAll<HTMLElement>(".fl-row")[1]!.click(); hold();
  });
  for (let i = 0; i < 52; i++) {
    await p.screenshot({ path: `screens/40-open-${size}-${scheme}-${String(i).padStart(3, "0")}.jpg`, type: "jpeg", quality: 74 });
    await p.evaluate(() => (window as unknown as { step: (ms: number) => void }).step(1000 / 30));
    await p.waitForTimeout(30);
  }
  await c.close();
});
