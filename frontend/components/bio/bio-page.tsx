import { Mark } from "@/components/brand/mark";
import type { Schema } from "@/lib/api";
import { inkOn } from "@/lib/colour";
import { API_URL } from "@/lib/site";

export const BIO_COLOUR = "#0d3b2e";

/** Someone's public page, in their own colour. The editor shows this same component as its preview. */
export function BioPage({ profile }: { profile: Schema<"ProfileResponse"> }) {
  const { name, username, bioText, profilePictureUrl, links = [] } = profile;
  const colour = profile.themeColor || BIO_COLOUR;
  const hasCodingProfile = profile.leetcodeUsername || profile.codeforcesUsername || profile.codeChefHandle || profile.atCoderHandle || profile.githubUsername;
  const ink = inkOn(colour);

  return (
    <div className="@container min-h-[inherit]" style={{ background: colour, color: ink, "--focus": ink } as React.CSSProperties}>
      <div className="mx-auto flex min-h-[inherit] max-w-5xl flex-col px-5 py-10 @3xl:grid @3xl:grid-cols-2 @3xl:gap-x-16 @3xl:px-8 @3xl:py-20">
        <header>
          {profilePictureUrl && (
            // eslint-disable-next-line @next/next/no-img-element -- stored by an image service, already small
            <img src={profilePictureUrl} alt="" width={112} height={112} className="mb-6 size-28 rounded-full object-cover" />
          )}
          <h1 className="display text-5xl wrap-anywhere @3xl:text-7xl">{name || username}</h1>
          <p className="mt-2 text-lg">@{username}</p>
          {bioText && <p className="mt-5 max-w-prose text-lg whitespace-pre-line">{bioText}</p>}
          {hasCodingProfile && <a href={`/cp/@${username}`} className="mt-5 inline-block py-1 text-lg font-semibold underline underline-offset-4">Coding profile</a>}
        </header>
        <main className="mt-10 mb-16 @3xl:mt-0">
          <ul className="flex flex-col gap-3">
            {links.map((link) => (
              <li key={link.shortId}>
                <a href={`${API_URL}/${link.shortId}`} target="_blank" rel="noopener" className="block rounded-xl border-2 border-current px-5 py-4 text-xl font-semibold wrap-anywhere underline-offset-4 hover:underline">
                  {link.title || link.shortId}
                </a>
              </li>
            ))}
          </ul>
        </main>
        <footer className="mt-auto self-start @3xl:self-end @3xl:col-span-2">
          {/* eslint-disable-next-line @next/next/no-html-link-for-pages -- the preview must not prefetch it */}
          <a href="/" className="flex items-center gap-2.5 py-2 underline-offset-4 hover:underline"><Mark className="size-6" /> Made with ShunyaLink</a>
        </footer>
      </div>
    </div>
  );
}
