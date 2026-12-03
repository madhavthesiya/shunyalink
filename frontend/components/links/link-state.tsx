import { Sign, type SignName } from "@/components/brand/sign";
import { cn } from "@/lib/utils";

const STATE: Record<SignName, { word: string; explain: string; colours: string }> = {
  safe: { word: "Safe", explain: "Nothing found in the latest check.", colours: "bg-safe-wash text-safe-ink" },
  checking: { word: "Being checked", explain: "This usually takes a few seconds.", colours: "bg-checking-wash text-checking-ink" },
  delayed: { word: "Check delayed", explain: "We couldn't finish the check. We'll try again.", colours: "bg-muted text-muted-foreground" },
  blocked: { word: "Blocked", explain: "Anyone who opens it sees a warning instead.", colours: "bg-blocked-wash text-blocked-ink" },
};

export function StateChip({ state }: { state: SignName }) {
  return (
    <span className={cn("inline-flex items-center gap-1.5 rounded-full py-0.5 pr-2.5 pl-2 text-[0.95rem] font-semibold whitespace-nowrap", STATE[state].colours)}>
      <Sign name={state} className="size-3.5" />
      {STATE[state].word}
    </span>
  );
}

export function StateBanner({ state }: { state: SignName }) {
  return (
    <div className={cn("rounded-md px-4 py-3", STATE[state].colours, state === "blocked" && "bg-signal text-signal-ink")}>
      <p className="text-lg leading-snug font-semibold">{STATE[state].word}</p>
      <p>{STATE[state].explain}</p>
    </div>
  );
}
