import { expect, test } from "@playwright/test";
import { stubFeed } from "./stub";

// WebKit doesn't let a test answer for what a service worker fetches, so later pages would ask the real server, where
// this person has no account.
test.use({ serviceWorkers: "block" });
// The one way around the app at every size, and the black it opens in.
for (const width of [360, 1440]) test(`the dock goes everywhere at ${width} px`, async ({ page, browserName }) => {
  test.slow(browserName !== "chromium", "glass and globes are drawn in software here");
  await page.setViewportSize({ width, height: 780 });
  await page.addInitScript(() => localStorage.setItem("contrail.settings", JSON.stringify({ feedRules: 1 })));
  await stubFeed(page, true);
  await page.goto("/");
  const dock = page.getByRole("navigation", { name: "Main" });
  for (const [name, path] of [["Feed", "/feed"], ["Sky", "/sky"], ["Passport", "/passport"], ["Flights", "/"]] as const) {
    await dock.getByRole("link", { name }).click();
    await expect(page).toHaveURL(new RegExp(`${path}$`));
    await expect(dock.getByRole("link", { name })).toHaveAttribute("aria-current", "page");
    await expect(dock.locator("[aria-current]")).toHaveCount(1);
    expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)).toBeLessThanOrEqual(0);
  }
  for (const b of await dock.locator("a, button").all()) { const r = (await b.boundingBox())!; expect(r.x).toBeGreaterThanOrEqual(0); expect(r.x + r.width).toBeLessThanOrEqual(width); expect(r.height).toBeGreaterThanOrEqual(44); }
  // Friends sits beside the dock's places: along the top of a computer, and at the head of the feed on a phone.
  await dock.getByRole("link", { name: "Feed" }).click();
  await page.locator("header").getByRole(width < 1000 ? "button" : "link", { name: "Friends" }).click();
  await expect(page).toHaveURL(/\/friends$/);
  await dock.getByRole("button", { name: "Post photo" }).click();
  await expect(page.getByRole("dialog", { name: "New post" })).toBeVisible();
});

test.describe("on a first visit", () => {
  test.use({ storageState: { cookies: [], origins: [] }, colorScheme: "light" });
  test("the app is black, and light stays once picked", async ({ page }) => {
    const look = page.getByRole("radiogroup", { name: "Appearance" });
    const ground = () => page.evaluate(() => getComputedStyle(document.body).backgroundColor);
    await page.goto("/settings");
    expect(await ground()).toBe("rgb(5, 5, 6)");
    await look.getByRole("radio", { name: "Light" }).click();
    expect(await ground()).toBe("rgb(238, 241, 245)");
    await page.reload();
    expect(await ground()).toBe("rgb(238, 241, 245)");
    await look.getByRole("radio", { name: "Automatic" }).click();
    await page.reload();
    expect(await ground()).toBe("rgb(238, 241, 245)");
  });
});
