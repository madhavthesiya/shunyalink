import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { cache } from "react";
import { SERVER_API_URL, SITE_URL } from "@/lib/site";
import { BioPage } from "@/components/bio/bio-page";
import { Wordmark } from "@/components/brand/wordmark";
import type { Schema } from "@/lib/api";

type Props = { params: Promise<{ username: string }> };

const withoutAt = (username: string) => decodeURIComponent(username).replace(/^@/, "");

/** "missing" only when the API says nobody has this name; null when it can't be asked. Once per request (cache). */
const fetchProfile = cache(async (username: string) => {
  try {
    const res = await fetch(`${SERVER_API_URL}/api/v1/profile/${encodeURIComponent(username)}`, { cache: "no-store" });
    if (res.status === 404) return "missing" as const;
    return res.ok ? ((await res.json()) as Schema<"ProfileResponse">) : null;
  } catch {
    return null;
  }
});

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const { username } = await params;
  const cleanUsername = withoutAt(username);

  const profile = await fetchProfile(cleanUsername);

  if (!profile || profile === "missing") {
    return {
      title: "Profile Not Found | ShunyaLink",
      description: "Nobody has this address yet.",
    };
  }

  const displayName = profile.name || cleanUsername;
  const bio = profile.bioText
    ? profile.bioText
    : `${displayName}'s links, in one place.`;

  // Use user's uploaded profile picture if available, else fall back to ShunyaLink banner
  const ogImage = profile.profilePictureUrl || `${SITE_URL}/logo-social.png`;

  return {
    title: `${displayName} | ShunyaLink`,
    description: bio,
    openGraph: {
      title: `${displayName} | ShunyaLink`,
      description: bio,
      url: `${SITE_URL}/@${cleanUsername}`,
      siteName: "ShunyaLink",
      images: [
        {
          url: ogImage,
          width: 400,
          height: 400,
          alt: `${displayName}'s profile picture`,
        },
      ],
      type: "profile",
    },
    twitter: {
      card: "summary",
      title: `${displayName} | ShunyaLink`,
      description: bio,
      images: [ogImage],
    },
  };
}

export default async function Page({ params }: Props) {
  const { username } = await params;
  // A real 404: every unknown address lands on this route, and used to answer 200
  const profile = await fetchProfile(withoutAt(username));
  if (profile === "missing") notFound();
  if (profile) return <div className="min-h-dvh *:min-h-dvh"><BioPage profile={profile} /></div>;
  return (
    <main className="flex min-h-screen flex-col items-start justify-center gap-6 px-6 sm:px-16">
      <Wordmark />
      <h1 className="display text-5xl">This page isn&apos;t loading</h1>
      <p className="text-lg">The problem is on our side. Try again in a minute.</p>
    </main>
  );
}
