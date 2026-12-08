import { describe, expect, it } from "vitest";
import { asPublic, checkedAgo, everyDay, lastDays, linkState, mostlyInWords, readableCounts, shortDay, siteOf, summarize, summaryInWords, withCampaign, worstState, madeOn, withoutScheme } from "./links";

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

describe("summaryInWords", () => {
  const none = { fine: 0, checking: 0, review: 0, delayed: 0, blocked: 0, unchecked: 0 };
  const now = Date.parse("2026-12-06T12:00:00Z");

  it("names every state there is, in words, with the right verb for one or many", () => {
    expect(summaryInWords({ ...none, fine: 4, checking: 1, blocked: 1 }, now)?.headline)
      .toBe("Four links are fine, one is being checked and one is blocked.");
    expect(summaryInWords({ ...none, fine: 1, review: 2 }, now)?.headline).toBe("One link is fine and two look unusual.");
    expect(summaryInWords({ ...none, fine: 12, blocked: 3 }, now)?.headline).toBe("12 links are fine and three are blocked.");
  });

  it("speaks of all of them when they share one state", () => {
    expect(summaryInWords({ ...none, fine: 1 }, now)?.headline).toBe("Your link is fine.");
    expect(summaryInWords({ ...none, fine: 2 }, now)?.headline).toBe("Both links are fine.");
    expect(summaryInWords({ ...none, blocked: 5 }, now)?.headline).toBe("All five links are blocked.");
    expect(summaryInWords(none, now)).toBeUndefined();
  });

  it("says how recently the fine links were checked, from the oldest check, rounded up", () => {
    const fine = { ...none, fine: 3, oldestFineCheck: "2026-12-06T09:30:00Z" };
    expect(summaryInWords(fine, now)?.checked).toBe("Every fine link was checked in the last 3 hours.");
    expect(summaryInWords({ ...fine, oldestFineCheck: "2026-12-06T11:50:00Z" }, now)?.checked).toBe("Every fine link was checked in the last hour.");
    expect(summaryInWords({ ...fine, fine: 1 }, now)?.checked).toBe("The fine link was checked in the last 3 hours.");
    expect(summaryInWords({ ...fine, oldestFineCheck: "2026-12-03T12:00:00Z" }, now)?.checked).toBe("Every fine link was checked in the last 3 days.");
  });

  it("claims nothing about checks when no link is fine", () => {
    expect(summaryInWords({ ...none, blocked: 1, oldestFineCheck: "2026-12-06T11:00:00Z" }, now)?.checked).toBeUndefined();
  });
});

describe("summarize and worstState", () => {
  it("counts example links the way the server does, and picks the worst state for the colour", () => {
    const summary = summarize([{ securityState: "ALLOWED" }, { status: "FLAGGED", securityState: "LEGACY" }, { securityState: "LEGACY" }, { securityState: "PENDING" }]);
    expect(summary).toEqual({ fine: 1, checking: 1, review: 0, delayed: 0, blocked: 1, unchecked: 1 });
    expect(worstState(summary)).toBe("blocked");
    expect(worstState({ ...summary, blocked: 0 })).toBe("checking");
    expect(worstState({ ...summary, blocked: 0, review: 1 })).toBe("review"); // unusual outranks a check in progress
    expect(worstState({ fine: 2, checking: 0, review: 0, delayed: 0, blocked: 0, unchecked: 0 })).toBe("safe");
  });
});

describe("readableCounts", () => {
  it("turns stored labels into words, and adds up the ones that read the same", () => {
    expect(readableCounts("devices", { "Chrome / Android": 6, "Edge / Other": 1, "Other / iOS": 2, "Other / Other": 3, Unknown: 1 }))
      .toEqual({ "Chrome on Android": 6, Edge: 1, iOS: 2, "Unknown device": 4 });
    expect(readableCounts("countries", { India: 9, "Local/Dev": 2 })).toEqual({ India: 9, "A private network": 2 });
    expect(readableCounts("referrers", { Direct: 5, "instagram.com": 7 })).toEqual({ "Opened directly": 5, "instagram.com": 7 });
    expect(readableCounts("referrers")).toEqual({});
  });
});

describe("mostlyInWords", () => {
  it("names the top of each breakdown only when it is more than half", () => {
    expect(mostlyInWords({ countries: { India: 9, USA: 3 }, devices: { "Chrome / Android": 4, "Edge / Windows": 4 }, referrers: { Direct: 7, "x.com": 5 } }))
      .toBe("Mostly from India (75%) and opened directly (58%).");
    expect(mostlyInWords({ devices: { "Chrome / Android": 2, "Other / Other": 1 }, referrers: { "instagram.com": 3 } }))
      .toBe("Mostly on Chrome on Android (67%) and through instagram.com (100%).");
  });

  it("says nothing when no breakdown has a majority, or there are no clicks", () => {
    expect(mostlyInWords({ countries: { India: 1, USA: 1 } })).toBeUndefined();
    expect(mostlyInWords({})).toBeUndefined();
  });
});

describe("a link's address and age, as the list shows them", () => {
  it("leaves out the scheme and a trailing slash", () => {
    expect(withoutScheme("https://sl.madhavv.me/")).toBe("sl.madhavv.me");
    expect(withoutScheme("http://127.0.0.1:18081/Kx9Qa2m")).toBe("127.0.0.1:18081/Kx9Qa2m");
  });

  it("gives the day it was made, with the year only when it isn't this year", () => {
    const now = new Date("2026-12-08T10:00:00Z");
    expect(madeOn("2026-12-03T12:00:00Z", now)).toBe("3 Dec");
    expect(madeOn("2025-12-03T12:00:00Z", now)).toBe("3 Dec 2025");
    expect(madeOn(undefined, now)).toBeNull();
  });
});
