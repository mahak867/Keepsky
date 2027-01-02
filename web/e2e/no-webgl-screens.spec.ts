// Pictures for looking at, not a test: the sky in a browser that refuses all 3D, by day, by night, in rain and with a
// plane picked. Saved into web/screens like the others, so SHOTS=90-no-webgl takes only these.
import { chromium, expect, test, type Page } from "@playwright/test";

const only = process.env.SHOTS ? new RegExp(process.env.SHOTS) : /./;
const PICTURES: [name: string, time: string, wet: string | null, pick: boolean][] = [["day", "12:20", null, false], ["low-sun", "15:30", null, false], ["night", "19:30", null, false], ["rain", "12:20", "+RA", false], ["snow", "12:20", "SN", false], ["plane-day", "12:20", null, true], ["plane-night", "19:30", null, true]];
const SIZES = { phone: { width: 390, height: 844, scale: 2, touch: true }, computer: { width: 1440, height: 900, scale: 1, touch: false } } as const;
for (const [size, s] of Object.entries(SIZES)) for (const [name, time, wet, pick] of PICTURES) {
  const file = `90-no-webgl-${name}-${size}`; if (!only.test(file)) continue;
  test(file, async () => {
    test.setTimeout(120_000); const now = `2026-12-25T${time}:00Z`, browser = await chromium.launch({ args: ["--disable-3d-apis"] });
    const c = await browser.newContext({ baseURL: "http://localhost:8787", storageState: { cookies: [], origins: [] }, viewport: { width: s.width, height: s.height }, deviceScaleFactor: s.scale, hasTouch: s.touch, isMobile: s.touch, colorScheme: "dark", reducedMotion: "reduce", locale: "en-GB", timezoneId: "Asia/Kolkata", serviceWorkers: "block" }), p = await c.newPage();
    p.on("pageerror", (e) => console.log(`SHOT ${file}: ${e.message}`)); p.on("console", (m) => { if (m.type() === "error") console.log(`SHOT ${file}: ${m.text().slice(0, 300)}`); });
    // Heathrow's weather report, made up.
    if (wet) { await p.route("**/data/live/config", (r) => r.fulfill({ contentType: "application/json", body: JSON.stringify({ flights: null, planes: null, weather: true }) })); await p.route("**/data/live/weather**", (r) => r.fulfill({ contentType: "application/json", body: JSON.stringify({ reports: [{ icao: "EGLL", at: Date.parse(now) / 1000 - 600, code: wet, cover: ["OVC"], windFrom: 230, windKt: 18, tempC: 4 }] }) })); }
    await p.clock.setFixedTime(now); await p.goto("/sky"); await expect(p.locator('.sky3[data-drawn="soft"][data-ready]')).toBeVisible({ timeout: 60_000 });
    if (pick) await p.locator("[data-plane]").nth(1).click(); await p.waitForTimeout(7000);
    await p.screenshot({ path: `screens/${file}.jpg`, type: "jpeg", quality: 80 }); await browser.close();
  });
}
// The satellite Earth, a flight on it with its plane in 3D, the comparison with a friend and the year card, in the same browser.
const PAGES: [name: string, path: string, go: (p: Page, phone: boolean) => Promise<void>][] = [
  ["satellite", "/", async (p) => { await p.getByRole("radio", { name: "Satellite" }).click(); }],
  ["satellite-flight", "/", async (p, phone) => { await p.getByRole("link", { name: /CB 515/ }).first().click(); if (!phone) await p.getByRole("radio", { name: "Satellite" }).click(); }],
  // London to New York, where it rains in the sample trips.
  ["flight-rain", "/", async (p) => { await p.getByRole("link", { name: /VL 12/ }).first().click(); }],
  ["flight-plane", "/", async (p) => { await p.getByRole("link", { name: /CB 515/ }).first().click(); await p.locator(".plane-stage").first().scrollIntoViewIfNeeded({ timeout: 15_000 }).catch(() => console.log("SHOT flight-plane: no 3D plane found")); }],
  ["year", "/passport", async (p) => { await p.getByRole("button", { name: /year card/i }).first().click({ timeout: 10_000 }).catch(() => console.log("SHOT year: no button")); }],
];
for (const [size, s] of Object.entries(SIZES)) for (const [name, path, go] of PAGES) {
  const file = `91-no-webgl-${name}-${size}`; if (!only.test(file)) continue;
  test(file, async () => {
    test.setTimeout(120_000); const browser = await chromium.launch({ args: ["--disable-3d-apis"] });
    const c = await browser.newContext({ baseURL: "http://localhost:8787", storageState: { cookies: [], origins: [] }, viewport: { width: s.width, height: s.height }, deviceScaleFactor: s.scale, hasTouch: s.touch, isMobile: s.touch, colorScheme: "dark", reducedMotion: "reduce" }), p = await c.newPage();
    p.on("pageerror", (e) => console.log(`SHOT ${file}: ${e.message}`)); p.on("console", (m) => { if (m.type() === "error") console.log(`SHOT ${file}: ${m.text().slice(0, 300)}`); });
    await p.goto(path); await p.waitForTimeout(2500); await go(p, s.touch); await p.waitForTimeout(7000);
    await p.screenshot({ path: `screens/${file}.jpg`, type: "jpeg", quality: 80 }); await browser.close();
  });
}
