package com.shunyalink.cp;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.client.MockRestServiceServer;
import com.shunyalink.upstream.Upstreams;
import org.springframework.web.client.RestClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.http.MediaType.TEXT_HTML;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Platform stats are cached for an hour. A failed call must not be: otherwise one LeetCode blip hides a user's
 * LeetCode stats for the next hour of views. Each test fails the platform once, then lets it answer, and expects the
 * second view to get the real answer. A definitive "no such user" is an answer, and is cached.
 */
@SpringJUnitConfig(PlatformFailuresAreNotCachedTest.Platforms.class)
class PlatformFailuresAreNotCachedTest {

    private static final String CODECHEF_PROFILE = "<div class=\"rating-number\">2100</div><h3>Total Problems Solved: 500</h3>";

    @Configuration
    @EnableCaching
    @Import({LeetCodeService.class, CodeforcesService.class, AtCoderService.class})
    static class Platforms {
        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager();
        }

        private final RestClient.Builder http = RestClient.builder();
        private final MockRestServiceServer upstream = MockRestServiceServer.bindTo(http).build();

        @Bean
        MockRestServiceServer upstream() {
            return upstream;
        }

        @Bean
        Upstreams upstreams() {
            return Upstreams.using(http); // after binding, so every service's requests reach the mock
        }

        @Bean
        GithubService github(Upstreams upstreams) {
            return new GithubService(upstreams, "");
        }

        @Bean
        GithubService githubWithToken(Upstreams upstreams) { // asks GraphQL for the contributions too
            return new GithubService(upstreams, "t");
        }

        @Bean
        CodeChefService codeChefService(Upstreams upstreams, CacheManager caches) {
            return new CodeChefService(upstreams, caches, "https://app.example");
        }
    }

    @Autowired private CacheManager caches;
    @Autowired private MockRestServiceServer upstream;
    @Autowired private GithubService github;
    @Autowired private GithubService githubWithToken;
    @Autowired private LeetCodeService leetCode;
    @Autowired private CodeforcesService codeforces;
    @Autowired private AtCoderService atCoder;
    @Autowired private CodeChefService codeChef;

    @BeforeEach
    void freshCachesAndUpstream() {
        caches.getCacheNames().forEach(name -> caches.getCache(name).clear());
        upstream.reset();
        codeChef.stopBackingOff(); // one test's refusal must not silence CodeChef for the next
    }

    @Test
    void github_aFailureIsNotCached() {
        upstream.expect(requestTo("https://api.github.com/users/octo")).andRespond(withServerError());
        upstream.expect(requestTo("https://api.github.com/users/octo"))
                .andRespond(withSuccess("{\"public_repos\":3,\"followers\":1}", APPLICATION_JSON));

        catchThrowable(() -> github.getStats("octo"));

        assertThat(github.getStats("octo")).containsEntry("publicRepos", 3);
        upstream.verify();
    }

    @Test
    void github_profileNumbersWithoutTheirContributions_areNotCached() {
        // The numbers are shown, but an hour without the heatmap would be an hour of a worse page for one blip
        upstream.expect(requestTo("https://api.github.com/users/octo"))
                .andRespond(withSuccess("{\"public_repos\":3}", APPLICATION_JSON));
        // GraphQL's usual failure: 200 with an errors list (a 5xx here would also count against the shared breaker)
        upstream.expect(requestTo("https://api.github.com/graphql"))
                .andRespond(withSuccess("{\"data\":{\"user\":null},\"errors\":[{\"type\":\"RATE_LIMITED\"}]}", APPLICATION_JSON));
        upstream.expect(requestTo("https://api.github.com/users/octo"))
                .andRespond(withSuccess("{\"public_repos\":3}", APPLICATION_JSON));
        upstream.expect(requestTo("https://api.github.com/graphql")).andRespond(withSuccess(GithubServiceTest.CALENDAR, APPLICATION_JSON));

        assertThat(githubWithToken.getStats("octo")).containsKey(GithubService.CONTRIBUTIONS_UNAVAILABLE);
        assertThat(githubWithToken.getStats("octo")).containsKey("contributions");
        assertThat(githubWithToken.getStats("octo")).containsKey("contributions"); // now cached: no third pair of calls
        upstream.verify();
    }

    @Test
    void leetCode_aFailureIsNotCached() {
        upstream.expect(requestTo("https://leetcode.com/graphql")).andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        upstream.expect(requestTo("https://leetcode.com/graphql")).andRespond(withSuccess("""
                {"data":{"matchedUser":{"submitStats":{"acSubmissionNum":[
                  {"difficulty":"All","count":5},{"difficulty":"Easy","count":3},{"difficulty":"Medium","count":2}]}},
                 "userContestRanking":null,"userContestRankingHistory":null}}""", APPLICATION_JSON));

        catchThrowable(() -> leetCode.getStats("lc"));

        assertThat(leetCode.getStats("lc")).containsEntry("totalSolved", 5);
        upstream.verify();
    }

    @Test
    void codeforces_aFailureIsNotCached() {
        upstream.expect(requestTo("https://codeforces.com/api/user.info?handles=cf")).andRespond(withServerError());
        upstream.expect(requestTo("https://codeforces.com/api/user.info?handles=cf")).andRespond(withSuccess(
                "{\"status\":\"OK\",\"result\":[{\"rating\":1500,\"maxRating\":1600}]}", APPLICATION_JSON));
        upstream.expect(requestTo("https://codeforces.com/api/user.rating?handle=cf"))
                .andRespond(withSuccess("{\"status\":\"OK\",\"result\":[]}", APPLICATION_JSON));
        upstream.expect(requestTo("https://codeforces.com/api/user.status?handle=cf"))
                .andRespond(withSuccess("{\"status\":\"OK\",\"result\":[]}", APPLICATION_JSON));

        catchThrowable(() -> codeforces.getStats("cf"));

        assertThat(codeforces.getStats("cf")).containsEntry("rating", 1500);
        upstream.verify();
    }

    @Test
    void atCoder_aFailureIsNotCached() {
        upstream.expect(requestTo("https://atcoder.jp/users/ac/history/json")).andRespond(withServerError());
        upstream.expect(requestTo("https://kenkoooo.com/atcoder/atcoder-api/v3/user/ac_rank?user=ac"))
                .andRespond(withServerError());
        upstream.expect(requestTo("https://atcoder.jp/users/ac/history/json"))
                .andRespond(withSuccess("[]", APPLICATION_JSON));
        upstream.expect(requestTo("https://kenkoooo.com/atcoder/atcoder-api/v3/user/ac_rank?user=ac"))
                .andRespond(withSuccess("{\"count\":42}", APPLICATION_JSON));

        catchThrowable(() -> atCoder.getStats("ac"));

        assertThat(atCoder.getStats("ac")).containsEntry("totalSolved", 42);
        upstream.verify();
    }

    @Test
    void codeChef_aFailureIsNotCached() {
        upstream.expect(requestTo("https://www.codechef.com/users/cc")).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        upstream.expect(requestTo("https://www.codechef.com/users/cc")).andRespond(withSuccess(CODECHEF_PROFILE, TEXT_HTML));

        catchThrowable(() -> codeChef.getStats("cc"));

        assertThat(codeChef.getStats("cc")).containsEntry("rating", 2100);
        upstream.verify();
    }

    /** Last known stats stand in while CodeChef refuses, but they are never cached as if they were fresh. */
    @Test
    void codeChef_lastKnownStatsAreNotCached() {
        upstream.expect(requestTo("https://www.codechef.com/users/cc")).andRespond(withSuccess(CODECHEF_PROFILE, TEXT_HTML));
        upstream.expect(requestTo("https://www.codechef.com/users/cc")).andRespond(withStatus(HttpStatus.FORBIDDEN));

        codeChef.getStats("cc");
        caches.getCache("codechef-stats").clear(); // six hours later
        Map<String, Object> lastKnown = codeChef.getStats("cc");

        assertThat(lastKnown).containsKey("asOf");
        assertThat(caches.getCache("codechef-stats").get("cc")).isNull();
        upstream.verify();
    }

    @Test
    void aFailure_isReportedAsUnavailable_notReturnedAsData() {
        upstream.expect(requestTo("https://api.github.com/users/octo")).andRespond(withServerError());

        assertThatThrownBy(() -> github.getStats("octo"))
                .isInstanceOf(PlatformUnavailableException.class)
                .hasMessage("GitHub is unavailable");
    }

    @Test
    void github_noSuchUser_isAnAnswer_andIsCached() {
        // GitHub allows 60 anonymous requests an hour; an unknown user must not cost one per portfolio view.
        upstream.expect(requestTo("https://api.github.com/users/ghost")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        Map<String, Object> first = github.getStats("ghost");
        Map<String, Object> second = github.getStats("ghost");

        assertThat(first).containsKey("error");
        assertThat(second).isEqualTo(first);
        upstream.verify(); // exactly one request
    }
}
