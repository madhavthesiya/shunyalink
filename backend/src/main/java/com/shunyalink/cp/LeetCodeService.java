package com.shunyalink.cp;

import com.shunyalink.upstream.Upstream;
import com.shunyalink.upstream.Upstreams;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.http.MediaType;
import java.util.Map;
import java.util.HashMap;
import java.util.List;

@Service
public class LeetCodeService {

    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT = new ParameterizedTypeReference<>() {};

    private final Upstream leetcode;

    public LeetCodeService(Upstreams upstreams) {
        this.leetcode = upstreams.leetcode();
    }

    @Cacheable(value = "leetcode-stats", key = "#username")
    public Map<String, Object> getStats(String username) {
        String graphqlQuery = "query getUserProfile($username: String!) { " +
                "  matchedUser(username: $username) { " +
                "    submitStats { " +
                "      acSubmissionNum { " +
                "        difficulty " +
                "        count " +
                "      } " +
                "    } " +
                "    submissionCalendar " +
                "    tagProblemCounts { " +
                "      advanced { tagName problemsSolved } " +
                "      intermediate { tagName problemsSolved } " +
                "      fundamental { tagName problemsSolved } " +
                "    } " +
                "  } " +
                "  userContestRanking(username: $username) { " +
                "    rating " +
                "    globalRanking " +
                "    attendedContestsCount " +
                "    topPercentage " +
                "    badge { name } " +
                "  } " +
                "  userContestRankingHistory(username: $username) { " +
                "    attended " +
                "    rating " +
                "    contest { title startTime } " +
                "  } " +
                "}";

        Map<String, Object> variables = new HashMap<>();
        variables.put("username", username);

        Map<String, Object> body = new HashMap<>();
        body.put("query", graphqlQuery);
        body.put("variables", variables);

        try {
            Map<String, Object> response = leetcode.call(client -> client.post().uri("/graphql")
                    .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(JSON_OBJECT));
            return parseResponse(response);
        } catch (RuntimeException e) {
            // Thrown, so never cached. An unknown user is a normal reply (matchedUser is null) and is cached.
            throw new PlatformUnavailableException("LeetCode", e);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseResponse(Map<String, Object> response) {
        if (response == null || !(response.get("data") instanceof Map)) {
            throw new IllegalStateException("reply without data");
        }

        Map<String, Object> data = (Map<String, Object>) response.get("data");
        Map<String, Object> matchedUser = (Map<String, Object>) data.get("matchedUser");
        Map<String, Object> result = new HashMap<>();

        if (matchedUser != null) {
            Map<String, Object> submitStats = (Map<String, Object>) matchedUser.get("submitStats");
            List<Map<String, Object>> acSubmissionNum = (List<Map<String, Object>>) submitStats.get("acSubmissionNum");
            
            int totalSolved = 0;
            for (Map<String, Object> stat : acSubmissionNum) {
                String difficulty = (String) stat.get("difficulty");
                Integer count = (Integer) stat.get("count");
                if (!"All".equalsIgnoreCase(difficulty)) {
                    result.put(difficulty.toLowerCase() + "Solved", count);
                    totalSolved += (count != null ? count : 0);
                }
            }
            result.put("totalSolved", totalSolved);
            result.put("activity", Practice.leetcodeActivity((String) matchedUser.get("submissionCalendar"), java.time.LocalDate.now(java.time.ZoneOffset.UTC)));
            result.put("topics", Practice.leetcodeTopics((Map<String, Object>) matchedUser.get("tagProblemCounts")));
        }

        Map<String, Object> ranking = (Map<String, Object>) data.get("userContestRanking");
        if (ranking != null) {
            result.put("globalRanking", ranking.get("globalRanking"));
            result.put("contests", ranking.get("attendedContestsCount"));
            result.put("topPercentage", ranking.get("topPercentage"));
            if (ranking.get("rating") != null) {
                result.put("rating", Math.round(((Number) ranking.get("rating")).doubleValue()));
            }
            if (ranking.get("badge") != null) {
                Map<String, Object> badgeObj = (Map<String, Object>) ranking.get("badge");
                if (badgeObj.get("name") != null) {
                    result.put("badgeName", badgeObj.get("name"));
                }
            }
        } else {
            result.put("globalRanking", 0);
        }

        List<Map<String, Object>> history = (List<Map<String, Object>>) data.get("userContestRankingHistory");
        if (history != null && !history.isEmpty()) {
            result.put("ratingHistory", contestsAttended(history));
            double maxRating = 0;
            for (Map<String, Object> h : history) {
                if (h != null && h.get("rating") != null) {
                    double r = ((Number) h.get("rating")).doubleValue();
                    if (r > maxRating) maxRating = r;
                }
            }
            if (maxRating > 0) {
                result.put("maxRating", Math.round(maxRating));
            }
        }

        return result;
    }

    /**
     * LeetCode's history lists every contest, attended or not; a chart wants only the attended ones, as Codeforces sends
     * them: the contest's name, when it was, and the rating after it.
     */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> contestsAttended(List<Map<String, Object>> history) {
        List<Map<String, Object>> attended = new java.util.ArrayList<>();
        for (Map<String, Object> entry : history) {
            if (entry == null || !Boolean.TRUE.equals(entry.get("attended")) || !(entry.get("rating") instanceof Number rating)
                    || !(entry.get("contest") instanceof Map<?, ?> contest)) {
                continue;
            }
            Map<String, Object> point = new HashMap<>();
            point.put("contestName", contest.get("title"));
            point.put("time", contest.get("startTime"));
            point.put("rating", Math.round(rating.doubleValue()));
            attended.add(point);
        }
        return attended;
    }
}
