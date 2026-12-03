// A stand-in for the backend: enough of its responses to render every key page, with no database or Docker.
// The browser and the Next.js server both call it, so server-rendered pages are covered too.
import http from "node:http";

const link = (shortId, title, longUrl, extra = {}) => ({
  shortId, title, longUrl, clickCount: 12, lastAccessedTime: "2026-12-01T10:00:00Z", createdAt: "2026-11-20T10:00:00Z",
  showOnBio: true, passwordProtected: false, status: "ACTIVE", category: "GENERAL", tags: [], ...extra,
});
const links = [
  link("Kx9Qa2m", "My GitHub", "https://github.com/", { tags: ["dev"], clickCount: 128 }),
  link("Pd3Lw8t", "Private notes", "https://example.com/private-notes", { passwordProtected: true }),
  link("Zr5Bn1c", "Old campaign", "https://example.com/old-campaign", { status: "FLAGGED", clickCount: 0 }),
];

const routes = {
  "GET /actuator/health": { status: "UP" },
  "GET /api/v1/url/stats/public": { totalLinks: 1284, totalUsers: 37, totalClicks: 9120 },
  "GET /api/v1/profile/me": { username: "demo", email: "demo@example.com", name: "Demo User", emailVerified: true },
  "GET /api/v1/profile/demo": { username: "demo", name: "Demo User", bioText: "Links I use every day.", links: [links[0]] },
  "GET /api/v1/url/my-links": { content: links, totalPages: 1, totalElements: links.length, number: 0 },
  "POST /api/v1/url/shorten": { shortId: "Kx9Qa2m", shortUrl: "https://sl.example/Kx9Qa2m", longUrl: "https://example.com" },
  "POST /api/v1/auth/login": { token: "test-token", email: "demo@example.com", name: "Demo User" },
};

const port = Number(process.env.MOCK_API_PORT ?? 18081);
http.createServer((req, res) => {
  res.setHeader("Access-Control-Allow-Origin", "http://127.0.0.1:3101");
  res.setHeader("Access-Control-Allow-Credentials", "true");
  res.setHeader("Access-Control-Allow-Headers", "authorization, content-type");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE");
  if (req.method === "OPTIONS") return res.writeHead(204).end();
  const { pathname } = new URL(req.url, "http://mock");
  if (pathname === "/api/v1/profile/outage") return res.writeHead(503).end();
  if (pathname === "/api/v1/url/resolve/Pd3Lw8t") {
    return res.writeHead(401, { "Content-Type": "application/problem+json" }).end(JSON.stringify({ status: 401, detail: "Incorrect password" }));
  }
  const body = routes[`${req.method} ${pathname}`];
  res.writeHead(body ? 200 : 404, { "Content-Type": "application/json" });
  res.end(JSON.stringify(body ?? { title: "Not Found", status: 404, message: "Not found" }));
}).listen(port, "127.0.0.1", () => console.log(`mock API on ${port}`));
