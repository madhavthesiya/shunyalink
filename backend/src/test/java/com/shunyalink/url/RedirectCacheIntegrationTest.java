package com.shunyalink.url;

import tools.jackson.databind.ObjectMapper;
import com.shunyalink.BaseIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionOperations;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The redirect cache against real Redis and PostgreSQL (task 3.3). */
@AutoConfigureMockMvc
class RedirectCacheIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private MockMvc http;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private UrlService urls;

    @Autowired
    private TransactionOperations transactions;

    @AfterEach
    void removeTestLinks() {
        jdbc.update("DELETE FROM urls WHERE short_id LIKE 'it-c-%'");
        jdbc.update("DELETE FROM users WHERE email = 'owner@cache.example'");
    }

    @Test
    void aMissingLink_isLookedUpInPostgresOnce_thenAnsweredFromRedisForAMinute() throws Exception {
        // Guessing or scanning for short links must not turn into one database query per request.
        http.perform(get("/it-c-ghost")).andExpect(status().isNotFound());

        assertThat(redis.getExpire("url:404:it-c-ghost", TimeUnit.SECONDS)).isBetween(1L, 60L);

        // Insert the row behind the application's back: a 404 now proves PostgreSQL was not asked.
        jdbc.update("INSERT INTO urls (short_id, long_url, is_custom, click_count, show_on_bio, created_at) "
                + "VALUES ('it-c-ghost', 'https://example.com/ghost', true, 0, false, CURRENT_TIMESTAMP)");
        http.perform(get("/it-c-ghost")).andExpect(status().isNotFound());
    }

    @Test
    void creatingTheLink_clearsTheMissingMarker_soItWorksImmediately() throws Exception {
        http.perform(get("/it-c-born")).andExpect(status().isNotFound());

        var request = new ShortenRequest();
        request.setLongUrl("https://example.com/born");
        request.setCustomAlias("it-c-born");
        http.perform(post("/api/v1/url/shorten").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(request)))
                .andExpect(status().isOk());

        http.perform(get("/it-c-born")).andExpect(status().isFound());
    }

    @Test
    void cachedLinksExpireBetween23And25Hours_notAllAtTheSameMoment() throws Exception {
        // Links cached together (a deploy's warmup, a viral moment) would otherwise all expire together and
        // send their next clicks to the database at once.
        List<Long> ttls = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            String alias = "it-c-ttl" + i;
            urls.shortenUrl("https://example.com/" + i, alias, null, null, null, null, false, null);
            http.perform(get("/" + alias)).andExpect(status().isFound());
            ttls.add(redis.getExpire("url:entity:" + alias, TimeUnit.SECONDS));
        }

        assertThat(ttls).allSatisfy(ttl -> assertThat(ttl).isBetween(23 * 3600L, 25 * 3600L));
        long spread = ttls.stream().mapToLong(Long::longValue).max().orElseThrow()
                - ttls.stream().mapToLong(Long::longValue).min().orElseThrow();
        assertThat(spread).as("TTL spread in seconds").isGreaterThan(60);
    }

    /**
     * Threat T3. Blocking a link also drops its cached redirect, but that message can be lost (Redis is briefly down, the
     * process dies). The old copy then kept sending visitors to the bad destination for up to 24 hours.
     */
    @Test
    void aBlockWhoseCacheEvictionWasLost_stillTakesEffectWithinAMinute() throws Exception {
        urls.shortenUrl("https://example.com/turned-bad", "it-c-lost", null, null, null, null, false, null);
        http.perform(get("/it-c-lost")).andExpect(header().string("Location", "https://example.com/turned-bad"));

        jdbc.update("UPDATE urls SET status = 'FLAGGED', security_state = 'BLOCKED' WHERE short_id = 'it-c-lost'"); // no eviction
        redis.opsForHash().put("url:entity:it-c-lost", "readAt", String.valueOf(System.currentTimeMillis() - 61_000)); // a minute later

        http.perform(get("/it-c-lost")).andExpect(header().string("Location", endsWith("/blocked/it-c-lost")));
    }

    /**
     * The owner's change drops the cached copy, but until it commits, a visitor still reads the old row and caches it again.
     * That copy used to be trusted for a minute after the owner was told the change was saved.
     */
    @Test
    void aPasswordAddedWhileSomeoneVisits_isAskedForAsSoonAsItIsSaved() throws Exception {
        long owner = ownerOf("it-c-secret");

        changeWhileSomeoneVisits("it-c-secret", () -> urls.updateUrlMetadata("it-c-secret", owner, null, "open-sesame"));

        http.perform(get("/it-c-secret")).andExpect(header().string("Location", endsWith("/p/it-c-secret")));
    }

    @Test
    void aLinkDeletedWhileSomeoneVisits_isGoneAsSoonAsItIsDeleted() throws Exception {
        long owner = ownerOf("it-c-del");

        changeWhileSomeoneVisits("it-c-del", () -> urls.deleteUrl("it-c-del", owner));

        http.perform(get("/it-c-del")).andExpect(status().isNotFound());
    }

    @Test
    void linksDeletedTogetherWhileSomeoneVisits_areGoneAsSoonAsTheyAreDeleted() throws Exception {
        long owner = ownerOf("it-c-bulk");

        changeWhileSomeoneVisits("it-c-bulk", () -> urls.deleteUrls(List.of("it-c-bulk"), owner));

        http.perform(get("/it-c-bulk")).andExpect(status().isNotFound());
    }

    /** A new account with this one link. */
    private long ownerOf(String shortId) {
        long owner = jdbc.queryForObject("INSERT INTO users (email, name) VALUES ('owner@cache.example', 'C') RETURNING id", Long.class);
        urls.shortenUrl("https://example.com/" + shortId, shortId, null, owner, null, null, false, null);
        return owner;
    }

    /** Makes the change, then has a visitor open the link just before it commits: on another thread, so outside the transaction. */
    private void changeWhileSomeoneVisits(String shortId, Runnable change) {
        transactions.executeWithoutResult(status -> {
            change.run();
            CompletableFuture.runAsync(() -> {
                try {
                    http.perform(get("/" + shortId)).andExpect(header().string("Location", "https://example.com/" + shortId));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).orTimeout(20, TimeUnit.SECONDS).join();
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM urls WHERE short_id = ? AND password IS NULL", Integer.class, shortId))
                .as("the change is saved").isZero();
    }

    @Test
    void shortening_writesNoUnusedStringCacheEntry() throws Exception {
        // "url:{id}" was written on every shorten and warmup but read only by a method nothing called.
        urls.shortenUrl("https://example.com/nostring", "it-c-nostring", null, null, null, null, false, null);

        assertThat(redis.hasKey("url:it-c-nostring")).isFalse();
    }
}
