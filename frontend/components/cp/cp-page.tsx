import Link from "next/link";
import { Climb } from "@/components/cp/climb";
import { Roast } from "@/components/cp/roast";
import { Mark } from "@/components/brand/mark";
import type { Schema } from "@/lib/api";
import { inkOn } from "@/lib/colour";
import { contests, headline, num, rows, type Portfolio } from "@/lib/cp";
import { BIO_COLOUR } from "@/components/bio/bio-page";

type Profile = Schema<"ProfileResponse">;

const grouped = (n: number) => n.toLocaleString("en-IN");
const monthYear = (seconds: number) => new Date(seconds * 1000).toLocaleDateString("en-IN", { month: "long", year: "numeric" });
const PLATFORM_NAMES: Record<string, string> = { leetcode: "LeetCode", codeforces: "Codeforces", codechef: "CodeChef", atcoder: "AtCoder", github: "GitHub" };

/** The coloured band at the top: who this is, and the way back to their bio page. Shown while the numbers load too. */
export function CpBand({ profile, username, children }: { profile: Profile; username: string; children: React.ReactNode }) {
  const colour = profile.themeColor || BIO_COLOUR;
  const ink = inkOn(colour);
  return (
    <div style={{ background: colour, color: ink, "--focus": ink } as React.CSSProperties}>
      <div className="mx-auto flex max-w-6xl flex-wrap items-center gap-x-3 gap-y-1 px-5 py-4 sm:px-8">
        {profile.profilePictureUrl && (
          // eslint-disable-next-line @next/next/no-img-element -- stored by an image service, already small
          <img src={profile.profilePictureUrl} alt="" width={40} height={40} className="size-10 rounded-full object-cover" />
        )}
        <p className="font-bold">{profile.name || username}</p>
        <p className="opacity-80">@{username}</p>
        <Link href={`/@${username}`} className="ml-auto py-2 font-semibold underline underline-offset-4">Back to the bio page</Link>
      </div>
      {children}
    </div>
  );
}

export function CpLoading() {
  return (
    <div className="mx-auto max-w-6xl px-5 pt-10 pb-24 sm:px-8 sm:pt-16">
      <p className="text-lg opacity-80">Coding profile</p>
      <p className="display mt-2 text-4xl sm:text-6xl">Fetching the numbers from each platform…</p>
    </div>
  );
}

/** The whole page once the numbers are in: the climb (if there's a Codeforces history), then every platform. */
export function CpPage({ profile, username, portfolio }: { profile: Profile; username: string; portfolio: Portfolio | null }) {
  const history = portfolio ? contests(portfolio) : [];
  const lead = portfolio ? headline(portfolio) : null;
  const table = portfolio ? rows(portfolio) : [];
  const cf = portfolio?.codeforces;
  const lc = portfolio?.leetcode;
  const gh = portfolio?.github;
  const missing = (portfolio?.unavailablePlatforms ?? []).map((key) => PLATFORM_NAMES[key] ?? key);
  const linked = table.length > 0 || Boolean(gh);
  const difficulty = (["easy", "medium", "hard"] as const).map((level) => ({ level, count: num(lc?.[`${level}Solved`]) ?? 0 }));
  const most = Math.max(...difficulty.map((d) => d.count), 1);

  const summary = !portfolio
    ? "The platforms didn't answer in time. Try again in a minute."
    : !linked
      ? `@${username} hasn't linked LeetCode, Codeforces, CodeChef, AtCoder or GitHub yet.`
      : num(cf?.rating) && history.length
        ? `Rated ${num(cf?.rating)} now and ${num(cf?.maxRating) ?? num(cf?.rating)} at best, after ${history.length} rated ${history.length === 1 ? "contest" : "contests"} since ${monthYear(history[0].ratingUpdateTimeSeconds)}.`
        : null;

  return (
    <>
      <CpBand profile={profile} username={username}>
        <div className="mx-auto max-w-6xl px-5 pt-10 sm:px-8 sm:pt-16">
          <p className="text-lg opacity-80">Coding profile</p>
          <h1 className="display mt-2 max-w-4xl text-5xl leading-[0.95] sm:text-7xl">
            {!portfolio ? "The numbers aren't loading" : lead ?? "No coding accounts yet"}
          </h1>
          {summary && <p className="mt-5 max-w-2xl text-lg leading-relaxed opacity-90 sm:text-xl">{summary}</p>}
        </div>
        {history.length > 1 ? <div className="mt-10 sm:mt-12"><Climb history={history} /></div> : <div className="h-16" />}
      </CpBand>

      {linked && (
        <main className="mx-auto grid max-w-6xl gap-14 px-5 py-14 sm:px-8 lg:grid-cols-[minmax(0,1fr)_22rem]">
          <section aria-labelledby="platforms" className="min-w-0">
            <h2 id="platforms" className="text-2xl font-extrabold">Every platform</h2>
            {table.length > 0 && (
              <div className="mt-5 overflow-x-auto">
                <table className="w-full border-collapse text-lg tabular-nums">
                  <thead>
                    <tr className="border-b-2 border-(--ink) text-left text-sm font-semibold text-(--ink-soft)">
                      <th scope="col" className="pb-3">Platform</th>
                      <th scope="col" className="pb-3 text-right">Rating now</th>
                      <th scope="col" className="pb-3 text-right">Best</th>
                      <th scope="col" className="hidden pb-3 pl-6 sm:table-cell">Standing</th>
                      <th scope="col" className="pb-3 text-right">Solved</th>
                    </tr>
                  </thead>
                  <tbody>
                    {table.map((row) => (
                      <tr key={row.platform} className="border-b border-(--line)">
                        <th scope="row" className="py-4 pr-3 text-left">
                          <span className="block font-bold">{row.platform}</span>
                          {row.standing && <span className="block text-base font-normal text-(--ink-soft) sm:hidden">{row.standing}</span>}
                        </th>
                        {[row.now, row.best].map((value, i) => <td key={i} className="py-4 pl-3 text-right">{value ? grouped(value) : <Missing />}</td>)}
                        <td className="hidden py-4 pl-6 sm:table-cell">{row.standing ?? <Missing />}</td>
                        <td className="py-4 text-right">{row.solved ? grouped(row.solved) : <Missing />}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            {gh && (num(gh.publicRepos) || num(gh.followers)) && (
              <p className="mt-6 text-lg">
                <b>GitHub:</b> {grouped(num(gh.publicRepos) ?? 0)} public {num(gh.publicRepos) === 1 ? "repository" : "repositories"}, {grouped(num(gh.followers) ?? 0)} followers.
              </p>
            )}
            {missing.length > 0 && (
              <p className="mt-6 text-(--ink-soft)">{missing.join(" and ")} didn&apos;t answer this time; {missing.length === 1 ? "its" : "their"} numbers will be back on a later visit.</p>
            )}
          </section>

          <div className="flex flex-col gap-10">
            {num(lc?.totalSolved) && (
              <section aria-labelledby="difficulty">
                <h2 id="difficulty" className="text-2xl font-extrabold">LeetCode, by difficulty</h2>
                <dl className="mt-5 grid grid-cols-[4.5rem_minmax(0,1fr)_3rem] items-center gap-x-3 gap-y-3.5 text-lg tabular-nums">
                  {difficulty.map(({ level, count }) => (
                    <div key={level} className="contents">
                      <dt className="capitalize">{level}</dt>
                      <dd className="contents">
                        <span className="h-3.5 rounded-r bg-(--deep) dark:bg-(--safe)" style={{ width: `${(count / most) * 100}%` }} />
                        <span className="text-right">{count}</span>
                      </dd>
                    </div>
                  ))}
                </dl>
              </section>
            )}
            <Roast username={username} />
          </div>
        </main>
      )}

      <footer className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-4 border-t border-(--line) px-5 py-6 text-(--ink-soft) sm:px-8">
        <p>Numbers come from each platform&apos;s public profile.</p>
        <Link href="/register" className="flex items-center gap-2 py-2 font-bold text-(--ink) underline-offset-4 hover:underline"><Mark className="size-6" /> Make your own coding profile</Link>
      </footer>
    </>
  );
}

function Missing() {
  return <span className="text-base text-(--ink-soft)">none</span>;
}
