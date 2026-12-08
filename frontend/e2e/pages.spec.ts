import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";
import { logIn } from "./login";

// `shows` is content that appears only once the page has its data. Every check waits for it: measured earlier, a page
// that is still loading passes everything.
const pages = [
  { name: "home", path: "/", shows: "Take charge of your links" },
  { name: "log in", path: "/login", shows: "Forgot password?" },
  { name: "sign up", path: "/register", shows: "At least 8 characters" },
  { name: "dashboard", path: "/dashboard", shows: "Old campaign", loggedIn: true },
  { name: "dashboard's bio page", path: "/dashboard/bio", shows: "Links on it", loggedIn: true },
  { name: "account page", path: "/dashboard/account", shows: "Email me when a link is blocked", loggedIn: true },
  { name: "a link's numbers", path: "/dashboard/insights/Kx9Qa2m", shows: "Came from", loggedIn: true },
  { name: "bio profile", path: "/@demo", shows: "Links I use every day." },
  { name: "bio profile with a coding profile", path: "/@coder", shows: "Résumé, December 2026" },
  { name: "bio profile in a pale colour", path: "/@sunny", shows: "Sunny Rao" },
  { name: "coding profile", path: "/cp/@coder", shows: "258 points from Candidate Master" },
  { name: "coding profile with no accounts", path: "/cp/@demo", shows: "No coding accounts yet" },
  { name: "password page", path: "/p/Pd3Lw8t", shows: "This link needs a password" },
  { name: "blocked page", path: "/blocked/Zr5Bn1c", shows: "This link is blocked" },
  { name: "being checked page", path: "/checking/Zr5Bn1c", shows: "We're checking this link" },
  { name: "check delayed page", path: "/delayed/Zr5Bn1c", shows: "We couldn't check this link" },
  { name: "not found", path: "/nobody-here", shows: "Nothing at this address", status: 404 },
  { name: "report page", path: "/report", shows: "What's wrong with it?" },
  { name: "privacy page", path: "/privacy", shows: "We never store a visitor's IP address." },
  { name: "terms page", path: "/terms", shows: "What you may not link to" },
];

async function open(page: Page, path: string, { theme = "light", loggedIn = false } = {}) {
  await page.addInitScript((theme) => localStorage.setItem("theme", theme), theme);
  if (loggedIn) await logIn(page.context());
  return page.goto(path, { waitUntil: "networkidle" });
}

for (const { name, path, shows, status = 200, loggedIn } of pages) {
  for (const theme of ["light", "dark"]) {
    test(`${name}, ${theme}: right status, and no serious accessibility issue`, async ({ page }) => {
      const response = await open(page, path, { theme, loggedIn });
      expect(response?.status()).toBe(status);
      await expect(page.getByText(shows).filter({ visible: true }).first()).toBeVisible();
      const { violations } = await new AxeBuilder({ page }).analyze();
      const serious = violations.filter((v) => v.impact === "serious" || v.impact === "critical");
      expect(serious.map((v) => `${v.id}: ${v.nodes[0].target}`)).toEqual([]);
    });
  }

  test(`${name}: a phone never scrolls sideways`, async ({ page }) => {
    await page.setViewportSize({ width: 360, height: 740 });
    await open(page, path, { loggedIn });
    await expect(page.getByText(shows).filter({ visible: true }).first()).toBeVisible();
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBe(0);
  });
}

test("an address nobody has says so, with a way out", async ({ page }) => {
  await open(page, "/nobody-here");
  await expect(page.getByRole("heading", { name: "Nothing at this address" })).toBeVisible();
  await page.getByRole("link", { name: "Go to the home page" }).click();
  await expect(page).toHaveURL("/");
});

test("when the API can't answer, a profile is not declared missing", async ({ page }) => {
  // The mock answers 503 for this name: "can't ask" must not become "doesn't exist", which search engines would believe
  expect((await open(page, "/@outage"))?.status()).toBe(200);
});

test("a bio page says where each link goes and when it was checked, never the path", async ({ page }) => {
  await open(page, "/@demo");
  const github = page.getByRole("link", { name: /My GitHub/ });
  await expect(github).toContainText("github.com");
  await expect(github).toContainText("Checked 2 hours ago");
  await expect(github).toHaveAttribute("href", /\/Kx9Qa2m$/);
  const notes = page.getByRole("link", { name: /Private notes/ });
  await expect(notes).toContainText("Needs a password");
  await expect(notes).not.toContainText("example.com");
  await expect(page.getByRole("link", { name: /Coding profile/ })).toHaveCount(0); // no coding accounts
});

test("a bio page can be shared, and a computer shows a code to open it on a phone", async ({ page, context }) => {
  await context.grantPermissions(["clipboard-read", "clipboard-write"]);
  await open(page, "/@coder");
  await expect(page.getByText("Open on your phone")).toBeVisible();
  await expect(page.locator('img[src$="/api/v1/url/qr/page/coder?size=240"]')).toBeVisible();
  // A desktop browser has no share sheet, so the address is copied
  await page.getByRole("button", { name: "Share this page" }).click();
  await expect(page.getByRole("button", { name: "Address copied" })).toBeVisible();
  expect(await page.evaluate(() => navigator.clipboard.readText())).toMatch(/\/@coder$/);
});

test("a bio page leads to the coding profile, named by its platforms", async ({ page }) => {
  await open(page, "/@coder");
  const card = page.getByRole("link", { name: /Coding profile/ });
  await expect(page.getByRole("link", { name: /College fest registration/ })).not.toContainText("Checked"); // not found fine yet
  await expect(card).toContainText("Codeforces, LeetCode, CodeChef and GitHub");
  await card.click();
  await expect(page).toHaveURL("/cp/@coder");
});

test("the home page invents no links: before shortening, it says what you will get", async ({ page }) => {
  await open(page, "/");
  const promise = page.getByRole("region", { name: "What you get" });
  for (const thing of ["A short address", "A QR code", "A safety check"]) await expect(promise.getByText(thing)).toBeVisible();
  await expect(page.getByText("Free recharge offer")).toHaveCount(0); // the example dashboard is gone
});

test("on a phone, a link's whole title fits; its safety goes on the line below", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await open(page, "/dashboard", { loggedIn: true });
  const row = page.getByRole("button", { name: /^Old campaign/ });
  const title = row.getByText("Old campaign", { exact: true });
  expect(await title.evaluate((el) => el.scrollWidth <= el.clientWidth)).toBe(true);
  const titleBox = (await title.boundingBox())!;
  const chipBox = (await row.getByText("Blocked").boundingBox())!;
  expect(chipBox.y).toBeGreaterThanOrEqual(titleBox.y + titleBox.height - 1);
});

test("the timeline can be moved with the keyboard, to the day before the link turned bad", async ({ page }) => {
  await open(page, "/");
  const day = page.getByRole("slider", { name: "Day in the example link's life" });
  const guard = page.locator("#linkguard");
  await expect(guard.getByText("Blocked", { exact: true })).toBeVisible();
  await day.press("ArrowLeft");
  await expect(day).toHaveAttribute("aria-valuetext", "14 Oct");
  await expect(guard.getByText("No issues", { exact: true })).toBeVisible();
});

test("shortening a link from the home page", async ({ page }) => {
  await open(page, "/");
  const sent = page.waitForRequest("**/api/v1/url/shorten");
  await page.getByLabel("Long link").fill("example.com/page");
  await page.getByRole("button", { name: "Shorten" }).click();
  expect((await sent).postDataJSON()).toEqual({ longUrl: "https://example.com/page" }); // people leave out https://
  const made = page.getByRole("region", { name: "Your new link" });
  await expect(made.getByText("sl.example/Kx9Qa2m", { exact: true })).toBeVisible();
  await expect(made.getByRole("button", { name: "Copy" })).toBeFocused(); // copying is the next thing people do
  await expect(made.getByText("No issues", { exact: true })).toBeVisible(); // how its first check came out, from the answer
  await expect(made.getByRole("img", { name: "QR code that opens sl.example/Kx9Qa2m" })).toBeVisible();
  const saving = page.waitForEvent("download");
  await made.getByRole("button", { name: "Download QR" }).click();
  expect((await saving).suggestedFilename()).toBe("qr-Kx9Qa2m.png");
  await made.getByRole("button", { name: "Shorten another" }).click();
  await expect(page.getByRole("region", { name: "What you get" })).toBeVisible();
});

test("a dangerous link is refused, and the page says why", async ({ page }) => {
  await page.route("**/api/v1/url/shorten", (route) =>
    route.fulfill({ status: 400, contentType: "application/problem+json", body: '{"detail":"This URL has been flagged as malicious or phishing."}' }));
  await open(page, "/");
  await page.getByLabel("Long link").fill("https://bad.example");
  await page.getByRole("button", { name: "Shorten" }).click();
  await expect(page.getByRole("alert").filter({ hasText: "flagged as malicious" })).toBeVisible();
});

test("logging in opens the dashboard", async ({ page }) => {
  await open(page, "/login");
  await page.getByLabel("Email").fill("demo@example.com");
  await page.getByLabel("Password", { exact: true }).fill("Demo-pass-123");
  await page.getByRole("button", { name: "Log in", exact: true }).click();
  await expect(page).toHaveURL("/dashboard");
  await expect(page.getByText("Old campaign").filter({ visible: true }).first()).toBeVisible();
});

test("Google comes first, the forgotten password is beside the password, and the menu says who is logged in", async ({ page }) => {
  await open(page, "/login");
  const words = await page.getByRole("main").innerText();
  expect(words.indexOf("or with your email")).toBeLessThan(words.indexOf("Email"));
  await page.getByRole("link", { name: "Forgot password?" }).click();
  await expect(page).toHaveURL("/forgot-password");

  await open(page, "/register");
  await expect(page.getByText("By creating an account, you agree to the terms and the privacy policy.")).toBeVisible();
  await expect(page.getByRole("link", { name: "privacy policy" })).toHaveAttribute("href", "/privacy");
  await expect(page.getByRole("link", { name: "terms" })).toHaveAttribute("href", "/terms");

  await open(page, "/dashboard", { loggedIn: true });
  await page.getByRole("navigation", { name: "Dashboard" }).getByRole("link", { name: /Demo User/ }).click();
  await expect(page).toHaveURL("/dashboard/account");
});

test("a wrong link password says so, and doesn't log the visitor out", async ({ page }) => {
  await open(page, "/p/Pd3Lw8t", { loggedIn: true });
  await page.getByRole("textbox").fill("wrong");
  await page.keyboard.press("Enter");
  await expect(page.getByText("Incorrect password")).toBeVisible();
  expect(await page.evaluate(() => document.cookie)).toContain("sl_signed_in=1");
});

test("public pages don't poll the backend's health", async ({ page }) => {
  const health: string[] = [];
  page.on("request", (request) => request.url().includes("/actuator/health") && health.push(request.url()));
  await open(page, "/");
  expect(health).toEqual([]);
});

/** The toast code is only loaded where toasts are shown: the dashboard, and the home page's demo. */
test("public pages don't load the dashboard's notifications", async ({ page }) => {
  await open(page, "/login");
  await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
  await expect(page.getByRole("region", { name: /Notifications/ })).toHaveCount(0);
});

test("the email link confirms without a second login, and an old one explains itself", async ({ page }) => {
  await page.goto("/login?verified=false");
  await expect(page.getByRole("status").filter({ hasText: "too old" })).toBeVisible();
  await open(page, "/login?verified=true", { loggedIn: true });
  await expect(page).toHaveURL("/dashboard");
});

test("someone with an account isn't asked to sign up", async ({ page }) => {
  await open(page, "/", { loggedIn: true });
  await expect(page.getByRole("link", { name: "Get started" })).toHaveCount(0);
  await page.getByRole("link", { name: "Open your dashboard" }).first().click();
  await expect(page).toHaveURL("/dashboard");
});

test("the coding profile's rating chart shows each contest, by pointer and by keyboard, on each platform", async ({ page }) => {
  await open(page, "/cp/@coder");
  const chart = page.getByRole("group", { name: /Codeforces rating, 24 contests/ });
  await chart.focus();
  await page.keyboard.press("ArrowLeft");
  await expect(page.getByRole("status")).toContainText("1642");
  await expect(page.getByRole("status")).toContainText("Codeforces Round 923");
  await page.keyboard.press("ArrowLeft");
  await expect(page.getByRole("status")).toContainText("1631");
  await expect(page.getByRole("status")).toContainText("−59");
  await chart.hover({ position: { x: 5, y: 100 } });
  await expect(page.getByRole("status")).toContainText("first contest");

  await page.getByRole("button", { name: "LeetCode", pressed: false }).click();
  await page.getByRole("group", { name: /LeetCode rating, 7 contests/ }).focus();
  await page.keyboard.press("ArrowLeft");
  await expect(page.getByRole("status")).toContainText("1876");
  await expect(page.getByRole("status")).toContainText("Weekly Contest 401");
});

test("the coding profile shows real numbers only, says who didn't answer, and roasts on request", async ({ page }) => {
  await open(page, "/cp/@coder");
  await expect(page.getByText("Codeforces 612, LeetCode 412")).toBeVisible();
  await expect(page.getByText("Codeforces 24, LeetCode 7")).toBeVisible();
  await expect(page.getByText("4 days going now")).toBeVisible();
  await expect(page.getByRole("heading", { name: /submissions in the past year/ })).toBeVisible();

  const codechef = page.getByRole("listitem", { name: "CodeChef" });
  await expect(codechef).toContainText("Didn't answer this time");
  await expect(codechef).not.toContainText("N/A");
  await expect(page.getByRole("listitem", { name: "Codeforces" })).toContainText("258 points from Candidate Master");

  // Both platforms' "dp" and "Dynamic Programming" are one topic: 56 + 20
  const topics = page.getByRole("region", { name: "Strongest topics" });
  await expect(topics.getByRole("definition").filter({ hasText: "76" })).toHaveCount(1);
  const github = page.getByRole("region", { name: "GitHub" });
  await expect(github.getByRole("definition").first()).toHaveText("38");
  await expect(github.getByRole("term").first()).toHaveText("public repositories");
  // With a token, GitHub's year: its own total, what it's made of, and a heatmap of its own inside the card
  await expect(github.getByRole("heading", { name: "640 contributions in the past year" })).toBeVisible();
  await expect(github).toContainText("512 commits, 41 pull requests, 9 issues and 18 reviews, and 60 in private repositories");
  await expect(github.getByRole("img", { name: /contributions on \d+ days/ })).toBeVisible();

  await expect(page.getByRole("link", { name: /^Codeforces/ })).toHaveAttribute("href", "https://codeforces.com/profile/aarav");
  await page.getByRole("button", { name: "Roast my profile" }).click();
  await expect(page.getByText("still scared of Div. 1")).toBeVisible();
  await page.getByRole("link", { name: "Back to the bio page" }).click();
  await expect(page).toHaveURL("/@coder");
});

test("when GitHub doesn't answer, its card says so instead of the page saying there are no accounts", async ({ page }) => {
  await open(page, "/cp/@octo");
  await expect(page.getByRole("region", { name: "GitHub" })).toContainText("GitHub didn't answer this time.");
  await expect(page.getByText("No coding accounts yet")).toHaveCount(0);
});

test("a coding profile for a name nobody has is a real 404", async ({ page }) => {
  expect((await open(page, "/cp/@nobody-here"))?.status()).toBe(404);
});

test("anyone can report a pasted link; the page says what a report does, and a second report is refused kindly", async ({ page, request }) => {
  await open(page, "/report");
  await page.getByLabel("The link").fill("  http://127.0.0.1:18081/Kx9Qa2m?utm_source=wa  ");
  await page.getByLabel("It's a scam or a fake offer").check();
  await page.getByLabel(/Anything we should know/).fill("Promises free recharge");
  await page.getByRole("button", { name: "Send the report" }).click();
  await expect(page.getByRole("status")).toContainText("We're checking the link again now. A report alone never blocks a link");
  await expect.poll(async () => (await request.get("http://127.0.0.1:18081/received")).json())
    .toContain(JSON.stringify({ reason: "SCAM", note: "Promises free recharge" }));

  await page.reload();
  await page.getByLabel("The link").fill("Kx9Qa2m");
  await page.getByLabel("It's spam").check();
  await page.getByRole("button", { name: "Send the report" }).click();
  await expect(page.getByRole("main").getByRole("alert")).toHaveText("You've already reported this link today. Thank you, we're on it.");
});

test("a report form catches what isn't a short link, and a link nobody has", async ({ page }) => {
  await open(page, "/report");
  await page.getByLabel("The link").fill("hello world");
  await page.getByLabel("Something else").check();
  await page.getByRole("button", { name: "Send the report" }).click();
  await expect(page.getByRole("main").getByRole("alert")).toContainText("That isn't a ShunyaLink. Paste the whole link, like 127.0.0.1:18081/abc123.");
  await page.getByLabel("The link").fill("127.0.0.1:18081/Nobody99");
  await page.getByRole("button", { name: "Send the report" }).click();
  await expect(page.getByRole("main").getByRole("alert")).toHaveText("There's no ShunyaLink at that address. Check the link and try again.");
});

test("the being-checked page can report its own link; the blocked page doesn't offer to", async ({ page }) => {
  await open(page, "/checking/Zr5Bn1c");
  await page.getByText("Report this link").click();
  await page.getByLabel("It asks for a password or bank details").check();
  await page.getByRole("button", { name: "Send the report" }).click();
  await expect(page.getByRole("status")).toContainText("We're checking the link again now.");

  await open(page, "/blocked/Zr5Bn1c");
  await expect(page.getByText("This link is blocked")).toBeVisible();
  await expect(page.getByText("Report this link")).toHaveCount(0);
});

test("the footer leads to the report page", async ({ page }) => {
  await open(page, "/");
  await page.getByRole("contentinfo").getByRole("link", { name: "Report a link" }).click();
  await expect(page).toHaveURL("/report");
});

test("the footer offers the feedback form, and the privacy page says where feedback goes", async ({ page }) => {
  await open(page, "/");
  await expect(page.getByRole("contentinfo").getByRole("link", { name: "Send feedback" })).toHaveAttribute("href", "https://forms.gle/MsLPHbCpPorKKH9W7");
  await open(page, "/privacy");
  await expect(page.getByText(/Google Forms collects feedback, if you choose to send it/)).toBeVisible();
});
