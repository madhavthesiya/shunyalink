import { describe, expect, it } from "vitest";
import { contrast, inkOn, markOn, PAPER } from "./colour";

describe("colour", () => {
  it("picks the ink people can read", () => {
    expect(["#ffffff", "#f7b690", "#f2c230", "#22c55e"].map(inkOn)).toEqual(Array(4).fill("#000000"));
    expect(["#000000", "#0d3b2e", "#1d4ed8", "#7a1f3d"].map(inkOn)).toEqual(Array(4).fill("#ffffff"));
  });

  it("measures contrast the way WCAG does, in either order", () => {
    expect(contrast("#000000", "#ffffff")).toBeCloseTo(21);
    expect(contrast("#ffffff", "#000000")).toBeCloseTo(21);
    expect(contrast("#0d3b2e", "#0d3b2e")).toBe(1);
    expect(contrast("#767676", "#ffffff")).toBeCloseTo(4.54, 2); // the classic lightest grey that passes AA
  });

  it("keeps someone's colour for a drawing only where it stands out from the page", () => {
    expect(markOn("#0d3b2e", PAPER.light)).toBe("#0d3b2e");
    expect(markOn("#0d3b2e", PAPER.dark)).toBe("var(--ink)"); // dark green on the dark page
    expect(markOn("#f2c230", PAPER.light)).toBe("var(--ink)"); // yellow on white
    expect(markOn("#f2c230", PAPER.dark)).toBe("#f2c230");
  });
});
