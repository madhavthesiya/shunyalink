import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";
import { logIn } from "./login";

// The mock API answers the usage numbers only to this token, as the server answers them only to an operator.
async function openAs(page: Page, token: string, { theme = "light", width = 1280 } = {}) {
  await page.setViewportSize({ width, height: 800 });
  await page.addInitScript((theme) => localStorage.setItem("theme", theme), theme);
  await logIn(page.context(), token);
  await page.goto("/dashboard/usage", { waitUntil: "networkidle" });
}

test("an operator's menu leads to the usage numbers, in words, and copies them as text", async ({ page, context }) => {
  await context.grantPermissions(["clipboard-read", "clipboard-write"]);
  await openAs(page, "operator-token");
  await page.goto("/dashboard", { waitUntil: "networkidle" });
  const menu = page.getByRole("navigation", { name: "Dashboard" });
  await menu.getByRole("link", { name: "Usage" }).click();
  await expect(page).toHaveTitle("Usage | ShunyaLink");
  await expect(page.getByRole("region", { name: "People" }).getByText("Signed up", { exact: true })).toBeVisible();
  await expect(page.getByRole("region", { name: "Links", exact: true }).getByText("1,241")).toBeVisible();
  await expect(page.getByRole("region", { name: "Links by LinkGuard state" }).getByText("Made before checks began")).toBeVisible();
  await page.getByRole("button", { name: "Copy as text" }).click();
  await expect(page.getByRole("button", { name: "Copied" })).toBeVisible();
  // Windows hands the text back with CRLF line ends
  const text = (await page.evaluate(() => navigator.clipboard.readText())).replace(/\r\n/g, "\n");
  expect(text).toContain("People\nSigned up: 4\n");
  expect(text).toContain("Looks unusual: 1");
});

test("anyone else's menu has no usage numbers, and the page doesn't exist for them", async ({ page }) => {
  await openAs(page, "test-token");
  await expect(page.getByRole("heading", { name: "Nothing here" })).toBeVisible();
  await page.goto("/dashboard", { waitUntil: "networkidle" });
  await expect(page.getByRole("navigation", { name: "Dashboard" }).getByRole("link", { name: "Usage" })).toHaveCount(0);
});

for (const theme of ["light", "dark"]) {
  test(`the usage page, ${theme}: no serious accessibility issue`, async ({ page }) => {
    await openAs(page, "operator-token", { theme });
    await expect(page.getByRole("heading", { name: "People" })).toBeVisible();
    const { violations } = await new AxeBuilder({ page }).analyze();
    const serious = violations.filter((v) => v.impact === "serious" || v.impact === "critical");
    expect(serious.map((v) => `${v.id}: ${v.nodes[0].target}`)).toEqual([]);
  });
}

test("the usage page: a phone never scrolls sideways", async ({ page }) => {
  await openAs(page, "operator-token", { width: 360 });
  await expect(page.getByRole("heading", { name: "People" })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBe(0);
  // The menu bar scrolls instead, and keeps the page you're on in sight
  await expect(page.getByRole("navigation", { name: "Dashboard" }).getByRole("link", { name: "Usage" })).toBeInViewport({ ratio: 1 });
});
