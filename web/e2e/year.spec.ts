// The year in one picture and the sunny side of the plane, with a person's own trips.
import { readFileSync } from "node:fs";
import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";
import { saveTrips } from "./fixtures/trips";

test.beforeEach(async ({ page }) => { await page.clock.setFixedTime("2026-12-26T05:00:00Z"); });

test("the year card is made from your own flights and saves as a picture", async ({ page }) => {
  test.slow(true, "the Earth is drawn in software here");
  await saveTrips(page);
  const sent: string[] = [], earth = new Set<string>();
  page.on("request", (r) => { const m = /\/data\/satellite\/(.+)\.webp$/.exec(r.url()); if (m) earth.add(m[1]!); });
  await page.goto("/passport");
  await page.getByRole("button", { name: "Open your 2026 card" }).click();
  page.on("request", (r) => { if (r.method() !== "GET") sent.push(r.url()); });
  const card = page.getByRole("dialog", { name: "Your 2026 card" });
  await expect(card.getByRole("img", { name: /^2026 in review\. 12 flights\..*Longest flight: LHR to MAA.*New this year: 6 new airports/ })).toBeVisible();
  const save = card.getByRole("button", { name: "Save picture" });
  const saved = async () => { await expect(save).toBeEnabled({ timeout: 40_000 }); const [f] = await Promise.all([page.waitForEvent("download"), save.click()]); return f; };
  const dark = readFileSync(await (await saved()).path());
  // The same Earth as the app's satellite globe, with its lights. Firefox has no WebGL 2 on the test machine.
  const can = await page.evaluate(() => Boolean(document.createElement("canvas").getContext("webgl2")));
  await expect(card.locator("canvas")).toHaveAttribute("data-earth", can ? "satellite" : "drawn");
  if (can) expect([...earth]).toEqual(expect.arrayContaining(["base", "lights"]));
  await card.getByRole("radio", { name: "Light" }).click();
  const file = await saved();
  expect(file.suggestedFilename()).toBe("keepsky-2026.png");
  const png = readFileSync(await file.path());
  expect([png.readUInt32BE(16), png.readUInt32BE(20)]).toEqual([1080, 1920]);
  expect(png.length).toBeGreaterThan(60_000); expect(png.equals(dark)).toBe(false);
  expect(sent).toEqual([]);
  expect((await new AxeBuilder({ page }).include("dialog").analyze()).violations).toEqual([]);
  await page.keyboard.press("Escape");
  await page.getByRole("button", { name: "2025", exact: true }).click();
  await expect(page.getByRole("button", { name: "Open your 2025 card" })).toBeVisible();
});

test("the card is still made where the satellite globe can't be drawn", async ({ page }) => {
  await saveTrips(page);
  await page.addInitScript(() => { const own = HTMLCanvasElement.prototype.getContext; HTMLCanvasElement.prototype.getContext = function (this: HTMLCanvasElement, kind: string, ...rest: unknown[]) { return kind === "webgl2" ? null : (own as (...a: unknown[]) => unknown).call(this, kind, ...rest); } as typeof own; });
  await page.goto("/passport");
  await page.getByRole("button", { name: "Open your 2026 card" }).click();
  const save = page.getByRole("dialog").getByRole("button", { name: "Save picture" });
  await expect(save).toBeEnabled({ timeout: 20_000 });
  await expect(page.getByRole("dialog").locator("canvas")).toHaveAttribute("data-earth", "drawn");
  const [f] = await Promise.all([page.waitForEvent("download"), save.click()]);
  expect(readFileSync(await f.path()).length).toBeGreaterThan(60_000);
});

test("sample trips show the card, marked, and can't be saved", async ({ page }) => {
  await page.goto("/passport");
  await page.getByRole("button", { name: /^Open your \d+ card$/ }).click();
  const card = page.getByRole("dialog");
  await expect(card.getByText(/shows sample trips/)).toBeVisible();
  await expect(card.getByRole("button", { name: "Save picture" })).toHaveCount(0);
});

test("a flight says which side gets the sun, and what that means for your seat", async ({ page }) => {
  await saveTrips(page);
  await page.goto("/");
  await page.getByRole("link", { name: /VL 330/ }).first().click();
  const sun = page.locator(".sun");
  await expect(sun.getByText("Sun mostly on the right side")).toBeVisible();
  await expect(sun.getByText("Seat 14A is a window on the left, the shady side.")).toBeVisible();
  // The page is pale while it opens; its colours count once it is there.
  await expect(page.locator("html[data-opening]")).toHaveCount(0);
  expect((await new AxeBuilder({ page }).include(".sun").analyze()).violations).toEqual([]);
});
