import { describe, expect, it } from "vitest";
import { usageGroups, usageText, type Usage } from "./usage";

const usage: Usage = {
  readAt: "2026-12-08T18:00:00Z",
  people: { signUps: 4, signUpsLast7Days: 3, verified: 2 },
  links: { links: 9, madeLast7Days: 6, madeWithoutAccount: 2, creatorsLast7Days: 3, visitedLast7Days: 5, visits: 41 },
  linkGuard: { linksByState: { REVIEW: 1, LEGACY: 2, ALLOWED: 6 }, checksLast7Days: 7, checksThatAskedAiLast7Days: 1 },
  reports: { reports: 0, reportsLast7Days: 0 },
};

describe("usageGroups", () => {
  it("puts the states in the order a link moves through them, in the dashboard's words", () => {
    const states = usageGroups(usage).find((group) => group.title === "Links by LinkGuard state")!;
    expect(states.rows.map((row) => row.label)).toEqual(["No issues", "Looks unusual", "Made before checks began"]);
  });

  it("shows zero for a number the server left out, and keeps a state it doesn't know by its name", () => {
    const groups = usageGroups({ linkGuard: { linksByState: { NEW_STATE: 3 } } });
    expect(groups[0].rows[0]).toEqual({ label: "Signed up", value: 0 });
    expect(groups[2].rows[0]).toEqual({ label: "NEW_STATE", value: 3 });
  });
});

describe("usageText", () => {
  it("reads as plain lines, one number per line", () => {
    const text = usageText(usage);
    expect(text.split("\n")[0]).toBe("ShunyaLink usage, read 2026-12-08T18:00:00Z (your own account left out)");
    expect(text).toContain("\nPeople\nSigned up: 4\n");
    expect(text).toContain("Visits, all time: 41");
    expect(text.endsWith("Reports in the last 7 days: 0")).toBe(true);
  });
});
