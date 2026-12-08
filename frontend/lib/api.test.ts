import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { api, ApiError } from "@/lib/api";
import { startSession } from "@/lib/session";

type Reply = { status: number; body?: string; type?: string; renew?: boolean };
/** The backend's answers in turn, by address. The session's own cookie is the test's to set, as the server would. */
function server(replies: Record<string, Reply[]>) {
  return vi.spyOn(globalThis, "fetch").mockImplementation(async (input) => {
    const path = String(input).replace(/^https?:\/\/[^/]+/, "");
    const { status, body = "", type = "application/json", renew } = replies[path]?.shift() ?? { status: 404 };
    if (path === "/api/v1/auth/refresh" && status === 401) signOut(); // the server clears the cookies of a session it ended
    const headers: Record<string, string> = { "Content-Type": type };
    if (renew) headers["WWW-Authenticate"] = 'Bearer error="invalid_token"';
    return new Response(status === 204 ? null : body, { status, headers });
  });
}
const signIn = () => (document.cookie = "sl_signed_in=1");
const signOut = () => (document.cookie = "sl_signed_in=; Max-Age=0");
const expired = { status: 401, renew: true };
const paths = (fetch: ReturnType<typeof server>) => fetch.mock.calls.map(([input]) => String(input).replace(/^https?:\/\/[^/]+/, ""));

const assign = vi.fn();
const answer = (status: number, body: string, type = "application/json") =>
  vi.spyOn(globalThis, "fetch").mockImplementation(async () => new Response(body, { status, headers: { "Content-Type": type } }));
const failure = (promise: Promise<unknown>) => promise.then(() => { throw new Error("should have failed"); }, (e: ApiError) => e);

beforeEach(() => vi.stubGlobal("location", { assign, hostname: "shunyalink.example.com" }));
afterEach(() => {
  vi.unstubAllGlobals();
  vi.useRealTimers();
  assign.mockReset();
  localStorage.clear();
  signOut();
});

describe("api", () => {
  it("sends JSON, and returns JSON or text as it comes", async () => {
    const fetch = answer(200, '{"shortId":"a"}');
    expect(await api("/x", { method: "POST", json: { longUrl: "https://e.com" } })).toEqual({ shortId: "a" });
    expect(fetch.mock.calls[0][1]?.body).toBe('{"longUrl":"https://e.com"}');
    answer(200, "Email sent", "text/plain");
    expect(await api("/x")).toBe("Email sent");
    answer(200, "", "application/json");
    await expect(api("/x"), "an empty answer").resolves.toBeUndefined();
  });

  it("sends the session's cookies with every call, and on a change the header only our pages send", async () => {
    const fetch = answer(200, "{}");
    await api("/x");
    await api("/x", { method: "post", auth: true });
    expect(fetch.mock.calls.map(([, init]) => init?.credentials)).toEqual(["include", "include"]);
    expect(fetch.mock.calls.map(([, init]) => new Headers(init?.headers).get("X-Requested-By"))).toEqual([null, "shunyalink"]);
    expect(fetch.mock.calls.map(([, init]) => new Headers(init?.headers).get("Authorization"))).toEqual([null, null]);
  });

  it("renews a session whose access ran out, and makes the call again", async () => {
    signIn();
    const fetch = server({ "/x": [expired, { status: 200, body: '{"a":1}' }], "/api/v1/auth/refresh": [{ status: 204 }] });
    expect(await api("/x", { auth: true })).toEqual({ a: 1 });
    expect(paths(fetch)).toEqual(["/x", "/api/v1/auth/refresh", "/x"]);
    expect(assign).not.toHaveBeenCalled();
  });

  it("renews once for all the calls a page makes at the same time: a refresh token works only once", async () => {
    signIn();
    const fetch = server({ "/a": [expired, { status: 200, body: "1" }], "/b": [expired, { status: 200, body: "2" }],
      "/api/v1/auth/refresh": [{ status: 204 }] });
    expect(await Promise.all([api("/a", { auth: true }), api("/b", { auth: true })])).toEqual([1, 2]);
    expect(paths(fetch).filter((path) => path === "/api/v1/auth/refresh")).toHaveLength(1);
  });

  it("when another tab renewed the same session a moment ago, waits for its cookies, then asks again", async () => {
    vi.useFakeTimers();
    signIn();
    server({ "/x": [expired, { status: 200, body: "1" }], "/api/v1/auth/refresh": [{ status: 409 }] });
    const answered = api("/x", { auth: true });
    await vi.advanceTimersByTimeAsync(1000);
    expect(await answered).toBe(1);
  });

  it("ends a session that can't be renewed, at the server too, and sends the person to log in", async () => {
    signIn();
    const fetch = server({ "/x": [expired], "/api/v1/auth/refresh": [{ status: 401 }], "/api/v1/auth/logout": [{ status: 200 }] });
    localStorage.setItem("authToken", "from-before");
    expect((await failure(api("/x", { auth: true }))).status).toBe(401);
    expect(paths(fetch)).toEqual(["/x", "/api/v1/auth/refresh", "/api/v1/auth/logout"]);
    expect(localStorage.length).toBe(0);
    expect(assign).toHaveBeenCalledWith("/login?expired");
  });

  it("asks only once: a renewed session refused again has ended", async () => {
    signIn();
    const fetch = server({ "/x": [expired, expired], "/api/v1/auth/refresh": [{ status: 204 }] });
    await failure(api("/x", { auth: true }));
    expect(paths(fetch)).toEqual(["/x", "/api/v1/auth/refresh", "/x", "/api/v1/auth/logout"]);
    expect(assign).toHaveBeenCalledWith("/login?expired");
  });

  it("carries on as a stranger's call, where anyone may make it, when the session can't be renewed", async () => {
    signIn();
    server({ "/x": [expired, { status: 200, body: '"made"' }], "/api/v1/auth/refresh": [{ status: 401 }] });
    expect(await api("/x", { method: "POST" })).toBe("made");
    expect(assign).not.toHaveBeenCalled();
  });

  it("doesn't log anyone out when it can't reach the server to renew", async () => {
    signIn();
    vi.spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(new Response("", { status: 401, headers: { "WWW-Authenticate": 'Bearer error="invalid_token"' } }))
      .mockRejectedValueOnce(new TypeError("Failed to fetch"));
    expect((await failure(api("/x", { auth: true }))).status).toBe(0);
    expect(assign).not.toHaveBeenCalled();
  });

  it("never logs anyone out over a wrong password", async () => {
    // Unlocking a protected link, or logging in again, answers 401 too, without asking for a renewal
    signIn();
    const fetch = server({ "/x": [{ status: 401, body: '{"detail":"Incorrect password"}', type: "application/problem+json" }] });
    expect((await failure(api("/x", { json: {} }))).message).toBe("Incorrect password");
    expect(paths(fetch)).toEqual(["/x"]);
    expect(assign).not.toHaveBeenCalled();
  });

  it("never shows a proxy's error page", async () => {
    answer(502, "<html>nginx</html>", "text/html");
    expect((await failure(api("/x"))).message).toBe("ShunyaLink couldn't do that. Try again in a moment.");
  });

  it("says so when there is no connection", async () => {
    vi.spyOn(globalThis, "fetch").mockRejectedValue(new TypeError("Failed to fetch"));
    const error = await failure(api("/x"));
    expect([error.status, error.message]).toEqual([0, "Can't reach ShunyaLink. Check your connection and try again."]);
  });
});

describe("session", () => {
  it("wipes the token older versions kept where page scripts could read it", () => {
    signIn();
    localStorage.setItem("authToken", "t");
    localStorage.setItem("userHandle", "someone-else");
    startSession();
    expect(localStorage.length).toBe(0);
  });

  it("says so when the browser refused the login's cookies", () => {
    expect(() => startSession()).toThrow("Allow cookies for this site");
  });
});
