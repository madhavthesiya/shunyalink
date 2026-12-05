import { Mark } from "@/components/brand/mark";
import type { Schema } from "@/lib/api";
import { inkOn, markOn, PAPER } from "@/lib/colour";
import { checkedAgo } from "@/lib/links";
import { API_URL } from "@/lib/site";

export const BIO_COLOUR = "#0d3b2e";

type Profile = Schema<"ProfileResponse">;
type Link = Schema<"PublicBioLink">;

const PLATFORMS = [
  ["codeforcesUsername", "Codeforces"],
  ["leetcodeUsername", "LeetCode"],
  ["codeChefHandle", "CodeChef"],
  ["atCoderHandle", "AtCoder"],
  ["githubUsername", "GitHub"],
] as const;

/**
 * Someone's public page: a band in their own colour, then their links hung on a chain, the ShunyaLink mark drawn
 * long. Each link says where it goes and when it was last checked. The editor shows this same component as its
 * preview, so it sizes itself by its container, not the window.
 */
export function BioPage({ profile }: { profile: Profile }) {
  const { name, username = "", bioText, profilePictureUrl, links = [] } = profile;
  const colour = profile.themeColor || BIO_COLOUR;
  const ink = inkOn(colour);
  const platforms = PLATFORMS.filter(([key]) => profile[key]).map(([, label]) => label);
  const theme = {
    "--you": colour,
    "--you-ink": ink,
    "--chain-light": markOn(colour, PAPER.light),
    "--chain-dark": markOn(colour, PAPER.dark),
  } as React.CSSProperties;

  return (
    <div style={theme} className="@container min-h-[inherit] bg-background text-foreground [--chain:var(--chain-light)] dark:[--chain:var(--chain-dark)]">
      <div className="min-h-[inherit] @3xl:grid @3xl:grid-cols-[minmax(0,5fr)_minmax(0,6fr)]">
        <header className="relative overflow-hidden bg-(--you) px-6 pt-11 pb-8 text-(--you-ink) [--focus:var(--you-ink)] @3xl:px-12 @3xl:pt-20">
          <Rings />
          <div className="relative @3xl:max-w-md">
            <Avatar picture={profilePictureUrl} name={name || username} />
            {/* Narrow: wraps before the rings in the corner. Wide: the rings move down, out of its way */}
            <h1 className="mt-6 max-w-[calc(100%-9.5rem)] text-[2.75rem] leading-[0.95] font-extrabold tracking-[-0.025em] wrap-anywhere @3xl:max-w-none @3xl:text-6xl">{name || username}</h1>
            <p className="mt-2 text-base">@{username}</p>
            {bioText && <p className="mt-4 max-w-prose text-[1.0625rem] leading-relaxed whitespace-pre-line">{bioText}</p>}
            {platforms.length > 0 && (
              <a href={`/cp/@${username}`} className="group mt-6 flex items-center justify-between gap-3 rounded-xl border border-current/30 bg-current/10 px-4 py-3">
                <span className="flex flex-col">
                  <span className="text-sm">Coding profile</span>
                  <span className="font-bold group-hover:underline group-hover:underline-offset-4">{new Intl.ListFormat("en-IN").format(platforms)}</span>
                </span>
                <svg viewBox="0 0 24 24" className="size-5 shrink-0" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden><path d="m9 6 6 6-6 6" /></svg>
              </a>
            )}
          </div>
        </header>

        <div className="flex flex-col px-3 pt-6 pb-8 @3xl:px-12 @3xl:pt-20">
          <main className="@3xl:max-w-xl">
            <h2 className="sr-only">Links</h2>
            {links.length ? (
              <ul>{links.map((link, i) => <ChainLink key={link.shortId} link={link} first={i === 0} last={i === links.length - 1} />)}</ul>
            ) : (
              <p className="px-3 py-6 text-lg text-muted-foreground">No links here yet.</p>
            )}
          </main>
          <footer className="mx-3 mt-auto pt-12 @3xl:max-w-xl">
            <div className="flex items-start gap-3 border-t pt-5">
              <Mark className="size-8 shrink-0 text-(--chain)" />
              <p className="max-w-md text-sm leading-relaxed text-muted-foreground">
                Every link on this page is checked by ShunyaLink, and checked again every six hours. A link that turns dangerous disappears from here.
              </p>
            </div>
            {/* eslint-disable-next-line @next/next/no-html-link-for-pages -- the preview must not prefetch it */}
            <a href="/" className="mt-3 inline-block py-1 font-bold underline underline-offset-4">Make your own page</a>
          </footer>
        </div>
      </div>
    </div>
  );
}

/**
 * One link of the chain. A ring faces you; above and below it, a link seen edge-on (two rails) joins it to its
 * neighbours. Each row draws its own half of the join, so rows of any height meet.
 */
function ChainLink({ link, first, last }: { link: Link; first: boolean; last: boolean }) {
  const rail = "absolute left-[calc(1.75rem-6.5px)] w-[13px] rounded-full border-[5px] border-(--chain)";
  return (
    <li>
      <a href={`${API_URL}/${link.shortId}`} target="_blank" rel="noopener"
        className={`group relative grid grid-cols-[3.5rem_minmax(0,1fr)] items-center bg-(--row) py-3.5 pr-3 ${first ? "min-h-24 rounded-xl [--row:color-mix(in_oklab,var(--peach)_22%,var(--background))] dark:[--row:var(--wash)]" : "min-h-19 [--row:var(--background)]"}`}>
        <span aria-hidden className="col-start-1 row-start-1 h-[45px] w-[31px] justify-self-center rounded-[50%] border-[5px] border-(--chain)" />
        {!first && <span aria-hidden className={`${rail} top-0 h-[calc(50%-11.5px)] rounded-t-none border-t-0`} />}
        {!last && <span aria-hidden className={`${rail} top-[calc(50%+11.5px)] bottom-0 rounded-b-none border-b-0`} />}
        <span className="col-start-2 row-start-1 flex min-w-0 flex-col">
          <span className={`${first ? "text-[1.3125rem]" : "text-[1.1875rem]"} leading-tight font-bold wrap-anywhere group-hover:underline group-hover:underline-offset-4`}>
            {link.title || link.site || link.shortId}
          </span>
          <span className="mt-0.5 text-sm text-muted-foreground wrap-anywhere">{link.site ?? "Needs a password"}</span>
          {link.checkedAt && (
            <span className="mt-1 inline-flex items-center gap-1.5 text-[0.8125rem] text-safe-ink">
              <svg viewBox="0 0 24 24" className="size-3.5" fill="none" stroke="currentColor" strokeWidth="3" aria-hidden><path d="m5 12 5 5 9-10" /></svg>
              {checkedAgo(link.checkedAt)}
            </span>
          )}
        </span>
      </a>
    </li>
  );
}

function Avatar({ picture, name }: { picture?: string; name: string }) {
  const ring = { boxShadow: "0 0 0 4px var(--you), 0 0 0 6px var(--you-ink)" };
  if (picture) {
    // eslint-disable-next-line @next/next/no-img-element -- stored by an image service, already small
    return <img src={picture} alt="" width={84} height={84} style={ring} className="size-21 rounded-full object-cover" />;
  }
  const initials = name.split(/\s+/).filter(Boolean).slice(0, 2).map((word) => word[0]).join("").toUpperCase();
  return <div aria-hidden style={ring} className="flex size-21 items-center justify-center rounded-full bg-peach text-[2rem] font-extrabold text-peach-ink">{initials}</div>;
}

/** The mark's two rings, drawn big and cropped by the band's corner: top right on a phone, bottom right beside the links. */
function Rings() {
  return (
    <svg viewBox="0 0 300 300" aria-hidden className="absolute -top-12 -right-30 size-75 @3xl:top-auto @3xl:-right-28 @3xl:-bottom-28 @3xl:size-[28rem]">
      <ellipse cx="110" cy="150" rx="78" ry="118" fill="none" stroke="var(--peach)" strokeWidth="26" />
      <ellipse cx="190" cy="150" rx="78" ry="118" fill="none" stroke="currentColor" strokeOpacity="0.22" strokeWidth="26" />
    </svg>
  );
}
