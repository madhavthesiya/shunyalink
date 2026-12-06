import { Sign, type SignName } from "@/components/brand/sign";
import { checkedAgo, type LinkState } from "@/lib/links";
import { cn } from "@/lib/utils";

/** "No issues", never "safe": a check can only say what it didn't find. */
export const STATE: Record<LinkState, { sign: SignName; word: string; explain: string; colours: string }> = {
  safe: { sign: "safe", word: "No issues", explain: "Nothing found in the latest check.", colours: "bg-safe-wash text-safe-ink" },
  checking: { sign: "checking", word: "Being checked", explain: "This usually takes a few seconds.", colours: "bg-checking-wash text-checking-ink" },
  review: { sign: "review", word: "Looks unusual", explain: "Check that you trust the page it goes to.", colours: "bg-checking-wash text-checking-ink" },
  delayed: { sign: "delayed", word: "Not checked", explain: "The last check couldn't finish.", colours: "bg-muted text-muted-foreground" },
  blocked: { sign: "blocked", word: "Blocked", explain: "Anyone who opens it sees a warning instead.", colours: "bg-blocked-wash text-blocked-ink" },
};

export function StateChip({ state }: { state: LinkState }) {
  return (
    <span className={cn("inline-flex items-center gap-1.5 rounded-full py-0.5 pr-2.5 pl-2 text-[0.95rem] font-semibold whitespace-nowrap", STATE[state].colours)}>
      <Sign name={STATE[state].sign} className="size-3.5" />
      {STATE[state].word}
    </span>
  );
}

/** A link's state, why, and when it was last checked (not while a check is running: that one is newer). */
export function StateBanner({ state, reason, checkedAt }: { state: LinkState; reason?: string; checkedAt?: string }) {
  return (
    <div className={cn("rounded-md px-4 py-3", STATE[state].colours, state === "blocked" && "bg-signal text-signal-ink")}>
      <p className="text-lg leading-snug font-semibold">{STATE[state].word}</p>
      <p>{reason} {STATE[state].explain}</p>
      {checkedAt && state !== "checking" && <p className="mt-1">{checkedAgo(checkedAt)}.</p>}
    </div>
  );
}
