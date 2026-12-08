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

/** An address as people write it: no "https://", no slash at the end. */
export const withoutScheme = (url = "") => url.replace(/^https?:\/\//, "").replace(/\/$/, "");

/** The day a link was made, in the reader's own time zone: "3 Dec", with the year only when it isn't this year. */
export function madeOn(iso: string | undefined, now = new Date()) {
  if (!iso) return null;
  const made = new Date(iso);
  const sameYear = made.getFullYear() === now.getFullYear();
  return made.toLocaleDateString("en-IN", { day: "numeric", month: "short", ...(sameYear ? {} : { year: "numeric" }) });
}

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

export type LinkSummary = Schema<"LinkSummary">;

const WORDS = ["no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"];
const count = (n: number) => WORDS[n] ?? n.toLocaleString("en-IN");
const capital = (text: string) => text[0].toUpperCase() + text.slice(1);

/** What each state says of one link, and of several. The same words as the list's state chips. */
const SAYS: [keyof LinkSummary, string, string][] = [
  ["fine", "is fine", "are fine"],
  ["checking", "is being checked", "are being checked"],
  ["review", "looks unusual", "look unusual"],
  ["delayed", "couldn't be checked", "couldn't be checked"],
  ["blocked", "is blocked", "are blocked"],
  ["unchecked", "was made before checks began", "were made before checks began"],
];

/** For the home page's example links, which have no server to count them. The dashboard asks the server. */
export function summarize(links: LinkData[]): LinkSummary {
  const summary = { fine: 0, checking: 0, review: 0, delayed: 0, blocked: 0, unchecked: 0 };
  const key = { safe: "fine", checking: "checking", review: "review", delayed: "delayed", blocked: "blocked" } as const;
  let oldestFineCheck: string | undefined;
  for (const link of links) {
    const state = linkState(link);
    summary[state ? key[state] : "unchecked"]++;
    if (state === "safe" && link.lastCheckedAt && (!oldestFineCheck || link.lastCheckedAt < oldestFineCheck)) oldestFineCheck = link.lastCheckedAt;
  }
  return { ...summary, oldestFineCheck };
}

/** The worst state among the links, for the summary's colour and sign. Undefined if there are none. */
export function worstState(summary: LinkSummary): LinkState | undefined {
  if (summary.blocked) return "blocked";
  if (summary.review) return "review";
  if (summary.checking) return "checking";
  if (summary.delayed || summary.unchecked) return "delayed";
  return summary.fine ? "safe" : undefined;
}

/**
 * The dashboard's summary in two sentences: how the links stand ("Four links are fine, one is being checked and one is
 * blocked.") and, if any are fine, how recently they were all checked. Every count is of all the links, not one page.
 */
export function summaryInWords(summary: LinkSummary, now = Date.now()) {
  const parts = SAYS.flatMap(([key, one, many]) => (summary[key] ? [[summary[key] as number, one, many] as const] : []));
  const total = parts.reduce((sum, [n]) => sum + n, 0);
  if (!total) return undefined;

  let headline: string;
  if (total === 1) headline = `Your link ${parts[0][1]}.`;
  else if (parts.length === 1) headline = `${total === 2 ? "Both" : `All ${count(total)}`} links ${parts[0][2]}.`;
  else {
    const said = parts.map(([n, one, many], i) => `${count(n)}${i === 0 ? (n === 1 ? " link" : " links") : ""} ${n === 1 ? one : many}`);
    headline = `${capital(new Intl.ListFormat("en-IN").format(said))}.`;
  }

  let checked: string | undefined;
  if (summary.fine && summary.oldestFineCheck) {
    const hours = Math.max(1, Math.ceil((now - Date.parse(summary.oldestFineCheck)) / 3_600_000));
    const span = hours === 1 ? "hour" : hours < 48 ? `${hours} hours` : `${Math.floor(hours / 24)} days`;
    checked = `${summary.fine === 1 ? "The fine link was" : "Every fine link was"} checked in the last ${span}.`;
  }
  return { headline, checked };
}

export type Breakdown = "countries" | "devices" | "referrers";

/** How the server stores a click's details, in words people read. Stored labels stay as they are, so old data still reads. */
function readable(kind: Breakdown, label: string) {
  if (kind === "countries") return label === "Local/Dev" ? "A private network" : label;
  if (kind === "referrers") return label === "Direct" ? "Opened directly" : label;
  const [browser, system] = label.split(" / ");
  const known = (name?: string) => (name && name !== "Other" && name !== "Unknown" ? name : undefined);
  const [b, s] = [known(browser), known(system)];
  return b && s ? `${b} on ${s}` : b ?? s ?? "Unknown device";
}

/** A breakdown with readable labels. Labels that read the same are added together ("Unknown" and "Other / Other"). */
export function readableCounts(kind: Breakdown, counts: Record<string, number> = {}) {
  const merged: Record<string, number> = {};
  for (const [label, n] of Object.entries(counts)) {
    const name = readable(kind, label);
    merged[name] = (merged[name] ?? 0) + n;
  }
  return merged;
}

const LEADS: Record<Breakdown, (name: string) => string> = {
  countries: (name) => `from ${name}`,
  devices: (name) => `on ${name}`,
  referrers: (name) => (name === "Opened directly" ? "opened directly" : `through ${name}`),
};

/**
 * "Mostly from India (75%), on Chrome on Android (67%) and through instagram.com (58%)." Each part only if it is
 * more than half of that breakdown's clicks: "mostly" must be true. Undefined when nothing is.
 */
export function mostlyInWords(link: Pick<LinkData, Breakdown>) {
  const parts = (["countries", "devices", "referrers"] as const).flatMap((kind) => {
    const counts = Object.entries(readableCounts(kind, link[kind]));
    const total = counts.reduce((sum, [, n]) => sum + n, 0);
    const [name, n] = counts.sort(([, a], [, b]) => b - a)[0] ?? [];
    return name && n / total > 0.5 ? [`${LEADS[kind](name)} (${Math.round((n / total) * 100)}%)`] : [];
  });
  return parts.length ? `Mostly ${new Intl.ListFormat("en-IN").format(parts)}.` : undefined;
}
