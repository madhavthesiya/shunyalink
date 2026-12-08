import { shortDay } from "@/lib/links";

/**
 * The coding profile's numbers, as the portfolio API returns them, and what the page works out from them.
 * The API passes each platform's answer through loosely, so every field is checked before it's shown.
 */

export type Contest = { contestName?: string; ratingUpdateTimeSeconds?: number; oldRating?: number; newRating?: number };
type Platform = Record<string, unknown>;
/** Submissions per day, "2026-12-08" to a count, for the past year (UTC days). */
type Activity = Record<string, number>;
/** Problems solved per topic, the platform's own tag names. */
type Topics = Record<string, number>;
type LeetCodeContest = { contestName?: string; time?: number; rating?: number };
/** GitHub's past year, as its profile page counts it; private is what it adds from private repositories, if shown. */
type Contributions = {
  total?: number; commits?: number; pullRequests?: number; issues?: number; reviews?: number; private?: number; calendar?: Activity;
};
export type Portfolio = {
  codeforces?: Platform & { ratingHistory?: Contest[]; activity?: Activity; topics?: Topics };
  leetcode?: Platform & { ratingHistory?: LeetCodeContest[]; activity?: Activity; topics?: Topics };
  codechef?: Platform;
  atcoder?: Platform;
  github?: Platform & { contributions?: Contributions };
  unavailablePlatforms?: string[];
};

/** A number the platform really gave, or null ("N/A", "—", 0 ratings and missing fields aren't numbers). */
export function num(value: unknown): number | null {
  return typeof value === "number" && Number.isFinite(value) && value > 0 ? value : null;
}

/**
 * Codeforces' ranks, lowest first, with the colour of each rank's band on the rating chart. Each colour keeps white text
 * at 4.5:1 or more, and differs in lightness from its neighbours, not only in hue.
 */
export const CF_RANKS = [
  { name: "Newbie", from: 0, colour: "#5d7469" },
  { name: "Pupil", from: 1200, colour: "#3a7d4f" },
  { name: "Specialist", from: 1400, colour: "#2f7d77" },
  { name: "Expert", from: 1600, colour: "#4a5fb0" },
  { name: "Candidate Master", from: 1900, colour: "#7d55a8" },
  { name: "Master", from: 2100, colour: "#94650f" },
  { name: "International Master", from: 2300, colour: "#7f5410" },
  { name: "Grandmaster", from: 2400, colour: "#b23a1c" },
  { name: "International Grandmaster", from: 2600, colour: "#962f16" },
  { name: "Legendary Grandmaster", from: 3000, colour: "#7a2210" },
] as const;

export function cfRank(rating: number) {
  return [...CF_RANKS].reverse().find((rank) => rating >= rank.from)!;
}

/** The next rank up and how far away it is, or null at the top. */
export function nextRank(rating: number) {
  const next = CF_RANKS.find((rank) => rank.from > rating);
  return next ? { name: next.name, gap: next.from - rating } : null;
}

export type Rated = { contestName?: string; ratingUpdateTimeSeconds: number; oldRating: number; newRating: number };

/** The rated contests, oldest first; entries missing a number are left out. */
export function contests(portfolio: Portfolio): Rated[] {
  return (portfolio.codeforces?.ratingHistory ?? [])
    .filter((c): c is Rated => [c.newRating, c.oldRating, c.ratingUpdateTimeSeconds].every((n) => typeof n === "number"))
    .sort((a, b) => a.ratingUpdateTimeSeconds - b.ratingUpdateTimeSeconds);
}

export type Row = { key: "codeforces" | "leetcode" | "codechef" | "atcoder"; platform: string; now: number | null; best: number | null; standing: string | null; solved: number | null };

const words = (text: unknown) => (typeof text === "string" && text.trim() ? text.trim().replace(/\b\w/g, (c) => c.toUpperCase()) : null);
const grouped = (n: number) => n.toLocaleString("en-IN");

/** One row per platform the person linked and that answered, in a fixed order. GitHub has no rating; it's a line of its own. */
export function rows(portfolio: Portfolio): Row[] {
  const { codeforces: cf, leetcode: lc, codechef: cc, atcoder: ac } = portfolio;
  const lcRank = num(lc?.globalRanking);
  const lcStanding = [typeof lc?.badgeName === "string" ? lc.badgeName : null, lcRank ? `rank ${grouped(lcRank)}` : null].filter(Boolean).join(", ");
  const stars = num(cc?.starCount);
  // While CodeChef refuses us, the server sends the last numbers it read, with the time it read them
  const asOf = typeof cc?.asOf === "string" && /^\d{4}-\d{2}-\d{2}/.test(cc.asOf) ? shortDay(cc.asOf.slice(0, 10)) : null;
  const ccStanding = [stars ? `${stars} ${stars === 1 ? "star" : "stars"}` : null, asOf ? `as of ${asOf}` : null].filter(Boolean).join(", ");
  const acRank = typeof ac?.rank === "string" ? ac.rank.replace("Unrated/Gray", "Unrated") : null;
  const all: (Row | null)[] = [
    cf ? { key: "codeforces", platform: "Codeforces", now: num(cf.rating), best: num(cf.maxRating), standing: words(cf.rank), solved: num(cf.totalSolved) } : null,
    lc ? { key: "leetcode", platform: "LeetCode", now: num(lc.rating), best: num(lc.maxRating), standing: lcStanding || null, solved: num(lc.totalSolved) } : null,
    cc ? { key: "codechef", platform: "CodeChef", now: num(cc.rating), best: num(cc.maxRating), standing: ccStanding ? ccStanding[0].toUpperCase() + ccStanding.slice(1) : null, solved: num(cc.totalSolved) } : null,
    ac ? { key: "atcoder", platform: "AtCoder", now: num(ac.rating), best: num(ac.maxRating), standing: acRank, solved: num(ac.totalSolved) } : null,
  ];
  return all.filter((row): row is Row => row !== null);
}

export type Point = { name?: string; time: number; rating: number };
export type Series = { platform: "Codeforces" | "LeetCode"; points: Point[] };

/** A rating line per platform that has one: two or more complete contests, oldest first. */
export function ratingSeries(portfolio: Portfolio): Series[] {
  const cf = contests(portfolio).map((c) => ({ name: c.contestName, time: c.ratingUpdateTimeSeconds, rating: c.newRating }));
  const lc = (portfolio.leetcode?.ratingHistory ?? [])
    .filter((c): c is LeetCodeContest & { time: number; rating: number } => typeof c.time === "number" && typeof c.rating === "number")
    .map((c) => ({ name: c.contestName, time: c.time, rating: c.rating }))
    .sort((a, b) => a.time - b.time);
  const all: Series[] = [{ platform: "Codeforces", points: cf }, { platform: "LeetCode", points: lc }];
  return all.filter((series) => series.points.length > 1);
}

/** The chart's frame: round hundreds a little beyond the ratings, and a line every 50, 100, 200… so there are at most five. */
export function scale(ratings: number[]) {
  const lo = Math.max(0, Math.floor((Math.min(...ratings) - 60) / 100) * 100);
  const hi = Math.ceil((Math.max(...ratings) + 60) / 100) * 100;
  const step = [50, 100, 200, 250, 500, 1000].find((s) => (hi - lo) / s <= 5) ?? 1000;
  const ticks: number[] = [];
  for (let t = Math.ceil(lo / step) * step; t <= hi; t += step) ticks.push(t);
  return { lo, hi, ticks };
}

/** One square of the heatmap; count is null for the days before the year began, drawn blank. */
export type Day = { date: string; count: number | null };
export type Practice = { total: number; activeDays: number; most: number; current: number; longest: number; weeks: Day[][] };

const DAY = 86_400_000;
const isoDay = (ms: number) => new Date(ms).toISOString().slice(0, 10);

/**
 * The past year of submissions on Codeforces and LeetCode together, as the heatmap and the streaks need them.
 * Days are UTC days, as both platforms count them. Null when neither platform sent its activity.
 */
export function practice(portfolio: Portfolio, today: Date): Practice | null {
  const counts = tally([portfolio.codeforces?.activity, portfolio.leetcode?.activity]);
  return counts.size === 0 ? null : pastYear(counts, today);
}

/**
 * The past year of GitHub contributions, drawn like practice. Null when GitHub didn't send them (no token, or the call
 * failed). A year with none is still a year: it's shown as one.
 */
export function contributions(portfolio: Portfolio, today: Date): Practice | null {
  const c = portfolio.github?.contributions;
  if (!c || typeof c !== "object" || typeof c.calendar !== "object" || c.calendar === null) return null;
  const year = pastYear(tally([c.calendar]), today);
  // GitHub's own total, so the number matches the one on its profile page
  return typeof c.total === "number" && c.total >= 0 ? { ...year, total: c.total } : year;
}

/** "120 commits, 8 pull requests and 2 reviews, and 40 in private repositories": what the total is made of. */
export function contributionParts(portfolio: Portfolio): string | null {
  const c = portfolio.github?.contributions;
  if (!c) return null;
  const counted = (n: unknown, one: string, many: string) => (num(n) ? `${grouped(n as number)} ${n === 1 ? one : many}` : null);
  const parts = [
    counted(c.commits, "commit", "commits"),
    counted(c.pullRequests, "pull request", "pull requests"),
    counted(c.issues, "issue", "issues"),
    counted(c.reviews, "review", "reviews"),
  ].filter((part): part is string => part !== null);
  const listed = parts.length > 1 ? `${parts.slice(0, -1).join(", ")} and ${parts[parts.length - 1]}` : parts[0] ?? null;
  const hidden = num(c.private) ? `${grouped(c.private!)} in private repositories` : null;
  return [listed, hidden].filter(Boolean).join(", and ") || null;
}

function tally(activities: (Activity | undefined)[]) {
  const counts = new Map<string, number>();
  for (const activity of activities) {
    for (const [date, n] of Object.entries(activity ?? {})) {
      if (typeof n === "number" && n > 0) counts.set(date, (counts.get(date) ?? 0) + n);
    }
  }
  return counts;
}

function pastYear(counts: Map<string, number>, today: Date): Practice {
  const end = Date.UTC(today.getUTCFullYear(), today.getUTCMonth(), today.getUTCDate());
  const start = end - 364 * DAY;
  const year: number[] = [];
  for (let t = start; t <= end; t += DAY) year.push(counts.get(isoDay(t)) ?? 0);

  let longest = 0;
  let run = 0;
  for (const n of year) {
    run = n ? run + 1 : 0;
    longest = Math.max(longest, run);
  }
  // A streak is still going if today or yesterday had practice: today isn't over yet
  let current = 0;
  for (let i = year.length - (year[year.length - 1] ? 1 : 2); i >= 0 && year[i]; i--) current++;

  const weeks: Day[][] = [];
  for (let t = start - new Date(start).getUTCDay() * DAY; t <= end; t += DAY) {
    if (new Date(t).getUTCDay() === 0) weeks.push([]);
    weeks[weeks.length - 1].push({ date: isoDay(t), count: t < start ? null : counts.get(isoDay(t)) ?? 0 });
  }

  return {
    total: year.reduce((sum, n) => sum + n, 0),
    activeDays: year.filter(Boolean).length,
    most: Math.max(...year),
    current,
    longest,
    weeks,
  };
}

/** How dark a day's square is: 0 for none, then four steps up to the busiest day. */
export function level(count: number, most: number) {
  return count <= 0 ? 0 : Math.min(4, Math.ceil((count / most) * 4));
}

/** Codeforces tags, renamed to the name LeetCode uses for the same topic, so the two add up. */
const CF_TOPICS: Record<string, string> = {
  dp: "dynamic programming",
  "dfs and similar": "depth-first search",
  graphs: "graph",
  trees: "tree",
  sortings: "sorting",
  strings: "string",
  bitmasks: "bit manipulation",
};

/** The topics with the most problems solved, both platforms added together, names in sentence case. */
export function strongestTopics(portfolio: Portfolio, limit = 8) {
  const solved = new Map<string, number>();
  const add = (topics: Topics | undefined, rename: (tag: string) => string) => {
    for (const [tag, n] of Object.entries(topics ?? {})) {
      if (typeof n !== "number" || n <= 0) continue;
      const name = rename(tag.toLowerCase());
      solved.set(name, (solved.get(name) ?? 0) + n);
    }
  };
  add(portfolio.codeforces?.topics, (tag) => CF_TOPICS[tag] ?? tag);
  add(portfolio.leetcode?.topics, (tag) => tag);
  return [...solved]
    .sort(([a, x], [b, y]) => y - x || a.localeCompare(b))
    .slice(0, limit)
    .map(([name, n]) => ({ name: name.charAt(0).toUpperCase() + name.slice(1), solved: n }));
}

export type Tile = { label: string; value: string; note: string };

const days = (n: number) => `${grouped(n)} ${n === 1 ? "day" : "days"}`;

/** The four numbers across the top. A tile is left out when no platform gave its number. */
export function tiles(portfolio: Portfolio, year: Practice | null): Tile[] {
  const solved = rows(portfolio).filter((row) => row.solved);
  const contested = [
    { platform: "Codeforces", n: contests(portfolio).length },
    { platform: "LeetCode", n: num(portfolio.leetcode?.contests) ?? 0 },
  ].filter((c) => c.n > 0);
  const sum = (ns: number[]) => grouped(ns.reduce((a, b) => a + b, 0));
  const all: (Tile | null)[] = [
    solved.length ? { label: "Problems solved", value: sum(solved.map((r) => r.solved!)), note: solved.map((r) => `${r.platform} ${grouped(r.solved!)}`).join(", ") } : null,
    contested.length ? { label: "Contests", value: sum(contested.map((c) => c.n)), note: contested.map((c) => `${c.platform} ${grouped(c.n)}`).join(", ") } : null,
    year ? { label: "Active days", value: grouped(year.activeDays), note: "In the past year" } : null,
    year?.longest ? { label: "Longest streak", value: days(year.longest), note: year.current ? `${days(year.current)} going now` : "None going now" } : null,
  ];
  return all.filter((tile): tile is Tile => tile !== null);
}
