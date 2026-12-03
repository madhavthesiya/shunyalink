import type { Schema } from "@/lib/api";

/**
 * The logged-in person, as this browser remembers them. The only place that touches this storage (a lint rule keeps it
 * so): moving the token into a cookie later changes this file, not every page.
 */
const KEYS = ["authToken", "userEmail", "userName", "userHandle"];

export const getToken = () => localStorage.getItem("authToken");

export function startSession({ token, email, name }: Schema<"AuthResponse">) {
  if (!token) throw new Error("The server didn't log you in. Try again.");
  endSession(); // nothing of whoever used this browser before may survive
  localStorage.setItem("authToken", token);
  localStorage.setItem("userEmail", email ?? "");
  localStorage.setItem("userName", name ?? "");
}

export function endSession() {
  KEYS.forEach((key) => localStorage.removeItem(key));
}
