import type { components } from "@/lib/api-types";
import { FROM_OUR_PAGES, endSession, isSignedIn } from "@/lib/session";
import { API_URL, SERVER_API_URL } from "@/lib/site";

/** A type from the backend's API description, e.g. Schema<"ShortenResponse">. Every field is optional: an older backend may not send it. */
export type Schema<Name extends keyof components["schemas"]> = components["schemas"][Name];

/** Any failure, with a message fit to show. `status` is 0 when there was no answer at all. */
export class ApiError extends Error {
  constructor(message: string, readonly status: number) {
    super(message);
  }
}

type Options = Omit<RequestInit, "body"> & {
  /** Sent as JSON. */
  json?: unknown;
  /** Sent as a form, for files. */
  form?: FormData;
  /** The call needs the login: if the session has ended, the person is sent to log in again. */
  auth?: boolean;
  /** Give the answer back as a file. */
  blob?: boolean;
};

const OFFLINE = "Can't reach ShunyaLink. Check your connection and try again.";

/**
 * The one way to call the backend: address, JSON, login and errors are handled here. The session cookies go with every
 * call, so logging in can set them and a logged-in person's shortened link is theirs.
 */
export function api<T = void>(path: string, options: Options = {}): Promise<T> {
  return call<T>(path, options, false);
}

async function call<T>(path: string, options: Options, renewed: boolean): Promise<T> {
  const { json, form, auth = false, blob = false, ...init } = options;
  const headers = new Headers(init.headers);
  if (json !== undefined) headers.set("Content-Type", "application/json");
  const method = init.method?.toUpperCase() ?? "GET";
  if (method !== "GET" && method !== "HEAD") Object.entries(FROM_OUR_PAGES).forEach(([name, value]) => headers.set(name, value));

  let response: Response;
  try {
    response = await fetch(API_URL + path, { ...init, headers, credentials: "include", body: json === undefined ? form : JSON.stringify(json) });
  } catch {
    throw new ApiError(OFFLINE, 0);
  }

  if (response.ok && blob) return (await response.blob()) as T;
  const text = await response.text();
  if (response.ok) return (text === "" ? undefined : isJson(response) ? JSON.parse(text) : text) as T;

  if (response.status === 401) {
    const signedIn = isSignedIn();
    // The access cookie lasts 15 minutes; the server says when it has run out (RFC 6750). The refresh cookie gets a new
    // one and the call is made again, once. Only a 401 that says so: a wrong link password is a 401 too.
    if (signedIn && !renewed && /invalid_token/.test(response.headers.get("WWW-Authenticate") ?? "")) {
      const renewal = await renew();
      if (renewal === "offline") throw new ApiError(OFFLINE, 0);
      // When the session can't be renewed, the server has cleared its cookies: a call anyone may make goes on as a stranger's
      if (renewal === "renewed" || !auth) return call<T>(path, options, true);
    }
    if (signedIn && auth) {
      await endSession();
      window.location.assign("/login?expired");
    }
  }
  throw new ApiError(problemMessage(response, text), response.status);
}

let renewing: Promise<"renewed" | "ended" | "offline"> | undefined;

/**
 * One renewal for every call that finds the access expired: a page loads several things at once, and each refresh
 * token works only once. A 409 means another tab renewed the same session a moment ago; the browser shares its cookies
 * between tabs, so they are this tab's too once its answer has arrived.
 */
function renew() {
  renewing ??= fetch(`${API_URL}/api/v1/auth/refresh`, { method: "POST", credentials: "include", headers: FROM_OUR_PAGES })
    .then(async ({ status }) => {
      if (status === 409) await new Promise((wait) => setTimeout(wait, 1000));
      return status === 204 || status === 409 ? "renewed" as const : "ended" as const;
    }, () => "offline" as const)
    .finally(() => (renewing = undefined));
  return renewing;
}

/**
 * For server components: one GET from the backend at its server-side address. "missing" when the backend says there
 * is no such thing (404), null when it can't be asked or fails, so a page never calls an outage "not found".
 */
export async function serverGet<T>(path: string, init: RequestInit = {}): Promise<T | "missing" | null> {
  try {
    const response = await fetch(SERVER_API_URL + path, init);
    if (response.status === 404) return "missing";
    return response.ok ? ((await response.json()) as T) : null;
  } catch {
    return null;
  }
}

const isJson = (response: Response) => /[/+]json/.test(response.headers.get("Content-Type") ?? "");

/** The backend explains its errors (RFC 9457). A proxy's HTML error page doesn't, and must never reach the screen. */
function problemMessage(response: Response, text: string) {
  try {
    const problem = JSON.parse(text);
    const message = problem.detail ?? problem.message;
    if (typeof message === "string" && message) return message;
  } catch {
    // not JSON
  }
  return response.status === 429
    ? "Too many attempts. Wait a minute and try again."
    : "ShunyaLink couldn't do that. Try again in a moment.";
}
