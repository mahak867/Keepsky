// The download page for the Android test version, on a phone and on a computer.
import { expect, test } from "@playwright/test";

test("an Android phone gets the button, everything else is told where to open it", async ({ page, browserName }, info) => {
  await page.goto("/android");
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Try it on your Android phone");
  const button = page.locator("#download");
  await expect(button).toHaveAttribute("href", "https://github.com/mahak867/Keepsky/releases/download/android-test/keepsky.apk");
  const code = page.getByRole("img", { name: "QR code with the address of this page" });
  if (info.project.name === "android-chromium") {
    await expect(button).toHaveText("Download for Android");
    await expect(code).toHaveCount(0);
  } else if (info.project.name === "iphone-webkit") {
    await expect(page.getByText("An iPhone can't open it.")).toBeVisible();
  } else {
    await expect(code, browserName).toBeVisible();
  }
  for (const width of [360, 768, 1440]) {
    await page.setViewportSize({ width, height: 800 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), `${width}`).toBe(true);
  }
});
