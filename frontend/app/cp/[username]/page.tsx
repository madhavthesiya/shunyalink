import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { cache, Suspense } from "react";
import { CpBand, CpLoading, CpPage } from "@/components/cp/cp-page";
import { Wordmark } from "@/components/brand/wordmark";
import { serverGet, type Schema } from "@/lib/api";
import type { Portfolio } from "@/lib/cp";
import { SITE_URL } from "@/lib/site";

type Props = { params: Promise<{ username: string }> };

const withoutAt = (username: string) => decodeURIComponent(username).replace(/^@/, "");

/** "missing" only when the API says nobody has this name; null when it can't be asked. Once per request (cache). */
const fetchProfile = cache((username: string) =>
  serverGet<Schema<"ProfileResponse">>(`/api/v1/profile/${encodeURIComponent(username)}`, { cache: "no-store" }));

/**
 * Kept for 5 minutes per person. The backend caches each platform for longer anyway, and all of this server's
 * requests share one rate limit there, so asking once per person per 5 minutes keeps busy pages from using it up.
 */
async function fetchPortfolio(username: string): Promise<Portfolio | null> {
  const portfolio = await serverGet<Portfolio>(`/api/v1/portfolio/${encodeURIComponent(username)}`, { next: { revalidate: 300 } });
  return portfolio === "missing" ? null : portfolio;
}

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const { username } = await params;
  const profile = await fetchProfile(withoutAt(username));
  if (!profile || profile === "missing") return { title: "Coding profile not found | ShunyaLink" };

  const name = profile.name || profile.username;
  const platforms = [
    profile.codeforcesUsername && "Codeforces",
    profile.leetcodeUsername && "LeetCode",
    profile.codeChefHandle && "CodeChef",
    profile.atCoderHandle && "AtCoder",
    profile.githubUsername && "GitHub",
  ].filter(Boolean);
  const description = platforms.length
    ? `${name}'s ratings and solved problems on ${platforms.join(", ")}.`
    : `${name}'s coding profile on ShunyaLink.`;
  const image = profile.profilePictureUrl || `${SITE_URL}/logo-social.png`;

  return {
    title: `${name}, coding profile | ShunyaLink`,
    description,
    openGraph: {
      title: `${name}, coding profile`,
      description,
      url: `${SITE_URL}/cp/@${profile.username}`,
      siteName: "ShunyaLink",
      images: [{ url: image, width: 400, height: 400, alt: "" }],
      type: "profile",
    },
    twitter: { card: "summary", title: `${name}, coding profile`, description, images: [image] },
  };
}

async function Numbers({ profile, username }: { profile: Schema<"ProfileResponse">; username: string }) {
  return <CpPage profile={profile} username={username} portfolio={await fetchPortfolio(username)} />;
}

export default async function Page({ params }: Props) {
  const { username } = await params;
  const name = withoutAt(username);
  const profile = await fetchProfile(name);
  if (profile === "missing") notFound();
  if (!profile) {
    return (
      <main className="flex min-h-screen flex-col items-start justify-center gap-6 px-6 sm:px-16">
        <Wordmark />
        <h1 className="display text-5xl">This page isn&apos;t loading</h1>
        <p className="text-lg">The problem is on our side. Try again in a minute.</p>
      </main>
    );
  }
  // The band with the name shows at once; the numbers, which take a few seconds to gather, stream in after it
  return (
    <div className="min-h-dvh">
      <Suspense fallback={<CpBand profile={profile} username={profile.username ?? name}><CpLoading /></CpBand>}>
        <Numbers profile={profile} username={profile.username ?? name} />
      </Suspense>
    </div>
  );
}
