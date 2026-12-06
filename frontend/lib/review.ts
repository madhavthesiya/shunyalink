import type { Schema } from "@/lib/api";
import { linkState, type LinkState } from "@/lib/links";
import type { ReportReason } from "@/lib/report";

export type ReviewItem = Schema<"ReviewItem">;
export type ReviewState = NonNullable<ReviewItem["state"]>;

const REASON_WORDS: Record<ReportReason, string> = {
  PHISHING: "phishing", MALWARE: "malware", SCAM: "a scam", SPAM: "spam", OTHER: "something else",
};

/** "Reported 3 times, as phishing and a scam." Null for a link nobody reported. */
export function reportsInWords(reports: number, reasons: ReportReason[]): string | null {
  if (reports <= 0) return null;
  const times = reports === 1 ? "once" : reports === 2 ? "twice" : `${reports} times`;
  const what = new Intl.ListFormat("en-IN", { type: "conjunction" }).format(reasons.map((reason) => REASON_WORDS[reason]));
  return `Reported ${times}, as ${what}.`;
}

/** The chip an owner would see for this state, so the operator reads the same signs. */
export function reviewState(state: ReviewState): LinkState | undefined {
  return linkState({ securityState: state });
}
