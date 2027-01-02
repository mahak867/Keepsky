// The sky in a browser that refuses all 3D, as Chrome does on some laptops: the same scene, worked out on the processor.
import { expect, test, type Page } from "@playwright/test";

test.use({ launchOptions: { args: ["--disable-3d-apis"] } });
test.skip(({ browserName }) => browserName !== "chromium", "only Chromium can be started without 3D");

/** London on 25 December 2026, when it is light, dark or in between. */
const at = (page: Page, time: string) => page.clock.setFixedTime(`2026-12-25T${time}:00Z`);
const open = async (page: Page) => {
  await page.goto("/sky");
  expect(await page.evaluate(() => document.createElement("canvas").getContext("webgl2"))).toBeNull();
  await expect(page.locator('.sky3[data-drawn="soft"][data-ready]')).toBeVisible({ timeout: 40_000 });
};
/** How many different colours the scene has: a picture that isn't there has one. */
const colours = (page: Page) => page.locator(".sky3 canvas").evaluate((c: HTMLCanvasElement) => { const s = document.createElement("canvas"); s.width = s.height = 40; const g = s.getContext("2d")!; g.drawImage(c, 0, 0, 40, 40); const d = g.getImageData(0, 0, 40, 40).data, all = new Set<number>(); for (let i = 0; i < d.length; i += 4) all.add((d[i]! << 16) | (d[i + 1]! << 8) | d[i + 2]!); return all.size; });

test("without any 3D the sky is still the sky, with planes to pick", async ({ page }) => {
  test.setTimeout(90_000);
  const wrong: string[] = []; page.on("pageerror", (e) => wrong.push(e.message)); page.on("console", (m) => { if (m.type() === "error" && !/Failed to load resource/.test(m.text())) wrong.push(m.text()); });
  await at(page, "12:20"); await open(page);
  await expect(page.locator(".skyc")).toHaveCount(0); await expect(page.getByText(/graphics acceleration|isn't drawing 3D/)).toHaveCount(0);
  await expect.poll(() => colours(page), { timeout: 20_000 }).toBeGreaterThan(200);
  await expect.poll(() => page.locator(".sky3-name:not(.off)").count(), { timeout: 20_000 }).toBeGreaterThan(2);
  // The small pictures in the list are drawn too.
  await expect(page.locator(".sky-pic[data-ready]").first()).toBeAttached({ timeout: 20_000 });
  await page.locator("[data-plane]").first().click();
  await expect(page.locator(".sky-full.close")).toBeVisible(); await page.waitForTimeout(1500); expect(await colours(page)).toBeGreaterThan(200);
  await page.keyboard.press("Escape"); await expect(page.locator(".sky-full.close")).toHaveCount(0);
  // A drag turns it, and the letter for north goes along.
  const north = page.locator('[data-way="0"]'), was = await north.evaluate((e) => e.style.translate), b = (await page.locator(".sky3 canvas").boundingBox())!, x = b.x + b.width * 0.4, y = b.y + Math.min(b.height, 800) * 0.36;
  await page.waitForTimeout(1500); await page.mouse.move(x, y); await page.mouse.down(); await page.mouse.move(x + 90, y, { steps: 6 }); await page.mouse.up();
  await expect.poll(() => north.evaluate((e) => e.style.translate)).not.toBe(was);
  expect(wrong).toEqual([]);
});
test("without 3D and with reduced motion the sky keeps still", async ({ page }) => {
  await page.emulateMedia({ reducedMotion: "reduce" }); await at(page, "12:20"); await open(page);
  const shot = () => page.locator(".sky3 canvas").evaluate((c: HTMLCanvasElement) => c.toDataURL()), still = async () => { const one = await shot(); await page.waitForTimeout(1200); return (await shot()) === one; };
  // Once the sharp picture is there.
  await expect.poll(still, { timeout: 30_000 }).toBe(true); expect(await still()).toBe(true);
});
