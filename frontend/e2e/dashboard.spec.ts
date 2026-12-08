import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";

async function open(page: Page, path = "/dashboard") {
  await page.addInitScript(() => localStorage.setItem("authToken", "test-token"));
  await page.goto(path, { waitUntil: "networkidle" });
}

/** Every call to one backend address, as it is sent. */
function calls(page: Page, part: string) {
  const sent: string[] = [];
  page.on("request", (request) => request.method() !== "OPTIONS" && request.url().includes(part) && sent.push(request.postData() ?? new URL(request.url()).search));
  return sent;
}

test("a blocked link is marked with a word, not only a colour", async ({ page }) => {
  await open(page);
  await expect(page.getByRole("button", { name: /^Old campaign/ }).getByText("Blocked")).toBeVisible();
});

test("typing a search asks the server once, after the typing stops", async ({ page }) => {
  await open(page);
  const sent = calls(page, "/my-links?"); // the list, not its summary
  await page.getByLabel("Search your links").pressSequentially("notes", { delay: 60 });
  await expect(page.getByRole("button", { name: /^My GitHub/ })).toBeHidden();
  await expect(page.getByRole("button", { name: /^Private notes/ })).toBeVisible();
  expect(sent).toEqual(["?page=0&size=20&search=notes&blocked=false&order=newest"]);
});

test("every row shows the short address people share, and the list can put the most clicked first", async ({ page }) => {
  await open(page);
  await expect(page.getByRole("button", { name: /^My GitHub/ })).toContainText("127.0.0.1:18081/Kx9Qa2m");
  const sent = calls(page, "/my-links?");
  await page.getByLabel("Order").selectOption("Most clicks");
  await expect.poll(() => sent).toEqual(["?page=0&size=20&search=&blocked=false&order=clicks"]);
  const rows = page.getByRole("list").first().getByRole("button", { name: /^(My GitHub|Private notes|Old campaign)/ });
  await expect(rows).toHaveText([/My GitHub/, /Private notes/, /Old campaign/]);
});

test("making a link opens it; its end date and password are in view, not folded away", async ({ page }) => {
  await open(page);
  const sent = calls(page, "/url/shorten");
  await page.keyboard.press("n");
  const dialog = page.getByRole("dialog", { name: "New link" });
  expect((await new AxeBuilder({ page }).analyze()).violations.filter((v) => v.impact === "serious" || v.impact === "critical")).toEqual([]);
  await dialog.getByLabel("Where it goes").fill("example.com/page?a=1");
  await dialog.getByLabel("Stops working after").fill("7");
  await dialog.getByLabel("Password for this link").fill("fest42");
  await dialog.getByLabel("Tags").fill("dev, fest,, dev");
  await dialog.getByText("Campaign tracking (UTM)").click();
  await dialog.getByLabel("Source").fill("instagram");
  await dialog.getByRole("button", { name: "Make link" }).click();
  await expect(page).toHaveURL("/dashboard?link=Kx9Qa2m");
  const ready = page.getByRole("dialog", { name: "Your link is ready" });
  await expect(ready.getByRole("button", { name: "Copy link" })).toBeFocused();
  for (const name of ["Download QR", "Share"]) await expect(ready.getByRole("button", { name })).toBeVisible();
  await expect(ready.getByRole("link", { name: "Open in a new tab" })).toHaveAttribute("href", /\/Kx9Qa2m$/);
  expect(JSON.parse(sent[0])).toEqual({
    longUrl: "https://example.com/page?a=1&utm_source=instagram", tags: ["dev", "fest"], useAutoTitle: true, expiryDays: "7", password: "fest42",
  });
});

test("an open link offers its QR code as a file, and share and open beside it", async ({ page }) => {
  await open(page);
  await page.getByRole("button", { name: /^My GitHub/ }).click();
  const panel = page.getByRole("region", { name: "My GitHub" });
  const saving = page.waitForEvent("download");
  await panel.getByRole("button", { name: "Download QR" }).click();
  expect((await saving).suggestedFilename()).toBe("qr-Kx9Qa2m.png");
  await expect(panel.getByRole("button", { name: "Share" })).toBeVisible();
  await expect(panel.getByRole("link", { name: "Open in a new tab" })).toHaveAttribute("target", "_blank");
});

test("a deleted link comes back with Undo, and the server never hears about it", async ({ page }) => {
  await open(page);
  const sent = calls(page, "/bulk-delete");
  const row = page.getByRole("button", { name: /^Private notes/ });
  await row.click();
  await page.getByRole("button", { name: "Delete" }).click();
  await expect(row).toBeHidden();
  await page.getByRole("button", { name: "Undo" }).click();
  await expect(row).toBeVisible();
  await page.waitForTimeout(6500);
  expect(sent).toEqual([]);
});

test("leaving right after deleting still deletes", async ({ page, request }) => {
  await open(page);
  await page.getByRole("button", { name: "Select" }).click();
  await page.getByRole("checkbox", { name: "Private notes" }).click();
  await page.getByRole("checkbox", { name: "Old campaign" }).click();
  await page.getByRole("button", { name: "Delete 2 links" }).click();
  await expect(page.getByText("2 links deleted")).toBeVisible();
  await page.goto("/login");
  // Ask the server: the browser doesn't report requests of a page that is gone
  await expect.poll(async () => (await request.get("http://127.0.0.1:18081/received")).json()).toContain('["Pd3Lw8t","Zr5Bn1c"]');
});

test("the bio page switch moves back if the server refuses", async ({ page }) => {
  await page.route("**/bio-visibility", (route) => route.fulfill({ status: 500, contentType: "application/problem+json", body: '{"detail":"Not now."}' }));
  await open(page, "/dashboard?link=Kx9Qa2m");
  await page.getByRole("button", { name: "Details" }).click();
  const onBio = page.getByRole("switch", { name: "Show My GitHub on your bio page" });
  await onBio.click();
  await expect(page.getByText("Not now.")).toBeVisible();
  await expect(onBio).toBeChecked();
});

test("links can be put in order with the keyboard", async ({ page }) => {
  await open(page, "/dashboard/bio");
  const sent = calls(page, "/url/reorder");
  const handle = page.getByRole("button", { name: "Move My GitHub", exact: true });
  await handle.focus();
  for (const key of ["Space", "ArrowDown", "Space"]) {
    await page.keyboard.press(key);
    await page.waitForTimeout(300); // the row has to finish moving before the next key counts
  }
  await expect.poll(() => sent).toEqual(['{"shortIds":["Pd3Lw8t","Kx9Qa2m"]}']);
});

test("on a phone a link fills the screen, and the back button returns to the list", async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 740 });
  await open(page);
  const row = page.getByRole("button", { name: /^My GitHub/ });
  await row.click();
  await expect(row).toBeHidden();
  await expect(page.getByRole("heading", { name: "My GitHub" })).toBeVisible();
  await page.goBack();
  await expect(row).toBeVisible();
});

test("someone who isn't logged in is sent to the login page", async ({ page }) => {
  await page.goto("/dashboard");
  await expect(page).toHaveURL("/login");
});

test("an edit changes the link it was opened for, and leaves its password alone", async ({ page }) => {
  const edits: [string, unknown][] = [];
  await page.route(/\/(metadata|tags)$/, (route) => {
    if (route.request().method() === "PATCH") edits.push([new URL(route.request().url()).pathname, route.request().postDataJSON()]);
    return route.fulfill({ status: 200, headers: { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, content-type", "Access-Control-Allow-Methods": "PATCH" } });
  });
  const link = (shortId: string) => ({ shortId, title: shortId, longUrl: "https://example.com", passwordProtected: true, securityState: "PENDING" });
  let links = [link("first")];
  await page.route("**/my-links**", (route) => route.fulfill({ json: { content: links, totalPages: 1, totalElements: links.length }, headers: { "Access-Control-Allow-Origin": "*" } }));
  await open(page);
  await page.getByRole("button", { name: "Edit" }).click();
  links = [link("newer"), ...links]; // made on another device; the list picks it up while the dialog is open
  await page.waitForResponse("**/my-links**");
  await page.getByLabel("Title").fill("Better title");
  await page.getByRole("button", { name: "Save" }).click();
  await expect(page.getByRole("dialog")).toBeHidden();
  expect(edits).toEqual([["/api/v1/url/first/metadata", { title: "Better title" }], ["/api/v1/url/first/tags", { tags: [] }]]);
});

test("a link can be copied from the list, without opening it", async ({ page, context }) => {
  await context.grantPermissions(["clipboard-read", "clipboard-write"]);
  await open(page);
  await page.getByRole("button", { name: "Copy Private notes" }).click();
  await expect(page.getByRole("button", { name: "Copied" })).toBeVisible();
  expect(await page.evaluate(() => navigator.clipboard.readText())).toBe("http://127.0.0.1:18081/Pd3Lw8t");
});

test("the bio page is built in one place, next to what visitors will see", async ({ page }) => {
  const shown: Record<string, boolean> = { Zr5Bn1c: true }; // a blocked link that was put on the page earlier
  await page.route("**/bio-visibility", (route) => {
    if (route.request().method() === "PUT") shown[route.request().url().split("/").at(-2)!] = route.request().postDataJSON().showOnBio;
    return route.fulfill({ status: 200, json: {}, headers: { "Access-Control-Allow-Origin": "*" } });
  });
  await page.route("**/my-links**", async (route) => {
    const response = await route.fetch(), json = await response.json();
    for (const link of json.content) link.showOnBio = shown[link.shortId] ?? link.showOnBio;
    return route.fulfill({ response, json });
  });
  const saved = calls(page, "/profile/settings");
  await open(page, "/dashboard/bio");
  const preview = page.locator("[inert]");
  // Not the blocked one; each says what visitors will read: the site, or that it needs a password
  await expect(preview.getByRole("listitem", { includeHidden: true })).toHaveText([/^My GitHubgithub\.comChecked/, /^Private notesNeeds a password/]);
  await expect(page.getByText("Blocked")).toBeVisible();

  await page.getByRole("button", { name: "Remove Private notes" }).click();
  await expect(preview.getByText("Private notes")).toHaveCount(0);
  await page.getByLabel("Add a link to your page").selectOption("Private notes");
  await expect(preview.getByText("Private notes")).toBeVisible();

  await page.getByLabel("A few words about you").fill("Hello there");
  await page.getByRole("button", { name: "Yellow" }).click();
  await expect(preview.getByText("Hello there")).toBeVisible();
  await page.getByRole("button", { name: "Save" }).click();
  await expect(page.getByText("Everything is saved.")).toBeVisible();
  expect(saved.map((body) => JSON.parse(body))).toEqual([{ bioText: "Hello there", themeColor: "#f2c230" }]); // only what changed
  await expect(page.getByRole("button", { name: "Save" })).toHaveCount(0); // nothing to save, so nothing to press

  await page.getByLabel("Codeforces").fill("tourist"); // the coding accounts are in view, not folded away
  await page.getByRole("button", { name: "Undo the changes" }).click();
  await expect(page.getByLabel("Codeforces")).toHaveValue("");
  await expect(page.getByText("Everything is saved.")).toBeVisible();
});

test("the summary says how every link stands, and leads to the blocked one", async ({ page }) => {
  await open(page);
  const summary = page.getByRole("region", { name: "How your links stand" });
  await expect(summary).toContainText("Two links are fine and one is blocked.");
  await expect(summary).toContainText("Every fine link was checked in the last 2 hours.");
  await expect(page.getByRole("button", { name: /^My GitHub/ })).toContainText("github.com"); // the site, not the code
  await summary.getByRole("button", { name: "See the blocked one" }).click();
  await expect(page.getByRole("button", { name: /^My GitHub/ })).toBeHidden();
  await page.getByRole("button", { name: /^Old campaign/ }).click();
  const panel = page.getByRole("region", { name: "Old campaign" });
  await expect(panel.getByText("Google lists this page as dangerous. Anyone who opens it sees a warning instead.")).toBeVisible();
  await panel.getByRole("button", { name: "Checks" }).click();
  await expect(panel.getByRole("listitem")).toHaveCount(2);
  await expect(panel.getByRole("button", { name: "Check it now" })).toHaveCount(0); // a check never lifts a block
  expect((await new AxeBuilder({ page }).analyze()).violations.filter((v) => v.impact === "serious" || v.impact === "critical")).toEqual([]);
  await summary.getByRole("button", { name: "Show every link" }).click();
  await expect(page.getByRole("button", { name: /^My GitHub/ })).toBeVisible();
});

test("a new check is followed until it's done, and its result appears everywhere", async ({ page }) => {
  let asked = 0, running = false;
  const security = (body: object) => ({ json: { state: "ALLOWED", checks: [], ...body }, headers: { "Access-Control-Allow-Origin": "*" } });
  await page.route("**/Kx9Qa2m/security/recheck", (route) => { running = true; return route.fulfill(security({ checking: true })); });
  await page.route("**/Kx9Qa2m/security", (route) => {
    if (running) asked++;
    const done = asked >= 2;
    return route.fulfill(security(done ? { state: "BLOCKED", checking: false, checks: [{ result: "BLOCKED", reasons: ["AI_FLAGGED"], checkedAt: "2026-12-04T10:00:00Z" }] } : { checking: running }));
  });
  await open(page, "/dashboard?link=Kx9Qa2m");
  const panel = page.getByRole("region", { name: "My GitHub" });
  await panel.getByRole("button", { name: "Checks" }).click();
  await panel.getByRole("button", { name: "Check it now" }).click();
  await expect(panel.getByText("Checking it now.")).toBeVisible();
  await expect(panel.getByText("The AI check thinks it's a phishing page.").first()).toBeVisible({ timeout: 12_000 });
  await expect(page.getByRole("button", { name: /^My GitHub/ }).getByText("Blocked")).toBeVisible(); // the list too, without waiting for its own refresh
  const total = asked;
  await page.waitForTimeout(4_000);
  expect(asked).toBe(total); // it stops asking
});

test("emails about blocked links can be switched off, and the switch goes back if that fails", async ({ page }) => {
  await open(page, "/dashboard/account");
  const sent = calls(page, "/profile/settings");
  const emails = page.getByRole("switch", { name: "Email me when a link is blocked", exact: true }); // a short name; the details are its description
  await expect(emails).toBeChecked();
  await emails.click();
  await expect(emails).not.toBeChecked();
  await expect.poll(() => sent).toEqual(['{"securityEmails":false}']); // nothing else of the profile
  await page.route("**/profile/settings", (route) => route.fulfill({ status: 500, contentType: "application/problem+json", body: '{"detail":"Not now."}', headers: { "Access-Control-Allow-Origin": "*" } }));
  await emails.click();
  await expect(page.getByText("Not now.")).toBeVisible();
  await expect(emails).not.toBeChecked();
});

test("a link's numbers are in words, never the codes they are stored as", async ({ page }) => {
  await open(page, "/dashboard/insights/Kx9Qa2m");
  await expect(page.getByText("Mostly from India (75%), on Chrome on Android (58%) and through instagram.com (58%).")).toBeVisible();
  for (const words of ["A private network", "Unknown device", "Opened directly", "Edge on Windows"]) await expect(page.getByText(words, { exact: true })).toBeVisible();
  for (const code of ["Local/Dev", "Other / Other", "Direct", "Chrome / Android"]) await expect(page.getByText(code, { exact: true })).toHaveCount(0);
});

test("this device's colours can be chosen on the account page, and stay chosen", async ({ page }) => {
  await open(page, "/dashboard/account");
  await page.getByRole("button", { name: "Dark", exact: true }).click();
  await expect(page.locator("html")).toHaveClass(/dark/);
  await page.reload();
  await expect(page.getByRole("button", { name: "Dark", exact: true })).toHaveAttribute("aria-pressed", "true");
  await page.getByRole("button", { name: "Light", exact: true }).click();
  await expect(page.locator("html")).not.toHaveClass(/dark/);
});

test("the logo in the menu goes to the home page, and each page names itself in the tab", async ({ page }) => {
  await open(page, "/dashboard/bio");
  await expect(page).toHaveTitle("Bio page | ShunyaLink");
  await expect(page.getByRole("link", { name: /\/cp\/@demo/ })).toHaveAttribute("href", "/cp/@demo");
  await page.getByRole("navigation", { name: "Dashboard" }).getByRole("link", { name: "ShunyaLink home" }).click();
  await expect(page).toHaveURL("/");
});

test("feedback is one click away: in the wide menu, and on the account page where a phone's bar has no room", async ({ page }) => {
  const form = "https://forms.gle/MsLPHbCpPorKKH9W7";
  await open(page, "/dashboard/account");
  await expect(page.getByRole("navigation", { name: "Dashboard" }).getByRole("link", { name: "Send feedback" })).toHaveAttribute("href", form);
  await expect(page.getByRole("main").getByRole("link", { name: "Send feedback" })).toHaveAttribute("href", form);
  await page.setViewportSize({ width: 360, height: 740 });
  await expect(page.getByRole("navigation", { name: "Dashboard" }).getByRole("link", { name: "Send feedback" })).toBeHidden();
  await expect(page.getByRole("main").getByRole("link", { name: "Send feedback" })).toBeVisible();
});
