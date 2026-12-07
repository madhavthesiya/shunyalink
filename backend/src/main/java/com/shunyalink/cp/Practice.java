package com.shunyalink.cp;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * A coding profile's year of practice (submissions per day, for its heatmap) and its strongest topics, worked out
 * from replies the platforms already send: Codeforces' list of submissions, LeetCode's submission calendar and topic
 * counts. Days are UTC, as both platforms count them. Pure functions, so they're tested on sample replies.
 */
final class Practice {

    /** As many topics as a profile shows; more is a long tail nobody reads. */
    static final int TOPICS = 10;

    private Practice() {
    }

    /** Every submission counts, solved or not: the heatmap shows practice, as on LeetCode and GitHub. */
    static Map<String, Integer> codeforcesActivity(List<Map<String, Object>> submissions, LocalDate today) {
        Map<String, Integer> days = new TreeMap<>();
        for (Map<String, Object> submission : submissions) {
            if (submission.get("creationTimeSeconds") instanceof Number seconds) {
                count(days, day(seconds.longValue()), 1, today);
            }
        }
        return days;
    }

    /** Each solved problem once, under each of its tags: solving the same problem twice is not twice the skill. */
    @SuppressWarnings("unchecked")
    static Map<String, Integer> codeforcesTopics(List<Map<String, Object>> submissions) {
        Set<String> solved = new HashSet<>();
        Map<String, Integer> topics = new HashMap<>();
        for (Map<String, Object> submission : submissions) {
            if (!"OK".equals(submission.get("verdict")) || !(submission.get("problem") instanceof Map<?, ?> problem)) {
                continue;
            }
            String id = problem.get("contestId") + "/" + problem.get("index");
            if (!solved.add(id) || !(problem.get("tags") instanceof List<?> tags)) {
                continue;
            }
            for (Object tag : tags) {
                topics.merge(String.valueOf(tag), 1, Integer::sum);
            }
        }
        return strongest(topics);
    }

    /** LeetCode sends its calendar as a JSON object in a string: {"unix seconds of the day": submissions}. */
    static Map<String, Integer> leetcodeActivity(String submissionCalendar, LocalDate today) {
        Map<String, Integer> days = new TreeMap<>();
        if (submissionCalendar == null || submissionCalendar.isBlank()) {
            return days;
        }
        try {
            var calendar = tools.jackson.databind.json.JsonMapper.shared().readTree(submissionCalendar);
            for (var entry : calendar.properties()) {
                count(days, day(Long.parseLong(entry.getKey())), entry.getValue().asInt(), today);
            }
        } catch (RuntimeException unreadable) {
            return new TreeMap<>(); // a calendar we can't read is no activity, not a failed profile
        }
        return days;
    }

    /** LeetCode splits topics by level (fundamental, intermediate, advanced); one topic can sit in several. */
    static Map<String, Integer> leetcodeTopics(Map<String, Object> tagProblemCounts) {
        Map<String, Integer> topics = new HashMap<>();
        if (tagProblemCounts == null) {
            return topics;
        }
        for (Object level : tagProblemCounts.values()) {
            if (!(level instanceof List<?> tags)) {
                continue;
            }
            for (Object tag : tags) {
                if (tag instanceof Map<?, ?> counts && counts.get("tagName") instanceof String name && counts.get("problemsSolved") instanceof Number n) {
                    topics.merge(name, n.intValue(), Integer::sum);
                }
            }
        }
        return strongest(topics);
    }

    private static LocalDate day(long epochSeconds) {
        return Instant.ofEpochSecond(epochSeconds).atZone(ZoneOffset.UTC).toLocalDate();
    }

    /** The last 365 days, today included. */
    private static void count(Map<String, Integer> days, LocalDate day, int submissions, LocalDate today) {
        if (submissions > 0 && !day.isAfter(today) && day.isAfter(today.minusDays(365))) {
            days.merge(day.toString(), submissions, Integer::sum);
        }
    }

    /** The topics with something solved, most first (then by name, so the order is stable), at most {@link #TOPICS}. */
    private static Map<String, Integer> strongest(Map<String, Integer> topics) {
        Map<String, Integer> top = new LinkedHashMap<>();
        topics.entrySet().stream()
                .filter(topic -> topic.getValue() > 0)
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey()))
                .limit(TOPICS)
                .forEach(topic -> top.put(topic.getKey(), topic.getValue()));
        return top;
    }
}
