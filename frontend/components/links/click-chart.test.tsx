import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { ClickChart } from "@/components/links/click-chart";

afterEach(cleanup);

/** Clicks per day from 1 Dec, as the API sends them: days without clicks left out. */
const december = (clicks: Record<number, number>, days = 30) =>
  Object.fromEntries([[1, 0], [days, 0], ...Object.entries(clicks).map(([day, n]) => [Number(day), n])]
    .map(([day, n]) => [`2026-12-${String(day).padStart(2, "0")}`, n]));

const bar = (name: string) => screen.getByRole("button", { name });

describe("ClickChart", () => {
  it("says the clicks came on a few days, and puts each of their numbers on its bar", () => {
    render(<ClickChart series={december({ 9: 5, 14: 7 })} />);
    expect(screen.getByText("12 clicks in 30 days, all on 2 of them, most on 14 Dec")).toBeTruthy();
    expect(bar("9 Dec: 5 clicks").textContent).toBe("5");
    expect(bar("14 Dec: 7 clicks").textContent).toBe("7");
  });

  it("numbers only the tallest of busy days side by side, the first if tied: their numbers wouldn't fit next to each other", () => {
    render(<ClickChart series={december({ 9: 96, 10: 128, 11: 128, 20: 3, 21: 3 })} />);
    expect([9, 10, 11, 20, 21].map((day) => screen.getAllByRole("button")[day - 1].textContent)).toEqual(["", "128", "", "3", ""]);
  });

  it("numbers up to five busy days, and none from six", () => {
    render(<ClickChart series={december({ 1: 1, 5: 2, 9: 3, 13: 4, 17: 5 })} />);
    expect(bar("17 Dec: 5 clicks").textContent).toBe("5");
    cleanup();
    render(<ClickChart series={december({ 1: 1, 5: 2, 9: 3, 13: 4, 17: 5, 21: 6 })} />);
    expect(screen.getByText("21 clicks in 30 days, most on 21 Dec")).toBeTruthy();
    expect(bar("17 Dec: 5 clicks").textContent).toBe("");
  });

  it("doesn't say 'all on' when there were clicks every day", () => {
    render(<ClickChart series={december({ 1: 2, 2: 1, 3: 1 }, 3)} />);
    expect(screen.getByText("4 clicks in 3 days, most on 1 Dec")).toBeTruthy();
    expect(bar("1 Dec: 2 clicks").textContent).toBe("2");
  });

  it("counts by week over a long time, without naming days it didn't draw", () => {
    const series = { "2026-08-01": 0, "2026-08-03": 4, "2026-10-20": 9, "2026-12-01": 0 };
    render(<ClickChart series={series} />);
    expect(screen.getByText("13 clicks in 123 days, most in the week from 17 Oct")).toBeTruthy();
    expect(bar("Week from 17 Oct: 9 clicks").textContent).toBe("9");
  });

  it("names the one day when every click came on it", () => {
    render(<ClickChart series={december({ 3: 4 })} />);
    expect(screen.getByText("4 clicks in 30 days, all on 3 Dec")).toBeTruthy();
  });

  it("draws nothing on a day without clicks: the axis is the zero", () => {
    render(<ClickChart series={december({ 9: 5 })} />);
    expect(bar("8 Dec: 0 clicks").childElementCount).toBe(0);
  });

  it("leaves the numbers to pointing when most days have clicks", () => {
    const busy = Object.fromEntries(Array.from({ length: 12 }, (_, i) => [i + 1, i + 1]));
    render(<ClickChart series={december(busy, 12)} />);
    expect(screen.getByText("78 clicks in 12 days, most on 12 Dec")).toBeTruthy();
    expect(bar("12 Dec: 12 clicks").textContent).toBe("");
  });
});
