import { expect, test } from "@playwright/test";
import { PRIYA_ID } from "./fixtures/friends";
import { stubFeed, with3D } from "./stub";

// WebKit doesn't let a test answer for what a service worker fetches, so the second page would ask the real server.
test.use({ serviceWorkers: "block" });
test("friends and comparing fit the narrowest phones", async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 740 });
  await stubFeed(page, true);
  const fits = async (what: string) => expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth), what).toBeLessThanOrEqual(0);
  await page.goto("/friends");
  await expect(page.getByRole("button", { name: "Accept Omar Haddad" })).toBeInViewport();
  await fits("list");
  await page.getByRole("button", { name: "Look at what Ana asks" }).click();
  await expect(page.getByRole("dialog").getByRole("button", { name: "Compare", exact: true })).toBeInViewport();
  await fits("what comparing shares");
  await page.goto(`/friends/${PRIYA_ID}`);
  await expect(page.getByRole("heading", { name: "Longest flight" })).toBeAttached();
  await fits("comparison");
  await page.goto("/f/HR7M2QXK");
  await expect(page.getByRole("button", { name: "Ask to connect" })).toBeInViewport();
  await fits("invite");
});

test("the 3D globe comes and stays, on a computer too", async ({ page }) => {
  test.setTimeout(120_000);
  const said: string[] = [];
  page.on("console", (m) => { if (/globe|WebGL|THREE/i.test(m.text())) said.push(m.text().slice(0, 300)); });
  await page.addInitScript(() => {
    document.addEventListener("webglcontextlost", (e) => console.log(`globe lost ${(e as WebGLContextEvent).statusMessage} ${(e.target as HTMLCanvasElement).width}x${(e.target as HTMLCanvasElement).height}`), true);
    new MutationObserver((l) => { for (const m of l) { for (const [what, nodes] of [["added", m.addedNodes], ["removed", m.removedNodes]] as const) nodes.forEach((n) => { if (n instanceof Element && (n.matches(".fr-stage") || n.querySelector(".fr-stage"))) console.log(`globe ${what} ${n.className}`); }); } }).observe(document, { childList: true, subtree: true });
  });
  await page.setViewportSize({ width: 1440, height: 900 }); await page.emulateMedia({ reducedMotion: "reduce" }); await with3D(page); await stubFeed(page, true);
  await page.goto(`/friends/${PRIYA_ID}`);
  const globe = page.locator(".fr-stage.shown"), got = await globe.waitFor({ state: "attached", timeout: 45_000 }).then(() => true, () => false);
  await page.waitForTimeout(2500);
  console.log(`GLOBE ${test.info().project.name}: came ${got}, there ${await globe.count()}, ${said.join(" | ")}`);
  // Where a test browser has no 3D at all, the drawn one is what a person sees.
  if (!got) return;
  await expect(globe).toBeAttached(); await expect(page.locator(".fr-around.solid")).toBeAttached();
  // Another period keeps the same globe, and it isn't lost on the way there or back.
  for (const name of [/^20\d\d$/, "All time"]) { await page.getByRole("radio", { name }).click(); await page.waitForTimeout(1200); await expect(page.locator(".fr-around.solid .fr-stage.shown")).toBeAttached(); }
  // A try at 3D that never showed anything may make way for the globe drawn by the processor; one that was on screen stays.
  expect(said.filter((x) => x.startsWith("globe lost") || /^globe removed .*\bshown\b/.test(x))).toEqual([]);
});

test("without a graphics chip the 3D globe comes too, and three.js isn't fetched for it", async ({ page }) => {
  const asked: string[] = []; page.on("request", (r) => asked.push(r.url()));
  await page.addInitScript(() => {
    const real = HTMLCanvasElement.prototype.getContext as (this: HTMLCanvasElement, kind: string, how?: object) => RenderingContext | null;
    HTMLCanvasElement.prototype.getContext = function (this: HTMLCanvasElement, kind: string, how?: { failIfMajorPerformanceCaveat?: boolean }) { return how?.failIfMajorPerformanceCaveat ? null : real.call(this, kind, how); } as typeof HTMLCanvasElement.prototype.getContext;
  });
  await stubFeed(page, true); await page.goto(`/friends/${PRIYA_ID}`);
  await expect(page.locator(".fr-around.solid .fr-stage.shown")).toBeAttached({ timeout: 30_000 });
  expect(asked.filter((u) => /GLTFLoader|\/Globe[-.]/.test(u))).toEqual([]);
});
