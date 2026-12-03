import { Wordmark } from "@/components/brand/wordmark";
import { Button } from "@/components/ui/button";
import { API_URL } from "@/lib/site";
import { cn } from "@/lib/utils";

const ring = <circle cx="50" cy="50" r="40" fill="none" stroke="currentColor" strokeWidth="14" />;

/** The signs from the design system: a state is always a sign and words, never colour alone. */
const SIGNS = {
  blocked: <>{ring}<path d="M14 92 86 8" stroke="currentColor" strokeWidth="12" /></>,
  checking: <>{ring}<path d="M50 10a40 40 0 0 1 0 80Z" fill="currentColor" /></>,
  delayed: <circle cx="50" cy="50" r="45" fill="none" stroke="currentColor" strokeWidth="5" />,
};

/** What a visitor sees instead of a destination. The destination itself is never on the page. */
export function StoppedLink({ sign, shortId, title, children }: {
  sign: keyof typeof SIGNS;
  shortId: string;
  title: string;
  children: React.ReactNode;
}) {
  const blocked = sign === "blocked";
  return (
    <div className={cn("flex min-h-screen flex-col", blocked && "bg-signal text-signal-ink")}>
      <header className="mx-auto w-full max-w-6xl px-4 py-5 sm:px-6"><Wordmark /></header>
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col justify-center gap-10 px-4 pb-16 sm:px-6 md:flex-row-reverse md:items-center md:justify-between">
        <svg viewBox="0 0 100 100" aria-hidden className="w-40 shrink-0 sm:w-56 md:w-96">{SIGNS[sign]}</svg>
        <div className="flex flex-col items-start gap-5">
          <h1 className="display text-5xl text-balance sm:text-7xl">{title}</h1>
          <div className="flex max-w-prose flex-col gap-3 text-lg">{children}</div>
          <p className="font-mono">/{shortId}</p>
          {!blocked && (
            <Button asChild><a href={`${API_URL}/${encodeURIComponent(shortId)}`}>Try the link again</a></Button>
          )}
        </div>
      </main>
    </div>
  );
}
