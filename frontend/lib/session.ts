import { API_URL } from "@/lib/site";

/**
 * The login lives in cookies the server sets and page scripts can't read (ADR 0054): a script injected into a page can
 * act while it is open, but can't carry the login away. The one cookie scripts can see, sl_signed_in, holds no secret;
 * it only says a session exists, so a page knows which menu to show before asking the server anything.
 */
export const SIGNED_IN = "sl_signed_in";

/** The header the server asks for on every change made with the session cookies: other sites' pages can't send it. */
export const FROM_OUR_PAGES = { "X-Requested-By": "shunyalink" };

export const isSignedIn = () => document.cookie.split("; ").includes(`${SIGNED_IN}=1`);

/**
 * Until December 2026 the token lived in localStorage, where any script on the page could read it. Wherever an old
 * copy is still lying around, it goes: it would still work until it expires.
 */
const OLD_KEYS = ["authToken", "userEmail", "userName", "userHandle"];

export function forgetOldSession() {
  OLD_KEYS.forEach((key) => localStorage.removeItem(key));
}

/** Once the server has answered a login: it set the cookies, unless this browser refuses them, and then it says so. */
export function startSession() {
  forgetOldSession();
  if (!isSignedIn()) throw new Error("Your browser didn't keep the login. Allow cookies for this site, then try again.");
}

/**
 * Ends the session at the server, which revokes it and clears the cookies this page can't touch. If the server can't
 * be reached, the readable hint still goes, so this browser stops treating the person as logged in.
 */
export async function endSession() {
  forgetOldSession();
  await fetch(`${API_URL}/api/v1/auth/logout`, { method: "POST", credentials: "include", headers: FROM_OUR_PAGES }).catch(() => {});
  const labels = location.hostname.split(".");
  // Set by the server for the domain the site and the API share, which this page can't know; a wrong one is ignored
  for (let i = 0; i < labels.length - 1; i++) document.cookie = `${SIGNED_IN}=; Max-Age=0; Path=/; Domain=${labels.slice(i).join(".")}`;
  document.cookie = `${SIGNED_IN}=; Max-Age=0; Path=/`;
}
