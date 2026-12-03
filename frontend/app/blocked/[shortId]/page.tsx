import type { Metadata } from "next";
import { StoppedLink } from "@/components/stopped-link";

export const metadata: Metadata = { title: "This link is blocked | ShunyaLink", robots: { index: false, follow: false } };

export default async function Page({ params }: { params: Promise<{ shortId: string }> }) {
  const { shortId } = await params;
  return (
    <StoppedLink sign="blocked" shortId={shortId} title="This link is blocked">
      <p>It leads to a page our safety checks flagged as phishing or malware. We don&apos;t show its address, so nobody opens it by accident.</p>
      <p>If it came in a message, be careful with the rest of that message too. If you created the link, your dashboard shows it as blocked.</p>
    </StoppedLink>
  );
}
