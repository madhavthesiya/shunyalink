package com.shunyalink.safety;

import com.shunyalink.BaseIntegrationTest;
import com.shunyalink.url.UrlService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Plan PR 6, with enforcement on: every path that can reveal a destination, under every security state
 * (docs/linkguard/baseline.md §2). A path that forgets to ask {@link VisitorGate} fails here.
 */
@AutoConfigureMockMvc
@TestPropertySource(properties = "app.linkguard.enforcement=ENFORCE")
class EnforcementIntegrationTest extends BaseIntegrationTest {

    private static final String DESTINATION = "https://destination.example/secret-page";
    private static final String BOT = "facebookexternalhit/1.1";

    @Autowired private MockMvc http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StringRedisTemplate redis;
    @Autowired private UrlService urls;

    @AfterEach
    void removeTestLinks() {
        jdbc.update("DELETE FROM urls WHERE short_id LIKE 'it-e-%'");
        jdbc.update("DELETE FROM users WHERE email = 'enforce@example.com'");
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"LEGACY, ''", "ALLOWED, ''", "PENDING, /checking/", "REVIEW, /checking/", "UNKNOWN, /delayed/", "BLOCKED, /blocked/"})
    void everyPathToADestination_respectsTheLinksSecurityState(String state, String page) throws Exception {
        long owner = jdbc.queryForObject("INSERT INTO users (email, name) VALUES ('enforce@example.com', 'E') RETURNING id", Long.class);
        urls.shortenUrl(DESTINATION, "it-e-open", null, owner, "Open", null, false, null);
        urls.shortenUrl(DESTINATION, "it-e-locked", null, owner, "Locked", "open-sesame", false, null);
        jdbc.update("UPDATE urls SET security_state = ?, status = ?, show_on_bio = TRUE WHERE short_id LIKE 'it-e-%'",
                state, state.equals("BLOCKED") ? "FLAGGED" : "ACTIVE");
        boolean open = page.isEmpty();

        String fromDatabase = location("/it-e-open", null);
        String fromCache = location("/it-e-open", null);
        assertThat(redis.hasKey("url:entity:it-e-open")).as("the second redirect came from the cache").isTrue();
        assertThat(fromDatabase).as("redirect").endsWith(open ? DESTINATION : page + "it-e-open").isEqualTo(fromCache);

        assertThat(location("/it-e-locked", null)).as("password page").endsWith(open ? "/p/it-e-locked" : page + "it-e-locked");
        assertThat(body("/it-e-open", BOT)).as("link preview").matches(html -> html.contains("destination.example") == open);

        MvcResult unlocked = http.perform(post("/api/v1/url/resolve/it-e-locked").contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"open-sesame\"}")).andReturn();
        assertThat(unlocked.getResponse().getStatus()).as("the right password").isEqualTo(open ? 200 : 403);
        assertThat(unlocked.getResponse().getContentAsString()).matches(json -> json.contains("destination.example") == open);

        assertThat(urls.getPublicBioLinks(owner)).as("bio page").hasSize(open ? 2 : 0);
    }

    private String location(String path, String userAgent) throws Exception {
        return http.perform(get(path)).andReturn().getResponse().getHeader("Location");
    }

    private String body(String path, String userAgent) throws Exception {
        return http.perform(get(path).header("User-Agent", userAgent)).andReturn().getResponse().getContentAsString();
    }
}
