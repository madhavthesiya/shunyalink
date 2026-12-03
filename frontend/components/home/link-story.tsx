import { Sign, type SignName } from "@/components/brand/sign";
import { cn } from "@/lib/utils";

const STOPS: { sign: SignName; title: string; text: string }[] = [
  { sign: "safe", title: "You make it", text: "We check where it goes first. If Google lists that page as dangerous, the link is never made." },
  { sign: "safe", title: "We check it again", text: "A safe page can be sold or hacked later. So every working link is checked again, every day." },
  { sign: "blocked", title: "The page turns bad", text: "The link is blocked. Anyone who opens it sees a warning, even with the right password." },
];

/** One link's life as a route. It is the product's promise and its explanation, so the page has no other "how it works". */
export function LinkStory() {
  return (
    <ol className="grid lg:grid-cols-3">
      {STOPS.map(({ sign, title, text }, i) => (
        <li key={title} className={cn("relative flex gap-6 px-4 py-10 [--start:2.5rem] sm:px-6 lg:flex-col lg:gap-8 lg:py-16 lg:pr-8 lg:pl-(--start)",
          i === 0 && "[--start:max(2.5rem,calc((100cqw-72rem)/2+1.5rem))]", // in line with the rest of the page
          sign === "blocked" && "bg-signal text-signal-ink")}>
          {/* The line to the next stop: across on a wide screen, down on a narrow one */}
          {i < STOPS.length - 1 && (
            <span aria-hidden className="absolute top-20 bottom-0 left-[3.1rem] w-3 bg-foreground sm:left-[3.6rem] lg:top-[7.9rem] lg:right-0 lg:bottom-auto lg:left-[calc(var(--start)+4.5rem)] lg:h-5 lg:w-auto" />
          )}
          {i > 0 && (
            <span aria-hidden className={cn("absolute top-0 left-[3.1rem] h-11 w-3 bg-foreground sm:left-[3.6rem] lg:top-[7.9rem] lg:left-0 lg:h-5 lg:w-12", sign === "blocked" && "bg-signal-ink")} />
          )}
          <Sign name={sign} className="relative size-20 shrink-0 lg:size-36" />
          <div className="flex flex-col gap-2">
            <h3 className="display text-3xl lg:text-4xl">{title}</h3>
            <p className="max-w-prose text-lg">{text}</p>
          </div>
        </li>
      ))}
    </ol>
  );
}
