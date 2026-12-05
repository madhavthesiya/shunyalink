import type { Schema } from "@/lib/api";

export type LinkData = Schema<"UrlStatsResponse">;

export type LinkState = "safe" | "checking" | "review" | "delayed" | "blocked";

const STATES: Partial<Record<NonNullable<LinkData["securityState"]>, LinkState>> = {
  ALLOWED: "safe",
  PENDING: "checking",
  REVIEW: "review",
  UNKNOWN: "delayed",
  BLOCKED: "blocked",
  // LEGACY is missing on purpose: the link was never assessed, so the page must not claim anything about it
};

/** What to tell a link's owner about its safety. Undefined: nothing to claim. */
export function linkState({ status, securityState }: LinkData): LinkState | undefined {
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

/** The last days up to today, quiet ones included. The API's range starts mid-day, so it touches one day more. */
export function lastDays(count: number, series: Record<string, number> = {}, today = Date.now()) {
  const day = (daysAgo: number) => new Date(today - daysAgo * 86_400_000).toISOString().slice(0, 10);
  return Object.fromEntries(everyDay({ [day(count - 1)]: 0, [day(0)]: 0, ...series }).slice(-count));
}

export const splitTags = (text = "") => [...new Set(text.split(",").map((tag) => tag.trim()).filter(Boolean))];

/** People leave out https://. Campaign values go into the address, where analytics tools look for them. */
export function withCampaign(address: string, campaign: Record<string, string | undefined>) {
  const full = /^https?:\/\//i.test(address) ? address : `https://${address}`;
  const added = Object.entries(campaign).filter((entry): entry is [string, string] => !!entry[1]);
  if (!added.length || !URL.canParse(full)) return full; // an address we can't read goes to the server, which explains what's wrong
  const url = new URL(full);
  added.forEach(([name, value]) => url.searchParams.set(name, value));
  return url.href;
}

/** The site a link goes to, as its public page shows it: "github.com". The server's PublicBioLink.siteOf does the same. */
export function siteOf(address = "") {
  try {
    return new URL(address).hostname.replace(/^www\./, "") || undefined;
  } catch {
    return undefined;
  }
}

const UNITS = [["day", 86_400], ["hour", 3_600], ["minute", 60]] as const;

/** "Checked 2 hours ago": when ShunyaLink last checked a link, in words. */
export function checkedAgo(iso: string, now = Date.now()) {
  const seconds = Math.max(0, (now - Date.parse(iso)) / 1000);
  const words = new Intl.RelativeTimeFormat("en", { numeric: "auto" });
  for (const [unit, size] of UNITS) if (seconds >= size) return `Checked ${words.format(-Math.floor(seconds / size), unit)}`;
  return "Checked just now";
}

/** What a bio page shows of one of your links, decided as the server's PublicBioLink decides it. For the editor's preview. */
export function asPublic(link: LinkData): Schema<"PublicBioLink"> {
  return {
    shortId: link.shortId,
    title: link.title,
    category: link.category,
    site: link.passwordProtected ? undefined : siteOf(link.longUrl),
    checkedAt: link.securityState === "ALLOWED" ? link.lastCheckedAt : undefined,
  };
}
