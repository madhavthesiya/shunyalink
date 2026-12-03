import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { api, ApiError } from "@/lib/api";
import { startSession } from "@/lib/session";

const assign = vi.fn();
const answer = (status: number, body: string, type = "application/json") =>
  vi.spyOn(globalThis, "fetch").mockImplementation(async () => new Response(body, { status, headers: { "Content-Type": type } }));
const failure = (promise: Promise<unknown>) => promise.then(() => { throw new Error("should have failed"); }, (e: ApiError) => e);

beforeEach(() => vi.stubGlobal("location", { assign }));
afterEach(() => {
  vi.unstubAllGlobals();
  assign.mockReset();
  localStorage.clear();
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

  it("sends the login only when asked to", async () => {
    startSession({ token: "t" });
    const fetch = answer(200, "{}");
    await api("/x");
    await api("/x", { auth: true });
    const sent = fetch.mock.calls.map(([, init]) => new Headers(init?.headers).get("Authorization"));
    expect(sent).toEqual([null, "Bearer t"]);
  });

  it("ends an expired session, and sends the person to log in", async () => {
    startSession({ token: "old" });
    answer(401, "", "text/plain");
    expect((await failure(api("/x", { auth: true }))).status).toBe(401);
    expect(localStorage.length).toBe(0);
    expect(assign).toHaveBeenCalledWith("/login?expired");
  });

  it("never logs anyone out over a wrong password", async () => {
    // Unlocking a protected link, or logging in again, answers 401 too
    startSession({ token: "t" });
    answer(401, '{"detail":"Incorrect password"}', "application/problem+json");
    expect((await failure(api("/x", { json: {} }))).message).toBe("Incorrect password");
    expect(localStorage.getItem("authToken")).toBe("t");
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
  it("leaves nothing of the last person who used this browser", () => {
    localStorage.setItem("userHandle", "someone-else");
    startSession({ token: "t", email: "a@e.com", name: "A" });
    expect(localStorage.getItem("userHandle")).toBeNull();
  });
});
