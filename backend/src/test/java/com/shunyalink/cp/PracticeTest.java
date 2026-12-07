package com.shunyalink.cp;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The coding profile's year of practice and its strongest topics, from the replies the platforms already send. */
class PracticeTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    private static long at(LocalDate day, int hour) {
        return day.atTime(hour, 0).toEpochSecond(ZoneOffset.UTC);
    }

    private static Map<String, Object> submission(LocalDate day, String verdict, int contestId, String index, String... tags) {
        return Map.of(
                "creationTimeSeconds", at(day, 10),
                "verdict", verdict,
                "problem", Map.of("contestId", contestId, "index", index, "name", "P" + contestId + index, "tags", List.of(tags)));
    }

    @Test
    void codeforces_countsEverySubmissionPerDay_withinTheLastYearOnly() {
        var submissions = List.of(
                submission(TODAY, "OK", 1, "A", "math"),
                submission(TODAY, "WRONG_ANSWER", 1, "B", "dp"), // trying counts as practice too
                submission(TODAY.minusDays(3), "OK", 2, "A", "greedy"),
                submission(TODAY.minusDays(365), "OK", 3, "A", "math")); // a year and a day ago: outside

        assertThat(Practice.codeforcesActivity(submissions, TODAY))
                .containsExactlyInAnyOrderEntriesOf(Map.of("2026-12-08", 2, "2026-12-05", 1));
    }

    @Test
    void codeforces_countsEachSolvedProblemOncePerTag_mostFirst() {
        var submissions = List.of(
                submission(TODAY, "OK", 1, "A", "math", "greedy"),
                submission(TODAY, "OK", 1, "A", "math", "greedy"), // solved again: still one problem
                submission(TODAY, "OK", 2, "C", "math"),
                submission(TODAY, "WRONG_ANSWER", 3, "D", "dp")); // not solved: no topic

        var topics = Practice.codeforcesTopics(submissions);

        assertThat(topics).containsExactly(Map.entry("math", 2), Map.entry("greedy", 1));
    }

    @Test
    void codeforces_keepsTheTenStrongestTopics() {
        var submissions = new java.util.ArrayList<Map<String, Object>>();
        for (int tag = 0; tag < 12; tag++) {
            for (int problem = 0; problem <= tag; problem++) {
                submissions.add(submission(TODAY, "OK", 100 * tag + problem, "A", "tag" + tag));
            }
        }

        var topics = Practice.codeforcesTopics(submissions);

        assertThat(topics).hasSize(10).containsKeys("tag11", "tag2").doesNotContainKeys("tag1", "tag0");
        assertThat(List.copyOf(topics.values())).isSortedAccordingTo(java.util.Comparator.reverseOrder());
    }

    @Test
    void leetcode_readsItsCalendar_aJsonObjectOfDaysAsUnixSeconds() {
        String calendar = "{\"" + at(TODAY, 0) + "\": 4, \"" + at(TODAY.minusDays(10), 0) + "\": 1, \"" + at(TODAY.minusDays(400), 0) + "\": 9}";

        assertThat(Practice.leetcodeActivity(calendar, TODAY))
                .containsExactlyInAnyOrderEntriesOf(Map.of("2026-12-08", 4, "2026-11-28", 1));
    }

    @Test
    void leetcode_aMissingOrBrokenCalendar_isNoActivity_notAFailure() {
        assertThat(Practice.leetcodeActivity(null, TODAY)).isEmpty();
        assertThat(Practice.leetcodeActivity("not json", TODAY)).isEmpty();
    }

    @Test
    void leetcode_addsATopicUpAcrossItsLevels_mostFirst() {
        Map<String, Object> counts = Map.of(
                "fundamental", List.of(Map.of("tagName", "Array", "problemsSolved", 120), Map.of("tagName", "String", "problemsSolved", 40)),
                "intermediate", List.of(Map.of("tagName", "Dynamic Programming", "problemsSolved", 60)),
                "advanced", List.of(Map.of("tagName", "Dynamic Programming", "problemsSolved", 5), Map.of("tagName", "Trie", "problemsSolved", 0)));

        assertThat(Practice.leetcodeTopics(counts)).containsExactly(
                Map.entry("Array", 120), Map.entry("Dynamic Programming", 65), Map.entry("String", 40)); // nothing solved: left out
    }
}
