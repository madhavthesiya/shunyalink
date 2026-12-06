import { Wordmark } from "@/components/brand/wordmark";
import { Sign, type SignName } from "@/components/brand/sign";
import { ReportThisLink } from "@/components/report-this-link";
import { Button } from "@/components/ui/button";
import { API_URL } from "@/lib/site";
import { cn } from "@/lib/utils";

/** What a visitor sees instead of a destination. The destination itself is never on the page. */
export function StoppedLink({ sign, shortId, title, children }: {
  sign: SignName;
  shortId: string;
  title: string;
  children: React.ReactNode;
}) {
  const blocked = sign === "blocked";
  return (
    <div className={cn("flex min-h-screen flex-col", blocked && "bg-signal text-signal-ink [--focus:#fff]")}>
      <header className="mx-auto w-full max-w-6xl px-4 py-5 sm:px-6"><Wordmark /></header>
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col justify-center gap-10 px-4 pb-16 sm:px-6 md:flex-row-reverse md:items-center md:justify-between">
        <Sign name={sign} className="w-40 shrink-0 sm:w-56 md:w-96" />
        <div className="flex flex-col items-start gap-5">
          <h1 className="display text-5xl text-balance sm:text-7xl">{title}</h1>
          <div className="flex max-w-prose flex-col gap-3 text-lg">{children}</div>
          <p>/{shortId}</p>
          {!blocked && (
            <Button asChild><a href={`${API_URL}/${encodeURIComponent(shortId)}`}>Try the link again</a></Button>
          )}
          {/* A blocked link is already stopped: a report would add nothing */}
          {!blocked && <ReportThisLink shortId={shortId} />}
        </div>
      </main>
    </div>
  );
}
