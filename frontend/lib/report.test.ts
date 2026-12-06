import { describe, expect, it } from "vitest";
import { REASONS, reportFailure, shortIdFrom } from "./report";
import { ApiError } from "./api";

describe("shortIdFrom", () => {
  it("reads the short link however it was pasted", () => {
    expect(shortIdFrom("https://sl.madhavv.me/Kx9Qa2m")).toBe("Kx9Qa2m");
    expect(shortIdFrom("sl.madhavv.me/Kx9Qa2m")).toBe("Kx9Qa2m");
    expect(shortIdFrom("  shunyalink-api.onrender.com/fest-2026/  ")).toBe("fest-2026");
    expect(shortIdFrom("https://sl.madhavv.me/Kx9Qa2m?utm_source=wa#top")).toBe("Kx9Qa2m");
    expect(shortIdFrom("/Kx9Qa2m")).toBe("Kx9Qa2m");
    expect(shortIdFrom("Kx9Qa2m")).toBe("Kx9Qa2m");
  });

  it("refuses what can't be a short link", () => {
    expect(shortIdFrom("")).toBeNull();
    expect(shortIdFrom("https://sl.madhavv.me/")).toBeNull();
    expect(shortIdFrom("https://sl.madhavv.me/a b")).toBeNull();
    expect(shortIdFrom("https://sl.madhavv.me/" + "x".repeat(65))).toBeNull();
    expect(shortIdFrom("https://sl.madhavv.me/p/Kx9Qa2m/extra")).toBeNull();
  });

  it("takes the link from our own warning and password pages too", () => {
    expect(shortIdFrom("https://shunyalink.madhavv.me/checking/Kx9Qa2m")).toBe("Kx9Qa2m");
    expect(shortIdFrom("https://shunyalink.madhavv.me/p/Kx9Qa2m")).toBe("Kx9Qa2m");
  });
});

describe("reportFailure", () => {
  it("says what happened, in words", () => {
    expect(reportFailure(new ApiError("Rate limit exceeded. Try again later.", 429))).toBe("You've already reported this link today. Thank you, we're on it.");
    expect(reportFailure(new ApiError("Link not found", 404))).toBe("There's no ShunyaLink at that address. Check the link and try again.");
    expect(reportFailure(new ApiError("Can't reach ShunyaLink.", 0))).toBe("Can't reach ShunyaLink.");
  });
});

it("offers exactly the reasons the server accepts", () => {
  expect(REASONS.map(([value]) => value)).toEqual(["PHISHING", "MALWARE", "SCAM", "SPAM", "OTHER"]);
});
