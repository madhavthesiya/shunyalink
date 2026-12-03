// A stand-in for the backend: enough of its responses to render every key page, with no database or Docker.
// The browser and the Next.js server both call it, so server-rendered pages are covered too.
import http from "node:http";

const link = (shortId, title, longUrl, extra = {}) => ({
  shortId, title, longUrl, clickCount: 12, lastAccessedTime: "2026-12-01T10:00:00Z", createdAt: "2026-11-20T10:00:00Z",
  showOnBio: true, passwordProtected: false, status: "ACTIVE", securityState: "ALLOWED", category: "GENERAL", tags: [], ...extra,
});
const links = [
  link("Kx9Qa2m", "My GitHub", "https://github.com/", { tags: ["dev"], clickCount: 128 }),
  link("Pd3Lw8t", "Private notes", "https://example.com/private-notes", { passwordProtected: true }),
  link("Zr5Bn1c", "Old campaign", "https://example.com/old-campaign", { status: "FLAGGED", securityState: "BLOCKED", clickCount: 0, showOnBio: false }),
];

const routes = {
  "GET /actuator/health": { status: "UP" },
  "GET /api/v1/url/stats/public": { totalLinks: 1284, totalUsers: 37, totalClicks: 9120 },
  "GET /api/v1/profile/me": { username: "demo", email: "demo@example.com", name: "Demo User", emailVerified: true },
  "GET /api/v1/profile/demo": { username: "demo", name: "Demo User", bioText: "Links I use every day.", links: [links[0]] },
  "POST /api/v1/url/bulk-delete": { message: "URLs deleted successfully" },
  "PUT /api/v1/url/Kx9Qa2m/bio-visibility": {},
  "PUT /api/v1/url/reorder": {},
  "POST /api/v1/profile/settings": {},
  "GET /api/v1/profile/username-check": { available: true },
  "POST /api/v1/url/shorten": { shortId: "Kx9Qa2m", shortUrl: "https://sl.example/Kx9Qa2m", longUrl: "https://example.com" },
  "POST /api/v1/auth/login": { token: "test-token", email: "demo@example.com", name: "Demo User" },
};

const fine = { result: "ALLOWED", reasons: ["NO_ADVERSE_EVIDENCE", "SAFE_BROWSING_CLEAR", "AI_CLEAR"], checkedAt: "2026-11-20T10:00:09Z" };
const CHECKS = { ALLOWED: [fine], BLOCKED: [{ result: "BLOCKED", reasons: ["SAFE_BROWSING_MATCH"], checkedAt: "2026-12-01T03:30:00Z" }, fine] };

const received = [];
const port = Number(process.env.MOCK_API_PORT ?? 18081);
http.createServer((req, res) => {
  res.setHeader("Access-Control-Allow-Origin", "http://127.0.0.1:3101");
  res.setHeader("Access-Control-Allow-Credentials", "true");
  res.setHeader("Access-Control-Allow-Headers", "authorization, content-type");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE");
  if (req.method === "OPTIONS") return res.writeHead(204).end();
  const { pathname, searchParams } = new URL(req.url, "http://mock");
  if (pathname === "/received") return res.end(JSON.stringify(received)); // for tests whose page is gone by then
  if (pathname === "/api/v1/url/bulk-delete") req.on("data", (body) => received.push(body.toString()));
  if (pathname === "/api/v1/profile/outage") return res.writeHead(503).end();
  if (pathname === "/api/v1/url/resolve/Pd3Lw8t") {
    return res.writeHead(401, { "Content-Type": "application/problem+json" }).end(JSON.stringify({ status: 401, detail: "Incorrect password" }));
  }
  if (pathname === "/api/v1/url/my-links") {
    const search = (searchParams.get("search") ?? "").toLowerCase();
    const content = links.filter((link) => link.title.toLowerCase().includes(search) && (searchParams.get("blocked") !== "true" || link.status === "FLAGGED"));
    routes["GET /api/v1/url/my-links"] = { content, totalPages: 1, totalElements: content.length, number: 0 };
  }
  const checked = links.find((link) => pathname === `/api/v1/url/${link.shortId}/security`);
  if (checked) routes[`GET ${pathname}`] = { state: checked.securityState, checking: false, lastCheckedAt: "2026-12-04T06:40:00Z", checks: CHECKS[checked.securityState] };
  const stats = links.find((link) => pathname === `/api/v1/url/stats/${link.shortId}`);
  if (stats) routes[`GET ${pathname}`] = { ...stats, timeSeries: { "2026-11-30": 5, "2026-12-01": 7 }, countries: { India: 9, USA: 3 }, devices: { Android: 8, Windows: 4 }, referrers: { "instagram.com": 7, "Opened directly": 5 } };
  const body = routes[`${req.method} ${pathname}`];
  res.writeHead(body ? 200 : 404, { "Content-Type": "application/json" });
  res.end(JSON.stringify(body ?? { title: "Not Found", status: 404, message: "Not found" }));
}).listen(port, "127.0.0.1", () => console.log(`mock API on ${port}`));
