import Link from "next/link";
import { ArrowUpRight } from "lucide-react";
import { Avatar, BIO_COLOUR } from "@/components/bio/bio-page";
import { Mark } from "@/components/brand/mark";
import { Wordmark } from "@/components/brand/wordmark";
import { Heatmap } from "@/components/cp/heatmap";
import { ProfileActions } from "@/components/cp/profile-actions";
import { RatingChart } from "@/components/cp/rating-chart";
import { Roast } from "@/components/cp/roast";
import type { Schema } from "@/lib/api";
import { inkOn } from "@/lib/colour";
import { cfRank, contributionParts, contributions, nextRank, num, practice, ratingSeries, rows, strongestTopics, tiles, type Portfolio } from "@/lib/cp";
import { checkedAgo } from "@/lib/links";
import { API_URL, SITE_URL } from "@/lib/site";

type Profile = Schema<"ProfileResponse">;

const grouped = (n: number) => n.toLocaleString("en-IN");
const inDays = (n: number) => `${grouped(n)} ${n === 1 ? "day" : "days"}`;
/** A count the platform gave, 0 included; null if it gave none. */
const count = (value: unknown) => (typeof value === "number" && Number.isInteger(value) && value >= 0 ? value : null);
const card = "rounded-2xl border border-(--line) bg-(--card) p-5";
const PLATFORM_NAMES: Record<string, string> = { leetcode: "LeetCode", codeforces: "Codeforces", codechef: "CodeChef", atcoder: "AtCoder", github: "GitHub" };

/** Each linked account, and where its public profile is. Handles are typed by the person, so they're escaped. */
const ACCOUNTS = [
  { key: "codeforcesUsername", name: "Codeforces", url: (h: string) => `https://codeforces.com/profile/${h}` },
  { key: "leetcodeUsername", name: "LeetCode", url: (h: string) => `https://leetcode.com/u/${h}/` },
  { key: "codeChefHandle", name: "CodeChef", url: (h: string) => `https://www.codechef.com/users/${h}` },
  { key: "atCoderHandle", name: "AtCoder", url: (h: string) => `https://atcoder.jp/users/${h}` },
  { key: "githubUsername", name: "GitHub", url: (h: string) => `https://github.com/${h}` },
] as const;

/**
 * The page around the numbers, laid out like the coding portfolios people already know: who it is on the left, the
 * numbers on the right. The header and the card come from the profile alone, so they show at once; the numbers,
 * which take a few seconds to gather from the platforms, stream into `children`.
 */
export function CpFrame({ profile, username, children }: { profile: Profile; username: string; children: React.ReactNode }) {
  const colour = profile.themeColor || BIO_COLOUR;
  const ink = inkOn(colour);
  const shown = profile.name || username;
  return (
    <div className="min-h-dvh bg-[#f4f7f5] dark:bg-(--paper)">
      <header style={{ background: colour, color: ink, "--focus": ink } as React.CSSProperties}>
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-3 px-4 py-3 sm:px-6">
          <Wordmark />
          <ProfileActions url={`${SITE_URL}/cp/@${username}`} title={`${shown}, coding profile | ShunyaLink`} />
        </div>
      </header>

      {/* On a phone: who it is, the numbers, then their links. On a computer the links go under the card, beside the numbers */}
      <div className="mx-auto grid max-w-7xl items-start gap-5 px-4 py-5 sm:px-6 sm:py-6 lg:grid-cols-[19rem_minmax(0,1fr)] lg:grid-rows-[auto_1fr]">
        <ProfileCard profile={profile} username={username} colour={colour} />
        <main className="flex min-w-0 flex-col gap-5 lg:col-start-2 lg:row-span-2 lg:row-start-1">{children}</main>
        <BioLinks links={profile.links ?? []} />
      </div>

      <footer className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4 px-4 pt-2 pb-8 text-(--ink-soft) sm:px-6">
        <p>Numbers come from each platform&apos;s public profile.</p>
        <Link href="/register" className="flex items-center gap-2 py-2 font-bold text-(--ink) underline-offset-4 hover:underline"><Mark className="size-6" /> Make your own coding profile</Link>
      </footer>
    </div>
  );
}

function ProfileCard({ profile, username, colour }: { profile: Profile; username: string; colour: string }) {
  const shown = profile.name || username;
  const accounts = ACCOUNTS.flatMap(({ key, name, url }) => {
    const handle = profile[key]?.trim();
    return handle ? [{ name, handle, href: url(encodeURIComponent(handle)) }] : [];
  });
  return (
    <aside
      style={{ "--you": colour, "--you-ink": inkOn(colour) } as React.CSSProperties}
      className={`${card} flex flex-col gap-5 p-6 lg:col-start-1 lg:row-start-1`}
    >
      <div className="flex flex-col items-center gap-1 text-center">
        <Avatar picture={profile.profilePictureUrl} name={shown} />
        <h1 className="mt-4 text-[1.75rem] leading-tight font-extrabold wrap-anywhere">{shown}</h1>
        <p className="text-(--ink-soft)">@{username}</p>
        {profile.bioText && <p className="mt-2 leading-relaxed whitespace-pre-line">{profile.bioText}</p>}
        <Link href={`/@${username}`} className="mt-2 py-1 font-semibold underline underline-offset-4">Back to the bio page</Link>
      </div>

      {accounts.length > 0 && (
        <section aria-labelledby="accounts-title" className="border-t border-(--line) pt-4">
          <h2 id="accounts-title" className="font-bold">Platforms</h2>
          <ul className="mt-1">
            {accounts.map((account) => (
              <li key={account.name}>
                <a href={account.href} target="_blank" rel="noopener noreferrer" className="group -mx-2 flex min-h-11 items-center gap-2 rounded-lg px-2 hover:bg-(--wash)">
                  <span className="flex-1 font-semibold">{account.name}</span>
                  <span className="max-w-[9rem] truncate text-sm text-(--ink-soft)">{account.handle}</span>
                  <ArrowUpRight aria-hidden className="size-4 shrink-0 text-(--ink-soft)" />
                  <span className="sr-only"> (opens {account.name} in a new tab)</span>
                </a>
              </li>
            ))}
          </ul>
        </section>
      )}
    </aside>
  );
}

/** Their links from the bio page, each with where it goes and when it was last checked. */
function BioLinks({ links }: { links: Schema<"PublicBioLink">[] }) {
  if (links.length === 0) return null;
  return (
    <section aria-labelledby="links-title" className={`${card} lg:col-start-1 lg:row-start-2`}>
      <h2 id="links-title" className="font-bold">Links</h2>
      <ul className="mt-2 flex flex-col gap-2">
        {links.map((link) => (
          <li key={link.shortId}>
            <a href={`${API_URL}/${link.shortId}`} target="_blank" rel="noopener" className="group block rounded-xl border border-(--line) px-3 py-2 hover:bg-(--wash)">
              <span className="block font-semibold wrap-anywhere group-hover:underline group-hover:underline-offset-4">{link.title || link.site || link.shortId}</span>
              <span className="flex flex-wrap items-center gap-x-2 text-sm text-(--ink-soft)">
                <span className="wrap-anywhere">{link.site ?? "Needs a password"}</span>
                {link.checkedAt && (
                  <span className="inline-flex items-center gap-1 text-(--safe-ink)">
                    <svg viewBox="0 0 24 24" className="size-3.5" fill="none" stroke="currentColor" strokeWidth="3" aria-hidden><path d="m5 12 5 5 9-10" /></svg>
                    {checkedAgo(link.checkedAt)}
                  </span>
                )}
              </span>
            </a>
          </li>
        ))}
      </ul>
    </section>
  );
}

/** While the platforms answer: the shapes of what's coming, and words saying what's happening. */
export function CpLoading() {
  return (
    <>
      <p className={`${card} text-lg`} role="status">Fetching the numbers from each platform…</p>
      <div aria-hidden className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        {[0, 1, 2, 3].map((i) => <div key={i} className={`${card} h-28 motion-safe:animate-pulse`} />)}
      </div>
      <div aria-hidden className={`${card} h-48 motion-safe:animate-pulse`} />
    </>
  );
}

/** The numbers, once they're in. A card shows only when a platform gave it something real to show. */
export function CpNumbers({ username, portfolio, today = new Date() }: { username: string; portfolio: Portfolio | null; today?: Date }) {
  if (!portfolio) {
    return (
      <section className={card}>
        <h2 className="text-2xl font-extrabold">The numbers aren&apos;t loading</h2>
        <p className="mt-2 text-lg text-(--ink-soft)">The platforms didn&apos;t answer in time. Try again in a minute.</p>
      </section>
    );
  }

  const table = rows(portfolio);
  const gh = portfolio.github;
  const lc = portfolio.leetcode;
  const unavailable = new Set(portfolio.unavailablePlatforms ?? []);
  // GitHub was asked if it answered or is listed as not answering: either way the card is shown and says which.
  const ghAsked = Boolean(gh) || unavailable.has("github");
  // Unlike ratings, 0 repositories and 0 followers are real answers.
  const ghRepos = count(gh?.publicRepos);
  const ghFollowers = count(gh?.followers);
  // With its contribution calendar, GitHub gets a full-width card: a year of squares doesn't fit the side column
  const ghYear = ghRepos !== null && ghFollowers !== null && !gh?.error ? contributions(portfolio, today) : null;
  if (table.length === 0 && !ghAsked) {
    return (
      <section className={card}>
        <h2 className="text-2xl font-extrabold">No coding accounts yet</h2>
        <p className="mt-2 text-lg text-(--ink-soft)">@{username} hasn&apos;t linked LeetCode, Codeforces, CodeChef, AtCoder or GitHub yet.</p>
      </section>
    );
  }

  // A platform that didn't answer and has no row or card of its own to say so
  const silent = [...unavailable].filter((key) => key !== "github" && !table.some((row) => row.key === key)).map((key) => PLATFORM_NAMES[key] ?? key);
  const year = practice(portfolio, today);
  const sources = [portfolio.codeforces?.activity && "Codeforces", lc?.activity && "LeetCode"].filter(Boolean).join(" and ");
  const series = ratingSeries(portfolio);
  const topics = strongestTopics(portfolio);
  const difficulty = (["easy", "medium", "hard"] as const).map((level) => ({ level, count: num(lc?.[`${level}Solved`]) ?? 0 }));
  const lcSolved = num(lc?.totalSolved);
  const numbers = tiles(portfolio, year);

  return (
    <>
      {numbers.length > 0 && (
        <dl className="grid grid-cols-2 gap-4 xl:grid-cols-4">
          {numbers.map((tile) => (
            <div key={tile.label} className={`${card} flex flex-col`}>
              <dt className="text-(--ink-soft)">{tile.label}</dt>
              <dd className="mt-1 text-[2.25rem] leading-none font-extrabold tabular-nums sm:text-[2.5rem]">{tile.value}</dd>
              <dd className="mt-2 text-sm text-(--ink-soft)">{tile.note}</dd>
            </div>
          ))}
        </dl>
      )}

      {year && <Heatmap year={year} sources={`From ${sources} submissions`} />}

      {(series.length > 0 || table.length > 0) && (
        <div className="flex flex-wrap gap-5">
          {series.length > 0 && <RatingChart series={series} />}
          {table.length > 0 && (
            <section aria-labelledby="rankings-title" className={`${card} min-w-0 flex-[1_1_17rem]`}>
              <h2 id="rankings-title" className="text-lg font-bold">Contest ratings</h2>
              <ul className="mt-1">
                {table.map((row) => {
                  const missing = unavailable.has(row.key);
                  const next = row.key === "codeforces" && row.now ? nextRank(row.now) : null;
                  const rank = row.key === "codeforces" && row.now ? cfRank(row.now) : null;
                  return (
                    <li key={row.key} aria-label={row.platform} className="border-b border-(--line) py-3 last:border-0">
                      <div className="flex items-center justify-between gap-3">
                        <div className="min-w-0">
                          <p className="font-bold">{row.platform}</p>
                          <p className="text-sm font-semibold text-(--ink-soft)">
                            {missing ? "Didn't answer this time" : row.standing ?? (row.now ? "Rated" : "No rated contests yet")}
                          </p>
                        </div>
                        <div className="shrink-0 text-right tabular-nums">
                          <p className="text-2xl leading-tight font-extrabold">{missing ? "–" : row.now ?? "Unrated"}</p>
                          <p className="text-sm text-(--ink-soft)">{missing ? "Back on a later visit" : row.best ? `best ${row.best}` : ""}</p>
                        </div>
                      </div>
                      {next && rank && row.now && (
                        <div className="mt-2">
                          <div className="h-1.5 overflow-hidden rounded-full bg-(--wash)" aria-hidden>
                            <div className="h-full rounded-full" style={{ width: `${((row.now - rank.from) / (row.now + next.gap - rank.from)) * 100}%`, background: rank.colour }} />
                          </div>
                          <p className="mt-1 text-sm text-(--ink-soft)">{next.gap} points from {next.name}</p>
                        </div>
                      )}
                    </li>
                  );
                })}
              </ul>
            </section>
          )}
        </div>
      )}

      <div className="flex flex-wrap gap-5">
        {lcSolved && (
          <section aria-labelledby="difficulty-title" className={`${card} flex-[1_1_17rem]`}>
            <h2 id="difficulty-title" className="text-lg font-bold">LeetCode problems</h2>
            <Difficulty total={lcSolved} parts={difficulty} />
          </section>
        )}
        {topics.length > 0 && (
          <section aria-labelledby="topics-title" className={`${card} flex-[1_1_17rem]`}>
            <h2 id="topics-title" className="text-lg font-bold">Strongest topics</h2>
            <p className="text-sm text-(--ink-soft)">Problems solved, {sources || "every platform"} together</p>
            <dl className="mt-3 flex flex-col gap-2.5 tabular-nums">
              {topics.map((topic) => (
                <div key={topic.name} className="grid grid-cols-[minmax(0,1fr)_auto] gap-x-3 gap-y-1">
                  <dt>{topic.name}</dt>
                  <dd className="text-right font-semibold">{grouped(topic.solved)}</dd>
                  <dd aria-hidden className="col-span-2 h-2 rounded-full bg-(--wash)">
                    <span className="block h-full rounded-full bg-(--deep) dark:bg-(--safe)" style={{ width: `${(topic.solved / topics[0].solved) * 100}%` }} />
                  </dd>
                </div>
              ))}
            </dl>
          </section>
        )}
        <div className="flex flex-[1_1_16rem] flex-col gap-5">
          {ghAsked && !ghYear && (
            <section aria-labelledby="github-title" className={card}>
              <h2 id="github-title" className="text-lg font-bold">GitHub</h2>
              {gh?.error ? (
                <p className="mt-2 text-(--ink-soft)">GitHub has no account with this name. The handle on the profile may be misspelt.</p>
              ) : ghRepos === null || ghFollowers === null ? (
                <p className="mt-2 text-(--ink-soft)">GitHub didn&apos;t answer this time.</p>
              ) : (
                <>
                  <dl className="mt-2 flex gap-8">
                    {([["public repositories", ghRepos], ["followers", ghFollowers]] as const).map(([label, n]) => (
                      <div key={label} className="flex flex-col">
                        <dt className="text-sm text-(--ink-soft)">{label}</dt>
                        <dd className="order-first text-[1.75rem] leading-tight font-extrabold tabular-nums">{grouped(n)}</dd>
                      </div>
                    ))}
                  </dl>
                  {gh?.contributionsUnavailable === true && (
                    <p className="mt-3 text-sm text-(--ink-soft)">Contributions didn&apos;t load this time.</p>
                  )}
                </>
              )}
            </section>
          )}
          <Roast username={username} />
        </div>
      </div>
      {ghYear && ghRepos !== null && ghFollowers !== null && (
        <section aria-labelledby="github-title" className={card}>
          <h2 id="github-title" className="text-lg font-bold">GitHub</h2>
          <dl className="mt-2 flex flex-wrap gap-x-10 gap-y-4">
            {([
              ["public repositories", grouped(ghRepos)],
              ["followers", grouped(ghFollowers)],
              ["longest streak", inDays(ghYear.longest)],
              ["current streak", inDays(ghYear.current)],
            ] as const).map(([label, value]) => (
              <div key={label} className="flex flex-col">
                <dt className="text-sm text-(--ink-soft)">{label}</dt>
                <dd className="order-first text-[1.75rem] leading-tight font-extrabold tabular-nums">{value}</dd>
              </div>
            ))}
          </dl>
          <Heatmap year={ghYear} unit="contribution" id="github-calendar-title" framed={false}
            sources={contributionParts(portfolio) ?? "From GitHub's contribution calendar"} />
        </section>
      )}
      {silent.length > 0 && <p className="text-(--ink-soft)">{silent.join(" and ")} didn&apos;t answer this time.</p>}
    </>
  );
}

const LEVELS = {
  easy: { label: "Easy", colour: "var(--safe)" },
  medium: { label: "Medium", colour: "var(--checking-ink)" },
  hard: { label: "Hard", colour: "var(--blocked-ink)" },
};

/** A ring split by difficulty, with the numbers beside it, so the colours are never the only way to read it. */
function Difficulty({ total, parts }: { total: number; parts: { level: keyof typeof LEVELS; count: number }[] }) {
  const r = 52;
  const round = 2 * Math.PI * r;
  const sum = parts.reduce((a, p) => a + p.count, 0) || 1;
  // Each arc starts where the ones before it end, less a small gap so they read as separate pieces
  const arcs = parts.filter((p) => p.count > 0).map((p, i, shown) => ({
    level: p.level,
    length: (p.count / sum) * round,
    start: (shown.slice(0, i).reduce((a, q) => a + q.count, 0) / sum) * round,
  }));
  return (
    <div className="mt-3 flex flex-wrap items-center gap-5">
      <svg viewBox="0 0 130 130" className="size-32 shrink-0" role="img" aria-label={`${grouped(total)} LeetCode problems: ${parts.map((p) => `${p.count} ${p.level}`).join(", ")}`}>
        <circle cx="65" cy="65" r={r} fill="none" stroke="var(--wash)" strokeWidth="12" />
        {arcs.map((arc) => (
          <circle key={arc.level} cx="65" cy="65" r={r} fill="none" stroke={LEVELS[arc.level].colour} strokeWidth="12"
            strokeDasharray={`${Math.max(arc.length - 3, 1)} ${round}`} strokeDashoffset={-arc.start} transform="rotate(-90 65 65)" />
        ))}
        <text x="65" y="67" textAnchor="middle" className="fill-(--ink) text-[28px] font-extrabold">{grouped(total)}</text>
        <text x="65" y="87" textAnchor="middle" className="fill-(--ink-soft) text-[13px]">solved</text>
      </svg>
      <dl className="flex min-w-36 flex-1 flex-col gap-2 tabular-nums">
        {parts.map((p) => (
          <div key={p.level} className="flex items-center gap-2 rounded-lg bg-(--wash) px-3 py-1.5">
            <span aria-hidden className="size-2.5 rounded-sm" style={{ background: LEVELS[p.level].colour }} />
            <dt className="flex-1">{LEVELS[p.level].label}</dt>
            <dd className="font-bold">{p.count}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}
