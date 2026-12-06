import { describe, expect, it } from "vitest";
import { reportsInWords, reviewState } from "./review";

describe("reportsInWords", () => {
  it("says nothing when nobody reported the link", () => {
    expect(reportsInWords(0, [])).toBeNull();
  });

  it("counts in words, and names what people said", () => {
    expect(reportsInWords(1, ["SCAM"])).toBe("Reported once, as a scam.");
    expect(reportsInWords(2, ["PHISHING"])).toBe("Reported twice, as phishing.");
    expect(reportsInWords(3, ["PHISHING", "SCAM"])).toBe("Reported 3 times, as phishing and a scam.");
    expect(reportsInWords(4, ["MALWARE", "SPAM", "OTHER"])).toBe("Reported 4 times, as malware, spam and something else.");
  });
});

describe("reviewState", () => {
  it("shows each state with the chip the owner's dashboard uses", () => {
    expect(reviewState("REVIEW")).toBe("review");
    expect(reviewState("UNKNOWN")).toBe("delayed");
    expect(reviewState("BLOCKED")).toBe("blocked");
    expect(reviewState("ALLOWED")).toBe("safe");
    expect(reviewState("PENDING")).toBe("checking");
    expect(reviewState("LEGACY")).toBeUndefined();
  });
});
