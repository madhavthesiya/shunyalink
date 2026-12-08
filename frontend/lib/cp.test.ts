import { describe, expect, it } from "vitest";
import { cfRank, contests, contributionParts, contributions, level, nextRank, num, practice, ratingSeries, rows, scale, strongestTopics, tiles } from "./cp";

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

describe("rating history", () => {
  it("has a series per platform with two or more complete contests, oldest first", () => {
    const series = ratingSeries({
      codeforces: { ratingHistory: [
        { contestName: "Round 2", newRating: 1300, oldRating: 1200, ratingUpdateTimeSeconds: 20 },
        { contestName: "Round 1", newRating: 1200, oldRating: 0, ratingUpdateTimeSeconds: 10 },
      ] },
      leetcode: { ratingHistory: [
        { contestName: "Weekly 402", time: 300, rating: 1560 },
        { contestName: "Weekly 401", time: 200, rating: 1500 },
        { contestName: "Weekly 403", time: 400 },
      ] },
    });
    expect(series).toEqual([
      { platform: "Codeforces", points: [{ name: "Round 1", time: 10, rating: 1200 }, { name: "Round 2", time: 20, rating: 1300 }] },
      { platform: "LeetCode", points: [{ name: "Weekly 401", time: 200, rating: 1500 }, { name: "Weekly 402", time: 300, rating: 1560 }] },
    ]);
  });

  it("leaves out a platform with a single contest, since one point is not a line", () => {
    expect(ratingSeries({ leetcode: { ratingHistory: [{ time: 1, rating: 1500 }] } })).toEqual([]);
  });

  it("frames the ratings in round hundreds with at most five lines", () => {
    expect(scale([1180, 1410, 1718, 1642])).toEqual({ lo: 1100, hi: 1800, ticks: [1200, 1400, 1600, 1800] });
    expect(scale([1500, 1520])).toEqual({ lo: 1400, hi: 1600, ticks: [1400, 1450, 1500, 1550, 1600] });
  });
});

describe("a year of practice", () => {
  const today = new Date("2026-12-08T15:00:00Z"); // a Tuesday
  const year = practice({
    codeforces: { activity: { "2026-12-08": 2, "2026-12-07": 1, "2026-12-05": 3, "2025-11-30": 9 } },
    leetcode: { activity: { "2026-12-07": 2, "2026-11-01": 1 } },
  }, today)!;

  it("adds both platforms' submissions up, day by day, over the past year only", () => {
    expect(year.total).toBe(9);
    expect(year.activeDays).toBe(4);
    expect(year.most).toBe(3);
  });

  it("counts the streak that is still going, and the longest one", () => {
    expect(year.current).toBe(2);
    expect(year.longest).toBe(2);
    const missedToday = practice({ leetcode: { activity: { "2026-12-07": 1, "2026-12-06": 1, "2026-12-04": 1 } } }, today)!;
    expect(missedToday.current).toBe(2);
    expect(practice({ leetcode: { activity: { "2026-12-05": 1 } } }, today)!.current).toBe(0);
  });

  it("lays the days out in weeks from Sunday, ending today; days before the year are blank", () => {
    expect(year.weeks).toHaveLength(53);
    expect(year.weeks[0][0]).toEqual({ date: "2025-12-07", count: null });
    expect(year.weeks[0][2]).toEqual({ date: "2025-12-09", count: 0 });
    expect(year.weeks[52].map((d) => d.date)).toEqual(["2026-12-06", "2026-12-07", "2026-12-08"]);
    expect(year.weeks[52][1].count).toBe(3);
  });

  it("is nothing when neither platform sent its activity", () => {
    expect(practice({ codeforces: { rating: 1500 }, leetcode: { activity: {} } }, today)).toBeNull();
  });

  it("draws GitHub's contributions the same way, with GitHub's own total", () => {
    const github = contributions({
      github: { contributions: { total: 23, calendar: { "2026-12-08": 4, "2026-12-07": 5, "2026-12-01": 1, "2025-11-01": 9 } } },
    }, today)!;
    expect(github.total).toBe(23); // GitHub's number, so it matches the profile page, not the sum of the squares
    expect(github.activeDays).toBe(3);
    expect(github.current).toBe(2);
    expect(github.weeks[52][2]).toEqual({ date: "2026-12-08", count: 4 });
  });

  it("shows a GitHub year with no contributions, but nothing when GitHub didn't send the year", () => {
    expect(contributions({ github: { contributions: { total: 0, calendar: {} } } }, today)!.total).toBe(0);
    expect(contributions({ github: { publicRepos: 3 } }, today)).toBeNull();
    expect(contributions({ github: { contributionsUnavailable: true } }, today)).toBeNull();
  });

  it("says what the contributions are made of, leaving out what there was none of", () => {
    expect(contributionParts({ github: { contributions: { commits: 120, pullRequests: 8, issues: 0, reviews: 2 } } }))
      .toBe("120 commits, 8 pull requests and 2 reviews");
    expect(contributionParts({ github: { contributions: { commits: 1, private: 1500 } } }))
      .toBe("1 commit, and 1,500 in private repositories");
    expect(contributionParts({ github: { contributions: { commits: 0 } } })).toBeNull();
    expect(contributionParts({ github: {} })).toBeNull();
  });

  it("shades a day in four steps up to the busiest day", () => {
    expect([0, 1, 5, 8, 10].map((n) => level(n, 10))).toEqual([0, 1, 2, 4, 4]);
  });
});

describe("topics", () => {
  it("puts both platforms' tags under one name each, and keeps the strongest", () => {
    const topics = strongestTopics({
      codeforces: { topics: { greedy: 142, math: 80, dp: 76, "constructive algorithms": 61 } },
      leetcode: { topics: { Math: 38, "Dynamic Programming": 20, Array: 150, "Hash Table": 60 } },
    }, 5);
    expect(topics).toEqual([
      { name: "Array", solved: 150 },
      { name: "Greedy", solved: 142 },
      { name: "Math", solved: 118 },
      { name: "Dynamic programming", solved: 96 },
      { name: "Constructive algorithms", solved: 61 },
    ]);
  });
});

describe("the tiles", () => {
  it("sums what every platform answered, and says where each number comes from", () => {
    const portfolio = {
      codeforces: { totalSolved: 612, ratingHistory: [1, 2, 3].map((i) => ({ newRating: 1200 + i, oldRating: 1200, ratingUpdateTimeSeconds: i })) },
      leetcode: { totalSolved: 412, contests: 7 },
      codechef: { totalSolved: 0, rating: "N/A" },
    };
    const year = { total: 9, activeDays: 187, longest: 21, current: 4, most: 3, weeks: [] };
    expect(tiles(portfolio, year)).toEqual([
      { label: "Problems solved", value: "1,024", note: "Codeforces 612, LeetCode 412" },
      { label: "Contests", value: "10", note: "Codeforces 3, LeetCode 7" },
      { label: "Active days", value: "187", note: "In the past year" },
      { label: "Longest streak", value: "21 days", note: "4 days going now" },
    ]);
  });

  it("leaves out a tile it has no number for", () => {
    expect(tiles({ leetcode: { totalSolved: 1 } }, null)).toEqual([{ label: "Problems solved", value: "1", note: "LeetCode 1" }]);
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
      { key: "codeforces", platform: "Codeforces", now: 1642, best: 1718, standing: "Expert", solved: 612 },
      { key: "leetcode", platform: "LeetCode", now: 1876, best: 1876, standing: "Knight, rank 1,48,210", solved: 412 },
      { key: "codechef", platform: "CodeChef", now: null, best: null, standing: null, solved: null },
      { key: "atcoder", platform: "AtCoder", now: 1104, best: 1130, standing: "5 Kyu", solved: null },
    ]);
  });

  it("names ranks in words, and has no rows when nothing is linked", () => {
    expect(rows({ codeforces: { rank: "candidate master" }, codechef: { starCount: 1 } }).map((r) => r.standing)).toEqual(["Candidate Master", "1 star"]);
    expect(rows({ github: { publicRepos: 3 } })).toEqual([]);
  });

  it("dates CodeChef numbers the server kept from an earlier visit", () => {
    expect(rows({ codechef: { rating: 2906, starCount: 7, asOf: "2026-12-05T10:15:00Z" } })[0].standing).toBe("7 stars, as of 5 Dec");
    expect(rows({ codechef: { totalSolved: 40, asOf: "2026-12-05T10:15:00Z" } })[0].standing).toBe("As of 5 Dec");
    expect(rows({ codechef: { rating: 2906, starCount: 7, asOf: "soon" } })[0].standing).toBe("7 stars");
  });
});
