import type { components } from "@/lib/api-types";
import { endSession, getToken } from "@/lib/session";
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
  /** Send the login, if there is one. Only then can a 401 mean it has expired. */
  auth?: boolean;
  /** Give the answer back as a file. */
  blob?: boolean;
};

/** The one way to call the backend: address, JSON, login and errors are handled here. */
export async function api<T = void>(path: string, { json, form, auth = false, blob = false, ...init }: Options = {}): Promise<T> {
  const headers = new Headers(init.headers);
  if (json !== undefined) headers.set("Content-Type", "application/json");
  const token = auth ? getToken() : null;
  if (token) headers.set("Authorization", `Bearer ${token}`);

  let response: Response;
  try {
    response = await fetch(API_URL + path, { ...init, headers, body: json === undefined ? form : JSON.stringify(json) });
  } catch {
    throw new ApiError("Can't reach ShunyaLink. Check your connection and try again.", 0);
  }

  if (response.ok && blob) return (await response.blob()) as T;
  const text = await response.text();
  if (response.ok) return (text === "" ? undefined : isJson(response) ? JSON.parse(text) : text) as T;

  if (response.status === 401 && token) {
    endSession();
    window.location.assign("/login?expired");
  }
  throw new ApiError(problemMessage(response, text), response.status);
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
