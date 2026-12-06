import { Sign } from "@/components/brand/sign";
import { STATE } from "@/components/links/link-state";
import { summaryInWords, worstState, type LinkSummary } from "@/lib/links";
import { cn } from "@/lib/utils";

/**
 * How all the links stand, in a sentence, at the top of the list: "Four links are fine, one is being checked and one
 * is blocked." It takes the colour and sign of the worst state, so a glance is enough; the words carry the meaning.
 */
export function SummaryBar({ summary, onlyBlocked, onToggleBlocked }: {
  summary: LinkSummary;
  onlyBlocked?: boolean;
  /** Left out: no way to filter (the home page's example). */
  onToggleBlocked?: () => void;
}) {
  const words = summaryInWords(summary);
  const worst = worstState(summary);
  if (!words || !worst) return null;

  return (
    <section aria-label="How your links stand" className={cn("flex flex-wrap items-start gap-x-3 gap-y-1 border-b px-4 py-3.5", STATE[worst].colours)}>
      <Sign name={STATE[worst].sign} className="mt-1 size-5 shrink-0" />
      <div className="min-w-0 flex-1 basis-56">
        <p className="text-[1.0625rem] leading-snug font-semibold">{words.headline}</p>
        {words.checked && <p className="mt-0.5">{words.checked}</p>}
      </div>
      {onToggleBlocked && (summary.blocked || onlyBlocked) ? (
        <button type="button" onClick={onToggleBlocked} className="ml-8 py-1 font-semibold underline underline-offset-4 @lg:ml-0">
          {onlyBlocked ? "Show every link" : summary.blocked === 1 ? "See the blocked one" : "See the blocked ones"}
        </button>
      ) : null}
    </section>
  );
}
