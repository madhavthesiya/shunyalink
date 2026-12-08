package com.shunyalink.cp;

import com.shunyalink.upstream.Upstreams;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * CodeChef has no public API, and a headless browser can't start on a 0.1-CPU host. Its profile page carries the stats
 * in plain HTML, so the backend fetches and reads it directly (ADR 0057). CodeChef sits behind Cloudflare, which can
 * start refusing a server at any time: these tests also pin what happens then.
 */
class CodeChefServiceTest {
    private static final String PROFILE = "https://www.codechef.com/users/";

    private final RestClient.Builder http = RestClient.builder();
    private final MockRestServiceServer codechef = MockRestServiceServer.bindTo(http).build();
    private final CodeChefService service = new CodeChefService(Upstreams.using(http), new ConcurrentMapCacheManager(),
            "https://app.example");

    private static String profilePage() throws IOException {
        return new ClassPathResource("codechef/profile.html").getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void readsTheStatsFromTheProfilePage_askingAsShunyaLink() throws IOException {
        codechef.expect(once(), requestTo(PROFILE + "chefuser"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.USER_AGENT, startsWith("ShunyaLink/1.0 (+https://app.example)")))
                .andRespond(withSuccess(profilePage(), MediaType.TEXT_HTML));

        Map<String, Object> stats = service.getStats("chefuser");

        codechef.verify();
        assertThat(stats)
                .containsEntry("rating", 2906)
                .containsEntry("maxRating", 3191)
                .containsEntry("starCount", 7)
                .containsEntry("stars", "★★★★★★★")
                .containsEntry("globalRank", "1234")
                .containsEntry("totalSolved", 1540)
                .doesNotContainKey("asOf");
    }

    /** CodeChef answers an unknown handle with a redirect to its home page. That is an answer, not a failure. */
    @Test
    void aRedirectMeansThereIsNoSuchProfile() {
        codechef.expect(once(), requestTo(PROFILE + "nobody_here"))
                .andRespond(withStatus(HttpStatus.FOUND).location(java.net.URI.create("https://www.codechef.com/")));

        Map<String, Object> stats = service.getStats("nobody_here");

        codechef.verify();
        assertThat(stats).containsEntry("rating", "N/A").containsEntry("totalSolved", 0);
    }

    /** Older CodeChef handles contain dots (tourist's is gennady.korotkevich); profile settings already accept them. */
    @Test
    void aHandleWithADot_isAsked() throws IOException {
        codechef.expect(once(), requestTo(PROFILE + "gennady.korotkevich"))
                .andRespond(withSuccess(profilePage(), MediaType.TEXT_HTML));

        assertThat(service.getStats("gennady.korotkevich")).containsEntry("totalSolved", 1540);
        codechef.verify();
    }

    @Test
    void anInvalidHandle_neverLeavesTheServer() {
        for (String handle : new String[] {"../admin", "a/b", "..", ".hidden", "x?y=1", ""}) {
            assertThat(service.getStats(handle)).containsEntry("rating", "N/A");
        }
        codechef.verify(); // no request was made
    }

    /**
     * A refusal (403 or 429, what Cloudflare sends a client it has decided to block) stops every CodeChef request for a
     * while. Asking again on each portfolio view is what keeps a block in place.
     */
    @Test
    void aRefusal_isUnavailable_andStopsAskingForAWhile() {
        codechef.expect(once(), requestTo(PROFILE + "chefuser")).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> service.getStats("chefuser")).isInstanceOf(PlatformUnavailableException.class);
        assertThatThrownBy(() -> service.getStats("someone_else")).isInstanceOf(PlatformUnavailableException.class);

        codechef.verify(); // the second view sent nothing
    }

    /** A challenge page ("Just a moment...") or a redesigned profile comes back as 200 without any of the stats. */
    @Test
    void aPageWithoutAProfile_isUnavailable_notAnEmptyProfile() {
        codechef.expect(once(), requestTo(PROFILE + "chefuser"))
                .andRespond(withSuccess("<html><head><title>Just a moment...</title></head><body></body></html>",
                        MediaType.TEXT_HTML));

        assertThatThrownBy(() -> service.getStats("chefuser")).isInstanceOf(PlatformUnavailableException.class);
        assertThatThrownBy(() -> service.getStats("chefuser")).isInstanceOf(PlatformUnavailableException.class);
        codechef.verify(); // and it backed off, as for a refusal
    }

    @Test
    void anOutage_isUnavailable_butDoesNotStopTheNextRequest() throws IOException {
        codechef.expect(once(), requestTo(PROFILE + "chefuser")).andRespond(withServerError());
        codechef.expect(once(), requestTo(PROFILE + "chefuser")).andRespond(withSuccess(profilePage(), MediaType.TEXT_HTML));

        assertThatThrownBy(() -> service.getStats("chefuser")).isInstanceOf(PlatformUnavailableException.class);
        assertThat(service.getStats("chefuser")).containsEntry("rating", 2906);
        codechef.verify();
    }

    /** Once a profile has been read, a later refusal shows those numbers, marked with when they were read. */
    @Test
    void whileCodeChefRefuses_theLastKnownStatsAreShown_withTheirDate() throws IOException {
        codechef.expect(once(), requestTo(PROFILE + "chefuser")).andRespond(withSuccess(profilePage(), MediaType.TEXT_HTML));
        codechef.expect(once(), requestTo(PROFILE + "CHEFUSER")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        service.getStats("chefuser");
        Map<String, Object> later = service.getStats("CHEFUSER"); // CodeChef handles ignore case

        codechef.verify();
        assertThat(later).containsEntry("rating", 2906).containsEntry("totalSolved", 1540).containsKey("asOf");
        assertThat(java.time.Instant.parse((String) later.get("asOf"))).isBeforeOrEqualTo(java.time.Instant.now());
    }
}
