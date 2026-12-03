import { describe, expect, it } from "vitest";
import { everyDay, linkState, shortDay } from "./links";

describe("linkState", () => {
  it("claims nothing about a link that was never assessed", () => {
    expect(linkState({ status: "ACTIVE", securityState: "LEGACY" })).toBeUndefined();
    expect(linkState({ status: "ACTIVE" })).toBeUndefined();
  });

  it("calls a link blocked if either field says so", () => {
    expect(linkState({ status: "FLAGGED", securityState: "LEGACY" })).toBe("blocked");
    expect(linkState({ status: "ACTIVE", securityState: "BLOCKED" })).toBe("blocked");
  });

  it("never calls an unfinished check safe", () => {
    expect(linkState({ securityState: "REVIEW" })).toBe("checking");
    expect(linkState({ securityState: "UNKNOWN" })).toBe("delayed");
  });
});

describe("everyDay", () => {
  it("adds the days without clicks, across a month's end", () => {
    expect(everyDay({ "2026-12-02": 4, "2026-11-29": 1 })).toEqual([
      ["2026-11-29", 1], ["2026-11-30", 0], ["2026-12-01", 0], ["2026-12-02", 4],
    ]);
    expect(everyDay({})).toEqual([]);
  });
});

it("writes a day the way people do", () => expect(shortDay("2026-12-03")).toBe("3 Dec"));
