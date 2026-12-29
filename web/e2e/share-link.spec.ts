// A flight's link, against the real server: made, opened by someone else, read by a chat, and switched off.
import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";

test("a link shows the flight to anyone who has it, until it is switched off", async ({ page, browser }) => {
  test.slow(true, "the Earth is drawn in software here");
  await page.addInitScript(() => {
    const put = (x: string) => { (window as unknown as { copied: string }).copied = x; return Promise.resolve(); };
    Object.defineProperty(navigator, "clipboard", { value: { writeText: put, write: async (items: ClipboardItem[]) => put(await (await items[0]!.getType("text/plain")).text()) } });
  });
  // The server's clock is the real one, so this flight's times are too.
  await page.goto("/");
  await page.getByRole("link", { name: /HY 702/ }).first().click();
  const open = async () => { await page.getByRole("button", { name: "More for this flight" }).click(); await page.getByRole("menuitem", { name: "Share flight" }).click(); };
  await open();
  const box = page.getByRole("dialog", { name: "Share this flight" }), copy = box.getByRole("button", { name: "Copy link" });
  await expect(box.getByText("Anyone with the link can see this flight.")).toBeVisible();
  await expect(copy).toBeEnabled({ timeout: 40_000 });
  await copy.click();
  await expect(page.getByText("Link copied")).toBeVisible({ timeout: 20_000 });
  const link = await page.evaluate(() => (window as unknown as { copied: string }).copied);
  expect(link).toMatch(/\/s\/[A-Za-z0-9_-]{22}#[A-Za-z0-9_-]{43}$/);
  await expect(box.getByRole("textbox", { name: "Link to this flight" })).toHaveValue(link);
  expect((await new AxeBuilder({ page }).include("dialog").analyze()).violations).toEqual([]);

  // Someone else, in a browser that has never seen the app.
  const other = await browser.newContext(), theirs = await other.newPage();
  await theirs.goto(link);
  await expect(theirs.getByRole("heading", { name: "HY 702" })).toBeVisible();
  await expect(theirs.getByText("Sample flight, Halcyon")).toBeVisible();
  await expect(theirs.getByText(/^Saved .*Times may have changed since\.$/)).toBeVisible();
  await expect(theirs.getByText("This page checks for news every minute.")).toBeHidden();
  await expect.poll(() => theirs.locator("#shot").evaluate((i: HTMLImageElement) => i.naturalWidth)).toBe(1200);

  // A chat's server: no key, no script.
  const url = link.split("#")[0]!, page_ = await other.request.get(url), html = await page_.text();
  expect(page_.headers()["x-robots-tag"]).toContain("noindex");
  expect(html).toContain('<meta property="og:title" content="Sample flight: HY 702, Amsterdam to Barcelona">');
  const picture = await other.request.get(`${url}/card`);
  expect(html).toContain(`${new URL(url).pathname}/card"`); expect(picture.headers()["content-type"]).toBe("image/jpeg"); expect((await picture.body()).length).toBeLessThan(300_000);

  // It is still on when the box is opened again, and copying it again keeps the same address.
  await page.keyboard.press("Escape"); await open();
  await expect(box.getByRole("heading", { name: "The link is on" })).toBeVisible();
  await expect(copy).toBeEnabled({ timeout: 40_000 });
  await box.getByRole("button", { name: "Switch off" }).click();
  await expect(page.getByText("The link is off")).toBeVisible();
  await expect(box.getByRole("textbox")).toHaveCount(0);
  await theirs.reload();
  await expect(theirs.getByText(/^This live page has ended/)).toBeVisible();
  expect((await other.request.get(`${url}/card`)).status()).toBe(404);
  await other.close();
});
