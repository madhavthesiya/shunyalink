/**
 * The coding profile's numbers, as the portfolio API returns them, and what the page works out from them.
 * The API passes each platform's answer through loosely, so every field is checked before it's shown.
 */

export type Contest = { contestName?: string; ratingUpdateTimeSeconds?: number; oldRating?: number; newRating?: number };
type Platform = Record<string, unknown>;
export type Portfolio = {
  codeforces?: Platform & { ratingHistory?: Contest[] };
  leetcode?: Platform;
  codechef?: Platform;
  atcoder?: Platform;
  github?: Platform;
  unavailablePlatforms?: string[];
};

/** A number the platform really gave, or null ("N/A", "—", 0 ratings and missing fields aren't numbers). */
export function num(value: unknown): number | null {
  return typeof value === "number" && Number.isFinite(value) && value > 0 ? value : null;
}

/**
 * Codeforces' ranks, lowest first, with the colour each layer of the climb gets. Each colour keeps white text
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

export type Climb = ReturnType<typeof climb>;

/**
 * The mountain: the rating line, the filled shape under it, and one layer per rank it reaches.
 * Coordinates are in a width x height box; the top of the box is the next rank (or a little above the best), so
 * the summit still to climb is in the picture.
 */
export function climb(history: { newRating: number }[], width = 1280, height = 420) {
  const ratings = history.map((c) => c.newRating);
  const best = Math.max(...ratings);
  const next = nextRank(ratings[ratings.length - 1]);
  const lo = Math.max(0, Math.floor((Math.min(...ratings) - 150) / 100) * 100);
  // The next rank's line is in the picture when it's within reach (up to 400 above the best)
  const hi = Math.max(best + 60, next ? Math.min(next.gap + ratings[ratings.length - 1], best + 400) + 40 : 0);
  const y = (r: number) => Math.round(((hi - r) / (hi - lo)) * height);
  const x = (i: number) => (ratings.length === 1 ? width / 2 : Math.round((i * width) / (ratings.length - 1)));

  const points = ratings.map((r, i) => ({ x: x(i), y: y(r), rating: r }));
  const line = points.map((p) => `${p.x},${p.y}`).join(" ");
  const layers = CF_RANKS.map((rank, i) => {
    const top = Math.max(y(CF_RANKS[i + 1]?.from ?? Infinity), 0);
    const bottom = Math.min(y(rank.from), height);
    return { name: rank.name, colour: rank.colour, top, height: bottom - top };
  }).filter((layer) => layer.height > 0 && layer.top < height);

  const peak = points[ratings.lastIndexOf(best)];
  const goalRating = next ? ratings[ratings.length - 1] + next.gap : null;
  // The next rank, drawn as a line in the sky, when it fits in the picture
  const goal = next && goalRating !== null && goalRating <= hi ? { name: next.name, rating: goalRating, y: y(goalRating) } : null;
  return { width, height, line, area: `0,${height} ${line} ${width},${height}`, points, layers, peak, last: points[points.length - 1], goal };
}

/** One sentence that leads the page: the most telling thing the numbers say. */
export function headline(portfolio: Portfolio) {
  const cf = num(portfolio.codeforces?.rating);
  if (cf) {
    const next = nextRank(cf);
    return next ? `${next.gap} points from ${next.name}` : `${cfRank(cf).name} on Codeforces`;
  }
  const lc = num(portfolio.leetcode?.totalSolved);
  if (lc) return `${lc.toLocaleString("en-IN")} problems solved on LeetCode`;
  const solved = ["codechef", "atcoder"].reduce((sum, key) => sum + (num(portfolio[key as "codechef"]?.totalSolved) ?? 0), 0);
  if (solved) return `${solved.toLocaleString("en-IN")} problems solved`;
  const repos = num(portfolio.github?.publicRepos);
  if (repos) return `${repos} public repositories on GitHub`;
  return null;
}

export type Row = { platform: string; now: number | null; best: number | null; standing: string | null; solved: number | null };

const words = (text: unknown) => (typeof text === "string" && text.trim() ? text.trim().replace(/\b\w/g, (c) => c.toUpperCase()) : null);
const grouped = (n: number) => n.toLocaleString("en-IN");

/** One row per platform the person linked and that answered, in a fixed order. GitHub has no rating; it's a line of its own. */
export function rows(portfolio: Portfolio): Row[] {
  const { codeforces: cf, leetcode: lc, codechef: cc, atcoder: ac } = portfolio;
  const lcRank = num(lc?.globalRanking);
  const lcStanding = [typeof lc?.badgeName === "string" ? lc.badgeName : null, lcRank ? `rank ${grouped(lcRank)}` : null].filter(Boolean).join(", ");
  const stars = num(cc?.starCount);
  const acRank = typeof ac?.rank === "string" ? ac.rank.replace("Unrated/Gray", "Unrated") : null;
  const all: (Row | null)[] = [
    cf ? { platform: "Codeforces", now: num(cf.rating), best: num(cf.maxRating), standing: words(cf.rank), solved: num(cf.totalSolved) } : null,
    lc ? { platform: "LeetCode", now: num(lc.rating), best: num(lc.maxRating), standing: lcStanding || null, solved: num(lc.totalSolved) } : null,
    cc ? { platform: "CodeChef", now: num(cc.rating), best: num(cc.maxRating), standing: stars ? `${stars} ${stars === 1 ? "star" : "stars"}` : null, solved: num(cc.totalSolved) } : null,
    ac ? { platform: "AtCoder", now: num(ac.rating), best: num(ac.maxRating), standing: acRank, solved: num(ac.totalSolved) } : null,
  ];
  return all.filter((row): row is Row => row !== null);
}
