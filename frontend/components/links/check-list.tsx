import { Sign } from "@/components/brand/sign";
import { STATE } from "@/components/links/link-state";
import { Button } from "@/components/ui/button";
import type { Schema } from "@/lib/api";
import { linkState } from "@/lib/links";
import { inWords } from "@/lib/reasons";
import { cn } from "@/lib/utils";

const when = (iso = "") => new Date(iso).toLocaleString("en-IN", { day: "numeric", month: "short", hour: "numeric", minute: "2-digit" });

/** Every check of one link, newest first, and what each one found. */
export function CheckList({ security, onCheck }: { security: Schema<"LinkSecurity">; onCheck: () => void }) {
  const { state, checking, lastCheckedAt, checks = [] } = security;
  return (
    <div className="flex flex-col gap-5">
      <div role="status" className="flex min-h-10 items-center gap-3">
        {checking ? "Checking it now. This usually takes a few seconds."
          : state === "BLOCKED" ? "A blocked link stays blocked, even if its page changes."
          : <Button variant="outline" className="h-10 px-3.5" onClick={onCheck}>Check it now</Button>}
      </div>
      {state !== "BLOCKED" && lastCheckedAt && <p className="text-muted-foreground">Looked up again every few hours. Last time: <time dateTime={lastCheckedAt} suppressHydrationWarning>{when(lastCheckedAt)}</time></p>}
      {!checks.length && !checking && <p className="text-muted-foreground">No checks on record yet.</p>}
      <ol>
        {checks.map(({ checkedAt, result, reasons }, i) => {
          const { sign, word, colours } = STATE[linkState({ securityState: result }) ?? "delayed"];
          return (
            <li key={`${checkedAt}${i}`} className="relative flex gap-3.5 pb-6 last:pb-0">
              {i < checks.length - 1 && <span aria-hidden className="absolute top-8 bottom-0 left-[0.9375rem] w-0.5 bg-border" />}
              <span className={cn("grid size-8 shrink-0 place-items-center rounded-full", colours)}><Sign name={sign} className="size-4" /></span>
              <div className="min-w-0 pt-0.5">
                <p className="font-semibold">{result === "UNKNOWN" && !reasons?.length ? "Couldn't finish" : word}</p>
                {/* the server's time zone isn't the reader's */}
                <time dateTime={checkedAt} suppressHydrationWarning className="text-[0.95rem] text-muted-foreground">{when(checkedAt)}</time>
                {inWords(reasons).map((reason) => <p key={reason} className="mt-1 text-[0.95rem]">{reason}</p>)}
              </div>
            </li>
          );
        })}
      </ol>
    </div>
  );
}
