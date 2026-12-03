import { expect, it } from "vitest";
import { inkOn } from "./colour";

it("picks the ink people can read", () => {
  expect(["#ffffff", "#f7b690", "#f2c230", "#22c55e"].map(inkOn)).toEqual(Array(4).fill("#000000"));
  expect(["#000000", "#0d3b2e", "#1d4ed8", "#7a1f3d"].map(inkOn)).toEqual(Array(4).fill("#ffffff"));
});
