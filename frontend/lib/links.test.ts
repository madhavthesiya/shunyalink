import { describe, expect, it } from "vitest";
import { everyDay, lastDays, linkState, shortDay, withCampaign } from "./links";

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
    expect(linkState({ securityState: "REVIEW" })).toBe("review");
    expect(linkState({ securityState: "PENDING" })).toBe("checking");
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

it("shows 30 days even when clicks came on one of them, and never the 31st the API touches", () => {
  const days = Object.entries(lastDays(30, { "2026-11-03": 9, "2026-11-30": 5 }, Date.parse("2026-12-03T18:00:00Z")));
  expect(days).toHaveLength(30);
  expect([days[0], days[26], days[29]]).toEqual([["2026-11-04", 0], ["2026-11-30", 5], ["2026-12-03", 0]]);
});

it("writes a day the way people do", () => expect(shortDay("2026-12-03")).toBe("3 Dec"));

describe("withCampaign", () => {
  it("adds what people leave out, and keeps what they wrote", () => {
    expect(withCampaign("example.com/a?b=1#c", {})).toBe("https://example.com/a?b=1#c");
    expect(withCampaign("http://example.com/a?b=1#c", { utm_source: "x y", utm_medium: undefined })).toBe("http://example.com/a?b=1&utm_source=x+y#c");
  });

  it("leaves an unreadable address to the server's explanation", () => expect(withCampaign("not a url", { utm_source: "x" })).toBe("https://not a url"));
});
