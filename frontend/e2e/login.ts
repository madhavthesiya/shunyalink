import type { BrowserContext } from "@playwright/test";

/**
 * Logged in, as the server leaves a browser (ADR 0054): the token in a cookie page scripts can't read, and the hint
 * that a session exists. Cookies don't depend on the port, so the site and the mock API both get them. The mock API
 * treats "operator-token" as an operator, and "expired-token" as an access that has run out.
 */
export async function logIn(context: BrowserContext, access = "test-token", refresh = "first-refresh") {
  const cookie = { domain: "127.0.0.1", sameSite: "Lax" as const };
  await context.addCookies([
    { ...cookie, name: "sl_access", value: access, path: "/api", httpOnly: true },
    { ...cookie, name: "sl_refresh", value: refresh, path: "/api/v1/auth", httpOnly: true },
    { ...cookie, name: "sl_signed_in", value: "1", path: "/" },
  ]);
}

/** For a test's own answers in place of the mock API's: a page that sends cookies accepts no wildcard origin. */
export const CORS = { "Access-Control-Allow-Origin": "http://127.0.0.1:3101", "Access-Control-Allow-Credentials": "true" };
