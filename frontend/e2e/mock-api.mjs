// A stand-in for the backend: enough of its responses to render every key page, with no database or Docker.
// The browser and the Next.js server both call it, so server-rendered pages are covered too.
import { readFileSync } from "node:fs";
import http from "node:http";

// Every QR code is the same picture here: the real ones are drawn by the backend
const QR = readFileSync(new URL("../public/art/example-qr.png", import.meta.url));

const hoursAgo = (hours) => new Date(Date.now() - hours * 3_600_000).toISOString();
const link = (shortId, title, longUrl, extra = {}) => ({
  shortId, title, longUrl, clickCount: 12, lastAccessedTime: "2026-12-01T10:00:00Z", createdAt: "2026-11-20T10:00:00Z",
  showOnBio: true, passwordProtected: false, status: "ACTIVE", securityState: "ALLOWED", lastCheckedAt: hoursAgo(2), category: "GENERAL", tags: [], ...extra,
});
const links = [
  link("Kx9Qa2m", "My GitHub", "https://github.com/", { tags: ["dev"], clickCount: 128 }),
  link("Pd3Lw8t", "Private notes", "https://example.com/private-notes", { passwordProtected: true }),
  link("Zr5Bn1c", "Old campaign", "https://example.com/old-campaign", { status: "FLAGGED", securityState: "BLOCKED", clickCount: 0, showOnBio: false }),
];

// A coding profile: 24 Codeforces contests, a month apart, from 1180 to 1642 (best 1718)
const RATINGS = [1180, 1236, 1301, 1265, 1342, 1388, 1410, 1376, 1442, 1489, 1455, 1521, 1567, 1540, 1598, 1626, 1588, 1651, 1702, 1718, 1664, 1690, 1631, 1642];
const ratingHistory = RATINGS.map((newRating, i) => ({
  contestName: `Codeforces Round ${900 + i} (Div. 2)`, ratingUpdateTimeSeconds: 1736000000 + i * 2592000, oldRating: i ? RATINGS[i - 1] : 0, newRating,
}));
// A year of practice, counted back from today so the heatmap always has something to show: a steady pattern, the
// last four days in a row, and one quiet day before them
const daysAgo = (n) => new Date(Date.now() - n * 86_400_000).toISOString().slice(0, 10);
const activity = (offset) => Object.fromEntries(Array.from({ length: 300 }, (_, n) => n)
  .filter((n) => n < 4 || (n > 4 && (n * 7 + offset) % 5 < 2))
  .map((n) => [daysAgo(n), 1 + ((n + offset) % 4)]));
const LC_RATINGS = [1520, 1584, 1631, 1702, 1688, 1790, 1876];
const portfolio = {
  codeforces: { rating: 1642, maxRating: 1718, rank: "expert", totalSolved: 612, ratingHistory, activity: activity(0),
    topics: { greedy: 142, math: 80, implementation: 104, dp: 56, "constructive algorithms": 61, graphs: 44, "binary search": 39 } },
  leetcode: { totalSolved: 412, easySolved: 180, mediumSolved: 196, hardSolved: 36, rating: 1876, maxRating: 1876, badgeName: "Knight", globalRanking: 48210,
    contests: 7, topPercentage: 6.12, activity: activity(2), topics: { Array: 150, Math: 38, "Dynamic Programming": 20, "Hash Table": 60 },
    ratingHistory: LC_RATINGS.map((rating, i) => ({ contestName: `Weekly Contest ${395 + i}`, time: 1745000000 + i * 1209600, rating })) },
  codechef: { rating: "N/A", stars: "—", totalSolved: 0 },
  github: { publicRepos: 38, followers: 112 },
  unavailablePlatforms: ["codechef"],
};

const aaravsLinks = [
  { shortId: "cv", title: "Résumé, December 2026", site: "drive.google.com", checkedAt: hoursAgo(1) },
  { shortId: "site", title: "Portfolio", site: "aarav.dev", checkedAt: hoursAgo(3) },
  { shortId: "gh", title: "GitHub", site: "github.com", checkedAt: hoursAgo(3) },
  { shortId: "fest", title: "College fest registration", site: "forms.gle" },
  { shortId: "in", title: "LinkedIn", site: "linkedin.com", checkedAt: hoursAgo(5) },
];

const routes = {
  "GET /actuator/health": { status: "UP" },
  "GET /api/v1/url/stats/public": { totalLinks: 1284, totalUsers: 37, totalClicks: 9120 },
  "GET /api/v1/profile/me": { username: "demo", email: "demo@example.com", name: "Demo User", emailVerified: true },
  "GET /api/v1/profile/demo": { username: "demo", name: "Demo User", bioText: "Links I use every day.", links: [
    { shortId: "Kx9Qa2m", title: "My GitHub", site: "github.com", checkedAt: hoursAgo(2) },
    { shortId: "Pd3Lw8t", title: "Private notes", checkedAt: hoursAgo(2) }, // a password hides the site, not the check
  ] },
  "POST /api/v1/url/bulk-delete": { message: "URLs deleted successfully" },
  "PUT /api/v1/url/Kx9Qa2m/bio-visibility": {},
  "PUT /api/v1/url/reorder": {},
  // Counted from `links`, as the server would: two fine (the older checked 90 minutes ago), one blocked
  "GET /api/v1/url/my-links/summary": { fine: 2, checking: 0, review: 0, delayed: 0, blocked: 1, unchecked: 0, oldestFineCheck: hoursAgo(1.5) },
  "POST /api/v1/profile/settings": {},
  "GET /api/v1/profile/coder": { username: "coder", name: "Aarav Mehta", themeColor: "#0d3b2e", links: aaravsLinks,
    bioText: "Final-year computer science student. I build small tools for my college.", codeforcesUsername: "aarav", leetcodeUsername: "aarav", codeChefHandle: "aarav", githubUsername: "aarav" },
  // A pale colour: the chain must fall back to the text colour on white
  "GET /api/v1/profile/sunny": { username: "sunny", name: "Sunny Rao", themeColor: "#f2c230", links: aaravsLinks.slice(0, 3) },
  "GET /api/v1/portfolio/coder": portfolio,
  "GET /api/v1/portfolio/coder/roast": { roast: "612 problems solved and still scared of Div. 1." },
  "GET /api/v1/portfolio/demo": { totalGloballySolved: 0, unavailablePlatforms: [] },
  // Only GitHub linked, and GitHub didn't answer: the server leaves it out and lists it
  "GET /api/v1/profile/octo": { username: "octo", name: "Octo Cat", themeColor: "#0d3b2e", links: [], githubUsername: "octocat" },
  "GET /api/v1/portfolio/octo": { totalGloballySolved: 0, unavailablePlatforms: ["github"] },
  "GET /api/v1/profile/username-check": { available: true },
  "POST /api/v1/url/shorten": { shortId: "Kx9Qa2m", shortUrl: "https://sl.example/Kx9Qa2m", longUrl: "https://example.com", securityState: "ALLOWED", createdAt: hoursAgo(0) },
  "POST /api/v1/auth/login": { token: "test-token", email: "demo@example.com", name: "Demo User" },
};

const fine = { result: "ALLOWED", reasons: ["NO_ADVERSE_EVIDENCE", "SAFE_BROWSING_CLEAR", "AI_CLEAR"], checkedAt: "2026-11-20T10:00:09Z" };
const CHECKS = { ALLOWED: [fine], BLOCKED: [{ result: "BLOCKED", reasons: ["SAFE_BROWSING_MATCH"], checkedAt: "2026-12-01T03:30:00Z" }, fine] };

const received = [];
const reported = new Set(); // like the server's one-a-day limit: a second report of the same link is refused
let reviewQueue = [
  { shortId: "Hd7Rv2p", title: "Paypal login", longUrl: "https://paypa1-secure.com/login", state: "REVIEW", securityVersion: 3,
    lastCheckedAt: "2026-12-06T01:00:00Z", reports: 0, reasons: [], notes: [] },
  { shortId: "Rc4Fq8w", title: "Free recharge", longUrl: "https://free-recharge.example/offer", state: "ALLOWED", securityVersion: 5,
    lastCheckedAt: "2026-12-06T02:00:00Z", reports: 3, reasons: ["PHISHING", "SCAM"], notes: ["Asked for my UPI PIN", "Fake Jio offer"] },
  { shortId: "Stale77", title: "Changed meanwhile", longUrl: "https://changed.example/", state: "UNKNOWN", securityVersion: 1,
    reports: 0, reasons: [], notes: [] },
];
const port = Number(process.env.MOCK_API_PORT ?? 18081);
http.createServer((req, res) => {
  res.setHeader("Access-Control-Allow-Origin", "http://127.0.0.1:3101");
  res.setHeader("Access-Control-Allow-Credentials", "true");
  res.setHeader("Access-Control-Allow-Headers", "authorization, content-type");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE");
  if (req.method === "OPTIONS") return res.writeHead(204).end();
  const { pathname, searchParams } = new URL(req.url, "http://mock");
  if (pathname.startsWith("/api/v1/url/qr/")) return res.writeHead(200, { "Content-Type": "image/png" }).end(QR);
  if (pathname === "/received") return res.end(JSON.stringify(received)); // for tests whose page is gone by then
  if (pathname === "/api/v1/url/bulk-delete") req.on("data", (body) => received.push(body.toString()));
  if (pathname === "/api/v1/profile/outage") return res.writeHead(503).end();
  const report = pathname.startsWith("/api/v1/report/") && [pathname, pathname.slice("/api/v1/report/".length)];
  if (report && req.method === "POST") {
    const known = report[1] === "Pd3Lw8t" || report[1] === "Zr5Bn1c" || links.some((link) => link.shortId === report[1]);
    if (!known) return res.writeHead(404, { "Content-Type": "application/problem+json" }).end(JSON.stringify({ status: 404, detail: "Link not found" }));
    if (reported.has(report[1])) return res.writeHead(429, { "Content-Type": "application/problem+json" }).end(JSON.stringify({ status: 429, detail: "Rate limit exceeded. Try again later." }));
    reported.add(report[1]);
    req.on("data", (body) => received.push(body.toString()));
    return req.on("end", () => res.writeHead(202).end());
  }
  // Like the server: only an operator's own profile says so
  if (pathname === "/api/v1/profile/me" && req.headers.authorization === "Bearer operator-token") {
    return res.writeHead(200, { "Content-Type": "application/json" })
      .end(JSON.stringify({ ...routes["GET /api/v1/profile/me"], operator: true }));
  }
  if (pathname.startsWith("/api/v1/admin/review")) {
    // Like the server: to anyone but an operator, the review queue doesn't exist
    if (req.headers.authorization !== "Bearer operator-token") {
      return res.writeHead(404, { "Content-Type": "application/problem+json" }).end(JSON.stringify({ status: 404, detail: "Not found" }));
    }
    if (req.method === "GET") return res.writeHead(200, { "Content-Type": "application/json" }).end(JSON.stringify(reviewQueue));
    const shortId = pathname.slice("/api/v1/admin/review/".length);
    let body = "";
    req.on("data", (chunk) => (body += chunk));
    return req.on("end", () => {
      received.push(body);
      if (shortId === "Stale77") {
        return res.writeHead(409, { "Content-Type": "application/problem+json" }).end(JSON.stringify({ status: 409, detail: "This link changed while you were looking. Reload the queue and decide again." }));
      }
      const decision = JSON.parse(body).decision;
      reviewQueue = reviewQueue.filter((item) => item.shortId !== shortId);
      res.writeHead(200, { "Content-Type": "application/json" }).end(JSON.stringify({ state: decision === "BLOCK" ? "BLOCKED" : "ALLOWED", securityVersion: 9 }));
    });
  }
  if (pathname === "/api/v1/url/resolve/Pd3Lw8t") {
    return res.writeHead(401, { "Content-Type": "application/problem+json" }).end(JSON.stringify({ status: 401, detail: "Incorrect password" }));
  }
  if (pathname === "/api/v1/url/my-links") {
    const search = (searchParams.get("search") ?? "").toLowerCase();
    const content = links.filter((link) => link.title.toLowerCase().includes(search) && (searchParams.get("blocked") !== "true" || link.status === "FLAGGED"));
    if (searchParams.get("order") === "clicks") content.sort((a, b) => b.clickCount - a.clickCount);
    routes["GET /api/v1/url/my-links"] = { content, totalPages: 1, totalElements: content.length, number: 0 };
  }
  const checked = links.find((link) => pathname === `/api/v1/url/${link.shortId}/security`);
  if (checked) routes[`GET ${pathname}`] = { state: checked.securityState, checking: false, lastCheckedAt: "2026-12-04T06:40:00Z", checks: CHECKS[checked.securityState] };
  const stats = links.find((link) => pathname === `/api/v1/url/stats/${link.shortId}`);
  if (stats) routes[`GET ${pathname}`] = { ...stats, timeSeries: { "2026-11-30": 5, "2026-12-01": 7 }, // Labels as the server stores them; the page must put them in words
    countries: { India: 9, USA: 2, "Local/Dev": 1 }, devices: { "Chrome / Android": 7, "Edge / Windows": 3, "Other / Other": 1, Unknown: 1 },
    referrers: { "instagram.com": 7, Direct: 5 } };
  const body = routes[`${req.method} ${pathname}`];
  res.writeHead(body ? 200 : 404, { "Content-Type": "application/json" });
  res.end(JSON.stringify(body ?? { title: "Not Found", status: 404, message: "Not found" }));
}).listen(port, "127.0.0.1", () => console.log(`mock API on ${port}`));
