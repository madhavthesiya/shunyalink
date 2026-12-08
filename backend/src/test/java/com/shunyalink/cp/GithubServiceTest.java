package com.shunyalink.cp;

import com.shunyalink.upstream.Upstreams;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GithubServiceTest {

    private final RestClient.Builder http = RestClient.builder();
    private final MockRestServiceServer github = MockRestServiceServer.bindTo(http).build();

    @Test
    void aUsernameIsOnePathSegment_itCannotChangeWhichEndpointIsCalled() {
        // Usernames come from user profiles. Before, they were concatenated into the URL, so "../orgs/x" was a path.
        github.expect(requestTo("https://api.github.com/users/..%2Forgs%2Fx%3Fper_page%3D1"))
                .andRespond(withSuccess("{\"public_repos\":1}", MediaType.APPLICATION_JSON));

        assertThat(new GithubService(Upstreams.using(http)).getStats("../orgs/x?per_page=1")).containsEntry("publicRepos", 1);
        github.verify();
    }

    @Test
    void withAToken_everyRequestCarriesIt() {
        github.expect(requestTo("https://api.github.com/users/octocat"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer gh-test-token"))
                .andExpect(header("X-GitHub-Api-Version", "2022-11-28"))
                .andRespond(withSuccess("{\"public_repos\":0,\"followers\":0}", MediaType.APPLICATION_JSON));
        github.expect(requestTo("https://api.github.com/graphql"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer gh-test-token"))
                .andRespond(withSuccess(CALENDAR, MediaType.APPLICATION_JSON));

        assertThat(new GithubService(Upstreams.using(http), " gh-test-token\n").getStats("octocat"))
                .containsEntry("publicRepos", 0).containsEntry("followers", 0);
        github.verify();
    }

    /** What GitHub's GraphQL API returns, cut down to two weeks. */
    static final String CALENDAR = """
            {"data":{"user":{"contributionsCollection":{
              "totalCommitContributions":7,"totalPullRequestContributions":2,"totalIssueContributions":1,
              "totalPullRequestReviewContributions":0,"restrictedContributionsCount":4,
              "contributionCalendar":{"totalContributions":14,"weeks":[
                {"contributionDays":[{"date":"2026-11-29","contributionCount":0},{"date":"2026-11-30","contributionCount":3}]},
                {"contributionDays":[{"date":"2026-12-07","contributionCount":11},{"date":"not a day","contributionCount":9}]}
              ]}}}}}""";

    @Test
    void withAToken_theYearOfContributionsComesFromGraphQL_withOnlyTheDaysThatHadAny() {
        github.expect(requestTo("https://api.github.com/users/octocat"))
                .andRespond(withSuccess("{\"public_repos\":2}", MediaType.APPLICATION_JSON));
        github.expect(requestTo("https://api.github.com/graphql"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.variables.login").value("octocat")) // a variable, never pasted into the query
                .andExpect(jsonPath("$.query").value(containsString("contributionCalendar")))
                .andRespond(withSuccess(CALENDAR, MediaType.APPLICATION_JSON));

        Map<String, Object> stats = new GithubService(Upstreams.using(http), "t").getStats("octocat");

        assertThat(stats).containsEntry("publicRepos", 2).doesNotContainKey(GithubService.CONTRIBUTIONS_UNAVAILABLE);
        assertThat(stats.get("contributions")).isEqualTo(Map.of("total", 14, "commits", 7, "pullRequests", 2,
                "issues", 1, "reviews", 0, "private", 4, "calendar", Map.of("2026-11-30", 3, "2026-12-07", 11)));
        github.verify();
    }

    @Test
    void whenGraphQLFails_theProfileNumbersStay_markedAsMissingTheirContributions() {
        // GraphQL reports most failures with 200 and an errors list; data.user is then null
        github.expect(requestTo("https://api.github.com/users/octocat"))
                .andRespond(withSuccess("{\"public_repos\":2}", MediaType.APPLICATION_JSON));
        github.expect(requestTo("https://api.github.com/graphql"))
                .andRespond(withSuccess("{\"data\":{\"user\":null},\"errors\":[{\"type\":\"FORBIDDEN\"}]}",
                        MediaType.APPLICATION_JSON));

        Map<String, Object> stats = new GithubService(Upstreams.using(http), "t").getStats("octocat");

        assertThat(stats).containsEntry("publicRepos", 2).containsEntry(GithubService.CONTRIBUTIONS_UNAVAILABLE, true)
                .doesNotContainKey("contributions");
    }

    @Test
    void whenGraphQLIsDown_theProfileNumbersStayToo() {
        github.expect(requestTo("https://api.github.com/users/octocat"))
                .andRespond(withSuccess("{\"public_repos\":2}", MediaType.APPLICATION_JSON));
        github.expect(requestTo("https://api.github.com/graphql")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThat(new GithubService(Upstreams.using(http), "t").getStats("octocat"))
                .containsEntry("publicRepos", 2).containsEntry(GithubService.CONTRIBUTIONS_UNAVAILABLE, true);
    }

    @Test
    void withoutAToken_noAuthorizationIsSent() {
        github.expect(requestTo("https://api.github.com/users/octocat"))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess("{\"public_repos\":3}", MediaType.APPLICATION_JSON));

        assertThat(new GithubService(Upstreams.using(http), "").getStats("octocat")).containsEntry("publicRepos", 3)
                .doesNotContainKey("contributions"); // GraphQL always needs a token, so it isn't asked
        github.verify();
    }

    @Test
    void aRateLimit_isUnavailable_notANoSuchUser() {
        // What an exhausted anonymous limit looks like: 403 with "API rate limit exceeded". It must not be cached as "not found".
        github.expect(requestTo("https://api.github.com/users/octocat"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\":\"API rate limit exceeded\"}"));

        assertThatThrownBy(() -> new GithubService(Upstreams.using(http)).getStats("octocat"))
                .isInstanceOf(PlatformUnavailableException.class);
    }
}
