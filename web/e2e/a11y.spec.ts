import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";
import { openOwner, stubOwner } from "./owner-stub";
import { PRIYA_ID } from "./fixtures/friends";
import { stubFeed } from "./stub";

// Axe finds what a rule can find: names, roles, contrast, order. Chromium only, since the page is the same.
test.skip(({ browserName }) => browserName !== "chromium", "one engine is enough for the rules");
const PAGES: [string, string][] = [["flights", "/"], ["feed", "/feed"], ["sky", "/sky"], ["passport", "/passport"], ["settings", "/settings"], ["link", "/link"], ["activity", "/activity"], ["premium", "/premium"], ["profile", "/people/PROFILE"], ["friends", "/friends"], ["compare", "/friends/PRIYA"], ["invite", "/f/HR7M2QXK"], ["add", "/?add=1"], ["early access", "/early-access"], ["early access list", "/early-access-list"], ["owner, locked", "/owner"], ["owner", "/owner"], ["owner, asking", "/owner"]];
for (const scheme of ["light", "dark"] as const) for (const [name, path] of PAGES) {
  test(`${name}, ${scheme}`, async ({ page }) => {
    await page.emulateMedia({ colorScheme: scheme, reducedMotion: "reduce" });
    const { profile } = await stubFeed(page, true);
    await page.goto(path.replace("PROFILE", profile).replace("PRIYA", PRIYA_ID));
    await expect(page.locator("main h1").first()).toBeAttached();
    if (name === "owner" || name === "owner, asking") {
      await stubOwner(page); await openOwner(page);
      await page.getByRole("button", { name: "Show the photo from Sample Ravi" }).click();
      await page.getByAltText("Sample Ravi's photo", { exact: true }).waitFor();
      if (name !== "owner") await page.getByRole("button", { name: "Remove Sample Ravi's post" }).click();
    }
    await page.waitForTimeout(900);
    const { violations } = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "best-practice"]).analyze();
    expect(violations.map((v) => `${v.id}: ${v.nodes.slice(0, 4).map((n) => `${n.target.join(" ")} ${n.any[0]?.message ?? ""}`).join(" | ")}`)).toEqual([]);
  });
}

for (const scheme of ["light", "dark"] as const) test(`an open flight and its pass, ${scheme}`, async ({ page }) => {
  await page.emulateMedia({ colorScheme: scheme, reducedMotion: "reduce" });
  await page.goto("/");
  await page.getByRole("link", { name: /VL 12/ }).first().click();
  for (const step of ["flight", "pass"]) {
    if (step === "pass") await page.getByRole("button", { name: /^Keepsake pass/ }).click();
    await page.waitForTimeout(900);
    const { violations } = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "best-practice"]).analyze();
    expect(violations.map((v) => `${step}, ${v.id}: ${v.nodes.slice(0, 4).map((n) => `${n.target.join(" ")} ${n.any[0]?.message ?? ""}`).join(" | ")}`)).toEqual([]);
  }
});

// The page takes the colour of the sky outside, so its words are checked under each one.
for (const scheme of ["light", "dark"] as const) test(`an open flight by day, sunrise, dusk and night, ${scheme}`, async ({ page }) => {
  await page.emulateMedia({ colorScheme: scheme, reducedMotion: "reduce" });
  for (const time of ["14:40", "11:20", "10:00", "04:00"]) {
    await page.clock.setFixedTime(`2026-12-25T${time}:00Z`);
    await page.goto("/");
    await page.getByRole("link", { name: /VL 12/ }).first().click();
    await expect(page.locator(".open-sky")).toBeAttached();
    await page.waitForTimeout(600);
    const { violations } = await new AxeBuilder({ page }).include("[data-flight]").withRules(["color-contrast"]).analyze();
    expect(violations.flatMap((v) => v.nodes.slice(0, 6).map((n) => `${time} ${n.target.join(" ")} ${n.any[0]?.message ?? ""}`))).toEqual([]);
  }
});
