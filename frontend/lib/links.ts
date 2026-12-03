import type { SignName } from "@/components/brand/sign";
import type { Schema } from "@/lib/api";

export type LinkData = Schema<"UrlStatsResponse">;

const STATES: Partial<Record<NonNullable<LinkData["securityState"]>, SignName>> = {
  ALLOWED: "safe",
  PENDING: "checking",
  REVIEW: "checking",
  UNKNOWN: "delayed",
  BLOCKED: "blocked",
  // LEGACY is missing on purpose: the link was never assessed, so the page must not claim anything about it
};

/** What to tell a link's owner about its safety. Undefined: nothing to claim. */
export function linkState({ status, securityState }: LinkData): SignName | undefined {
  if (status === "FLAGGED") return "blocked"; // an older backend sends only this
  return securityState && STATES[securityState];
}

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];

/** "2026-12-03" → "3 Dec". Not toLocaleDateString: Node and browsers disagree on "Sep", which breaks hydration. */
export function shortDay(iso: string) {
  const [, month, day] = iso.split("-").map(Number);
  return `${day} ${MONTHS[month - 1]}`;
}

/** The API leaves out days without clicks. A chart needs them, or it hides the quiet days. */
export function everyDay(series: Record<string, number>): [day: string, clicks: number][] {
  const days = Object.keys(series).sort();
  if (!days.length) return [];
  const result: [string, number][] = [];
  const last = Date.parse(days[days.length - 1]);
  for (let time = Date.parse(days[0]); time <= last; time += 86_400_000) {
    const day = new Date(time).toISOString().slice(0, 10);
    result.push([day, series[day] ?? 0]);
  }
  return result;
}
