import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";

// The mock API answers the review queue only to this token, as the server answers it only to an operator.
async function openAs(page: Page, token: string, { theme = "light", width = 1280 } = {}) {
  await page.setViewportSize({ width, height: 800 });
  await page.addInitScript(([theme, token]) => {
    localStorage.setItem("theme", theme);
    localStorage.setItem("authToken", token);
  }, [theme, token]);
  await page.goto("/dashboard/review", { waitUntil: "networkidle" });
}

test("an operator's menu leads to the review queue, and nobody else's does", async ({ page }) => {
  await openAs(page, "operator-token");
  await page.goto("/dashboard", { waitUntil: "networkidle" });
  const menu = page.getByRole("navigation", { name: "Dashboard" });
  await menu.getByRole("link", { name: "Review" }).click();
  await expect(page.getByRole("heading", { name: "Paypal login" })).toBeVisible();
  await expect(menu.getByRole("link", { name: "Review" })).toHaveAttribute("aria-current", "page");
  await expect(page).toHaveTitle("Review | ShunyaLink");
});

test("anyone else's menu has no review queue", async ({ page }) => {
  await openAs(page, "test-token");
  await page.goto("/dashboard", { waitUntil: "networkidle" });
  const menu = page.getByRole("navigation", { name: "Dashboard" });
  await expect(menu.getByRole("link", { name: "Links" })).toBeVisible();
  await expect(menu.getByRole("link", { name: "Review" })).toHaveCount(0);
});

test("to anyone but an operator, the review page doesn't exist", async ({ page }) => {
  await openAs(page, "test-token");
  await expect(page.getByRole("heading", { name: "Nothing here" })).toBeVisible();
  await expect(page.getByText("Paypal login")).toHaveCount(0);
});

for (const theme of ["light", "dark"]) {
  test(`the review page, ${theme}: no serious accessibility issue`, async ({ page }) => {
    await openAs(page, "operator-token", { theme });
    await expect(page.getByRole("heading", { name: "Paypal login" })).toBeVisible();
    const { violations } = await new AxeBuilder({ page }).analyze();
    const serious = violations.filter((v) => v.impact === "serious" || v.impact === "critical");
    expect(serious.map((v) => `${v.id}: ${v.nodes[0].target}`)).toEqual([]);
  });
}

test("the review page: a phone never scrolls sideways", async ({ page }) => {
  await openAs(page, "operator-token", { width: 360 });
  await expect(page.getByRole("heading", { name: "Paypal login" })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBe(0);
});

test("an operator sees what was reported in words, decides with a reason, and an out-of-date view is refused", async ({ page, request }) => {
  await openAs(page, "operator-token");
  const item = (name: string) => page.getByRole("listitem").filter({ has: page.getByRole("heading", { name }) });

  await expect(page.getByRole("heading", { level: 2 }).first()).toHaveText("Paypal login"); // held links first
  const reported = item("Free recharge");
  await expect(reported).toContainText("Reported 3 times, as phishing and a scam.");
  await expect(reported).toContainText("“Asked for my UPI PIN”");
  await expect(reported).toContainText("https://free-recharge.example/offer");

  await reported.getByLabel("Why").fill("Fake recharge offer, asks for a UPI PIN");
  await reported.getByRole("button", { name: "Block" }).click();
  await expect(page.getByText("Blocked Free recharge. Its owner gets an email.")).toBeVisible();
  await expect(item("Free recharge")).toHaveCount(0);
  await expect.poll(async () => (await request.get("http://127.0.0.1:18081/received")).json())
    .toContain(JSON.stringify({ decision: "BLOCK", reason: "Fake recharge offer, asks for a UPI PIN", securityVersion: 5 }));

  const stale = item("Changed meanwhile");
  await stale.getByLabel("Why").fill("Looks fine");
  await stale.getByRole("button", { name: "Allow" }).click();
  await expect(stale.getByRole("alert")).toHaveText("This link changed while you were looking. Reload the queue and decide again.");
});
