import type { Schema } from "@/lib/api";

export type Usage = Schema<"Usage">;

export type UsageRow = { label: string; value: number };
export type UsageGroup = { title: string; rows: UsageRow[] };

/** The same words the owner's dashboard uses for each state, plus the one an owner never sees. */
const STATE_WORDS: Record<string, string> = {
  ALLOWED: "No issues",
  PENDING: "Being checked",
  REVIEW: "Looks unusual",
  BLOCKED: "Blocked",
  UNKNOWN: "Not checked",
  LEGACY: "Made before checks began",
};
const STATE_ORDER = ["ALLOWED", "PENDING", "REVIEW", "BLOCKED", "UNKNOWN", "LEGACY"];

/** The numbers in reading order. A state no link is in is left out rather than shown as 0. */
export function usageGroups(usage: Usage): UsageGroup[] {
  const people = usage.people ?? {};
  const links = usage.links ?? {};
  const checks = usage.linkGuard ?? {};
  const reports = usage.reports ?? {};
  const byState = checks.linksByState ?? {};
  const states = Object.keys(byState).sort(
    (a, b) => (STATE_ORDER.indexOf(a) + 1 || 99) - (STATE_ORDER.indexOf(b) + 1 || 99),
  );
  return [
    {
      title: "People",
      rows: [
        { label: "Signed up", value: people.signUps ?? 0 },
        { label: "Signed up in the last 7 days", value: people.signUpsLast7Days ?? 0 },
        { label: "Verified their email", value: people.verified ?? 0 },
      ],
    },
    {
      title: "Links",
      rows: [
        { label: "Links", value: links.links ?? 0 },
        { label: "Made in the last 7 days", value: links.madeLast7Days ?? 0 },
        { label: "Made without an account", value: links.madeWithoutAccount ?? 0 },
        { label: "People who made one in the last 7 days", value: links.creatorsLast7Days ?? 0 },
        { label: "Opened in the last 7 days", value: links.visitedLast7Days ?? 0 },
        { label: "Visits, all time", value: links.visits ?? 0 },
      ],
    },
    {
      title: "Links by LinkGuard state",
      rows: states.map((state) => ({ label: STATE_WORDS[state] ?? state, value: byState[state] ?? 0 })),
    },
    {
      title: "LinkGuard checks",
      rows: [
        { label: "Checks in the last 7 days", value: checks.checksLast7Days ?? 0 },
        { label: "Of those, checks that asked the AI", value: checks.checksThatAskedAiLast7Days ?? 0 },
      ],
    },
    {
      title: "Reports",
      rows: [
        { label: "Reports", value: reports.reports ?? 0 },
        { label: "Reports in the last 7 days", value: reports.reportsLast7Days ?? 0 },
      ],
    },
  ];
}

/** Plain text to paste anywhere: a heading line with the time read, then "label: value" lines per group. */
export function usageText(usage: Usage): string {
  const lines = [`ShunyaLink usage, read ${usage.readAt ?? "now"} (your own account left out)`];
  for (const group of usageGroups(usage)) {
    lines.push("", group.title);
    for (const row of group.rows) lines.push(`${row.label}: ${row.value}`);
  }
  return lines.join("\n");
}
