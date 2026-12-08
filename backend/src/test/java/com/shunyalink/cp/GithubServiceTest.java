package com.shunyalink.cp;

import com.shunyalink.upstream.Upstreams;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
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

        assertThat(new GithubService(Upstreams.using(http), " gh-test-token\n").getStats("octocat"))
                .containsEntry("publicRepos", 0).containsEntry("followers", 0);
        github.verify();
    }

    @Test
    void withoutAToken_noAuthorizationIsSent() {
        github.expect(requestTo("https://api.github.com/users/octocat"))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess("{\"public_repos\":3}", MediaType.APPLICATION_JSON));

        assertThat(new GithubService(Upstreams.using(http), "").getStats("octocat")).containsEntry("publicRepos", 3);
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
