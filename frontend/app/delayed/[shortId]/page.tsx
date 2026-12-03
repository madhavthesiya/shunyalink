import type { Metadata } from "next";
import { StoppedLink } from "@/components/stopped-link";

export const metadata: Metadata = { title: "We couldn't check this link | ShunyaLink", robots: { index: false, follow: false } };

export default async function Page({ params }: { params: Promise<{ shortId: string }> }) {
  const { shortId } = await params;
  return (
    <StoppedLink sign="delayed" shortId={shortId} title="We couldn't check this link">
      <p>A safety check didn&apos;t finish, so we can&apos;t tell whether this link is safe to open. Please try again later.</p>
    </StoppedLink>
  );
}
