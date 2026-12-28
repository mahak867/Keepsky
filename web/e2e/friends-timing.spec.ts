import { test } from "@playwright/test";
import { PRIYA_ID } from "./fixtures/friends";
import { stubFeed } from "./stub";
for (const which of ["as is", "no 3D"]) test(`friends timing ${which}`, async ({ page }) => {
  test.setTimeout(120_000);
  if (which === "no 3D") await page.addInitScript(() => { Object.defineProperty(navigator, "connection", { value: { saveData: true } }); });
  await stubFeed(page, true); await page.goto(`/friends/${PRIYA_ID}`); await page.locator(".fr-orbits").waitFor();
  const chip = await page.evaluate(() => { const g = document.createElement("canvas").getContext("webgl2", { failIfMajorPerformanceCaveat: true }); const d = g?.getExtension("WEBGL_debug_renderer_info"); return g ? String(g.getParameter(d ? d.UNMASKED_RENDERER_WEBGL : g.RENDERER)) : "none"; });
  await page.waitForTimeout(8000);
  const gaps = await page.evaluate(() => new Promise<string>((ok) => { const t: number[] = []; let was = performance.now(); const go = (n: number) => { t.push(n - was); was = n; if (t.length < 40) requestAnimationFrame(go); else ok(`${(t.reduce((a, b) => a + b) / t.length).toFixed(0)} ms a frame, worst ${Math.max(...t).toFixed(0)}`); }; requestAnimationFrame(go); }));
  const at = Date.now(); await page.getByRole("button", { name: "More" }).click(); const took = Date.now() - at;
  console.log(`TIMING ${test.info().project.name} ${which}: chip ${chip}; stage ${await page.locator(".fr-stage").count()}; ${gaps}; More took ${took} ms`);
});
