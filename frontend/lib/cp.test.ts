import { describe, expect, it } from "vitest";
import { cfRank, climb, contests, headline, nextRank, num, rows } from "./cp";

describe("ranks", () => {
  it("puts a rating in the rank whose lower edge it has reached", () => {
    expect(cfRank(1199).name).toBe("Newbie");
    expect(cfRank(1200).name).toBe("Pupil");
    expect(cfRank(1899).name).toBe("Expert");
    expect(cfRank(1900).name).toBe("Candidate Master");
    expect(cfRank(3500).name).toBe("Legendary Grandmaster");
  });

  it("measures the gap to the next rank, and there is none at the top", () => {
    expect(nextRank(1642)).toEqual({ name: "Candidate Master", gap: 258 });
    expect(nextRank(1600)).toEqual({ name: "Candidate Master", gap: 300 });
    expect(nextRank(3000)).toBeNull();
  });
});

describe("numbers from the platforms", () => {
  it("treats placeholders and zero as no number", () => {
    expect([num("N/A"), num("—"), num(0), num(undefined), num(NaN)]).toEqual([null, null, null, null, null]);
    expect(num(1642)).toBe(1642);
  });

  it("keeps only complete contests, oldest first", () => {
    const history = [
      { newRating: 1300, oldRating: 1200, ratingUpdateTimeSeconds: 20 },
      { newRating: 1200, oldRating: 0, ratingUpdateTimeSeconds: 10 },
      { newRating: 1400, ratingUpdateTimeSeconds: 30 },
    ];
    expect(contests({ codeforces: { ratingHistory: history } }).map((c) => c.newRating)).toEqual([1200, 1300]);
  });
});

describe("the headline", () => {
  it("leads with the distance to the next Codeforces rank", () => {
    expect(headline({ codeforces: { rating: 1642 }, leetcode: { totalSolved: 412 } })).toBe("258 points from Candidate Master");
  });

  it("falls back in order: LeetCode, other solved problems, GitHub, nothing", () => {
    expect(headline({ codeforces: { rating: 0 }, leetcode: { totalSolved: 1412 } })).toBe("1,412 problems solved on LeetCode");
    expect(headline({ codechef: { totalSolved: 30, rating: "N/A" }, atcoder: { totalSolved: 12 } })).toBe("42 problems solved");
    expect(headline({ github: { publicRepos: 38 } })).toBe("38 public repositories on GitHub");
    expect(headline({ codechef: { totalSolved: 0, rating: "N/A" } })).toBeNull();
  });
});

describe("the climb", () => {
  const history = [1180, 1410, 1718, 1642].map((newRating) => ({ newRating }));
  const shape = climb(history, 1000, 400);

  it("draws every contest from left to right, higher ratings higher up", () => {
    expect(shape.points.map((p) => p.x)).toEqual([0, 333, 667, 1000]);
    expect(shape.points[2].y).toBeLessThan(shape.points[1].y);
    expect(shape.peak.rating).toBe(1718);
    expect(shape.last.rating).toBe(1642);
  });

  it("keeps the next rank in the picture, and a layer for every rank the line passes through", () => {
    expect(shape.points.every((p) => p.y > 0 && p.y <= 400)).toBe(true);
    expect(shape.layers.map((l) => l.name)).toEqual(["Newbie", "Pupil", "Specialist", "Expert", "Candidate Master"]);
    const cm = shape.layers.find((l) => l.name === "Candidate Master")!;
    expect(cm.top).toBe(0);
    expect(cm.top + cm.height).toBeLessThan(shape.peak.y);
  });

  it("draws the next rank as the goal above the line, and none when it's far out of reach", () => {
    expect(shape.goal).toEqual({ name: "Candidate Master", rating: 1900, y: expect.any(Number) });
    expect(shape.goal!.y).toBeGreaterThan(0);
    expect(shape.goal!.y).toBeLessThan(shape.peak.y);
    expect(climb([{ newRating: 1000 }, { newRating: 1050 }], 1000, 400).goal).toEqual({ name: "Pupil", rating: 1200, y: expect.any(Number) });
    expect(climb([{ newRating: 700 }, { newRating: 705 }], 1000, 400).goal).toBeNull();
    expect(climb([{ newRating: 3100 }, { newRating: 3150 }], 1000, 400).goal).toBeNull();
  });

  it("draws a single contest in the middle", () => {
    expect(climb([{ newRating: 1400 }], 1000, 400).points[0].x).toBe(500);
  });
});

describe("the platform table", () => {
  it("has a row per platform that answered, with real numbers only", () => {
    const table = rows({
      codeforces: { rating: 1642, maxRating: 1718, rank: "expert", totalSolved: 612 },
      leetcode: { rating: 1876, maxRating: 1876, badgeName: "Knight", globalRanking: 148210, totalSolved: 412 },
      codechef: { rating: "N/A", stars: "—", totalSolved: 0 },
      atcoder: { rating: 1104, maxRating: 1130, rank: "5 Kyu" },
      github: { publicRepos: 38 },
    });
    expect(table).toEqual([
      { platform: "Codeforces", now: 1642, best: 1718, standing: "Expert", solved: 612 },
      { platform: "LeetCode", now: 1876, best: 1876, standing: "Knight, rank 1,48,210", solved: 412 },
      { platform: "CodeChef", now: null, best: null, standing: null, solved: null },
      { platform: "AtCoder", now: 1104, best: 1130, standing: "5 Kyu", solved: null },
    ]);
  });

  it("names ranks in words, and has no rows when nothing is linked", () => {
    expect(rows({ codeforces: { rank: "candidate master" }, codechef: { starCount: 1 } }).map((r) => r.standing)).toEqual(["Candidate Master", "1 star"]);
    expect(rows({ github: { publicRepos: 3 } })).toEqual([]);
  });
});
