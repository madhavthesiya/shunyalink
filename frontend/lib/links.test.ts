import { describe, expect, it } from "vitest";
import { asPublic, checkedAgo, everyDay, lastDays, linkState, shortDay, siteOf, withCampaign } from "./links";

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

describe("siteOf", () => {
  it("names only the site, never the path, the way the server does", () => {
    expect(siteOf("https://www.GitHub.com/aarav/secret-repo?tab=1")).toBe("github.com");
    expect(siteOf("https://drive.google.com/file/d/abc")).toBe("drive.google.com");
  });

  it("names nothing for an address it can't read", () => {
    expect(siteOf("not an address")).toBeUndefined();
    expect(siteOf()).toBeUndefined();
  });
});

describe("checkedAgo", () => {
  const now = Date.parse("2026-12-06T12:00:00Z");

  it("says how long ago, in the largest unit that fits", () => {
    expect(checkedAgo("2026-12-06T11:59:30Z", now)).toBe("Checked just now");
    expect(checkedAgo("2026-12-06T11:35:00Z", now)).toBe("Checked 25 minutes ago");
    expect(checkedAgo("2026-12-06T10:00:00Z", now)).toBe("Checked 2 hours ago");
    expect(checkedAgo("2026-12-05T11:00:00Z", now)).toBe("Checked yesterday");
    expect(checkedAgo("2026-12-03T12:00:00Z", now)).toBe("Checked 3 days ago");
  });

  it("never claims a check in the future, if the clocks disagree", () => {
    expect(checkedAgo("2026-12-06T12:05:00Z", now)).toBe("Checked just now");
  });
});

describe("asPublic", () => {
  const link = { shortId: "gh", title: "GitHub", longUrl: "https://github.com/aarav", securityState: "ALLOWED", lastCheckedAt: "2026-12-06T10:00:00Z" } as const;

  it("shows the site and the last check, as the public page does", () => {
    expect(asPublic(link)).toMatchObject({ shortId: "gh", title: "GitHub", site: "github.com", checkedAt: "2026-12-06T10:00:00Z" });
  });

  it("shows no site for a password link, and no check time unless the check found it fine", () => {
    expect(asPublic({ ...link, passwordProtected: true }).site).toBeUndefined();
    expect(asPublic({ ...link, securityState: "PENDING" }).checkedAt).toBeUndefined();
  });
});
