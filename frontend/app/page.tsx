import Link from "next/link";
import { Footer } from "@/components/footer";
import { Header } from "@/components/header";
import { LinkStory } from "@/components/home/link-story";
import { QuickShorten } from "@/components/home/quick-shorten";
import { Button } from "@/components/ui/button";

/** Only what is built and true today. */
const FACTS = [
  ["Price", "No card, no trial", "Free"],
  ["Account", "Needed only to see clicks and edit your links", "Optional"],
  ["QR code", "For every link, ready to print", "Included"],
  ["Your own name", "Like /my-link, if nobody has it yet", "Yes"],
  ["Password or end date", "Set them when you make the link", "Yes"],
  ["Dangerous pages", "The link isn't made, or stops working", "Blocked"],
];

const wide = "mx-auto w-full max-w-6xl px-4 sm:px-6";

export default function Home() {
  return (
    <div className="flex min-h-screen flex-col">
      <Header />
      <main>
        <section className={`${wide} flex flex-col gap-8 py-10 sm:py-14`}>
          <h1 className="display text-[clamp(3.4rem,9.6vw,7.2rem)]">Every link checked. Then checked again.</h1>
          <p className="text-xl">Short links that stop working if the page behind them turns dangerous.</p>
          <QuickShorten />
        </section>

        <section aria-labelledby="story" className="@container border-y-3">
          <h2 id="story" className="sr-only">What happens to a link</h2>
          <LinkStory />
        </section>

        <section className={`${wide} py-16 sm:py-24`}>
          <h2 className="display mb-8 text-5xl sm:text-6xl">What you get</h2>
          <dl>
            {FACTS.map(([name, detail, answer]) => (
              <div key={name} className="grid grid-cols-[1fr_auto] items-baseline gap-x-6 border-t py-4 last:border-b md:grid-cols-[16rem_1fr_auto]">
                <dt className="text-lg font-bold">{name}</dt>
                <dd className="order-last col-span-2 text-muted-foreground md:order-none md:col-span-1">{detail}</dd>
                <dd className="text-lg font-bold">{answer}</dd>
              </div>
            ))}
          </dl>
        </section>

        <section className="border-t-3">
          <div className={`${wide} flex flex-col items-start justify-between gap-6 py-12 md:flex-row md:items-center`}>
            <div>
              <h2 className="text-2xl font-bold">One page for all your links</h2>
              <p className="mt-1 max-w-prose text-lg">Your links, and your coding profiles if you have them, at your own address.</p>
            </div>
            <Button asChild variant="outline"><Link href="/@madhavthesiya">See an example page</Link></Button>
          </div>
        </section>
      </main>
      <Footer />
    </div>
  );
}
