import type { Metadata } from "next";
import Link from "next/link";
import { Footer } from "@/components/footer";
import { Header } from "@/components/header";
import { Button } from "@/components/ui/button";

export const metadata: Metadata = { title: "Page not found | ShunyaLink" };

/** The zero in 404 is the shunya: the brand's ring, drawn at the height of the numerals. */
export default function NotFound() {
  return (
    <div className="flex min-h-screen flex-col">
      <Header />
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col justify-center gap-8 px-4 py-12 sm:px-6">
        <p aria-hidden className="flex items-center gap-[0.05em] text-[clamp(8rem,32vw,24rem)] leading-none">
          <span className="display leading-[0.8]">4</span>
          <span className="size-[0.72em] rounded-full border-[0.13em] border-foreground" />
          <span className="display leading-[0.8]">4</span>
        </p>
        <div className="flex max-w-prose flex-col items-start gap-5">
          <h1 className="display text-4xl sm:text-5xl">Nothing at this address</h1>
          <p className="text-lg">The link may be mistyped, or its owner deleted it. Check it with whoever sent it to you.</p>
          <Button asChild><Link href="/">Go to the home page</Link></Button>
        </div>
      </main>
      <Footer />
    </div>
  );
}
