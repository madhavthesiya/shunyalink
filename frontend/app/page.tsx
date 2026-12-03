import localFont from "next/font/local";
import Link from "next/link";
import { Footer } from "@/components/footer";
import { Header } from "@/components/header";
import { DashboardDemo } from "@/components/home/dashboard-demo";
import { EXAMPLE_LINKS } from "@/components/home/example-links";
import { LifeChain } from "@/components/home/life-chain";
import { LinkTimeline } from "@/components/home/link-timeline";
import { QuickShorten } from "@/components/home/quick-shorten";
import { LinkPanel } from "@/components/links/link-panel";
import { Button } from "@/components/ui/button";

// Anek Devanagari Bold (OFL), cut down to the letters of one word: 3 KB
const devanagari = localFont({ src: "./fonts/shunya.woff2", preload: false });

// Everything below is built and true today. LinkGuard's later steps join this page when they work (plan PRs 7 to 9).
const LIFE = [
  ["Make", "Choose its name, a password, and the day it should end."],
  ["Organise", "Add titles and tags. Bring in old links from a CSV file."],
  ["Share", "Send it, print its QR code, or put it on your bio page."],
  ["Watch", "See its clicks, and have its page checked every day."],
  ["Stop", "It ends on your date, or sooner if it turns dangerous."],
];
const GUARD = [
  ["Assess", "Every page is checked before its link is made."],
  ["Monitor", "Every working link is checked again each morning."],
  ["Act", "Dangerous links stop, everywhere they were shared."],
];
const TOOLS = [
  ["QR codes", "For posters, slides and cards."],
  ["Bio page", "One address for all your links."],
  ["Coding profile", "Your LeetCode, Codeforces and GitHub work on one page."],
  ["Short links", "Make one right here. You don't need an account."],
];
const RULES = [
  ["Blocked means blocked everywhere", "The link, its QR code, its preview and your bio page all stop together."],
  ["No answer is not a yes", "If a check can't be finished, we don't call the link safe."],
  ["We can miss things", "No check catches every bad page, so still look before you type a password."],
  ["The code is public", "Anyone can read exactly how links are checked."],
];

const wide = "mx-auto w-full max-w-7xl px-4 sm:px-8";
const title = "display text-4xl sm:text-5xl lg:text-6xl";

export default function Home() {
  return (
    <div className="overflow-x-clip text-lg">
      <div className="relative">
        <div className="deep absolute inset-x-0 top-0 bottom-48 overflow-hidden">
          {/* eslint-disable-next-line @next/next/no-img-element -- needs srcSet, and next/image is unoptimized here */}
          <img src="/art/chain-1300.webp" srcSet="/art/chain-700.webp 700w, /art/chain-1300.webp 1300w" sizes="(max-width: 640px) 350px, 960px" width={1300} height={1560}
            alt="" fetchPriority="high" className="absolute -top-19 -right-2.5 w-[350px] max-w-none mask-[linear-gradient(transparent_30%,#000_42%,#000_70%,transparent_88%)] sm:-top-58 sm:right-[-26rem] sm:w-[960px] sm:mask-[linear-gradient(transparent_24%,#000_34%)] xl:mask-none lg:right-[max(-11rem,calc(50vw-830px))]" />
        </div>
        <div className="relative text-deep-ink [--focus:#fff]">
          <Header className="border-0 bg-transparent [--primary-foreground:var(--deep)] [--primary:#fff]" sections={[["Manage", "#manage"], ["LinkGuard", "#linkguard"], ["Analytics", "#analytics"], ["Tools", "#tools"]]} />
          <div className={`${wide} pt-56 pb-10 sm:pt-16 sm:pb-16`}>
            <h1 className="display max-w-[8.6em] text-[clamp(2.75rem,5.8vw,4.9rem)]">Every link you share, under control</h1>
            <p className="mt-5 mb-7 max-w-[29em] text-xl text-deep-soft sm:max-w-[22em] xl:max-w-[29em]">Keep your links in one place, see how they&apos;re used, and stop the ones that turn dangerous.</p>
            <div className="flex flex-wrap gap-3">
              <Button asChild variant="signal" size="lg"><Link href="/register">Get started</Link></Button>
              <Button asChild variant="outline" size="lg"><a href="#tools">Make a quick link</a></Button>
            </div>
          </div>
        </div>
        <div className={`${wide} relative`}>
          <DashboardDemo />
          <p className="pt-3 text-base text-muted-foreground">The ShunyaLink dashboard, with example links. Try it.</p>
        </div>
      </div>

      <main>
        <section id="manage" className={`${wide} py-20 lg:py-28`}>
          <h2 className={title}>One place for a link&apos;s whole life</h2>
          <LifeChain className="mt-10 mb-5 w-full" />
          <ol className="grid gap-x-6 gap-y-4 sm:grid-cols-5">
            {LIFE.map(([name, text]) => <li key={name}><h3 className="text-2xl font-semibold">{name}</h3><p className="text-muted-foreground">{text}</p></li>)}
          </ol>
        </section>

        <section id="linkguard" className="deep py-20 lg:py-28">
          <div className={wide}>
            <div className="mb-10 grid gap-x-16 gap-y-5 lg:grid-cols-[1.2fr_1fr] lg:items-end">
              <h2 className={title}>A safe page can turn bad after you share it</h2>
              <p className="text-xl text-deep-soft">Websites get sold and hacked. One check on the first day can&apos;t see that coming, so LinkGuard keeps checking.</p>
            </div>
            <LinkTimeline />
            <ol className="mt-14 grid gap-x-12 md:grid-cols-3">
              {GUARD.map(([name, text]) => <li key={name} className="border-t border-deep-line py-5"><h3 className="text-2xl font-semibold">{name}</h3><p className="text-deep-soft">{text}</p></li>)}
            </ol>
          </div>
        </section>

        <section id="analytics" className={`${wide} grid items-center gap-x-20 gap-y-10 py-20 lg:grid-cols-2 lg:py-28`}>
          <LinkPanel link={EXAMPLE_LINKS[0]} className="surface rounded-xl border sm:p-7" />
          <div>
            <h2 className={title}>Know which links people use</h2>
            <p className="mt-5 max-w-prose text-xl text-muted-foreground">See clicks by day, country and device, and the sites people came from.</p>
          </div>
        </section>

        <section id="tools" className="overflow-hidden bg-peach text-peach-ink [--focus:var(--peach-ink)]">
          <div className={`${wide} grid gap-x-16 lg:grid-cols-[minmax(0,1fr)_20rem]`}>
            <div className="py-20 lg:py-28">
              <h2 className={title}>The tools around your links</h2>
              <dl className="mt-8 mb-10 grid gap-x-6 sm:grid-cols-[10rem_1fr] sm:gap-y-3">
                {TOOLS.map(([name, text]) => <div key={name} className="contents"><dt className="text-xl font-semibold">{name}</dt><dd className="mb-3 sm:mb-0">{text}</dd></div>)}
              </dl>
              <QuickShorten />
            </div>
            <div aria-hidden className="deep -mb-12 hidden w-full -rotate-4 self-end px-6 pt-7 pb-16 lg:block">
              <p className="display text-6xl">College fest</p>
              <p className="mt-3 mb-5">12 December, main ground</p>
              {/* eslint-disable-next-line @next/next/no-img-element -- a small static picture */}
              <img src="/art/example-qr.png" alt="" width={1000} height={1000} loading="lazy" className="w-full rounded-md" />
            </div>
          </div>
        </section>

        <section className={`${wide} py-20 lg:py-28`}>
          <h2 className={title}>What you can count on</h2>
          <dl className="mt-10 border-t-2 border-foreground">
            {RULES.map(([name, text]) => (
              <div key={name} className="grid gap-x-10 border-b py-4 md:grid-cols-[1fr_1.3fr]"><dt className="text-xl font-semibold">{name}</dt><dd className="text-muted-foreground">{text}</dd></div>
            ))}
          </dl>
        </section>

        <section className="deep py-12">
          <div className={`${wide} flex flex-wrap items-center justify-between gap-x-10 gap-y-6`}>
            <div>
              <h2 className={title}>Take charge of your links</h2>
              <Button asChild variant="signal" size="lg" className="mt-7"><Link href="/register">Get started</Link></Button>
            </div>
            <p lang="hi" aria-hidden className={`${devanagari.className} text-[clamp(7.5rem,19vw,17rem)] leading-tight text-[#2a7a5f]`}>शून्य</p>
          </div>
        </section>
      </main>
      <Footer />
    </div>
  );
}
