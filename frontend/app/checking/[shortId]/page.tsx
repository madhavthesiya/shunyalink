import type { Metadata } from "next";
import { StoppedLink } from "@/components/stopped-link";

export const metadata: Metadata = { title: "We're checking this link | ShunyaLink", robots: { index: false, follow: false } };

export default async function Page({ params }: { params: Promise<{ shortId: string }> }) {
  const { shortId } = await params;
  return (
    <StoppedLink sign="checking" shortId={shortId} title="We're checking this link">
      <p>Something about where it leads looked unusual, so we&apos;re making sure it&apos;s safe before anyone opens it. Please try again later.</p>
    </StoppedLink>
  );
}
