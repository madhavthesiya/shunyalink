import { BarChart3, QrCode, ShieldCheck } from "lucide-react";
import { Header } from "@/components/header";

/** What an account adds, in the words the home page uses. Each is a thing the app really does. */
const WITH_AN_ACCOUNT = [
  [ShieldCheck, "Every link checked again every few hours, and you're told if one turns bad"],
  [BarChart3, "Clicks by day, country, device and where they came from"],
  [QrCode, "A QR code, a bio page and a coding profile, free"],
] as const;

/**
 * The shell of the login, sign-up and password pages. With `pitch`, the chain says what an account gives you, for
 * the pages where someone is deciding whether to have one.
 */
export function AuthPage({ title, pitch, children }: { title: string; pitch?: boolean; children: React.ReactNode }) {
  return (
    <div className="flex min-h-screen flex-col overflow-x-clip">
      <Header />
      <div className="relative mx-auto flex w-full max-w-7xl flex-1 px-4 sm:px-8">
        {/* 400 px: the widest Google draws its button, so every control in the column lines up */}
        <main className="flex w-full max-w-[25rem] flex-col justify-center gap-8 py-12">
          <h1 className="display text-5xl sm:text-6xl">{title}</h1>
          {children}
        </main>
        <div aria-hidden className="deep absolute inset-y-0 left-[46%] hidden w-[60vw] overflow-hidden lg:block">
          {/* eslint-disable-next-line @next/next/no-img-element -- next/image is unoptimized here */}
          <img src="/art/chain-1300.webp" alt="" width={1300} height={1560} className="absolute top-1/2 left-0 w-[46rem] max-w-none -translate-y-1/2" />
        </div>
        {pitch && (
          <section aria-label="With an account" className="deep absolute bottom-10 left-[calc(46%+2.5rem)] hidden max-w-sm rounded-xl p-6 ring-1 ring-deep-ink/20 lg:block">
            <h2 className="text-lg font-semibold">With an account</h2>
            <ul className="mt-3 flex flex-col gap-3">
              {WITH_AN_ACCOUNT.map(([Icon, text]) => (
                <li key={text} className="flex gap-3"><Icon aria-hidden className="mt-0.5 size-5 shrink-0 text-peach" />{text}</li>
              ))}
            </ul>
          </section>
        )}
      </div>
    </div>
  );
}
