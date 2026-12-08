import { Mark } from "@/components/brand/mark";
import { SharePage } from "@/components/bio/share-page";
import type { Schema } from "@/lib/api";
import { inkOn } from "@/lib/colour";
import { checkedAgo } from "@/lib/links";
import { API_URL, SITE_URL } from "@/lib/site";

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
 * Someone's public page, laid out the way bio pages usually are: one column on their own colour, their links as big
 * buttons. What's ours: each link says where it goes and when ShunyaLink last checked it, and the two rings of the
 * mark sit in the corner. The editor shows this same component as its preview, so it sizes itself by its container.
 * The link cards stay light in both themes: they sit on the person's colour, not on the page.
 */
export function BioPage({ profile }: { profile: Profile }) {
  const { name, username = "", bioText, profilePictureUrl, links = [] } = profile;
  const colour = profile.themeColor || BIO_COLOUR;
  const platforms = PLATFORMS.filter(([key]) => profile[key]).map(([, label]) => label);
  const shown = name || username;
  const theme = { "--you": colour, "--you-ink": inkOn(colour) } as React.CSSProperties;

  return (
    <div style={theme} className="@container relative min-h-[inherit] overflow-hidden bg-(--you) text-(--you-ink) [--focus:var(--you-ink)]">
      <Rings />
      <div aria-hidden className="absolute top-12 right-12 hidden flex-col items-center gap-2 text-sm @5xl:flex">
        {/* eslint-disable-next-line @next/next/no-img-element -- drawn by the API; nothing to optimise */}
        <img src={`${API_URL}/api/v1/url/qr/page/${username}?size=240`} alt="" width={120} height={120} className="size-30 rounded-lg bg-white p-1.5" />
        Open on your phone
      </div>

      <div className="relative mx-auto flex max-w-xl flex-col items-center px-4 pt-5 pb-10 text-center @lg:px-6">
        <div className="flex self-stretch justify-end">
          <SharePage url={`${SITE_URL}/@${username}`} title={`${shown} | ShunyaLink`} />
        </div>
        <Avatar picture={profilePictureUrl} name={shown} />
        <h1 className="mt-4 text-[2.125rem] leading-tight font-extrabold tracking-[-0.02em] wrap-anywhere">{shown}</h1>
        <p className="text-base opacity-85">@{username}</p>
        {bioText && <p className="mt-3 max-w-md text-[1.0625rem] leading-relaxed whitespace-pre-line">{bioText}</p>}

        <main className="mt-7 flex w-full flex-col gap-3 text-left">
          <h2 className="sr-only">Links</h2>
          {platforms.length > 0 && (
            <a href={`/cp/@${username}`} className="group flex min-h-16 items-center justify-between gap-3 rounded-2xl bg-peach px-5 py-3 text-peach-ink">
              <span className="flex flex-col">
                <span className="font-bold group-hover:underline group-hover:underline-offset-4">Coding profile</span>
                <span className="text-sm">{new Intl.ListFormat("en-IN").format(platforms)}</span>
              </span>
              <svg viewBox="0 0 24 24" className="size-5 shrink-0" fill="none" stroke="currentColor" strokeWidth="2.4" aria-hidden><path d="m9 6 6 6-6 6" /></svg>
            </a>
          )}
          {links.length ? (
            <ul className="flex flex-col gap-3">{links.map((link) => <LinkButton key={link.shortId} link={link} />)}</ul>
          ) : (
            <p className="py-4 text-center text-lg">No links here yet.</p>
          )}
        </main>

        <footer className="mt-10 flex flex-col items-center gap-4">
          <p className="max-w-sm text-sm leading-relaxed">
            Every link here is checked by ShunyaLink, and checked again every six hours. A link that turns dangerous disappears from this page.
          </p>
          {/* eslint-disable-next-line @next/next/no-html-link-for-pages -- the preview must not prefetch it */}
          <a href="/" className="rounded-full bg-white px-5 py-2.5 font-bold text-[#0d3b2e] hover:underline hover:underline-offset-4">Make your own page, free</a>
        </footer>
      </div>
    </div>
  );
}

/** One link: a big button, as on every bio page, that also says where it goes and when it was last checked. */
function LinkButton({ link }: { link: Link }) {
  return (
    <li>
      <a href={`${API_URL}/${link.shortId}`} target="_blank" rel="noopener"
        className="group flex min-h-16 items-center gap-3.5 rounded-2xl bg-white px-4 py-3 text-[#10211b] shadow-[0_2px_0_rgb(0_0_0/0.18)] [--focus:#fff]">
        <Mark className="size-8 shrink-0 text-[#0d3b2e]" />
        <span className="flex min-w-0 flex-col">
          <span className="text-lg leading-tight font-bold wrap-anywhere group-hover:underline group-hover:underline-offset-4">{link.title || link.site || link.shortId}</span>
          <span className="mt-0.5 flex flex-wrap items-center gap-x-2 text-sm text-[#51635b]">
            <span className="wrap-anywhere">{link.site ?? "Needs a password"}</span>
            {link.checkedAt && (
              <span className="inline-flex items-center gap-1 text-[#116b41]">
                <svg viewBox="0 0 24 24" className="size-3.5" fill="none" stroke="currentColor" strokeWidth="3" aria-hidden><path d="m5 12 5 5 9-10" /></svg>
                {checkedAgo(link.checkedAt)}
              </span>
            )}
          </span>
        </span>
      </a>
    </li>
  );
}

/** Their picture, or their initials on peach, ringed in their colour. The coding profile shows it too. */
export function Avatar({ picture, name }: { picture?: string; name: string }) {
  const ring = { boxShadow: "0 0 0 4px var(--you), 0 0 0 6px var(--you-ink)" };
  if (picture) {
    // eslint-disable-next-line @next/next/no-img-element -- stored by an image service, already small
    return <img src={picture} alt="" width={104} height={104} style={ring} className="size-26 rounded-full object-cover" />;
  }
  const initials = name.split(/\s+/).filter(Boolean).slice(0, 2).map((word) => word[0]).join("").toUpperCase();
  return <div aria-hidden style={ring} className="flex size-26 items-center justify-center rounded-full bg-peach text-[2.5rem] font-extrabold text-peach-ink">{initials}</div>;
}

/** The mark's two rings, drawn big and cropped by the lower left corner. Only beside the column: under it they'd cross text. */
function Rings() {
  return (
    <svg viewBox="0 0 300 300" aria-hidden className="absolute -bottom-28 -left-24 hidden size-[28rem] opacity-60 @4xl:block">
      <ellipse cx="110" cy="150" rx="78" ry="118" fill="none" stroke="var(--peach)" strokeWidth="24" />
      <ellipse cx="190" cy="150" rx="78" ry="118" fill="none" stroke="currentColor" strokeOpacity="0.25" strokeWidth="24" />
    </svg>
  );
}
