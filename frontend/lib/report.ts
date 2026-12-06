import { ApiError, api, type Schema } from "@/lib/api";

export type ReportReason = Schema<"LinkReportRequest">["reason"];

/** The reasons the server accepts (ADR 0049), in a visitor's words. */
export const REASONS: [ReportReason, string][] = [
  ["PHISHING", "It asks for a password or bank details"],
  ["MALWARE", "It downloads something harmful"],
  ["SCAM", "It's a scam or a fake offer"],
  ["SPAM", "It's spam"],
  ["OTHER", "Something else"],
];

const SHORT_ID = /^[A-Za-z0-9_-]{1,64}$/;
/** Our own pages that carry a short link in their address: the warning and password pages. */
const STOP_PAGES = new Set(["p", "blocked", "checking", "delayed"]);

/**
 * The short link's code, from whatever a visitor pasted: a full address, one without "https://", or just the code.
 * Null if it can't be one, so the form says so before asking the server.
 */
export function shortIdFrom(input: string): string | null {
  let text = input.trim().replace(/[?#].*$/, "").replace(/\/+$/, "");
  if (!text) return null;
  if (/^[a-z]+:\/\//i.test(text)) text = text.replace(/^[a-z]+:\/\/[^/]*/i, "");
  else if (/^[^/]+\.[^/]+\//.test(text)) text = text.slice(text.indexOf("/"));
  const parts = text.split("/").filter(Boolean);
  const code = parts.length === 1 ? parts[0] : parts.length === 2 && STOP_PAGES.has(parts[0]) ? parts[1] : null;
  return code && SHORT_ID.test(code) ? code : null;
}

/** A failed report, in words. The server's own message is kept only when there's nothing better to say. */
export function reportFailure(error: unknown): string {
  if (error instanceof ApiError && error.status === 429) return "You've already reported this link today. Thank you, we're on it.";
  if (error instanceof ApiError && error.status === 404) return "There's no ShunyaLink at that address. Check the link and try again.";
  return error instanceof Error ? error.message : "The report didn't go through. Try again in a moment.";
}

export function sendReport(shortId: string, reason: ReportReason, note: string) {
  return api<void>(`/api/v1/report/${encodeURIComponent(shortId)}`, { method: "POST", json: { reason, note: note.trim() || undefined } });
}
