package com.shunyalink.cp;

import com.shunyalink.upstream.Upstream;
import com.shunyalink.upstream.Upstreams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public class GithubService {
    private static final Logger log = LoggerFactory.getLogger(GithubService.class);

    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT = new ParameterizedTypeReference<>() {};

    /** Set when the contributions couldn't be read: the rest of the answer is shown, but not cached. */
    static final String CONTRIBUTIONS_UNAVAILABLE = "contributionsUnavailable";

    /** The past year of contributions, as GitHub's profile page counts them. One request, so one point of the 5,000. */
    static final String CONTRIBUTIONS_QUERY = """
            query($login: String!) {
              user(login: $login) {
                contributionsCollection {
                  totalCommitContributions
                  totalPullRequestContributions
                  totalIssueContributions
                  totalPullRequestReviewContributions
                  restrictedContributionsCount
                  contributionCalendar {
                    totalContributions
                    weeks { contributionDays { date contributionCount } }
                  }
                }
              }
            }""";

    private static final Pattern ISO_DAY = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private final Upstream github;
    private final String token;

    /**
     * @param token optional. Without one, GitHub allows 60 requests an hour per IP address, and a cloud host shares its
     *              address with other tenants, who can use all 60 before we ask (Dec 8: production's GitHub calls were
     *              failing while every other platform answered). A token raises that to 5,000 an hour for us alone. It
     *              needs no scopes: a fine-grained token with "public repositories, read-only" is enough. The
     *              contributions come from GitHub's GraphQL API, which always needs one: without it they're left out.
     */
    @Autowired
    public GithubService(Upstreams upstreams, @Value("${GITHUB_TOKEN:}") String token) {
        this.github = upstreams.github();
        this.token = token == null ? "" : token.strip();
    }

    GithubService(Upstreams upstreams) {
        this(upstreams, "");
    }

    /**
     * Cached for an hour, including "no such user": an unknown user must not cost a request per view. Any other
     * failure, a rate limit included, is thrown, so it is never cached and the next view asks again. If only the
     * contributions fail, the profile numbers are still returned, marked so they aren't cached either.
     */
    @Cacheable(value = "github-stats", key = "#username", unless = "#result.containsKey('contributionsUnavailable')")
    public Map<String, Object> getStats(String username) {
        Map<String, Object> result;
        try {
            Map<String, Object> response = github.call(client -> client.get()
                    .uri("/users/{username}", username)
                    .headers(this::authorise)
                    .retrieve().body(JSON_OBJECT));
            if (response == null) {
                throw new IllegalStateException("empty reply");
            }
            result = parseResponse(response);
        } catch (HttpClientErrorException.NotFound noSuchUser) {
            return Map.of("error", "GitHub user not found");
        } catch (RuntimeException e) {
            throw new PlatformUnavailableException("GitHub", e);
        }
        if (!token.isEmpty()) {
            try {
                result.put("contributions", contributions(username));
            } catch (RuntimeException e) {
                log.warn("GitHub contributions unavailable: {}", e.getClass().getSimpleName());
                result.put(CONTRIBUTIONS_UNAVAILABLE, true);
            }
        }
        return result;
    }

    private void authorise(HttpHeaders headers) {
        headers.set(HttpHeaders.ACCEPT, "application/vnd.github+json");
        headers.set("X-GitHub-Api-Version", "2022-11-28");
        if (!token.isEmpty()) {
            headers.setBearerAuth(token);
        }
    }

    /**
     * The year's total, what it's made of, and the days that had any, "2026-12-08" to a count: the same shape as the
     * Codeforces and LeetCode activity, so the page draws all of them the same way.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> contributions(String username) {
        Map<String, Object> reply = github.call(client -> client.post()
                .uri("/graphql")
                .headers(this::authorise)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("query", CONTRIBUTIONS_QUERY, "variables", Map.of("login", username)))
                .retrieve().body(JSON_OBJECT));
        // GraphQL answers 200 even when it fails: the errors are in the body, and data.user is null
        Map<String, Object> data = reply == null ? null : (Map<String, Object>) reply.get("data");
        Map<String, Object> user = data == null ? null : (Map<String, Object>) data.get("user");
        Map<String, Object> collection = user == null ? null : (Map<String, Object>) user.get("contributionsCollection");
        Map<String, Object> calendar = collection == null ? null : (Map<String, Object>) collection.get("contributionCalendar");
        if (calendar == null || !(calendar.get("weeks") instanceof List<?> weeks)) {
            throw new IllegalStateException("no contribution calendar in the reply");
        }
        Map<String, Integer> days = new LinkedHashMap<>();
        for (Object week : weeks) {
            if (week instanceof Map<?, ?> w && w.get("contributionDays") instanceof List<?> list) {
                for (Object day : list) {
                    if (day instanceof Map<?, ?> d && d.get("date") instanceof String date && ISO_DAY.matcher(date).matches()
                            && d.get("contributionCount") instanceof Number n && n.intValue() > 0) {
                        days.put(date, n.intValue());
                    }
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", calendar.get("totalContributions"));
        out.put("commits", collection.get("totalCommitContributions"));
        out.put("pullRequests", collection.get("totalPullRequestContributions"));
        out.put("issues", collection.get("totalIssueContributions"));
        out.put("reviews", collection.get("totalPullRequestReviewContributions"));
        out.put("private", collection.get("restrictedContributionsCount"));
        out.put("calendar", days);
        return out;
    }

    private Map<String, Object> parseResponse(Map<String, Object> response) {
        Map<String, Object> result = new HashMap<>();
        result.put("publicRepos", response.get("public_repos"));
        result.put("followers", response.get("followers"));
        result.put("following", response.get("following"));
        result.put("avatarUrl", response.get("avatar_url"));
        return result;
    }
}
