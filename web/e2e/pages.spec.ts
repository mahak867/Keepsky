import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";

// The privacy policy and the support page, made from docs/ when the site is built. The App Store links to both.
for (const [path, title, other] of [["/privacy", "Keepsky privacy policy", "Support"], ["/support", "Keepsky support", "Privacy policy"]] as const) {
  test(`${path} can be read at every width`, async ({ page }) => {
    const wrong: string[] = []; page.on("pageerror", (e) => wrong.push(e.message)); page.on("console", (m) => { if (m.type() === "error") wrong.push(m.text()); });
    await page.goto(path);
    await expect(page.getByRole("heading", { level: 1, name: title })).toBeVisible();
    for (const width of [320, 768, 1440]) {
      await page.setViewportSize({ width, height: 800 });
      expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth), `${width}`).toBeLessThanOrEqual(0);
    }
    // Every entry of the contents leads to a heading, and no Markdown is left over.
    for (const to of await page.getByRole("navigation").getByRole("link").evaluateAll((l) => l.map((a) => a.getAttribute("href")!))) await expect(page.locator(to)).toHaveCount(1);
    expect(await page.locator("article").innerText()).not.toMatch(/\*\*|\]\(|^\||\[[A-Z ]+\]/m);
    const { violations } = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "best-practice"]).analyze();
    expect(violations.map((v) => `${v.id}: ${v.nodes.slice(0, 4).map((n) => n.target.join(" ")).join(" | ")}`)).toEqual([]);
    await page.getByRole("banner").getByRole("link", { name: other }).click();
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Keepsky"); expect(new URL(page.url()).pathname).not.toBe(path);
    expect(wrong).toEqual([]);
  });
}
