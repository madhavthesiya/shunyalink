import { ClickChart, TopList } from "@/components/links/click-chart";
import { readableCounts } from "@/lib/links";

/** Fourteen days of clicks, from 20 November to 3 December. */
const days = (...clicks: number[]) =>
  Object.fromEntries(clicks.map((n, i) => [i < 11 ? `2026-11-${20 + i}` : `2026-12-0${i - 10}`, n]));

/**
 * What the dashboard's click chart looks like, for one example link. It says it's an example, on the card itself:
 * the home page shows no invented numbers as if they were real (owner review, 8 Dec).
 */
export function ExampleClicks() {
  return (
    <figure className="surface flex flex-col gap-4 rounded-xl border p-5 sm:p-6">
      <figcaption>
        <span className="block text-xl font-semibold">College fest registration</span>
        <span className="text-[0.95rem] text-muted-foreground">An example link, as your dashboard shows it</span>
      </figcaption>
      <ClickChart series={days(22, 31, 28, 46, 58, 52, 71, 64, 83, 97, 88, 121, 146, 187)} />
      <TopList counts={readableCounts("countries", { India: 812, UAE: 194, UK: 88 })} />
    </figure>
  );
}
