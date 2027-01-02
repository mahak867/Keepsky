// Everything that opens over something else can be closed again: by its button, by Escape and by a press outside it.
import { expect, test, type Page } from "@playwright/test";

const press = async (page: Page, touch: boolean, x: number, y: number) => { if (touch) await page.touchscreen.tap(x, y); else await page.mouse.click(x, y); };
/** A place on the map with nothing on it: the corner, past the Earth's edge. */
const corner = async (page: Page) => { const b = (await page.locator(".fl-map canvas").last().boundingBox())!; return { x: b.x + b.width - 14, y: b.y + b.height - 14 }; };

test.describe("a flight on a computer", () => {
  test.beforeEach(async ({ page }) => { await page.setViewportSize({ width: 1280, height: 800 }); await page.goto("/"); await page.locator(".fl-row", { hasText: "CB 515" }).click(); await expect(panel(page)).toBeVisible(); });
  const panel = (page: Page) => page.getByRole("region", { name: "CB 515, BLR to DEL" });

  test("closes with its button, in reach however far down it is read, and gives focus back to the list", async ({ page }) => {
    await panel(page).evaluate((e) => { e.scrollTop = e.scrollHeight; });
    const close = panel(page).getByRole("button", { name: "Close this flight" });
    await expect(close).toBeInViewport({ ratio: 1 });
    await close.click();
    await expect(page.locator(".fl-panel")).toHaveCount(0);
    await expect(page).toHaveURL(/\/$/);
    await expect(page.locator(".fl-row", { hasText: "CB 515" })).toBeFocused();
  });
  test("closes with Escape, after a menu that is open over it", async ({ page }) => {
    await panel(page).getByRole("button", { name: "More for this flight" }).click();
    await expect(page.getByRole("menu")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("menu")).toHaveCount(0); await expect(panel(page)).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.locator(".fl-panel")).toHaveCount(0);
  });
  test("closes with a press on the map beside it, and not with a double one", async ({ page, hasTouch }) => {
    // Once the flight has opened and the map has come to rest on it.
    await expect(page.locator("html[data-opening]")).toHaveCount(0); await page.waitForTimeout(1800);
    const at = await corner(page);
    await press(page, hasTouch, at.x, at.y); await press(page, hasTouch, at.x, at.y);
    await page.waitForTimeout(700); await expect(panel(page)).toBeVisible();
    await press(page, hasTouch, at.x, at.y);
    await expect(page.locator(".fl-panel")).toHaveCount(0);
  });
});

test("the flight that opens by itself can be closed, and stays closed", async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto("/");
  await page.locator(".fl-panel").getByRole("button", { name: "Close this flight" }).click();
  await expect(page.locator(".fl-panel")).toHaveCount(0);
  await page.getByRole("link", { name: "Passport" }).first().click(); await expect(page).toHaveURL(/passport/);
  await page.getByRole("link", { name: "Flights", exact: true }).first().click();
  await expect(page.getByRole("heading", { name: "Flights", level: 1 })).toBeVisible();
  await expect(page.locator(".fl-panel")).toHaveCount(0);
});

test("a flight on a phone goes back with its button and with Escape", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 780 });
  for (const way of ["button", "Escape"]) {
    await page.goto("/");
    await page.locator(".fl-row", { hasText: "CB 515" }).click();
    await expect(page).toHaveURL(/\/flights\//);
    if (way === "Escape") await page.keyboard.press("Escape"); else await page.getByRole("button", { name: "Back to flights" }).click();
    await expect(page).toHaveURL(/\/$/);
  }
});

for (const [size, width, height] of [["computer", 1280, 720], ["phone", 360, 640]] as const) test(`every window over the app closes three ways on a ${size}`, async ({ page, hasTouch }) => {
  test.slow();
  await page.setViewportSize({ width, height });
  const windows: [path: string, open: (p: Page) => Promise<unknown>][] = [
    ["/", (p) => p.keyboard.press("n")],
    ["/passport", (p) => p.getByRole("button", { name: /^Open your \d+ card$/ }).click()],
    ["/sky", (p) => p.getByRole("button", { name: /airport/i }).first().click()],
  ];
  // Next to the round chart a plane opens in a window; over the 3D sky its card is part of the page.
  // The chart is for a browser with neither 3D nor workers.
  if (size === "phone") await page.addInitScript(() => { sessionStorage.setItem("keepsky.sky.chart", "slow"); Object.defineProperty(window, "Worker", { value: undefined }); });
  if (size === "phone") windows.push(["/sky", (p) => p.locator(".sky-list li button").first().click()]);
  for (const [path, open] of windows) for (const way of ["button", "Escape", "outside"]) {
    await page.goto(path); await expect(page.locator("main h1").first()).toBeAttached(); await page.waitForTimeout(400);
    await open(page);
    const box = page.locator("dialog[open]");
    await expect(box).toBeVisible();
    // Its button has to be in reach from the bottom of it as well.
    await box.evaluate((d) => { for (const e of [d, ...d.querySelectorAll("*")]) e.scrollTop = e.scrollHeight; });
    const close = box.getByRole("button", { name: "Close" }).first();
    await expect(close).toBeInViewport({ ratio: 1 });
    if (way === "button") await close.click(); else if (way === "Escape") await page.keyboard.press("Escape"); else await press(page, hasTouch, 4, 4);
    await expect(box, `${path} with ${way}`).toHaveCount(0);
  }
});
