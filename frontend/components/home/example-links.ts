import type { Schema } from "@/lib/api";
import type { LinkData } from "@/lib/links";

/** Fourteen days of clicks, from 20 November to 3 December. */
const days = (...clicks: number[]) =>
  Object.fromEntries(clicks.map((n, i) => [i < 11 ? `2026-11-${20 + i}` : `2026-12-0${i - 10}`, n]));

/** Example data, in the same shape the API sends. */
export const EXAMPLE_LINKS: LinkData[] = [
  { shortId: "college-fest", title: "College fest registration", longUrl: "https://forms.example/college-fest", clickCount: 1094, securityState: "ALLOWED",
    tags: ["Fest"], showOnBio: true, timeSeries: days(22, 31, 28, 46, 58, 52, 71, 64, 83, 97, 88, 121, 146, 187), countries: { India: 812, UAE: 194, UK: 88 } },
  { shortId: "free-recharge", title: "Free recharge offer", longUrl: "https://free-recharge.example/offer", clickCount: 37, securityState: "BLOCKED",
    tags: ["Offers"], timeSeries: days(0, 0, 0, 0, 2, 5, 4, 7, 3, 6, 4, 5, 1, 0), countries: { India: 31, Nepal: 6 } },
  { shortId: "portfolio", title: "Placement portfolio", longUrl: "https://portfolio.example", clickCount: 412, securityState: "ALLOWED",
    tags: ["Placement"], showOnBio: true, timeSeries: days(18, 22, 31, 25, 27, 39, 28, 24, 33, 41, 30, 29, 34, 31), countries: { India: 361, USA: 38, Germany: 13 } },
  { shortId: "robotics-club", title: "Robotics club group", longUrl: "https://chat.example/join/robotics", clickCount: 0, securityState: "PENDING", tags: ["Clubs"] },
  { shortId: "dbms-notes", title: "DBMS notes", longUrl: "https://drive.example/dbms", clickCount: 268, securityState: "ALLOWED", passwordProtected: true,
    tags: ["Notes"], timeSeries: days(9, 12, 18, 22, 14, 11, 16, 25, 31, 28, 19, 17, 24, 22), countries: { India: 268 } },
  { shortId: "resume", title: "Résumé", longUrl: "https://drive.example/resume", clickCount: 95, securityState: "ALLOWED",
    tags: ["Placement"], timeSeries: days(4, 6, 3, 8, 9, 5, 7, 11, 6, 8, 7, 9, 5, 7), countries: { India: 83, USA: 12 } },
];

/** The checks behind an example link's state. */
export const exampleSecurity = ({ securityState: state }: LinkData): Schema<"LinkSecurity"> => ({
  state,
  checking: state === "PENDING",
  lastCheckedAt: state === "PENDING" ? undefined : "2026-12-04T06:40:00Z",
  checks: state === "PENDING" ? [] : [
    ...(state === "BLOCKED" ? [{ result: state, reasons: ["SAFE_BROWSING_MATCH"], checkedAt: "2026-12-03T03:30:00Z" }] : []),
    { result: "ALLOWED", reasons: ["SAFE_BROWSING_CLEAR", "AI_CLEAR"], checkedAt: "2026-11-20T08:05:00Z" },
  ],
});
