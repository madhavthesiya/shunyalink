import { expect, test, type Page } from "@playwright/test";
import { logIn } from "./login";

// The login lives in cookies that page scripts can't read (ADR 0054). A script injected into the page, through a
// library or a bug, can still act while the page is open, but it can't carry the login away to use later.
test("after logging in, no script on the page can read the login", async ({ page }) => {
  await page.goto("/login");
  await page.getByLabel("Email").fill("demo@example.com");
  await page.getByLabel("Password", { exact: true }).fill("Demo-pass-123");
  await page.getByRole("button", { name: "Log in", exact: true }).click();
  await expect(page.getByText("Old campaign").filter({ visible: true }).first()).toBeVisible();

  const readable = await page.evaluate(() => JSON.stringify(localStorage) + JSON.stringify(sessionStorage) + document.cookie);
  expect(readable).not.toContain("test-token");
});

/** The refresh tokens the site renewed with: each test logs in with its own, so tests running at once don't mix. */
const renewalsWith = async (refresh: string) =>
  ((await (await fetch("http://127.0.0.1:18081/renewals")).json()) as string[]).filter((token) => token === refresh);
const signedIn = async (page: Page) => (await page.context().cookies()).some(({ name }) => name === "sl_signed_in");

test("an access that ran out is renewed without a word, once for everything the page asks at the same time", async ({ page }) => {
  await logIn(page.context(), "expired-token", "renew-dashboard");
  await page.goto("/dashboard");
  await expect(page.getByText("Old campaign").filter({ visible: true }).first()).toBeVisible();
  await expect(page).toHaveURL("/dashboard");
  expect(await renewalsWith("renew-dashboard")).toHaveLength(1);
});

test("after the access ran out, a link shortened on the home page still goes to the person's dashboard", async ({ page }) => {
  await logIn(page.context(), "expired-token", "renew-home");
  await page.goto("/");
  const shortened = page.waitForResponse((response) => response.url().endsWith("/url/shorten") && response.ok());
  await page.getByLabel("Long link").fill("https://example.com");
  await page.getByRole("button", { name: "Shorten" }).click();
  expect((await (await shortened).request().allHeaders()).cookie).toContain("sl_access=test-token"); // sent as the person, renewed
  expect(await renewalsWith("renew-home")).toHaveLength(1);
});

test("a session that can't be renewed ends, and the person is asked to log in again", async ({ page }) => {
  await logIn(page.context(), "expired-token", "dead-refresh");
  await page.goto("/dashboard");
  await expect(page).toHaveURL("/login?expired");
  await expect(page.getByText("You were logged out because it has been a while.")).toBeVisible();
  expect(await signedIn(page)).toBe(false);
});

test("the dashboard isn't even sent to someone with no session", async ({ page }) => {
  const response = await page.request.get("/dashboard/account", { maxRedirects: 0 });
  expect(response.status()).toBe(307);
  expect(new URL(response.headers().location, "http://127.0.0.1:3101").pathname).toBe("/login");
});

test("logging out ends the session, at the server and in this browser", async ({ page }) => {
  await logIn(page.context());
  await page.goto("/dashboard");
  await page.getByRole("button", { name: "Log out" }).click();
  await expect(page).toHaveURL("/login");
  expect(await page.context().cookies()).toEqual([]);
  await page.goto("/dashboard");
  await expect(page).toHaveURL("/login");
});

test("a token an older version of the site kept where scripts could read it is wiped", async ({ page }) => {
  await page.goto("/");
  await page.evaluate(() => localStorage.setItem("authToken", "from-before-december"));
  await page.reload();
  await expect.poll(() => page.evaluate(() => localStorage.getItem("authToken"))).toBeNull();
});
