// "Share flight" makes a picture on the device, and the flight's text where a picture won't do.
import { readFileSync } from "node:fs";
import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";

test.beforeEach(async ({ page }) => { await page.clock.setFixedTime("2026-12-28T04:57:00Z"); });

test("a flight is shared as a picture made on the device", async ({ page }) => {
  test.slow(true, "the Earth is drawn in software here");
  const sent: string[] = [];
  await page.goto("/");
  await page.getByRole("link", { name: /HY 702/ }).first().click();
  page.on("request", (r) => { if (r.method() !== "GET") sent.push(r.url()); });
  await page.getByRole("button", { name: "More for this flight" }).click();
  await page.getByRole("menuitem", { name: "Share flight" }).click();
  const box = page.getByRole("dialog", { name: "Share this flight" });
  await expect(box.getByRole("img", { name: /^Sample flight\. HY 702, Halcyon\. Amsterdam to Barcelona\..*late/ })).toBeVisible();
  const save = box.getByRole("button", { name: "Save picture" });
  await expect(save).toBeEnabled({ timeout: 40_000 });
  const [file] = await Promise.all([page.waitForEvent("download"), save.click()]), png = readFileSync(await file.path());
  expect(file.suggestedFilename()).toBe("keepsky-HY702.png");
  expect([png.readUInt32BE(16), png.readUInt32BE(20)]).toEqual([1080, 1350]); expect(png.length).toBeGreaterThan(100_000);
  const can = await page.evaluate(() => Boolean(document.createElement("canvas").getContext("webgl2")));
  await expect(box.locator("canvas")).toHaveAttribute("data-earth", can ? "satellite" : "drawn");
  expect((await new AxeBuilder({ page }).include("dialog").analyze()).violations).toEqual([]);
  expect(sent).toEqual([]);
  await page.keyboard.press("Escape"); await expect(box).toHaveCount(0);
});

test("its text can be copied, and it is still there when the picture can't be made", async ({ page }) => {
  await page.addInitScript(() => {
    Object.defineProperty(navigator, "clipboard", { value: { writeText: (x: string) => { (window as unknown as { copied: string }).copied = x; return Promise.resolve(); } } });
    HTMLCanvasElement.prototype.toBlob = function (done) { done(null); };
  });
  await page.goto("/");
  await page.getByRole("link", { name: /HY 702/ }).first().click();
  await page.getByRole("button", { name: "More for this flight" }).click();
  await page.getByRole("menuitem", { name: "Share flight" }).click();
  const box = page.getByRole("dialog", { name: "Share this flight" });
  await expect(box.getByRole("alert")).toHaveText(/text still can go/, { timeout: 40_000 });
  await box.getByRole("button", { name: "Copy as text" }).click();
  await expect(page.getByText("Flight copied")).toBeVisible();
  expect(await page.evaluate(() => (window as unknown as { copied: string }).copied)).toMatch(/^HY 702 AMS → BCN/);
});
