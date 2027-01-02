// "Add to calendar": a file made on the device, or Google Calendar with the event filled in.
import { readFileSync } from "node:fs";
import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";

test.beforeEach(async ({ page }) => { await page.clock.setFixedTime("2026-12-28T04:57:00Z"); });
const add = async (page: Page, flight: RegExp) => {
  await page.goto("/"); await page.getByRole("link", { name: flight }).first().click();
  await page.getByRole("button", { name: "More for this flight" }).click(); await page.getByRole("menuitem", { name: "Add to calendar" }).click();
  return page.getByRole("dialog", { name: "Add to calendar" });
};

test("a flight goes into a calendar as a file or through Google, and nothing is sent before", async ({ page }) => {
  const sent: string[] = [];
  // The app's own start, /session, has nothing to do with a flight.
  page.on("request", (r) => { if ((r.method() !== "GET" && !r.url().endsWith("/session")) || r.url().includes("google")) sent.push(r.url()); });
  const box = await add(page, /HY 702/);
  await expect(box.getByRole("heading", { name: "Sample: ✈︎ HY 702 AMS → BCN" })).toBeVisible();
  const google = box.getByRole("link", { name: "Google Calendar" }), q = new URL((await google.getAttribute("href"))!);
  expect(q.origin).toBe("https://calendar.google.com"); expect(q.searchParams.get("ctz")).toBe("Europe/Amsterdam"); expect(await google.getAttribute("rel")).toContain("noreferrer");
  expect((await new AxeBuilder({ page }).include("dialog").analyze()).violations).toEqual([]);
  const [file] = await Promise.all([page.waitForEvent("download"), box.getByRole("button", { name: "Apple, Outlook and others" }).click()]), ics = readFileSync(await file.path(), "utf8");
  expect(file.suggestedFilename()).toBe("HY702-2026-12-28.ics");
  expect(ics).toMatch(/^BEGIN:VCALENDAR\r\n/); expect(ics).toContain("SUMMARY:Sample: ✈︎ HY 702 AMS → BCN");
  // Both ways carry the same times.
  expect(`${/DTSTART:(\S+)/.exec(ics)![1]}/${/DTEND:(\S+)/.exec(ics)![1]}`).toBe(q.searchParams.get("dates"));
  expect(sent).toEqual([]);
  await page.keyboard.press("Escape"); await expect(box).toHaveCount(0);
});

test("the flight says when its times have moved since", async ({ page }) => {
  const box = await add(page, /HY 702/);
  await Promise.all([page.waitForEvent("download"), box.getByRole("button", { name: "Apple, Outlook and others" }).click()]);
  await page.keyboard.press("Escape");
  const moved = page.getByText("The times have moved since you sent this flight to a calendar.");
  await expect(moved).toHaveCount(0);
  await page.evaluate(() => { const all = JSON.parse(localStorage.getItem("contrail.calendar")!) as Record<string, number[]>; for (const k in all) all[k] = all[k]!.map((x) => x - 3600); localStorage.setItem("contrail.calendar", JSON.stringify(all)); });
  await page.reload();
  await expect(moved).toBeVisible();
  await page.getByRole("button", { name: "Add it again" }).click();
  await expect(box.getByRole("note")).toContainText("take it off first");
  await page.keyboard.press("Escape"); await page.getByRole("button", { name: "Leave it" }).click(); await expect(moved).toHaveCount(0);
});

test("a cancelled flight can't be added to a calendar", async ({ page }) => {
  await page.goto("/"); await page.getByRole("link", { name: /CB 515/ }).first().click(); await page.getByRole("button", { name: "More for this flight" }).click();
  await expect(page.getByRole("menuitem", { name: "Share flight" })).toBeVisible(); await expect(page.getByRole("menuitem", { name: "Add to calendar" })).toHaveCount(0);
});
